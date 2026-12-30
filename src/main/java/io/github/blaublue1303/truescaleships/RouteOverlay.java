package io.github.blaublue1303.truescaleships;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.create_aeronautics_automated_logistics.client.visual.LogisticsTerminalPreviewClientState;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RoutePoint;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RouteSegment;
import org.joml.Matrix4f;

/**
 * Recorded routes of Automated Logistics on the fullscreen map, with the stations at their ends.
 * The routes come from what Automated Logistics already sends to every player for its logistics terminal preview:
 * the player's own routes (and those of their team, depending on Automated Logistics' settings).
 */
final class RouteOverlay {
    record Route(UUID shipId, String ship, String from, String to, ResourceKey<Level> dimension, double[] xz) {}

    /** End point of one or more routes. */
    record Station(String name, ResourceKey<Level> dimension, double x, double z, Set<String> ships) {}

    /** What the mouse is on: a station, or else a route. */
    record Hover(Route route, Station station) {
        List<Component> tooltip() {
            List<Component> lines = new ArrayList<>();
            if (station != null) {
                lines.add(Component.literal(station.name()).withStyle(ChatFormatting.GOLD));
                int shown = 0;
                for (String ship : station.ships()) {
                    if (++shown > 8) {
                        lines.add(Component.literal("... +" + (station.ships().size() - 8)).withStyle(ChatFormatting.DARK_GRAY));
                        break;
                    }
                    lines.add(Component.literal(ship).withStyle(ChatFormatting.GRAY));
                }
                return lines;
            }
            if (!route.ship().isBlank()) lines.add(Component.literal(route.ship()).withStyle(ChatFormatting.GOLD));
            lines.add(Component.translatable("truescale_ships.route", route.from(), route.to()).withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("truescale_ships.route.length", Math.round(length(route.xz()))).withStyle(ChatFormatting.GRAY));
            return lines;
        }
    }

    private static final float Z = 90;

    /** Extra routes, only used by the in-game self test. */
    static volatile List<Route> testRoutes = List.of();
    private static List<Route> merged = List.of(), mergedBase, mergedTest;
    private static List<? extends String> mergedHidden;
    /** For the self test: routes drawn in the last frame. */
    static int lastDrawnRoutes;

    private static List<RouteSegment> lastSource;
    private static List<Route> converted = List.of();
    private static boolean unavailable;
    private static List<Station> stations = List.of();
    /** For the self test: station names drawn in the last frame. */
    static int lastStationNames;

    private RouteOverlay() {}

    static boolean enabled() { return TrueScaleConfig.isOn(TrueScaleConfig.SHOW_ROUTES); }

    static List<Route> routes() {
        List<Route> base = fromLogistics();
        List<Route> test = testRoutes;
        List<? extends String> hidden = TrueScaleConfig.get(TrueScaleConfig.HIDDEN_SHIPS);
        if (base != mergedBase || test != mergedTest || !hidden.equals(mergedHidden)) {
            List<Route> result = new ArrayList<>(base);
            result.addAll(test);
            result.removeIf(route -> hidden.contains(route.shipId().toString()));
            merged = result;
            stations = stations(result);
            mergedBase = base;
            mergedTest = test;
            mergedHidden = List.copyOf(hidden);
        }
        return merged;
    }

    /** The ship's own routes in this dimension, also while the lines are switched off. */
    static List<Trip.Path> paths(UUID shipId, ResourceKey<Level> dimension) {
        List<Trip.Path> paths = new ArrayList<>();
        for (Route route : routes()) {
            if (route.shipId().equals(shipId) && route.dimension().equals(dimension)) paths.add(new Trip.Path(route.to(), route.xz()));
        }
        return paths;
    }

    /** Routes that end at the same place under the same name share a station. */
    private static List<Station> stations(List<Route> routes) {
        Map<String, Station> found = new LinkedHashMap<>();
        for (Route route : routes) {
            double[] xz = route.xz();
            addStation(found, route, route.from(), xz[0], xz[1]);
            addStation(found, route, route.to(), xz[xz.length - 2], xz[xz.length - 1]);
        }
        return List.copyOf(found.values());
    }

    private static void addStation(Map<String, Station> found, Route route, String name, double x, double z) {
        // ships stop a few blocks apart from each other at the same dock
        String key = name + '|' + route.dimension().location() + '|' + Math.round(x / 64) + '|' + Math.round(z / 64);
        Station station = found.computeIfAbsent(key, k -> new Station(name, route.dimension(), x, z, new TreeSet<>()));
        if (!route.ship().isBlank()) station.ships().add(route.ship());
    }

    private static double length(double[] xz) {
        double sum = 0;
        for (int i = 0; i + 3 < xz.length; i += 2) sum += Math.hypot(xz[i + 2] - xz[i], xz[i + 3] - xz[i + 1]);
        return sum;
    }

