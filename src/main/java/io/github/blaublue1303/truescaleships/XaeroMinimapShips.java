package io.github.blaublue1303.truescaleships;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Matrix4f;
import xaero.common.graphics.renderer.multitexture.MultiTextureRenderTypeRendererProvider;
import xaero.hud.minimap.element.render.MinimapElementReader;
import xaero.hud.minimap.element.render.MinimapElementRenderInfo;
import xaero.hud.minimap.element.render.MinimapElementRenderLocation;
import xaero.hud.minimap.element.render.MinimapElementRenderProvider;
import xaero.hud.minimap.element.render.MinimapElementRenderer;
import xaero.hud.minimap.element.render.over.MinimapElementOverMapRendererHandler;
import xaero.minimap.XaeroMinimap;

/** Ships with their real picture on Xaero's Minimap. Only loaded when Xaero's Minimap is installed. */
final class XaeroMinimapShips extends MinimapElementRenderer<TrackedShip, Void> {
    private static boolean registered;
    private static boolean unavailable;
    /** For the in-game self test: parts drawn so far. */
    static int drawnParts;

    private final MinimapElementOverMapRendererHandler handler;
    private final Field sin, cos, zoom, halfWidth, halfHeight, circle;

    private XaeroMinimapShips(MinimapElementOverMapRendererHandler handler) throws NoSuchFieldException {
        super(new Reader(), new Provider(), null);
        this.handler = handler;
        sin = field("ps");
        cos = field("pc");
        zoom = field("zoom");
        halfWidth = field("halfViewW");
        halfHeight = field("halfViewH");
        circle = field("circle");
    }

