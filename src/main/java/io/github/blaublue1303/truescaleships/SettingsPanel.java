package io.github.blaublue1303.truescaleships;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

/**
 * All settings as paper cards on a wooden panel, like the category editor of Create's Stock Keeper. Used on the
 * fullscreen maps, where every change shows at once, and in the settings screen of the mod list.
 */
final class SettingsPanel {
    static final int WIDTH = 226;
    private static final int PAD = 7, TABS = 24;
    private static final int[] BORDERS = {0x1A1A1A, 0xFFFFFF, 0x714A40, 0xF4D78A, 0xB4302A, 0x3F76E4, 0x4C9A4C};
    private static final int[] ROUTES = {0x7CC4FF, 0xFFFFFF, 0xF4D78A, 0xFF8C42, 0xE4574F, 0x7BD88F, 0xC58CFF};

    private record Tab(String title, List<Setting> settings) {}

    private static final List<Tab> TABS_LIST = List.of(
            new Tab("truescale_ships.config.ships", List.of(
                    Setting.number("sizeScale", TrueScaleConfig.SIZE_SCALE, 1, 4, 0.05),
                    Setting.number("outlineWidth", TrueScaleConfig.OUTLINE_WIDTH, 0, 8, 0.5),
                    Setting.color("outlineColor", TrueScaleConfig.OUTLINE_COLOR, 0x1A1A1A, BORDERS),
                    Setting.choice("names", TrueScaleConfig.NAMES, TrueScaleConfig.NameMode.class),
                    Setting.number("nameScale", TrueScaleConfig.NAME_SCALE, 0.25, 3, 0.05),
                    Setting.number("minPixels", TrueScaleConfig.MIN_PIXELS, 0, 32),
                    Setting.number("unknownIconSize", TrueScaleConfig.UNKNOWN_ICON_SIZE, 4, 64))),
            new Tab("truescale_ships.settings.map", List.of(
                    Setting.toggle("showOnMinimap", TrueScaleConfig.SHOW_ON_MINIMAP),
                    Setting.toggle("showDirection", TrueScaleConfig.SHOW_DIRECTION),
                    Setting.toggle("clickToFollow", TrueScaleConfig.CLICK_TO_FOLLOW),
                    Setting.choice("trail", TrueScaleConfig.TRAIL, TrueScaleConfig.TrailMode.class),
                    Setting.number("trailMinutes", TrueScaleConfig.TRAIL_MINUTES, 1, 60),
                    Setting.toggle("showListButton", TrueScaleConfig.SHOW_LIST_BUTTON))),
            new Tab("truescale_ships.config.routeSection", List.of(
                    Setting.toggle("showRoutes", TrueScaleConfig.SHOW_ROUTES),
                    Setting.choice("routeColors", TrueScaleConfig.ROUTE_COLORS, TrueScaleConfig.RouteColors.class),
                    Setting.color("routeColor", TrueScaleConfig.ROUTE_COLOR, 0x7CC4FF, ROUTES),
                    Setting.number("routeWidth", TrueScaleConfig.ROUTE_WIDTH, 0.5, 8, 0.5),
                    Setting.number("routeOpacity", TrueScaleConfig.ROUTE_OPACITY, 0.1, 1, 0.05),
                    Setting.toggle("routeArrows", TrueScaleConfig.ROUTE_ARROWS),
                    Setting.toggle("stationNames", TrueScaleConfig.STATION_NAMES))));
    private static final int MOST_ROWS = TABS_LIST.stream().mapToInt(tab -> tab.settings().size()).max().orElse(1);

    private final Runnable done;
    /** On a map: without the grey strip at the bottom, its reset button is in the title. */
    private final boolean compact;
    private int x, y, visible = 1, shownRows, height;
    private int tab, scroll;
    private Setting dragged;
    private long resetArmed;
    private Setting pointed;
    private long pointedAt;

    /** @param done what the check mark does */
    SettingsPanel(Runnable done, boolean compact) {
        this.done = done;
        this.compact = compact;
    }

    static int height(int rows) { return CreateUi.HEADER + TABS + rows * CreateUi.ROW + 3 + CreateUi.FOOTER; }

    static int fullHeight() { return height(MOST_ROWS); }