    /** For the self test: the route list of Automated Logistics can be read. */
    static boolean logisticsReadable() {
        fromLogistics();
        return !unavailable;
    }

    private static List<Route> fromLogistics() {
        if (unavailable) return List.of();
        try {
            List<RouteSegment> source = LogisticsTerminalPreviewClientState.routes();
            if (source != lastSource) {
                converted = convert(source);
                lastSource = source;
            }
            return converted;
        } catch (RuntimeException | LinkageError e) {
            unavailable = true;
            TrueScaleShips.LOGGER.warn("Could not read the routes of Automated Logistics, routes are not shown", e);
            return List.of();
        }
    }

    private static List<Route> convert(List<RouteSegment> segments) {
        List<Route> routes = new ArrayList<>(segments.size());
        for (RouteSegment segment : segments) {
            List<RoutePoint> points = segment.points();
            double[] xz = new double[points.size() * 2];
            int n = 0;
            for (int i = 0; i < points.size(); i++) {
                Vec3 p = points.get(i).position();
                boolean last = i == points.size() - 1;
                // recorded every few ticks; points closer than half a block add nothing on a map
                if (n > 0 && !last && Math.hypot(p.x - xz[n - 2], p.z - xz[n - 1]) < 0.5) continue;
                xz[n++] = p.x;
                xz[n++] = p.z;
            }
            if (n < 4) continue;
            routes.add(new Route(segment.transponderId(), segment.shipName(), segment.startStationName(), segment.endStationName(), segment.dimension(),
                    Arrays.copyOf(xz, n)));
        }
        return List.copyOf(routes);
    }

    // ---- drawing --------------------------------------------------------------------------------------------------

    /** The way a ship has travelled: a golden line that fades out towards its old end. Returns false if there is none to see. */
    static boolean drawTrail(MapView view, TrackedShip ship) {
        TrackedShip.View place = ship.view(true);
        return drawTrail(view, ship.trail().line(place.x(), place.z()));
    }

    static boolean drawTrail(MapView view, double[] way) {
        float[] line = toScreen(way, view);
        if (line.length < 4 || offScreen(line, view.width(), view.height())) return false;
        view.graphics().flush();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        Matrix4f matrix = view.graphics().pose().last().pose();
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        boolean drawn = false;
        for (int i = 0; i + 3 < line.length; i += 2) {
            float dx = line[i + 2] - line[i], dy = line[i + 3] - line[i + 1], length = (float) Math.hypot(dx, dy);
            if (length < 1e-3f) continue;
            // no overlap between the pieces, it would show as dots on a see-through line
            float nx = -dy / length * 1.25f, ny = dx / length * 1.25f;
            int from = fading(i, line.length), to = fading(i + 2, line.length);
            buffer.addVertex(matrix, line[i] + nx, line[i + 1] + ny, Z).setColor(from);
            buffer.addVertex(matrix, line[i] - nx, line[i + 1] - ny, Z).setColor(from);
            buffer.addVertex(matrix, line[i + 2] - nx, line[i + 3] - ny, Z).setColor(to);
            buffer.addVertex(matrix, line[i + 2] + nx, line[i + 3] + ny, Z).setColor(to);
            drawn = true;
        }
        MeshData mesh = buffer.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
        RenderSystem.enableCull();
        return drawn;
    }

    private static int fading(int index, int length) { return (40 + 215 * index / (length - 2)) << 24 | 0xF4D78A; }

