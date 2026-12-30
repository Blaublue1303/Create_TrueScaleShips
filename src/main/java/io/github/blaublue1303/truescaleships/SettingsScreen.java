package io.github.blaublue1303.truescaleships;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;

/** Mods > Create: True Scale Ships > Config: the settings panel with a small map beside it that shows their effect. */
final class SettingsScreen extends Screen {
    private static final int GAP = 10, PREVIEW_W = 160, PREVIEW_H = 130;
    private static final double[] ROUTE = {-46, 18, -20, 18, 8, -8, 46, -8};
    private static final ShipShape EXAMPLE = example();

    private final Screen parent;
    private final ModContainer container;
    private final SettingsPanel panel = new SettingsPanel(this::onClose, false);
    private final long opened = System.currentTimeMillis();
    private int panelLeft, top, previewLeft, previewTop;
    private boolean preview;

    SettingsScreen(ModContainer container, Screen parent) {
        super(Component.translatable("truescale_ships.settings.title"));
        this.container = container;
        this.parent = parent;
    }

    SettingsPanel panel() { return panel; }

    @Override
    protected void init() {
        // on a small window the settings matter more than the preview
        preview = width >= SettingsPanel.WIDTH + GAP + PREVIEW_W + 8;
        int whole = SettingsPanel.WIDTH + (preview ? GAP + PREVIEW_W : 0);
        panelLeft = (width - whole) / 2;
        top = Math.max(4, (height - SettingsPanel.fullHeight()) / 2);
        previewLeft = panelLeft + SettingsPanel.WIDTH + GAP;
        previewTop = top;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        panel.draw(graphics, panelLeft, top, height - top - 4, mouseX, mouseY, MapControls.ease(opened));
        List<Component> tooltip = panel.tooltip(mouseX, mouseY);
        if (preview) {
            drawPreview(graphics, mouseX, mouseY);
            if (onText(mouseX, mouseY)) tooltip = List.of(Component.translatable("truescale_ships.settings.text"));
        }
        // below the mouse and to the left, so that the preview stays visible
        if (!tooltip.isEmpty()) graphics.renderTooltip(font, tooltip, Optional.empty(), preview && !onText(mouseX, mouseY) ? panelLeft : mouseX, mouseY + 26);
    }

    private int frameHeight() { return CreateUi.HEADER + PREVIEW_H + 12 + CreateUi.FOOTER; }

    private int footerTop() { return previewTop + frameHeight() - CreateUi.FOOTER; }

    private boolean onText(double x, double y) {
        return preview && x >= previewLeft + PREVIEW_W - 25 && x < previewLeft + PREVIEW_W - 7 && y >= footerTop() + 7 && y < footerTop() + 25;
    }

    private void drawPreview(GuiGraphics graphics, int mouseX, int mouseY) {
        CreateUi.header(graphics, previewLeft, previewTop, PREVIEW_W);
        CreateUi.centred(graphics, font, Component.translatable("truescale_ships.settings.preview"), previewLeft + PREVIEW_W / 2, previewTop + 4, PREVIEW_W - 12, CreateUi.TEXT_HEADER);
        CreateUi.wood(graphics, previewLeft, previewTop + CreateUi.HEADER, PREVIEW_W, PREVIEW_H + 12);
        CreateUi.footer(graphics, previewLeft, footerTop(), PREVIEW_W);
        // this button opens the plain list, so its check mark is covered with Create's icon for "open"
        graphics.fill(previewLeft + PREVIEW_W - 24, footerTop() + 8, previewLeft + PREVIEW_W - 8, footerTop() + 24, onText(mouseX, mouseY) ? 0xFF8C8C8C : 0xFF707070);
        CreateUi.icon(graphics, previewLeft + PREVIEW_W - 24, footerTop() + 8, 12, 3, 0xFFFFFF);
        CreateUi.centred(graphics, font, Component.translatable("truescale_ships.size", EXAMPLE.width, EXAMPLE.height), previewLeft + (PREVIEW_W - 32) / 2, footerTop() + 12, PREVIEW_W - 44, CreateUi.TEXT);

        int left = previewLeft + 8, right = previewLeft + PREVIEW_W - 8, mapTop = previewTop + CreateUi.HEADER + 5, bottom = mapTop + PREVIEW_H;
        graphics.fill(left - 1, mapTop - 1, right + 1, bottom + 1, 0xFF2A211B);
        graphics.fill(left, mapTop, right, bottom, 0xFF5B7F3A);
        graphics.fill(left, bottom - 34, left + 46, bottom, 0xFF4F7032);
        graphics.fill(right - 52, mapTop, right, mapTop + 26, 0xFF3F6FB5);
        for (int x = left + 24; x < right; x += 24) graphics.fill(x, mapTop, x + 1, bottom, 0x20FFFFFF);
        for (int y = mapTop + 24; y < bottom; y += 24) graphics.fill(left, y, right, y + 1, 0x20FFFFFF);
        graphics.flush();

        double middleX = (left + right) / 2.0, middleY = (mapTop + bottom) / 2.0;
        // a map whose block (0, 0) is in the middle of the preview, one pixel per block
        MapView map = new MapView(this, graphics, Level.OVERWORLD, width / 2.0 - middleX, height / 2.0 - middleY, 1, mouseX, mouseY, (x, z) -> {});
        graphics.enableScissor(left, mapTop, right, bottom);
        graphics.pose().pushPose();
        try {
            double way = (System.currentTimeMillis() - opened) % 12_000 / 12_000.0;
            double[] at = along(way);
            float x = (float) map.screenX(at[0]), y = (float) map.screenY(at[1]);
            boolean hovered = Math.hypot(mouseX - x, mouseY - y) < 14;
            if (RouteOverlay.enabled()) RouteOverlay.drawExample(map, ROUTE);
            if (TrueScaleConfig.get(TrueScaleConfig.TRAIL) != TrueScaleConfig.TrailMode.OFF) RouteOverlay.drawTrail(map, trail(way, at));
            double c = Math.cos(at[2]), s = Math.sin(at[2]);
            double w = EXAMPLE.width / 2.0, h = EXAMPLE.height / 2.0;
            double[] world = {at[0] - c * w + s * h, at[1] - s * w - c * h, c, s, -s, c};
            TrackedShip.View ship = new TrackedShip.View(at[0], at[1], List.of(new TrackedShip.DrawPart(EXAMPLE, world)))
                    .enlarged(TrueScaleConfig.get(TrueScaleConfig.SIZE_SCALE));
            TrackedShip.DrawPart part = ship.parts().get(0);
            double outline = TrueScaleConfig.get(TrueScaleConfig.OUTLINE_WIDTH);
            if (outline > 0) FullscreenRenderer.drawOutline(map, part, outline, 0xFF000000 | TrueScaleConfig.rgb(TrueScaleConfig.OUTLINE_COLOR, 0x1A1A1A));
            FullscreenRenderer.drawPart(map, part);
            double[] box = Geo.bounds(part.world(), EXAMPLE.width, EXAMPLE.height, null);
            double halfWidth = (box[2] - box[0]) / 2 + outline, halfHeight = (box[3] - box[1]) / 2 + outline;
            if (TrueScaleConfig.isOn(TrueScaleConfig.SHOW_DIRECTION)) FullscreenRenderer.drawDirection(graphics, x, y, halfWidth, halfHeight, at[2]);
            TrueScaleConfig.NameMode names = FullscreenRenderer.nameMode();
            boolean inside = names == TrueScaleConfig.NameMode.INSIDE;
            if (names != TrueScaleConfig.NameMode.HOVER || hovered) {
                FullscreenRenderer.drawLabel(graphics, Component.translatable("truescale_ships.settings.example").getString(), x, inside ? y : (float) (y - halfHeight), inside);
            }
            graphics.flush();
        } finally {
            graphics.pose().popPose();
            graphics.disableScissor();
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.enableCull();
        }
    }

