package io.github.blaublue1303.truescaleships;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.sprocketgames.create_aeronautics_automated_logistics.map.ShipMapMarker;
import net.sprocketgames.create_aeronautics_automated_logistics.route.TransportMode;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/** Draws the ships on a fullscreen map with the same block scale as the map itself, like Create's trains. */
final class FullscreenRenderer {
    private static final float SHAPE_Z = 100;
    private static final float LABEL_Z = 300;

    /** For the in-game self test: what the last frame drew. */
    static int lastDrawnParts;
    static int lastDrawnArrows;
    static int lastDrawnTrails;
    static boolean lastTooltipTrip;
    static UUID lastTooltipShip;
    static RouteOverlay.Hover lastRouteTooltip;
    static boolean lastButtonHovered;

    private static MapView current;
    private static UUID highlighted;
    private static UUID followed;
    private static double followedX, followedZ;
    private static long nextMove;
    /** The left mouse button went down on our controls, so its release belongs to them as well. */
    private static boolean pressedControls;
    private static boolean rightPressedControls;
    /** The ship under the mouse when the left button went down, and where that was. */
    private static UUID pressedShip;
    private static double pressedX, pressedY;

    private FullscreenRenderer() {}

    static void render(MapView view) {
        if (!TrueScaleShips.active()) return;
        GuiGraphics graphics = view.graphics();
        // An exception here would make the map mod close the map or crash, so switch this mod off instead.
        graphics.pose().pushPose();
        try {
            current = view;
            graphics.flush();
            renderShips(view, graphics);
        } catch (RuntimeException | LinkageError exception) {
            TrueScaleShips.disable("fullscreen map", exception);
        } finally {
            graphics.pose().popPose();
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.enableCull();
        }
    }

