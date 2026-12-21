package io.github.blaublue1303.truescaleships;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import journeymap.api.v2.client.display.Context;
import journeymap.api.v2.client.event.FullscreenRenderEvent;
import journeymap.api.v2.client.fullscreen.IFullscreen;
import journeymap.api.v2.client.util.UIState;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.sprocketgames.create_aeronautics_automated_logistics.map.ShipMapMarker;
import net.sprocketgames.create_aeronautics_automated_logistics.route.TransportMode;
import org.joml.Matrix4f;

/** Draws the ships on JourneyMap's fullscreen map with the same block scale as the map itself, like Create's trains. */
final class FullscreenRenderer {
    private static final float SHAPE_Z = 100;
    private static final float LABEL_Z = 300;

    /** For the in-game self test: what the last frame drew. */
    static int lastDrawnParts;
    static java.util.UUID lastTooltipShip;
    static RouteOverlay.Route lastRouteTooltip;
    static boolean lastButtonHovered;

    private FullscreenRenderer() {}

    static void render(FullscreenRenderEvent event) {
        if (!TrueScaleShips.active() || !ShipTracker.enabled()) return;
        GuiGraphics graphics = event.getGraphics();
        // An exception here would make JourneyMap close the map, so switch the mod off instead.
        graphics.pose().pushPose();
        try {
            renderShips(event, graphics);
        } catch (RuntimeException | LinkageError exception) {
            TrueScaleShips.disable("fullscreen map", exception);
        } finally {
            graphics.pose().popPose();
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.enableCull();
        }
    }

    private static void renderShips(FullscreenRenderEvent event, GuiGraphics graphics) {
        IFullscreen fullscreen = event.getFullscreen();
        UIState state = fullscreen.getUiState();
        Minecraft mc = Minecraft.getInstance();
        if (state == null || state.ui != Context.UI.Fullscreen || !state.active || mc.level == null) return;

        Screen screen = fullscreen.getScreen();
        double guiScale = (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
        double scale = state.blockSize / guiScale;
        double mapX = fullscreen.getCenterBlockX(true);
        double mapZ = fullscreen.getCenterBlockZ(true);
        double mouseX = mapX + (event.getMouseX() - screen.width / 2.0) / scale;
        double mouseZ = mapZ + (event.getMouseY() - screen.height / 2.0) / scale;
        graphics.flush();

        RouteOverlay.Route hoveredRoute = RouteOverlay.draw(graphics, mc.level.dimension(), mapX, mapZ, scale,
                screen.width, screen.height, event.getMouseX(), event.getMouseY());

        double enlarge = TrueScaleConfig.get(TrueScaleConfig.SIZE_SCALE);
        double outline = TrueScaleConfig.get(TrueScaleConfig.OUTLINE_WIDTH);
        int outlineColor = 0xFF000000 | TrueScaleConfig.rgb(TrueScaleConfig.OUTLINE_COLOR, 0x1A1A1A);
        TrueScaleConfig.NameMode names = nameMode();

        TrackedShip hovered = null;
        int drawnParts = 0;
        List<Runnable> labels = new ArrayList<>();
        for (TrackedShip ship : ShipTracker.INSTANCE.ships()) {
            if (!ship.marker().dimension().equals(mc.level.dimension())) continue;
            TrackedShip.View view = ship.view(true).enlarged(enlarge);
            double centerX = view.x(), centerZ = view.z();
            double halfWidth = 0, halfHeight = 0;
            boolean hit = false;

            double[] box = null;
            for (TrackedShip.DrawPart part : view.parts()) {
                box = Geo.bounds(part.world(), part.shape().width, part.shape().height, box);
                hit |= Geo.contains(part.world(), part.shape().width, part.shape().height, mouseX, mouseZ);
            }
            if (box != null) {
                centerX = (box[0] + box[2]) / 2;
                centerZ = (box[1] + box[3]) / 2;
                halfWidth = (box[2] - box[0]) / 2 * scale;
                halfHeight = (box[3] - box[1]) / 2 * scale;
            }
            float x = (float) (screen.width / 2.0 + (centerX - mapX) * scale);
            float y = (float) (screen.height / 2.0 + (centerZ - mapZ) * scale);
            if (x + halfWidth < -60 || y + halfHeight < -30 || x - halfWidth > screen.width + 60 || y - halfHeight > screen.height + 30) {
                continue;
            }

            double minHalf = minPixels() / 2.0;
            if (box == null) {
                int size = unknownIconSize();
                drawIcon(graphics, ship.marker(), x, y, size);
                halfWidth = halfHeight = size / 2.0;
            } else if (Math.max(halfWidth, halfHeight) < minHalf) {
                drawDot(graphics, x, y, minHalf + outline, outlineColor & 0xFFFFFF);
                drawDot(graphics, x, y, minHalf, view.parts().get(0).shape().averageRgb);
                halfWidth = halfHeight = minHalf;
            } else {
                if (outline > 0) {
                    for (TrackedShip.DrawPart part : view.parts()) drawOutline(graphics, part, mapX, mapZ, scale, screen, outline, outlineColor);
                }
                for (TrackedShip.DrawPart part : view.parts()) drawPart(graphics, part, mapX, mapZ, scale, screen);
                drawnParts += view.parts().size();
            }

            double reachX = Math.max(box == null ? halfWidth : 0, 4), reachY = Math.max(box == null ? halfHeight : 0, 4);
            hit |= Math.abs(event.getMouseX() - x) <= reachX && Math.abs(event.getMouseY() - y) <= reachY;
            if (hit) hovered = ship;
            String name = ship.marker().shipName();
            if (names == TrueScaleConfig.NameMode.ABOVE) {
                float top = (float) (y - halfHeight - outline);
                labels.add(() -> drawLabel(graphics, name, x, top, false));
            } else if (names == TrueScaleConfig.NameMode.INSIDE) {
                labels.add(() -> drawLabel(graphics, name, x, y, true));
            }
        }
        // names last, so that no other ship covers them
        labels.forEach(Runnable::run);
        graphics.flush();
        lastDrawnParts = drawnParts;

        int mx = event.getMouseX(), my = event.getMouseY();
        boolean onButton = RouteOverlay.drawButton(graphics, mx, my, routeIcon());
        lastButtonHovered = onButton;
        lastRouteTooltip = null;
        if (onButton) {
            graphics.renderTooltip(mc.font, RouteOverlay.buttonTooltip(), Optional.empty(), mx, my + 16);
        } else if (hovered != null) {
            drawTooltip(graphics, mc.font, hovered, mx, my);
        } else if (hoveredRoute != null) {
            lastRouteTooltip = hoveredRoute;
            graphics.renderTooltip(mc.font, RouteOverlay.tooltip(hoveredRoute), Optional.empty(), mx, my);
        }
    }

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

    static boolean showOnMinimap() {
        try {
            return TrueScaleConfig.SHOW_ON_MINIMAP.get();
        } catch (IllegalStateException notLoaded) {
            return true;
        }
    }

    static TrueScaleConfig.NameMode nameMode() {
        try {
            return TrueScaleConfig.NAMES.get();
        } catch (IllegalStateException notLoaded) {
            return TrueScaleConfig.NameMode.ABOVE;
        }
    }

    private static ResourceLocation routeIcon() {
        return ResourceLocation.fromNamespaceAndPath("create_aeronautics_automated_logistics", "textures/gui/blimp.png");
    }

    /** Border around the convex outline of one part, outside of the ship so that it never hides a block. */
    private static void drawOutline(GuiGraphics graphics, TrackedShip.DrawPart part, double mapX, double mapZ, double scale,
                                    Screen screen, double width, int argb) {
        double[] hull = part.shape().hull;
        if (hull.length < 6) return;
        double[] poly = new double[hull.length];
        for (int i = 0; i < hull.length; i += 2) {
            poly[i] = screen.width / 2.0 + (Geo.mapX(part.world(), hull[i], hull[i + 1]) - mapX) * scale;
            poly[i + 1] = screen.height / 2.0 + (Geo.mapZ(part.world(), hull[i], hull[i + 1]) - mapZ) * scale;
        }
        double[] ring = Geo.outerRing(poly, width);
        Matrix4f matrix = graphics.pose().last().pose();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        int n = poly.length / 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            buffer.addVertex(matrix, (float) poly[2 * i], (float) poly[2 * i + 1], SHAPE_Z).setColor(argb);
            buffer.addVertex(matrix, (float) poly[2 * j], (float) poly[2 * j + 1], SHAPE_Z).setColor(argb);
            buffer.addVertex(matrix, (float) ring[2 * j], (float) ring[2 * j + 1], SHAPE_Z).setColor(argb);
            buffer.addVertex(matrix, (float) ring[2 * i], (float) ring[2 * i + 1], SHAPE_Z).setColor(argb);
        }
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        RenderSystem.enableCull();
    }