    /** @param open 0 to 1, how far the panel is rolled out */
    void draw(GuiGraphics graphics, int left, int top, int maxHeight, double mouseX, double mouseY, float open) {
        x = left;
        y = top;
        visible = Math.clamp((maxHeight - height(0) + CreateUi.FOOTER - end()) / CreateUi.ROW, 1, MOST_ROWS);
        List<Setting> settings = settings();
        scroll = Math.clamp(scroll, 0, Math.max(0, settings.size() - visible));
        if (dragged != null) dragged.drag(mouseX - controlLeft(dragged));

        Font font = Minecraft.getInstance().font;
        int body = Math.round(open * (TABS + visible * CreateUi.ROW + 3));
        height = CreateUi.HEADER + body + end();
        shownRows = Math.min(Math.min(visible, settings.size()), Math.max(0, (body - TABS) / CreateUi.ROW));
        CreateUi.header(graphics, x, y, WIDTH);
        CreateUi.centred(graphics, font, Component.translatable("truescale_ships.settings.title"), x + WIDTH / 2, y + 4, WIDTH - 50, CreateUi.TEXT_HEADER);
        CreateUi.wood(graphics, x, y + CreateUi.HEADER, WIDTH, body);
        if (body >= TABS) {
            for (int i = 0; i < TABS_LIST.size(); i++) {
                CreateUi.card(graphics, tabLeft(i), tabTop(), tabWidth(), i == tab, tabAt(mouseX, mouseY) == i, false);
                String title = CreateUi.fit(font, Component.translatable(TABS_LIST.get(i).title()).getString(), tabWidth() - 18);
                graphics.drawString(font, title, tabLeft(i) + 14, tabTop() + 5, i == tab ? CreateUi.TEXT_DARK : CreateUi.TEXT, false);
            }
        }
        Setting hovered = settingAt(mouseX, mouseY);
        for (int i = 0; i < shownRows; i++) {
            Setting setting = settings.get(scroll + i);
            boolean hot = setting == dragged || dragged == null && setting == hovered;
            CreateUi.card(graphics, x + PAD, rowTop(i), WIDTH - 2 * PAD, false, hot, false);
            int control = controlLeft(setting);
            graphics.drawString(font, CreateUi.fit(font, setting.label().getString(), control - x - PAD - 14 - 4), x + PAD + 14, rowTop(i) + 5,
                    hot ? CreateUi.TEXT_DARK : CreateUi.TEXT, false);
            setting.draw(graphics, font, control, rowTop(i), hot);
        }
        CreateUi.scrollBar(graphics, x + WIDTH - 5, rowTop(0), shownRows * CreateUi.ROW - 2, scroll, visible, settings.size());

        if (onReset(mouseX, mouseY)) graphics.fill(resetLeft(), resetTop(), resetLeft() + 18, resetTop() + resetHeight(), 0x30000000);
        int resetColor = resetArmed() ? 0xB4302A : compact ? 0x3D3C48 : 0x656565;
        if (compact) {
            CreateUi.icon(graphics, resetLeft() + 1, y - 1, 4, 10, resetColor);
            CreateUi.bottom(graphics, x, footerTop(), WIDTH);
            return;
        }
        int footer = footerTop();
        CreateUi.footer(graphics, x, footer, WIDTH);
        CreateUi.centred(graphics, font, Component.translatable("truescale_ships.settings.hint"), x + 26 + (WIDTH - 60) / 2, footer + 12, WIDTH - 64, CreateUi.TEXT);
        CreateUi.icon(graphics, x + 7, footer + 8, 4, 10, resetColor);
        if (onDone(mouseX, mouseY)) graphics.fill(x + WIDTH - 25, footer + 7, x + WIDTH - 7, footer + 25, 0x40FFFFFF);
    }

    // ---- places -----------------------------------------------------------------------------------------------------

    private List<Setting> settings() { return TABS_LIST.get(tab).settings(); }

    private int tabWidth() { return (WIDTH - 2 * PAD - 4) / TABS_LIST.size(); }

    private int tabLeft(int index) { return x + PAD + index * (tabWidth() + 2); }

    private int tabTop() { return y + CreateUi.HEADER + 3; }

    private int rowTop(int row) { return y + CreateUi.HEADER + TABS + row * CreateUi.ROW; }

    private int end() { return compact ? CreateUi.BOTTOM : CreateUi.FOOTER; }

    private int footerTop() { return y + height - end(); }

    private int resetLeft() { return compact ? x + WIDTH - 22 : x + 6; }

    private int resetTop() { return compact ? y + 1 : footerTop() + 7; }

    private int resetHeight() { return compact ? 14 : 18; }

    private int controlLeft(Setting setting) { return x + WIDTH - PAD - 6 - setting.width(); }