    private static void renderShips(MapView view, GuiGraphics graphics) {
        Font font = Minecraft.getInstance().font;
        double scale = view.scale();
        int mx = view.mouseX(), my = view.mouseY();
        boolean onControls = MapControls.contains(mx, my);
        // Hovering a ship highlights its routes; the ship is only known after drawing, one frame later is fine.
        RouteOverlay.Hover hoveredRoute = RouteOverlay.draw(view, highlighted);

        double enlarge = TrueScaleConfig.get(TrueScaleConfig.SIZE_SCALE);
        double outline = TrueScaleConfig.get(TrueScaleConfig.OUTLINE_WIDTH);
        int outlineColor = 0xFF000000 | TrueScaleConfig.rgb(TrueScaleConfig.OUTLINE_COLOR, 0x1A1A1A);
        TrueScaleConfig.NameMode names = nameMode();
        boolean arrows = TrueScaleConfig.isOn(TrueScaleConfig.SHOW_DIRECTION);

        TrackedShip hovered = null;
        int drawnParts = 0, drawnArrows = 0, drawnTrails = 0;
        List<TrackedShip> ships = ShipTracker.INSTANCE.shown();
        TrueScaleConfig.TrailMode trails = TrueScaleConfig.get(TrueScaleConfig.TRAIL);
        for (TrackedShip ship : ships) {
            if (trails == TrueScaleConfig.TrailMode.OFF || !ship.marker().dimension().equals(view.dimension()) || !ship.located()) continue;
            boolean selected = ship.id.equals(highlighted) || ship.id.equals(followed);
            if ((selected || trails == TrueScaleConfig.TrailMode.ALL) && RouteOverlay.drawTrail(view, ship)) drawnTrails++;
        }
        lastDrawnTrails = drawnTrails;
        List<Runnable> labels = new ArrayList<>();
        List<float[]> labelBoxes = new ArrayList<>();
        for (TrackedShip ship : ships) {
            if (!ship.marker().dimension().equals(view.dimension())) continue;
            TrackedShip.View shape = ship.view(true).enlarged(enlarge);
            double centerX = shape.x(), centerZ = shape.z();
            double halfWidth = 0, halfHeight = 0;
            boolean hit = false;

            double[] box = null;
            for (TrackedShip.DrawPart part : shape.parts()) {
                box = Geo.bounds(part.world(), part.shape().width, part.shape().height, box);
                hit |= Geo.contains(part.world(), part.shape().width, part.shape().height, view.mouseWorldX(), view.mouseWorldZ());
            }
            if (box != null) {
                centerX = (box[0] + box[2]) / 2;
                centerZ = (box[1] + box[3]) / 2;
                halfWidth = (box[2] - box[0]) / 2 * scale;
                halfHeight = (box[3] - box[1]) / 2 * scale;
            }
            float x = (float) view.screenX(centerX);
            float y = (float) view.screenY(centerZ);
            if (x + halfWidth < -60 || y + halfHeight < -30 || x - halfWidth > view.width() + 60 || y - halfHeight > view.height() + 30) {
                continue;
            }

            double minHalf = minPixels() / 2.0;
            if (box == null) {
                int size = unknownIconSize();
                drawIcon(graphics, ship.marker(), x, y, size);
                halfWidth = halfHeight = size / 2.0;
            } else if (Math.max(halfWidth, halfHeight) < minHalf) {
                drawDot(graphics, x, y, minHalf + outline, outlineColor & 0xFFFFFF);
                drawDot(graphics, x, y, minHalf, shape.parts().get(0).shape().averageRgb);
                halfWidth = halfHeight = minHalf;
            } else {
                graphics.flush();
                if (outline > 0) {
                    for (TrackedShip.DrawPart part : shape.parts()) drawOutline(view, part, outline, outlineColor);
                }
                for (TrackedShip.DrawPart part : shape.parts()) drawPart(view, part);
                drawnParts += shape.parts().size();
            }
            if (arrows && ship.speed() > 0) {
                drawDirection(graphics, x, y, halfWidth + outline, halfHeight + outline, ship.heading());
                drawnArrows++;
            }

            double reachX = Math.max(box == null ? halfWidth : 0, 4), reachY = Math.max(box == null ? halfHeight : 0, 4);
            hit |= Math.abs(mx - x) <= reachX && Math.abs(my - y) <= reachY;
            if (hit && !onControls) hovered = ship;
            String name = ship.marker().shipName();
            if (names != TrueScaleConfig.NameMode.HOVER && !name.isBlank()) {
                boolean inside = names == TrueScaleConfig.NameMode.INSIDE;
                float top = inside ? y : (float) (y - halfHeight - outline);
                labels.add(() -> drawLabel(graphics, name, x, top, inside));
                labelBoxes.add(labelBox(font, name, x, top, inside));
            }
        }
        RouteOverlay.drawStationNames(view, labelBoxes);
        // names last, so that no other ship covers them
        labels.forEach(Runnable::run);
        graphics.flush();
        lastDrawnParts = drawnParts;
        lastDrawnArrows = drawnArrows;

        MapControls.Hover control = MapControls.draw(view);
        lastButtonHovered = control != null && control.routeButton();
        lastRouteTooltip = null;
        if (control != null && control.ship() != null) hovered = control.ship();
        highlighted = hovered == null ? null : hovered.id;
        if (control != null) {
            // wrapped to the room beside the panel, a wider tooltip would jump to the left and cover the panel
            int room = Math.max(80, view.width() - control.tooltipX() - 24);
            List<FormattedCharSequence> lines = new ArrayList<>();
            for (Component line : control.tooltip()) lines.addAll(font.split(line, room));
            if (!lines.isEmpty()) graphics.renderTooltip(font, lines, control.tooltipX(), control.tooltipY());
        } else if (hovered != null) {
            drawTooltip(graphics, font, hovered, mx, my);
        } else if (hoveredRoute != null && !onControls) {
            lastRouteTooltip = hoveredRoute;
            graphics.renderTooltip(font, hoveredRoute.tooltip(), Optional.empty(), mx, my);
        }
    }

    // ---- moving the map ---------------------------------------------------------------------------------------------

    /** The map stays on this ship until the player clicks on the map or closes it. */
    static void follow(TrackedShip ship) {
        followed = ship.id;
        followedX = followedZ = Double.NaN;
        nextMove = 0;
    }

    static UUID followed() { return followed; }

    static void stopFollowing() { followed = null; }

    /** The open map as it was drawn last, or null. */
    static MapView current() {
        return current != null && current.screen() == Minecraft.getInstance().screen ? current : null;
    }

    /** Moves the map outside of its own drawing, twice a second at most because it has to load map tiles. */
    static void tick() {
        MapView view = current();
        if (view == null) {
            current = null;
            MapControls.release();
            // the map mod may show a menu of its own above the map
            if (Minecraft.getInstance().screen == null) followed = null;
            return;
        }
        if (followed == null || System.currentTimeMillis() < nextMove) return;
        for (TrackedShip ship : ShipTracker.INSTANCE.ships()) {
            if (!ship.id.equals(followed)) continue;
            if (!ship.marker().dimension().equals(view.dimension())) break;
            TrackedShip.View place = ship.view(true);
            if (Math.hypot(place.x() - followedX, place.z() - followedZ) < 1) return;
            followedX = place.x();
            followedZ = place.z();
            nextMove = System.currentTimeMillis() + 500;
            try {
                view.mover().centerOn(followedX, followedZ);
            } catch (ReflectiveOperationException exception) {
                followed = null;
                TrueScaleShips.LOGGER.warn("Could not move the map to a ship", exception);
            }
            return;
        }
        followed = null;
    }