    private static Field field(String name) throws NoSuchFieldException {
        Field field = MinimapElementOverMapRendererHandler.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    static boolean draws() {
        return registered && !unavailable && FullscreenRenderer.showOnMinimap();
    }

    /** Called every tick until Xaero's Minimap is ready. */
    static void register() {
        if (registered || unavailable) return;
        try {
            XaeroMinimap minimap = XaeroMinimap.instance;
            if (minimap == null || !minimap.isLoadedClient() || minimap.getMinimap() == null) return;
            MinimapElementOverMapRendererHandler handler = minimap.getMinimap().getOverMapRendererHandler();
            handler.add(new XaeroMinimapShips(handler));
            registered = true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            fail(exception);
        }
    }

    private static void fail(Throwable exception) {
        unavailable = true;
        TrueScaleShips.LOGGER.warn("Ships cannot be drawn on this version of Xaero's Minimap, Automated Logistics shows its own icons there", exception);
    }

    @Override
    public boolean shouldRender(MinimapElementRenderLocation location) {
        return location == MinimapElementRenderLocation.OVER_MINIMAP && TrueScaleShips.active() && draws() && LogisticsCompat.xaeroEnabled();
    }

    @Override
    public void preRender(MinimapElementRenderInfo info, MultiBufferSource.BufferSource buffers, MultiTextureRenderTypeRendererProvider provider) {}

    @Override
    public void postRender(MinimapElementRenderInfo info, MultiBufferSource.BufferSource buffers, MultiTextureRenderTypeRendererProvider provider) {}

    @Override
    public boolean renderElement(TrackedShip ship, boolean hovered, boolean outOfBounds, double depth, float optionalScale,
                                 double partialX, double partialY, MinimapElementRenderInfo info, GuiGraphics graphics,
                                 MultiBufferSource.BufferSource buffers) {
        if (unavailable || !ship.marker().dimension().equals(info.mapDimension)) return false;
        graphics.pose().pushPose();
        try {
            graphics.flush();
            graphics.pose().translate(partialX, partialY, depth);
            draw(ship, outOfBounds, info, graphics);
            graphics.flush();
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            fail(exception);
            return false;
        } finally {
            graphics.pose().popPose();
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.enableCull();
        }
    }

    /** The pose is at the ship, or at the edge of the minimap if the ship is further away. */
    private void draw(TrackedShip ship, boolean outOfBounds, MinimapElementRenderInfo info, GuiGraphics graphics) throws ReflectiveOperationException {
        TrackedShip.View view = ship.view(true).enlarged(TrueScaleConfig.get(TrueScaleConfig.SIZE_SCALE));
        if (outOfBounds || view.parts().isEmpty()) {
            FullscreenRenderer.drawIcon(graphics, ship.marker(), 0, 0, outOfBounds ? 8 : 12);
            if (!outOfBounds) drawName(graphics, ship, 6);
            return;
        }
        double s = sin.getDouble(handler), c = cos.getDouble(handler), k = zoom.getDouble(handler);
        // middle of the minimap relative to the ship, in minimap pixels
        double dx = view.x() - info.renderPos.x, dz = view.z() - info.renderPos.z;
        double shipX = (s * dx - c * dz) * k, shipY = (c * dx + s * dz) * k;
        double[] window = Geo.window(-shipX, -shipY, halfWidth.getInt(handler), halfHeight.getInt(handler), circle.getBoolean(handler));
        double outline = TrueScaleConfig.get(TrueScaleConfig.OUTLINE_WIDTH);
        int outlineColor = 0xFF000000 | TrueScaleConfig.rgb(TrueScaleConfig.OUTLINE_COLOR, 0x1A1A1A);
        Matrix4f matrix = graphics.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        double top = 0;
        for (int pass = outline > 0 ? 0 : 1; pass < 2; pass++) {
            for (TrackedShip.DrawPart part : view.parts()) {
                // block -> minimap pixels around the ship: turn with the minimap, then zoom
                double[] a = part.world();
                double ox = a[0] - view.x(), oz = a[1] - view.z();
                double[] map = {(s * ox - c * oz) * k, (c * ox + s * oz) * k, (s * a[2] - c * a[3]) * k, (c * a[2] + s * a[3]) * k,
                        (s * a[4] - c * a[5]) * k, (c * a[4] + s * a[5]) * k};
                if (pass == 0) {
                    drawBorder(matrix, part.shape(), map, outline, outlineColor, window);
                } else {
                    drawPicture(matrix, part.shape(), map, window);
                    top = Math.max(top, -Geo.bounds(map, part.shape().width, part.shape().height, null)[1]);
                    drawnParts++;
                }
            }
        }
        RenderSystem.enableCull();
        if (-top - 10 > -shipY - halfHeight.getInt(handler)) drawName(graphics, ship, top + outline);
    }

    private static void drawName(GuiGraphics graphics, TrackedShip ship, double above) {
        TrueScaleConfig.NameMode names = FullscreenRenderer.nameMode();
        if (names == TrueScaleConfig.NameMode.HOVER) return;
        boolean inside = names == TrueScaleConfig.NameMode.INSIDE;
        // the minimap is not enlarged by the GUI scale, smaller text would lose whole pixel rows
        FullscreenRenderer.drawLabel(graphics, ship.marker().shipName(), 0, inside ? 0 : (float) -above, inside, Math.max(1, FullscreenRenderer.nameScale()));
    }

    private static void drawBorder(Matrix4f matrix, ShipShape shape, double[] map, double width, int argb, double[] window) {
        BufferBuilder buffer = null;
        double ex = width / Math.max(1e-6, Math.hypot(map[2], map[3])), ey = width / Math.max(1e-6, Math.hypot(map[4], map[5]));
        for (double[] run : shape.borderQuads(ex, ey)) {
            double[] quad = new double[8];
            for (int i = 0; i < 4; i++) {
                quad[2 * i] = Geo.mapX(map, run[2 * i], run[2 * i + 1]);
                quad[2 * i + 1] = Geo.mapZ(map, run[2 * i], run[2 * i + 1]);
            }
            double[] clipped = Geo.clip(quad, window);
            for (int i = 2; i + 3 < clipped.length; i += 2) {
                if (buffer == null) {
                    RenderSystem.setShader(GameRenderer::getPositionColorShader);
                    buffer = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
                }
                buffer.addVertex(matrix, (float) clipped[0], (float) clipped[1], 0).setColor(argb);
                buffer.addVertex(matrix, (float) clipped[i], (float) clipped[i + 1], 0).setColor(argb);
                buffer.addVertex(matrix, (float) clipped[i + 2], (float) clipped[i + 3], 0).setColor(argb);
            }
        }
        if (buffer != null) BufferUploader.drawWithShader(buffer.buildOrThrow());
    }

    private static void drawPicture(Matrix4f matrix, ShipShape shape, double[] map, double[] window) {
        double[] quad = new double[8];
        for (int i = 0; i < 4; i++) {
            double u = i == 0 || i == 1 ? 0 : shape.width, v = i == 1 || i == 2 ? shape.height : 0;
            quad[2 * i] = Geo.mapX(map, u, v);
            quad[2 * i + 1] = Geo.mapZ(map, u, v);
        }
        double[] clipped = Geo.clip(quad, window);
        if (clipped.length < 6) return;
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, shape.texture());
        RenderSystem.setShaderColor(1, 1, 1, 1);
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX);
        for (int i = 2; i + 3 < clipped.length; i += 2) {
            for (int corner : new int[] {0, i, i + 2}) {
                double[] uv = Geo.unmap(map, clipped[corner], clipped[corner + 1]);
                buffer.addVertex(matrix, (float) clipped[corner], (float) clipped[corner + 1], 0)
                        .setUv((float) (uv[0] / shape.width), (float) (uv[1] / shape.height));
            }
        }
        BufferUploader.drawWithShader(buffer.buildOrThrow());
    }

    private static final class Provider extends MinimapElementRenderProvider<TrackedShip, Void> {
        private Iterator<TrackedShip> ships = Collections.emptyIterator();

        @Override
        public void begin(MinimapElementRenderLocation location, Void context) {
            ships = List.copyOf(ShipTracker.INSTANCE.ships()).iterator();
        }

        @Override
        public boolean hasNext(MinimapElementRenderLocation location, Void context) { return ships.hasNext(); }

        @Override
        public TrackedShip getNext(MinimapElementRenderLocation location, Void context) { return ships.next(); }

        @Override
        public void end(MinimapElementRenderLocation location, Void context) { ships = Collections.emptyIterator(); }
    }

    private static final class Reader extends MinimapElementReader<TrackedShip, Void> {
        @Override
        public boolean isHidden(TrackedShip ship, Void context) { return false; }

        @Override
        public double getRenderX(TrackedShip ship, Void context, float partialTicks) { return ship.view(true).x(); }

        @Override
        public double getRenderY(TrackedShip ship, Void context, float partialTicks) { return ship.altitude(); }

        @Override
        public double getRenderZ(TrackedShip ship, Void context, float partialTicks) { return ship.view(true).z(); }

        /** Ships are only shown on the map of their own dimension, so their coordinates never need scaling. */
        @Override
        public double getCoordinateScale(TrackedShip ship, Void context, MinimapElementRenderInfo info) { return info.backgroundCoordinateScale; }

        @Override
        public int getInteractionBoxLeft(TrackedShip ship, Void context, float partialTicks) { return -6; }

        @Override
        public int getInteractionBoxRight(TrackedShip ship, Void context, float partialTicks) { return 6; }

        @Override
        public int getInteractionBoxTop(TrackedShip ship, Void context, float partialTicks) { return -6; }

        @Override
        public int getInteractionBoxBottom(TrackedShip ship, Void context, float partialTicks) { return 6; }

        @Override
        public int getRenderBoxLeft(TrackedShip ship, Void context, float partialTicks) { return -6; }

        @Override
        public int getRenderBoxRight(TrackedShip ship, Void context, float partialTicks) { return 6; }

        @Override
        public int getRenderBoxTop(TrackedShip ship, Void context, float partialTicks) { return -6; }

        @Override
        public int getRenderBoxBottom(TrackedShip ship, Void context, float partialTicks) { return 6; }

        @Override
        public int getLeftSideLength(TrackedShip ship, Minecraft minecraft) { return 0; }

        @Override
        public String getMenuName(TrackedShip ship) { return ship.marker().shipName(); }

        @Override
        public String getFilterName(TrackedShip ship) { return ship.marker().shipName(); }

        @Override
        public int getMenuTextFillLeftPadding(TrackedShip ship) { return 0; }

        @Override
        public int getRightClickTitleBackgroundColor(TrackedShip ship) { return 0; }

        @Override
        public boolean shouldScaleBoxWithOptionalScale() { return true; }
    }
}
