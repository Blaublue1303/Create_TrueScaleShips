package io.github.blaublue1303.truescaleships;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import journeymap.api.v2.client.fullscreen.IFullscreen;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.InputEvent;
import net.sprocketgames.create_aeronautics_automated_logistics.client.visual.LogisticsTerminalPreviewClientState;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RoutePoint;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RouteSegment;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/**
 * Recorded routes of Automated Logistics on the fullscreen map, plus the on/off button (like Create's train map button).
 * The routes come from what Automated Logistics already sends to every player for its logistics terminal preview:
 * the player's own routes (and those of their team, depending on Automated Logistics' settings).
 */
final class RouteOverlay {
    record Route(String ship, String from, String to, ResourceKey<Level> dimension, double[] xz) {}

    private static final ResourceLocation WIDGETS = ResourceLocation.fromNamespaceAndPath("create", "textures/gui/widgets.png");
    private static final int PANEL_W = 33, PANEL_H = 14;
    private static final float Z = 90;

    /** Extra routes, only used by the in-game self test. */
    static volatile List<Route> testRoutes = List.of();
    private static List<Route> merged = List.of(), mergedBase, mergedTest;
    /** For the self test: routes drawn in the last frame. */
    static int lastDrawnRoutes;

    private static List<RouteSegment> lastSource;
    private static List<Route> converted = List.of();
    private static boolean unavailable;
    private static int buttonX = -1, buttonY = -1;
    private static Field createRailways, trackNetworks;
    private static boolean createLookupFailed;

    private RouteOverlay() {}

    static boolean enabled() {
        try {
            return TrueScaleConfig.SHOW_ROUTES.get();
        } catch (IllegalStateException notLoaded) {
            return true;
        }
    }