    // ---- mouse ------------------------------------------------------------------------------------------------------

    /** Same idea as Create's train map button: the map never sees clicks on our buttons and list. */
    static void onMouseButton(InputEvent.MouseButton.Pre event) {
        MapView view = current();
        boolean right = event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT;
        if (view == null || !TrueScaleShips.active() || event.getButton() != GLFW.GLFW_MOUSE_BUTTON_LEFT && !right) return;
        try {
            Minecraft mc = Minecraft.getInstance();
            double x = mc.mouseHandler.xpos() * mc.getWindow().getGuiScaledWidth() / mc.getWindow().getScreenWidth();
            double y = mc.mouseHandler.ypos() * mc.getWindow().getGuiScaledHeight() / mc.getWindow().getScreenHeight();
            boolean press = event.getAction() == GLFW.GLFW_PRESS;
            if (right) {
                boolean controls = MapControls.contains(x, y);
                if (press ? controls : rightPressedControls) event.setCanceled(true);
                rightPressedControls = press && controls;
                if (rightPressedControls) MapControls.rightClick(x, y);
                return;
            }
            if (!press) MapControls.release();
            if (MapControls.contains(x, y)) {
                // The end of a drag that began on the map must reach the map, or it would keep dragging.
                if (!press && !pressedControls) return;
                pressedControls = press;
                event.setCanceled(true);
                if (press) MapControls.click(view, x, y);
            } else if (press) {
                pressedControls = false;
                followed = null;
                pressedShip = highlighted;
                pressedX = x;
                pressedY = y;
            } else if (pressedControls) {
                pressedControls = false;
                event.setCanceled(true);
            } else if (pressedShip != null) {
                // The map gets the click as well. A drag that began on the ship is not a click.
                if (Math.hypot(x - pressedX, y - pressedY) < 3 && TrueScaleConfig.isOn(TrueScaleConfig.CLICK_TO_FOLLOW)) {
                    for (TrackedShip ship : ShipTracker.INSTANCE.ships()) {
                        if (ship.id.equals(pressedShip) && ship.located()) follow(ship);
                    }
                }
                pressedShip = null;
            }
        } catch (RuntimeException | LinkageError exception) {
            TrueScaleShips.disable("map buttons", exception);
        }
    }

    /** Minecraft reports a drag even if the press was cancelled; without this, a slider would move the map as well. */
    static void onMouseDragged(ScreenEvent.MouseDragged.Pre event) {
        if (pressedControls && current() != null && TrueScaleShips.active()) event.setCanceled(true);
    }

    static void onMouseScrolled(ScreenEvent.MouseScrolled.Pre event) {
        if (current() == null || !TrueScaleShips.active()) return;
        if (MapControls.scroll(event.getMouseX(), event.getMouseY(), event.getScrollDeltaY())) event.setCanceled(true);
    }

    // ---- settings ---------------------------------------------------------------------------------------------------

    static int minPixels() {
        try {
            return TrueScaleConfig.MIN_PIXELS.get();
        } catch (IllegalStateException notLoaded) {
            return 6;
        }
    }

    static int unknownIconSize() {
        try {
            return TrueScaleConfig.UNKNOWN_ICON_SIZE.get();
        } catch (IllegalStateException notLoaded) {
            return 16;
        }
    }

    static boolean showOnMinimap() { return TrueScaleConfig.isOn(TrueScaleConfig.SHOW_ON_MINIMAP); }

    static TrueScaleConfig.NameMode nameMode() {
        try {
            return TrueScaleConfig.NAMES.get();
        } catch (IllegalStateException notLoaded) {
            return TrueScaleConfig.NameMode.ABOVE;
        }
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------

    /** Border along the real outline of one part; the part itself covers the inner half. */
    static void drawOutline(MapView view, TrackedShip.DrawPart part, double width, int argb) {
        double[] a = part.world();
        double ex = width / Math.max(1e-6, Math.hypot(a[2], a[3]) * view.scale()), ey = width / Math.max(1e-6, Math.hypot(a[4], a[5]) * view.scale());
        List<double[]> quads = part.shape().borderQuads(ex, ey);
        if (quads.isEmpty()) return;
        Matrix4f matrix = view.graphics().pose().last().pose();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (double[] quad : quads) {
            for (int i = 0; i < 8; i += 2) {
                buffer.addVertex(matrix, (float) view.screenX(Geo.mapX(a, quad[i], quad[i + 1])),
                        (float) view.screenY(Geo.mapZ(a, quad[i], quad[i + 1])), SHAPE_Z).setColor(argb);
            }
        }
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        RenderSystem.enableCull();
    }

    static void drawPart(MapView view, TrackedShip.DrawPart part) {
        ShipShape shape = part.shape();
        double[] a = part.world();
        Matrix4f matrix = view.graphics().pose().last().pose();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, shape.texture());
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        for (int i = 0; i < 4; i++) {
            int u = i == 0 || i == 1 ? 0 : 1;
            int v = i == 1 || i == 2 ? 1 : 0;
            buffer.addVertex(matrix, (float) view.screenX(Geo.mapX(a, u * shape.width, v * shape.height)),
                    (float) view.screenY(Geo.mapZ(a, u * shape.width, v * shape.height)), SHAPE_Z).setUv(u, v);
        }
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        RenderSystem.enableCull();
    }