    /** Draws all routes of the dimension, those of the highlighted ship brighter; returns what is under the mouse, or null. */
    static Hover draw(MapView view, UUID highlightedShip) {
        lastDrawnRoutes = 0;
        if (!enabled()) return null;
        List<Route> routes = routes();
        if (routes.isEmpty()) return null;
        int width = view.width(), height = view.height(), mouseX = view.mouseX(), mouseY = view.mouseY();
        float lineWidth = (float) TrueScaleConfig.get(TrueScaleConfig.ROUTE_WIDTH);
        int alpha = Math.round(255 * (float) TrueScaleConfig.get(TrueScaleConfig.ROUTE_OPACITY));
        Route hovered = null;
        double best = lineWidth / 2 + 3;
        List<float[]> lines = new ArrayList<>();
        List<Route> drawn = new ArrayList<>();
        for (Route route : routes) {
            if (!route.dimension().equals(view.dimension())) continue;
            float[] screen = toScreen(route.xz(), view);
            if (screen.length < 4 || offScreen(screen, width, height)) continue;
            lines.add(screen);
            drawn.add(route);
            for (int i = 0; i + 3 < screen.length; i += 2) {
                double d = Geo.distanceToSegment(mouseX, mouseY, screen[i], screen[i + 1], screen[i + 2], screen[i + 3]);
                if (d < best) {
                    best = d;
                    hovered = route;
                }
            }
        }
        if (lines.isEmpty()) return null;
        view.graphics().flush();
        Matrix4f matrix = view.graphics().pose().last().pose();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int r = 0; r < lines.size(); r++) {
            float w = isHot(drawn.get(r), hovered, highlightedShip) ? lineWidth + 1.5f : lineWidth;
            polyline(buffer, matrix, lines.get(r), w + 2, 0x99000000);
        }
        for (int r = 0; r < lines.size(); r++) {
            boolean hot = isHot(drawn.get(r), hovered, highlightedShip);
            int color = color(drawn.get(r));
            polyline(buffer, matrix, lines.get(r), hot ? lineWidth + 1.5f : lineWidth, alpha << 24 | (hot ? brighter(color) : color));
        }
        Station station = null;
        double nearest = lineWidth / 2 + 4;
        for (Station s : stations) {
            if (!s.dimension().equals(view.dimension())) continue;
            float x = (float) view.screenX(s.x()), y = (float) view.screenY(s.z());
            if (x < -10 || y < -10 || x > width + 10 || y > height + 10) continue;
            double d = Math.max(Math.abs(mouseX - x), Math.abs(mouseY - y));
            if (d < nearest) {
                nearest = d;
                station = s;
            }
            square(buffer, matrix, x, y, lineWidth + 4, 0xFF202020);
            square(buffer, matrix, x, y, lineWidth + 2, 0xFFF0F0F0);
        }
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        if (TrueScaleConfig.isOn(TrueScaleConfig.ROUTE_ARROWS)) arrows(matrix, lines, lineWidth, width, height);
        RenderSystem.enableCull();
        lastDrawnRoutes = lines.size();
        return hovered == null && station == null ? null : new Hover(hovered, station);
    }

    /** One route without tooltip, for the preview in the settings screen. */
    static void drawExample(MapView view, double[] xz) {
        float width = (float) TrueScaleConfig.get(TrueScaleConfig.ROUTE_WIDTH);
        int alpha = Math.round(255 * (float) TrueScaleConfig.get(TrueScaleConfig.ROUTE_OPACITY));
        int color = routeColors() == TrueScaleConfig.RouteColors.SINGLE ? TrueScaleConfig.rgb(TrueScaleConfig.ROUTE_COLOR, 0x7CC4FF) : 0xFF9BD2;
        float[] line = toScreen(xz, view);
        Matrix4f matrix = view.graphics().pose().last().pose();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        polyline(buffer, matrix, line, width + 2, 0x99000000);
        polyline(buffer, matrix, line, width, alpha << 24 | color);
        for (int i : new int[] {0, line.length - 2}) {
            square(buffer, matrix, line[i], line[i + 1], width + 4, 0xFF202020);
            square(buffer, matrix, line[i], line[i + 1], width + 2, 0xFFF0F0F0);
        }
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        if (TrueScaleConfig.isOn(TrueScaleConfig.ROUTE_ARROWS)) arrows(matrix, List.of(line), width, view.width(), view.height());
        RenderSystem.enableCull();
    }

    private static boolean isHot(Route route, Route hovered, UUID highlightedShip) {
        return route == hovered || route.shipId().equals(highlightedShip);
    }

    private static int color(Route route) {
        if (routeColors() == TrueScaleConfig.RouteColors.SINGLE) return TrueScaleConfig.rgb(TrueScaleConfig.ROUTE_COLOR, 0x7CC4FF);
        // the golden ratio spreads the hues well for any ids
        double hue = Math.floorMod(route.shipId().hashCode(), 1000) * 0.6180339887 % 1;
        return Mth.hsvToRgb((float) hue, 0.55f, 1) & 0xFFFFFF;
    }

    private static TrueScaleConfig.RouteColors routeColors() {
        try {
            return TrueScaleConfig.ROUTE_COLORS.get();
        } catch (IllegalStateException notLoaded) {
            return TrueScaleConfig.RouteColors.PER_SHIP;
        }
    }

    /** Small arrows every 80 pixels along each line. */
    private static void arrows(Matrix4f matrix, List<float[]> lines, float lineWidth, int width, int height) {
        BufferBuilder buffer = null;
        double half = lineWidth / 2 + 1.5, length = lineWidth + 3;
        for (float[] s : lines) {
            double until = 40;
            for (int i = 0; i + 3 < s.length; i += 2) {
                double dx = s[i + 2] - s[i], dy = s[i + 3] - s[i + 1], len = Math.hypot(dx, dy);
                if (len < 1e-3) continue;
                for (double at = until; at <= len; at += 80) {
                    double x = s[i] + dx / len * at, y = s[i + 1] + dy / len * at;
                    if (x < -10 || y < -10 || x > width + 10 || y > height + 10) continue;
                    if (buffer == null) buffer = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
                    FullscreenRenderer.arrow(buffer, matrix, x + dx / len * length / 2, y + dy / len * length / 2, dx / len, dy / len, length, half, Z, 0xFF202020);
                }
                until = until > len ? until - len : 80 - (len - until) % 80;
            }
        }
        if (buffer != null) BufferUploader.drawWithShader(buffer.buildOrThrow());
    }

    /** Station names below their squares, only where no other name is. */
    static void drawStationNames(MapView view, List<float[]> taken) {
        lastStationNames = 0;
        if (!enabled() || !TrueScaleConfig.isOn(TrueScaleConfig.STATION_NAMES)) return;
        Font font = Minecraft.getInstance().font;
        float scale = FullscreenRenderer.nameScale();
        float gap = (float) TrueScaleConfig.get(TrueScaleConfig.ROUTE_WIDTH) / 2 + 4;
        for (Station station : stations) {
            if (station.name().isBlank() || !station.dimension().equals(view.dimension())) continue;
            float x = (float) view.screenX(station.x()), y = (float) view.screenY(station.z()) + gap;
            if (x < -60 || y < -10 || x > view.width() + 60 || y > view.height() + 10) continue;
            float half = (font.width(station.name()) / 2f + 2) * scale;
            float[] box = {x - half, y, x + half, y + (font.lineHeight + 1) * scale};
            boolean free = true;
            for (float[] other : taken) free &= box[2] < other[0] || box[0] > other[2] || box[3] < other[1] || box[1] > other[3];
            if (!free) continue;
            taken.add(box);
            GuiGraphics graphics = view.graphics();
            graphics.pose().pushPose();
            graphics.pose().translate(x, y + scale, 290);
            graphics.pose().scale(scale, scale, 1);
            int textWidth = font.width(station.name());
            graphics.fill(-textWidth / 2 - 2, -1, textWidth - textWidth / 2 + 2, font.lineHeight - 1, 0x80000000);
            graphics.drawString(font, station.name(), -textWidth / 2, 0, 0xFFE8E8E8, false);
            graphics.pose().popPose();
            lastStationNames++;
        }
    }

    private static float[] toScreen(double[] xz, MapView view) {
        float[] out = new float[xz.length];
        int n = 0;
        for (int i = 0; i < xz.length; i += 2) {
            float x = (float) view.screenX(xz[i]);
            float y = (float) view.screenY(xz[i + 1]);
            boolean last = i == xz.length - 2;
            if (n > 0 && !last && Math.abs(x - out[n - 2]) + Math.abs(y - out[n - 1]) < 1.5f) continue;
            out[n++] = x;
            out[n++] = y;
        }
        return Arrays.copyOf(out, n);
    }

    private static boolean offScreen(float[] s, int width, int height) {
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < s.length; i += 2) {
            minX = Math.min(minX, s[i]);
            maxX = Math.max(maxX, s[i]);
            minY = Math.min(minY, s[i + 1]);
            maxY = Math.max(maxY, s[i + 1]);
        }
        return maxX < -10 || maxY < -10 || minX > width + 10 || minY > height + 10;
    }

    private static void polyline(BufferBuilder buffer, Matrix4f matrix, float[] s, float width, int argb) {
        float half = width / 2;
        for (int i = 0; i + 3 < s.length; i += 2) {
            float ax = s[i], ay = s[i + 1], bx = s[i + 2], by = s[i + 3];
            float dx = bx - ax, dy = by - ay;
            float len = (float) Math.hypot(dx, dy);
            if (len < 1e-3f) continue;
            // extend each piece by half the width so that the corners are closed
            float ex = dx / len * half, ey = dy / len * half;
            float nx = -ey, ny = ex;
            buffer.addVertex(matrix, ax - ex + nx, ay - ey + ny, Z).setColor(argb);
            buffer.addVertex(matrix, ax - ex - nx, ay - ey - ny, Z).setColor(argb);
            buffer.addVertex(matrix, bx + ex - nx, by + ey - ny, Z).setColor(argb);
            buffer.addVertex(matrix, bx + ex + nx, by + ey + ny, Z).setColor(argb);
        }
    }

    private static void square(BufferBuilder buffer, Matrix4f matrix, float x, float y, float size, int argb) {
        float h = size / 2;
        buffer.addVertex(matrix, x - h, y - h, Z).setColor(argb);
        buffer.addVertex(matrix, x - h, y + h, Z).setColor(argb);
        buffer.addVertex(matrix, x + h, y + h, Z).setColor(argb);
        buffer.addVertex(matrix, x + h, y - h, Z).setColor(argb);
    }

    private static int brighter(int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        return (r + (255 - r) / 2) << 16 | (g + (255 - g) / 2) << 8 | (b + (255 - b) / 2);
    }
}