    static List<Route> routes() {
        List<Route> base = fromLogistics();
        List<Route> test = testRoutes;
        if (base != mergedBase || test != mergedTest) {
            List<Route> result = new ArrayList<>(base);
            result.addAll(test);
            merged = result;
            mergedBase = base;
            mergedTest = test;
        }
        return merged;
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
            routes.add(new Route(segment.shipName(), segment.startStationName(), segment.endStationName(), segment.dimension(),
                    java.util.Arrays.copyOf(xz, n)));
        }
        return List.copyOf(routes);
    }

    // ---- drawing --------------------------------------------------------------------------------------------------

    /** Draws all routes of the dimension; returns the route under the mouse, or null. */
    static Route draw(GuiGraphics graphics, ResourceKey<Level> dimension, double mapX, double mapZ, double scale,
                      int width, int height, int mouseX, int mouseY) {
        lastDrawnRoutes = 0;
        if (!enabled()) return null;
        List<Route> routes = routes();
        if (routes.isEmpty()) return null;
        float lineWidth = (float) TrueScaleConfig.get(TrueScaleConfig.ROUTE_WIDTH);
        int color = TrueScaleConfig.rgb(TrueScaleConfig.ROUTE_COLOR, 0x7CC4FF);

        int alpha = Math.round(255 * (float) TrueScaleConfig.get(TrueScaleConfig.ROUTE_OPACITY));
        Route hovered = null;
        double best = lineWidth / 2 + 3;
        List<float[]> lines = new ArrayList<>();
        List<Route> drawn = new ArrayList<>();
        for (Route route : routes) {
            if (!route.dimension().equals(dimension)) continue;
            float[] screen = toScreen(route.xz(), mapX, mapZ, scale, width, height);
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
        Matrix4f matrix = graphics.pose().last().pose();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int r = 0; r < lines.size(); r++) {
            float w = drawn.get(r) == hovered ? lineWidth + 1.5f : lineWidth;
            polyline(buffer, matrix, lines.get(r), w + 2, 0x99000000);
        }
        for (int r = 0; r < lines.size(); r++) {
            boolean hot = drawn.get(r) == hovered;
            int c = (alpha << 24) | (hot ? brighter(color) : color);
            polyline(buffer, matrix, lines.get(r), hot ? lineWidth + 1.5f : lineWidth, c);
            float[] s = lines.get(r);
            square(buffer, matrix, s[0], s[1], lineWidth + 3, 0xFF202020);
            square(buffer, matrix, s[s.length - 2], s[s.length - 1], lineWidth + 3, 0xFF202020);
            square(buffer, matrix, s[0], s[1], lineWidth + 1.5f, c);
            square(buffer, matrix, s[s.length - 2], s[s.length - 1], lineWidth + 1.5f, c);
        }
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        RenderSystem.enableCull();
        lastDrawnRoutes = lines.size();
        return hovered;
    }

    private static float[] toScreen(double[] xz, double mapX, double mapZ, double scale, int width, int height) {
        float[] out = new float[xz.length];
        int n = 0;
        for (int i = 0; i < xz.length; i += 2) {
            float x = (float) (width / 2.0 + (xz[i] - mapX) * scale);
            float y = (float) (height / 2.0 + (xz[i + 1] - mapZ) * scale);
            boolean last = i == xz.length - 2;
            if (n > 0 && !last && Math.abs(x - out[n - 2]) + Math.abs(y - out[n - 1]) < 1.5f) continue;
            out[n++] = x;
            out[n++] = y;
        }
        return java.util.Arrays.copyOf(out, n);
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

    static List<Component> tooltip(Route route) {
        List<Component> lines = new ArrayList<>();
        if (!route.ship().isBlank()) lines.add(Component.literal(route.ship()).withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("truescale_ships.route", route.from(), route.to()).withStyle(ChatFormatting.GRAY));
        return lines;
    }

    // ---- on/off button --------------------------------------------------------------------------------------------

    /** Draws the button next to Create's train map button; returns true if the mouse is on it. */
    static boolean drawButton(GuiGraphics graphics, int mouseX, int mouseY, ResourceLocation icon) {
        int x = createButtonShown() ? 3 + PANEL_W + 3 : 3, y = 30;
        buttonX = x;
        buttonY = y;
        boolean on = enabled();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 300);
        RenderSystem.enableBlend();
        // Create's panel without its rail icon: left edge, stretched empty middle, right part with the switch
        graphics.blit(WIDGETS, x, y, 2, PANEL_H, 219, 4, 2, PANEL_H, 256, 256);
        graphics.blit(WIDGETS, x + 2, y, 15, PANEL_H, 238, 4, 1, PANEL_H, 256, 256);
        graphics.blit(WIDGETS, x + 17, y, PANEL_W - 17, PANEL_H, 236, 4, PANEL_W - 17, PANEL_H, 256, 256);
        graphics.blit(WIDGETS, x + 18, y + 3, 219, on ? 19 : 27, 12, 7, 256, 256);
        graphics.pose().pushPose();
        graphics.pose().translate(x + 3, y + 1, 0);
        graphics.pose().scale(12 / 56f, 12 / 56f, 1);
        graphics.blit(icon, 0, 0, 0, 0, 56, 56, 56, 56);
        graphics.pose().popPose();
        graphics.pose().popPose();
        return isOnButton(mouseX, mouseY);
    }

    static List<Component> buttonTooltip() {
        return List.of(Component.translatable(enabled() ? "truescale_ships.routes.hide" : "truescale_ships.routes.show"));
    }

    private static boolean isOnButton(double mouseX, double mouseY) {
        return buttonX >= 0 && mouseX >= buttonX && mouseX < buttonX + PANEL_W && mouseY >= buttonY && mouseY < buttonY + PANEL_H;
    }

    /** Same idea as Create's own button: a left click on it switches the routes, the map never sees the click. */
    static void onMouseButton(InputEvent.MouseButton.Pre event) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (!TrueScaleShips.active() || event.getButton() != GLFW.GLFW_MOUSE_BUTTON_LEFT || !(mc.screen instanceof IFullscreen)) return;
            double x = mc.mouseHandler.xpos() * mc.getWindow().getGuiScaledWidth() / mc.getWindow().getScreenWidth();
            double y = mc.mouseHandler.ypos() * mc.getWindow().getGuiScaledHeight() / mc.getWindow().getScreenHeight();
            if (!isOnButton(x, y)) return;
            event.setCanceled(true);
            if (event.getAction() == GLFW.GLFW_PRESS) toggle();
        } catch (RuntimeException | LinkageError e) {
            TrueScaleShips.disable("route button", e);
        }
    }

    static void toggle() {
        TrueScaleConfig.SHOW_ROUTES.set(!enabled());
        TrueScaleConfig.SHOW_ROUTES.save();
        Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1));
    }

    /** Create shows its train map button only while there are tracks; then ours goes next to it. */
    private static boolean createButtonShown() {
        if (createLookupFailed) return false;
        try {
            if (createRailways == null) {
                createRailways = Class.forName("com.simibubi.create.CreateClient").getField("RAILWAYS");
                trackNetworks = createRailways.getType().getField("trackNetworks");
            }
            Object railways = createRailways.get(null);
            return railways != null && !((Map<?, ?>) trackNetworks.get(railways)).isEmpty();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            createLookupFailed = true;
            return false;
        }
    }
}