    /** The ship with its long side across, as large as fits into the box; its map icon if its shape is not known. */
    static void drawPicture(GuiGraphics graphics, TrackedShip ship, float x, float y, double width, double height, double tilt) {
        if (ship.snapshot() == null) {
            drawIcon(graphics, ship.marker(), x, y, 12);
            return;
        }
        double[] box = ship.snapshot().bounds();
        double w = box[2] - box[0], h = box[3] - box[1];
        boolean upright = h > w;
        double scale = Math.min(width / Math.max(w, h), height / Math.min(w, h));
        double angle = tilt + (upright ? -Math.PI / 2 : 0), c = Math.cos(angle) * scale, s = Math.sin(angle) * scale;
        double cx = (box[0] + box[2]) / 2, cz = (box[1] + box[3]) / 2;
        Matrix4f matrix = graphics.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        for (Snapshot.Part part : ship.snapshot().parts()) {
            ShipShape shape = part.shape();
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, shape.texture());
            BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            for (int i = 0; i < 4; i++) {
                int u = i == 0 || i == 1 ? 0 : 1, v = i == 1 || i == 2 ? 1 : 0;
                double px = Geo.mapX(part.local(), u * shape.width, v * shape.height) - cx, pz = Geo.mapZ(part.local(), u * shape.width, v * shape.height) - cz;
                buffer.addVertex(matrix, (float) (x + c * px - s * pz), (float) (y + s * px + c * pz), 1).setUv(u, v);
            }
            BufferUploader.drawWithShader(buffer.buildOrThrow());
        }
        RenderSystem.enableCull();
    }

    /** Small arrow just outside of the ship's box, pointing where the ship is going. */
    static void drawDirection(GuiGraphics graphics, float x, float y, double halfWidth, double halfHeight, double heading) {
        double dx = Math.cos(heading), dy = Math.sin(heading);
        double reach = Math.min(Math.abs(dx) < 1e-6 ? 1e9 : halfWidth / Math.abs(dx), Math.abs(dy) < 1e-6 ? 1e9 : halfHeight / Math.abs(dy));
        double tipX = x + dx * (reach + 8), tipY = y + dy * (reach + 8);
        graphics.flush();
        Matrix4f matrix = graphics.pose().last().pose();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.disableCull();
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        arrow(buffer, matrix, tipX + dx * 1.5, tipY + dy * 1.5, dx, dy, 8, 5, SHAPE_Z, 0xFF1A1A1A);
        arrow(buffer, matrix, tipX, tipY, dx, dy, 5.5, 3.2, SHAPE_Z + 0.1f, 0xFFF4D78A);
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        RenderSystem.enableCull();
    }

    /** One triangle with its tip at (tipX, tipY), pointing along the unit vector (dx, dy). */
    static void arrow(BufferBuilder buffer, Matrix4f matrix, double tipX, double tipY, double dx, double dy, double length, double half, float z, int argb) {
        double baseX = tipX - dx * length, baseY = tipY - dy * length;
        buffer.addVertex(matrix, (float) tipX, (float) tipY, z).setColor(argb);
        buffer.addVertex(matrix, (float) (baseX - dy * half), (float) (baseY + dx * half), z).setColor(argb);
        buffer.addVertex(matrix, (float) (baseX + dy * half), (float) (baseY - dx * half), z).setColor(argb);
    }

    private static void drawDot(GuiGraphics graphics, float x, float y, double half, int rgb) {
        graphics.pose().pushPose();
        graphics.pose().translate(x - half, y - half, SHAPE_Z);
        graphics.pose().scale((float) half, (float) half, 1);
        graphics.fill(0, 0, 2, 2, 0xFF000000 | rgb);
        graphics.pose().popPose();
    }

    static void drawIcon(GuiGraphics graphics, ShipMapMarker marker, float x, float y, int size) {
        graphics.pose().pushPose();
        graphics.pose().translate(x - size / 2f, y - size / 2f, SHAPE_Z);
        graphics.pose().scale(size / 56f, size / 56f, 1);
        graphics.blit(icon(marker), 0, 0, 0, 0, 56, 56, 56, 56);
        graphics.pose().popPose();
    }

    static ResourceLocation icon(ShipMapMarker marker) {
        return ResourceLocation.fromNamespaceAndPath("create_aeronautics_automated_logistics",
                marker.transportMode() == TransportMode.TRAIN ? "textures/gui/train.png" : "textures/gui/blimp.png");
    }

    static float nameScale() { return LogisticsCompat.labelScale() * (float) TrueScaleConfig.get(TrueScaleConfig.NAME_SCALE); }

    /** {left, top, right, bottom} of what drawLabel draws. */
    static float[] labelBox(Font font, String name, float x, float y, boolean centred) {
        float scale = nameScale(), half = (font.width(name) / 2f + 2) * scale;
        float top = centred ? y - font.lineHeight * scale / 2 : y - 2 - font.lineHeight * scale;
        return new float[] {x - half, top - scale, x + half, top + font.lineHeight * scale};
    }

    static void drawLabel(GuiGraphics graphics, String name, float x, float y, boolean centred) {
        drawLabel(graphics, name, x, y, centred, nameScale());
    }

    static void drawLabel(GuiGraphics graphics, String name, float x, float y, boolean centred, float scale) {
        if (name.isBlank()) return;
        Font font = Minecraft.getInstance().font;
        int width = font.width(name);
        graphics.pose().pushPose();
        float top = centred ? y - font.lineHeight * scale / 2 : y - 2 - font.lineHeight * scale;
        graphics.pose().translate(x, top, LABEL_Z);
        graphics.pose().scale(scale, scale, 1);
        graphics.fill(-width / 2 - 2, -1, width - width / 2 + 2, font.lineHeight - 1, 0x80000000);
        graphics.drawString(font, name, -width / 2, 0, 0xFFF4D78A, false);
        graphics.pose().popPose();
    }

    private static void drawTooltip(GuiGraphics graphics, Font font, TrackedShip ship, int x, int y) {
        List<Component> lines = new ArrayList<>();
        lastTooltipShip = ship.id;
        lines.add(Component.literal(ship.marker().shipName()).withStyle(ChatFormatting.GOLD));
        if (!ship.marker().state().isBlank()) lines.add(Component.literal(ship.marker().displayState()).withStyle(ChatFormatting.GRAY));
        double speed = ship.speed();
        if (speed > 0) {
            lines.add(Component.translatable("truescale_ships.speed", String.format(Locale.ROOT, "%.1f", speed),
                    Component.translatable("truescale_ships.compass." + Geo.compass(ship.heading()))).withStyle(ChatFormatting.GRAY));
        }
        Component trip = tripLine(ship);
        lastTooltipTrip = trip != null;
        if (trip != null) lines.add(trip);
        if (ship.located()) {
            lines.add(Component.translatable("truescale_ships.altitude", Math.round(ship.altitude())).withStyle(ChatFormatting.GRAY));
            double distance = ship.distanceToPlayer();
            if (distance >= 0) lines.add(Component.translatable("truescale_ships.distance", Math.round(distance)).withStyle(ChatFormatting.GRAY));
        }
        if (ship.snapshot() != null) {
            double[] box = ship.snapshot().bounds();
            long a = Math.round(box[2] - box[0]), b = Math.round(box[3] - box[1]);
            lines.add(Component.translatable("truescale_ships.size", Math.max(a, b), Math.min(a, b)).withStyle(ChatFormatting.GRAY));
        } else {
            lines.add(Component.translatable("truescale_ships.unknown").withStyle(ChatFormatting.DARK_GRAY));
        }
        if (TrueScaleConfig.isOn(TrueScaleConfig.CLICK_TO_FOLLOW) && ship.located()) {
            lines.add(Component.translatable(ship.id.equals(followed) ? "truescale_ships.click.following" : "truescale_ships.click.follow")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        graphics.renderTooltip(font, lines, Optional.empty(), x, y);
    }

    /** "To Harbour: 350 blocks, about 1:20", or null. */
    static Component tripLine(TrackedShip ship) {
        Trip trip = ship.trip();
        return trip == null ? null : Component.translatable("truescale_ships.trip", trip.station(), Math.round(trip.remaining()), trip.time())
                .withStyle(ChatFormatting.AQUA);
    }
}