    private static void drawPart(GuiGraphics graphics, TrackedShip.DrawPart part, double mapX, double mapZ, double scale, Screen screen) {
        ShipShape shape = part.shape();
        double[] a = part.world();
        Matrix4f matrix = graphics.pose().last().pose();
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
            // Subtract the map centre in double precision, far away from spawn floats would jitter.
            double wx = Geo.mapX(a, u * shape.width, v * shape.height) - mapX;
            double wz = Geo.mapZ(a, u * shape.width, v * shape.height) - mapZ;
            buffer.addVertex(matrix, (float) (screen.width / 2.0 + wx * scale), (float) (screen.height / 2.0 + wz * scale), SHAPE_Z).setUv(u, v);
        }
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        RenderSystem.enableCull();
    }

    private static void drawDot(GuiGraphics graphics, float x, float y, double half, int rgb) {
        graphics.pose().pushPose();
        graphics.pose().translate(x - half, y - half, SHAPE_Z);
        graphics.pose().scale((float) half, (float) half, 1);
        graphics.fill(0, 0, 2, 2, 0xFF000000 | rgb);
        graphics.pose().popPose();
    }

    private static void drawIcon(GuiGraphics graphics, ShipMapMarker marker, float x, float y, int size) {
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

    private static void drawLabel(GuiGraphics graphics, String name, float x, float y, boolean centred) {
        if (name.isBlank()) return;
        Font font = Minecraft.getInstance().font;
        float scale = LogisticsCompat.labelScale() * (float) TrueScaleConfig.get(TrueScaleConfig.NAME_SCALE);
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
        if (ship.snapshot() != null) {
            double[] box = ship.snapshot().bounds();
            long a = Math.round(box[2] - box[0]), b = Math.round(box[3] - box[1]);
            lines.add(Component.translatable("truescale_ships.size", Math.max(a, b), Math.min(a, b)).withStyle(ChatFormatting.GRAY));
        } else {
            lines.add(Component.translatable("truescale_ships.unknown").withStyle(ChatFormatting.DARK_GRAY));
        }
        graphics.renderTooltip(font, lines, Optional.empty(), x, y);
    }
}