    boolean contains(double mx, double my) { return mx >= x && mx < x + WIDTH && my >= y && my < y + height; }

    private int tabAt(double mx, double my) {
        if (my < tabTop() || my >= tabTop() + CreateUi.CARD || my >= footerTop()) return -1;
        for (int i = 0; i < TABS_LIST.size(); i++) if (mx >= tabLeft(i) && mx < tabLeft(i) + tabWidth()) return i;
        return -1;
    }

    private Setting settingAt(double mx, double my) {
        if (mx < x + PAD || mx >= x + WIDTH - PAD || my < rowTop(0)) return null;
        int row = (int) ((my - rowTop(0)) / CreateUi.ROW);
        return row < shownRows && my < rowTop(row) + CreateUi.CARD ? settings().get(scroll + row) : null;
    }

    private boolean onReset(double mx, double my) { return mx >= resetLeft() && mx < resetLeft() + 18 && my >= resetTop() && my < resetTop() + resetHeight(); }

    private boolean onDone(double mx, double my) { return !compact && mx >= x + WIDTH - 25 && mx < x + WIDTH - 7 && my >= footerTop() + 7 && my < footerTop() + 25; }

    private boolean resetArmed() { return System.currentTimeMillis() - resetArmed < 3000; }

    // ---- mouse ------------------------------------------------------------------------------------------------------

    void press(double mx, double my, boolean right) {
        int clicked = tabAt(mx, my);
        Setting setting = settingAt(mx, my);
        if (clicked >= 0) {
            tab = clicked;
            scroll = 0;
            resetArmed = 0;
            CreateUi.click();
        } else if (setting != null) {
            double at = mx - controlLeft(setting);
            setting.press(at, right);
            if (setting.draggable() && !right && at >= 23) dragged = setting;
        } else if (onReset(mx, my)) {
            if (resetArmed()) {
                settings().forEach(Setting::reset);
                resetArmed = 0;
            } else {
                resetArmed = System.currentTimeMillis();
            }
            CreateUi.click();
        } else if (onDone(mx, my)) {
            CreateUi.click();
            done.run();
        }
    }

    void release() { dragged = null; }

    /** The wheel changes a setting on its control, and scrolls the cards everywhere else. */
    void scroll(double mx, double my, double delta) {
        if (delta == 0) return;
        int direction = delta > 0 ? 1 : -1;
        Setting setting = settingAt(mx, my);
        if (setting != null && (mx >= controlLeft(setting) || settings().size() <= visible)) {
            setting.step(direction);
            return;
        }
        int next = Math.clamp(scroll - direction, 0, Math.max(0, settings().size() - visible));
        if (next != scroll) CreateUi.tick(0);
        scroll = next;
    }

    /** Null while a slider is held: the tooltip would cover the map. */
    List<Component> tooltip(double mx, double my) {
        Setting setting = settingAt(mx, my);
        if (setting != pointed || dragged != null) pointedAt = System.currentTimeMillis();
        pointed = setting;
        if (dragged != null) return List.of();
        List<Component> lines = new ArrayList<>();
        // explanations only for a mouse that rests, they would hide the effect of a change
        if (setting != null && System.currentTimeMillis() - pointedAt < 500) return lines;
        if (setting != null) {
            lines.add(setting.label().copy().withStyle(ChatFormatting.GOLD));
            for (var line : Minecraft.getInstance().font.getSplitter().splitLines(setting.tooltip(), 170, Style.EMPTY)) {
                lines.add(Component.literal(line.getString()).withStyle(ChatFormatting.GRAY));
            }
        } else if (onReset(mx, my)) {
            lines.add(Component.translatable(resetArmed() ? "truescale_ships.settings.reset_armed" : "truescale_ships.settings.reset"));
        } else if (onDone(mx, my)) {
            lines.add(Component.translatable("truescale_ships.settings.done"));
        }
        return lines;
    }

    // ---- for the in-game self test ----------------------------------------------------------------------------------

    int[] tabAt(int index) { return new int[] {tabLeft(index) + tabWidth() / 2, tabTop() + 9}; }

    /** {x, y} on the control of a setting of the open tab, `along` = 0 to 1 from its left to its right end; null if not visible. */
    int[] controlAt(String key, double along) {
        for (int i = 0; i < shownRows; i++) {
            Setting setting = settings().get(scroll + i);
            if (setting.key.equals(key)) return new int[] {controlLeft(setting) + (int) (along * (setting.width() - 1)), rowTop(i) + 9};
        }
        return null;
    }
}