    /** {x, z, direction} of the example ship after this part (0 to 1) of its route. */
    private static double[] along(double part) {
        double whole = 0;
        for (int i = 0; i + 3 < ROUTE.length; i += 2) whole += Math.hypot(ROUTE[i + 2] - ROUTE[i], ROUTE[i + 3] - ROUTE[i + 1]);
        double left = part * whole;
        for (int i = 0; ; i += 2) {
            double dx = ROUTE[i + 2] - ROUTE[i], dz = ROUTE[i + 3] - ROUTE[i + 1], length = Math.hypot(dx, dz);
            if (left <= length || i + 5 >= ROUTE.length) {
                double t = Math.min(1, left / length);
                return new double[] {ROUTE[i] + dx * t, ROUTE[i + 1] + dz * t, Math.atan2(dz, dx)};
            }
            left -= length;
        }
    }

    private static double[] trail(double way, double[] now) {
        int n = 1 + (int) (way * 20);
        double[] line = new double[2 * n + 2];
        for (int i = 0; i < n; i++) {
            double[] at = along(way * i / n);
            line[2 * i] = at[0];
            line[2 * i + 1] = at[1];
        }
        line[2 * n] = now[0];
        line[2 * n + 1] = now[1];
        return line;
    }

    /** Small airship seen from above: oak hull with a pointed bow, dark propellers at the stern. Colours are ABGR. */
    private static ShipShape example() {
        String[] rows = {
                "..PP................",
                "...HHHHHHHHHHHH.....",
                ".HHHWWWWWWWWWWHHH...",
                "HHWWWWBBWWWWWWWWHHH.",
                "HHWWWWBBWWWWGGWWWHHH",
                "HHWWWWBBWWWWWWWWHHH.",
                ".HHHWWWWWWWWWWHHH...",
                "...HHHHHHHHHHHH.....",
                "..PP................"};
        int width = rows[0].length();
        int[] pixels = new int[width * rows.length];
        for (int z = 0; z < rows.length; z++) {
            for (int x = 0; x < width; x++) {
                pixels[z * width + x] = switch (rows[z].charAt(x)) {
                    case 'H' -> 0xFF305070;
                    case 'W' -> 0xFF5C94BC;
                    case 'B' -> 0xFF3A30B0;
                    case 'G' -> 0xFFE0C890;
                    case 'P' -> 0xFF404040;
                    default -> 0;
                };
            }
        }
        return new ShipShape(width, rows.length, 1, pixels);
    }

    // ---- input ------------------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button > 1) return super.mouseClicked(x, y, button);
        if (panel.contains(x, y)) {
            panel.press(x, y, button == 1);
            return true;
        }
        if (onText(x, y)) {
            CreateUi.click();
            Minecraft.getInstance().setScreen(new ConfigurationScreen(container, this));
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        panel.release();
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (!panel.contains(x, y)) return super.mouseScrolled(x, y, scrollX, scrollY);
        panel.scroll(x, y, scrollY);
        return true;
    }

    @Override
    public void removed() {
        panel.release();
    }

    @Override
    public void onClose() { Minecraft.getInstance().setScreen(parent); }
}
