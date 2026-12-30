package io.github.blaublue1303.truescaleships;

import com.mojang.blaze3d.systems.RenderSystem;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;

/**
 * The buttons at the top left of a fullscreen map, drawn like Create's train map button and placed next to it: routes
 * on/off, the list of all ships, and the settings. List and settings are wooden panels with paper cards like those of
 * Create's Stock Keeper. A click on a ship in the list moves the map there and follows the ship.
 */
final class MapControls {
    /** What the mouse is on. */
    record Hover(boolean routeButton, TrackedShip ship, List<Component> tooltip, int tooltipX, int tooltipY) {}

    private enum Panel { NONE, LIST, SETTINGS }

    private static final ResourceLocation ROUTE_ICON =
            ResourceLocation.fromNamespaceAndPath("create_aeronautics_automated_logistics", "textures/gui/blimp.png");
    private static final int LEFT = 3, TOP = 30, BUTTON_W = 33, BUTTON_H = 14, STEP = BUTTON_W + 3;
    /** The panels leave the buttons of the map mods free: JourneyMap and Xaero have some along the left edge, JourneyMap also at the bottom. */
    private static final int PANEL_LEFT = 27, PANEL_TOP = TOP + BUTTON_H + 3, PANEL_END = 27, MAX_ROWS = 10;
    /** On a ship's card: its picture, its name, its distance, and the eye that hides it. */
    private static final int PAD = 7, PICTURE = 14, PICTURE_W = 30, PICTURE_H = 13, NAME = PICTURE + PICTURE_W + 5, EYE_W = 16;
    private static final int MIN_NAME = 60, MAX_NAME = 130;

    private static Panel open = Panel.NONE;
    private static long openedAt;
    private static final SettingsPanel SETTINGS = new SettingsPanel(() -> show(Panel.NONE), true);
    private static int scroll;
    private static int routeX = -1, listX = -1, settingsX = -1;
    /** The list as it was drawn last: width, height, and one ship per visible card. */
    private static int listWidth, listHeight;
    private static List<TrackedShip> rows = List.of();
    private static int shipCount;
    /** How far the card under the mouse has moved out, 0 to 1. */
    private static TrackedShip lifted;
    private static long liftedAt;

    private static Field createRailways, trackNetworks;
    private static boolean createLookupFailed;

    private MapControls() {}

    /** Draws everything; returns what the mouse is on, or null if it is not on the controls. */
    static Hover draw(MapView view) {
        GuiGraphics graphics = view.graphics();
        int mx = view.mouseX(), my = view.mouseY();
        int x = createButtonShown() ? LEFT + STEP : LEFT;
        routeX = x;
        listX = TrueScaleConfig.isOn(TrueScaleConfig.SHOW_LIST_BUTTON) ? x += STEP : -1;
        settingsX = x + STEP;
        if (open == Panel.LIST && listX < 0) open = Panel.NONE;

        // Xaero's player arrow is drawn far in front and would shine through
        graphics.flush();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 300);
        CreateUi.mapButton(graphics, routeX, TOP, BUTTON_W, BUTTON_H, RouteOverlay.enabled(), onButton(routeX, mx, my));
        graphics.pose().pushPose();
        graphics.pose().translate(routeX + 3, TOP + 1, 0);
        graphics.pose().scale(12 / 56f, 12 / 56f, 1);
        graphics.blit(ROUTE_ICON, 0, 0, 0, 0, 56, 56, 56, 56);
        graphics.pose().popPose();
        if (listX >= 0) {
            CreateUi.mapButton(graphics, listX, TOP, BUTTON_W, BUTTON_H, open == Panel.LIST, onButton(listX, mx, my));
            for (int i = 0; i < 3; i++) {
                graphics.fill(listX + 4, TOP + 3 + 3 * i, listX + 6, TOP + 5 + 3 * i, 0xFFE0D8C8);
                graphics.fill(listX + 7, TOP + 3 + 3 * i, listX + 14, TOP + 5 + 3 * i, 0xFFE0D8C8);
            }
        }
        CreateUi.mapButton(graphics, settingsX, TOP, BUTTON_W, BUTTON_H, open == Panel.SETTINGS, onButton(settingsX, mx, my));
        CreateUi.item(graphics, "wrench", settingsX + 3, TOP + 1, 12);

        rows = List.of();
        if (open == Panel.LIST) drawList(view, graphics);
        if (open == Panel.SETTINGS) SETTINGS.draw(graphics, PANEL_LEFT, PANEL_TOP, view.height() - PANEL_TOP - PANEL_END, mx, my, ease(openedAt));
        graphics.pose().popPose();
        graphics.flush();

        if (onButton(routeX, mx, my)) {
            return new Hover(true, null, text(RouteOverlay.enabled() ? "truescale_ships.routes.hide" : "truescale_ships.routes.show"), mx, my + 16);
        }
        if (onButton(listX, mx, my)) {
            return new Hover(false, null, text(open == Panel.LIST ? "truescale_ships.list.hide" : "truescale_ships.list.show"), mx, my + 16);
        }
        if (onButton(settingsX, mx, my)) {
            return new Hover(false, null, text(open == Panel.SETTINGS ? "truescale_ships.settings.hide" : "truescale_ships.settings.show"), mx, my + 16);
        }
        if (onSettings(mx, my)) return new Hover(false, null, SETTINGS.tooltip(mx, my), PANEL_LEFT + SettingsPanel.WIDTH, my);
        if (!onList(mx, my)) return null;
        // beside the list, so that it covers no card
        int beside = PANEL_LEFT + listWidth;
        if (onHeader(my)) return new Hover(false, null, shipCount == 0 ? List.of() : text("truescale_ships.list.sort"), beside, my);
        TrackedShip ship = rowAt(my);
        if (ship == null) return new Hover(false, null, List.of(), mx, my);
        boolean reachable = ship.located() && ship.marker().dimension().equals(view.dimension());
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(ship.marker().shipName()).withStyle(ChatFormatting.GOLD));
        Component trip = FullscreenRenderer.tripLine(ship);
        if (trip != null) lines.add(trip);
        if (!onEye(mx)) lines.add(Component.translatable(reachable ? "truescale_ships.list.follow" : "truescale_ships.list.unreachable").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(TrueScaleConfig.isHidden(ship) ? "truescale_ships.list.show_ship" : "truescale_ships.list.hide_ship")
                .withStyle(ChatFormatting.GRAY));
        return new Hover(false, ship, lines, beside, my);
    }

    private static List<Component> text(String key) { return List.of(Component.translatable(key)); }

    /** 0 to 1 within a sixth of a second, fast at first: how far something that began to open then is open now. */
    static float ease(long since) {
        double t = Math.clamp((System.currentTimeMillis() - since) / 160.0, 0.0, 1.0);
        return (float) (1 - (1 - t) * (1 - t));
    }

    private static void show(Panel panel) {
        SETTINGS.release();
        open = panel;
        openedAt = System.currentTimeMillis();
    }

    // ---- ship list --------------------------------------------------------------------------------------------------

    private static List<TrackedShip> sortedShips() {
        List<TrackedShip> ships = new ArrayList<>(ShipTracker.INSTANCE.ships());
        Comparator<TrackedShip> order = Comparator.comparing((TrackedShip ship) -> ship.marker().shipName(), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(ship -> ship.id);
        if (sortedByDistance()) {
            Map<TrackedShip, Double> distances = new HashMap<>();
            for (TrackedShip ship : ships) distances.put(ship, ship.distanceToPlayer());
            // -1 = another dimension, those come last
            order = Comparator.comparingDouble((TrackedShip ship) -> distances.get(ship) < 0 ? Double.MAX_VALUE : distances.get(ship)).thenComparing(order);
        }
        ships.sort(order);
        return ships;
    }

    private static boolean sortedByDistance() { return TrueScaleConfig.get(TrueScaleConfig.LIST_SORT) == TrueScaleConfig.ListSort.DISTANCE; }

    private static void drawList(MapView view, GuiGraphics graphics) {
        Font font = Minecraft.getInstance().font;
        List<TrackedShip> ships = sortedShips();
        shipCount = ships.size();
        int visible = Math.clamp((view.height() - PANEL_TOP - CreateUi.HEADER - 6 - PANEL_END) / CreateUi.ROW, 1, MAX_ROWS);
        scroll = Math.clamp(scroll, 0, Math.max(0, ships.size() - visible));
        List<TrackedShip> shown = ships.subList(scroll, Math.min(ships.size(), scroll + visible));

        // as wide as all ships need, so that the panel keeps its width while scrolling
        int nameWidth = MIN_NAME, detailWidth = 20;
        for (TrackedShip ship : ships) {
            nameWidth = Math.max(nameWidth, Math.min(MAX_NAME, font.width(ship.marker().shipName())));
            detailWidth = Math.max(detailWidth, font.width(detail(ship)));
        }
        int cardWidth = NAME + nameWidth + 8 + detailWidth + 4 + EYE_W;
        listWidth = cardWidth + 2 * PAD + 3;
        int full = Math.max(1, shown.size()) * CreateUi.ROW + 4, body = Math.round(ease(openedAt) * full);
        listHeight = CreateUi.HEADER + body + CreateUi.BOTTOM;

        CreateUi.header(graphics, PANEL_LEFT, PANEL_TOP, listWidth);
        boolean onHeader = shipCount > 0 && onList(view.mouseX(), view.mouseY()) && onHeader(view.mouseY());
        if (onHeader) graphics.fill(PANEL_LEFT + 2, PANEL_TOP + 2, PANEL_LEFT + listWidth - 2, PANEL_TOP + CreateUi.HEADER - 4, 0x30FFFFFF);
        String title = Component.translatable("truescale_ships.config.ships").getString() + " (" + shipCount + ")";
        graphics.drawString(font, title, PANEL_LEFT + 8, PANEL_TOP + 4, CreateUi.TEXT_HEADER, false);
        if (shipCount > 0) {
            String sort = Component.translatable(sortedByDistance() ? "truescale_ships.list.distance" : "truescale_ships.list.name").getString();
            sort = CreateUi.fit(font, sort, listWidth - 30 - font.width(title));
            int right = PANEL_LEFT + listWidth - 8;
            for (int i = 0; i < 3; i++) graphics.fill(right - 5 + i, PANEL_TOP + 7 + i, right - i, PANEL_TOP + 8 + i, CreateUi.TEXT_HEADER);
            graphics.drawString(font, sort, right - 9 - font.width(sort), PANEL_TOP + 4, CreateUi.TEXT_HEADER, false);
        }
        CreateUi.wood(graphics, PANEL_LEFT, PANEL_TOP + CreateUi.HEADER, listWidth, body);
        CreateUi.bottom(graphics, PANEL_LEFT, PANEL_TOP + CreateUi.HEADER + body, listWidth);
        if (shown.isEmpty()) {
            if (body == full) CreateUi.centred(graphics, font, Component.translatable("truescale_ships.list.empty"), PANEL_LEFT + listWidth / 2, rowTop(0) + 5, listWidth - 12, 0xFFF8F8EC);
            return;
        }
        rows = List.copyOf(shown.subList(0, Math.min(shown.size(), body / CreateUi.ROW)));
        TrackedShip hovered = onList(view.mouseX(), view.mouseY()) ? rowAt(view.mouseY()) : null;
        if (hovered != lifted) {
            lifted = hovered;
            liftedAt = System.currentTimeMillis();
        }
        for (int i = 0; i < rows.size(); i++) drawCard(view, graphics, font, rows.get(i), rowTop(i), cardWidth, rows.get(i) == hovered);
        CreateUi.scrollBar(graphics, PANEL_LEFT + listWidth - 5, rowTop(0), rows.size() * CreateUi.ROW - 2, scroll, visible, shipCount);
    }

    private static void drawCard(MapView view, GuiGraphics graphics, Font font, TrackedShip ship, int y, int width, boolean hovered) {
        boolean hidden = TrueScaleConfig.isHidden(ship);
        boolean here = ship.located() && ship.marker().dimension().equals(view.dimension());
        // the card under the mouse slides out a little
        int x = PANEL_LEFT + PAD + (hovered ? Math.round(2 * ease(liftedAt)) : 0);
        CreateUi.card(graphics, x, y, width, ship.id.equals(FullscreenRenderer.followed()), hovered, hidden);
        graphics.flush();
        // ships that are on their way sway in their picture, as does the one under the mouse
        double sway = hovered || ship.speed() > 0 ? 0.12 * Math.sin(System.currentTimeMillis() / 260.0) : 0;
        FullscreenRenderer.drawPicture(graphics, ship, x + PICTURE + PICTURE_W / 2f, y + CreateUi.CARD / 2f, PICTURE_W, PICTURE_H, sway);
        String detail = detail(ship);
        int eye = x + width - EYE_W + 2, distance = eye - 6 - font.width(detail);
        graphics.drawString(font, CreateUi.fit(font, ship.marker().shipName(), distance - x - NAME - 4), x + NAME, y + 5,
                here && !hidden ? CreateUi.TEXT_DARK : CreateUi.TEXT, false);
        graphics.drawString(font, detail, distance, y + 5, hidden ? CreateUi.TEXT : CreateUi.TEXT_MUTED, false);
        CreateUi.eye(graphics, eye, y + 6, !hidden, hovered && onEye(view.mouseX()) ? CreateUi.TEXT_HEADER : CreateUi.MARK);
    }

    /** Distance, or the dimension if the ship is not in the player's. */
    private static String detail(TrackedShip ship) {
        double distance = ship.distanceToPlayer();
        if (distance >= 0) return Math.round(distance) + " m";
        if (!ship.located()) return "?";
        ResourceLocation dimension = ship.marker().dimension().location();
        return Component.translatableWithFallback("truescale_ships.dimension." + dimension.toShortLanguageKey(), dimension.getPath().replace('_', ' ')).getString();
    }

    // ---- mouse ------------------------------------------------------------------------------------------------------

    private static boolean onButton(int left, double x, double y) {
        return left >= 0 && x >= left && x < left + BUTTON_W && y >= TOP && y < TOP + BUTTON_H;
    }

    private static boolean onSettings(double x, double y) { return open == Panel.SETTINGS && SETTINGS.contains(x, y); }

    private static boolean onList(double x, double y) {
        return open == Panel.LIST && x >= PANEL_LEFT && x < PANEL_LEFT + listWidth && y >= PANEL_TOP && y < PANEL_TOP + listHeight;
    }

    private static boolean onHeader(double y) { return y < PANEL_TOP + CreateUi.HEADER - 2; }

    private static boolean onEye(double x) { return x >= PANEL_LEFT + listWidth - PAD - 3 - EYE_W; }

    private static int rowTop(int row) { return PANEL_TOP + CreateUi.HEADER + 2 + row * CreateUi.ROW; }

    private static TrackedShip rowAt(double y) {
        int row = (int) Math.floor((y - rowTop(0)) / CreateUi.ROW);
        return row >= 0 && row < rows.size() && y < rowTop(row) + CreateUi.CARD ? rows.get(row) : null;
    }

    static boolean contains(double x, double y) {
        return onButton(routeX, x, y) || onButton(listX, x, y) || onButton(settingsX, x, y) || onList(x, y) || onSettings(x, y);
    }

    static void click(MapView view, double x, double y) {
        if (onButton(routeX, x, y)) {
            TrueScaleConfig.SHOW_ROUTES.set(!RouteOverlay.enabled());
            TrueScaleConfig.changed();
        } else if (onButton(listX, x, y)) {
            show(open == Panel.LIST ? Panel.NONE : Panel.LIST);
        } else if (onButton(settingsX, x, y)) {
            show(open == Panel.SETTINGS ? Panel.NONE : Panel.SETTINGS);
        } else if (onSettings(x, y)) {
            // plays its own sounds
            SETTINGS.press(x, y, false);
            return;
        } else if (onHeader(y)) {
            if (shipCount == 0) return;
            TrueScaleConfig.LIST_SORT.set(sortedByDistance() ? TrueScaleConfig.ListSort.NAME : TrueScaleConfig.ListSort.DISTANCE);
            TrueScaleConfig.changed();
            scroll = 0;
        } else {
            TrackedShip ship = rowAt(y);
            if (ship == null) return;
            if (onEye(x)) {
                hideOrShow(ship);
                return;
            }
            if (!ship.located() || !ship.marker().dimension().equals(view.dimension())) return;
            FullscreenRenderer.follow(ship);
        }
        CreateUi.click();
    }

    static void rightClick(double x, double y) {
        if (onSettings(x, y)) SETTINGS.press(x, y, true);
        TrackedShip ship = onList(x, y) ? rowAt(y) : null;
        if (ship != null) hideOrShow(ship);
    }

    /** The left button is up again, or the map was closed. */
    static void release() { SETTINGS.release(); }

    /** Hides the ship on all maps, or shows it again. */
    private static void hideOrShow(TrackedShip ship) {
        TrueScaleConfig.toggleHidden(ship);
        if (ship.id.equals(FullscreenRenderer.followed())) FullscreenRenderer.stopFollowing();
        CreateUi.click();
    }

    /** True if a panel used the mouse wheel. */
    static boolean scroll(double x, double y, double delta) {
        if (onSettings(x, y)) {
            SETTINGS.scroll(x, y, delta);
            return true;
        }
        if (!onList(x, y)) return false;
        int next = Math.clamp(scroll - (int) Math.signum(delta), 0, Math.max(0, shipCount - rows.size()));
        if (next != scroll) CreateUi.tick(next / (double) shipCount);
        scroll = next;
        return true;
    }

    // ---- for the in-game self test: {x, y} in the middle of a control -------------------------------------------------

    static int[] routeButtonAt() { return new int[] {routeX + BUTTON_W / 2, TOP + BUTTON_H / 2}; }

    static int[] listButtonAt() { return new int[] {listX + BUTTON_W / 2, TOP + BUTTON_H / 2}; }

    static int[] settingsButtonAt() { return new int[] {settingsX + BUTTON_W / 2, TOP + BUTTON_H / 2}; }

    static SettingsPanel settings() { return open == Panel.SETTINGS ? SETTINGS : null; }

    static int[] headerAt() { return new int[] {PANEL_LEFT + listWidth / 2, PANEL_TOP + 7}; }

    static int[] rowAt(TrackedShip ship) {
        int row = rows.indexOf(ship);
        return row < 0 ? null : new int[] {PANEL_LEFT + listWidth / 2, rowTop(row) + 9};
    }

    static int[] eyeAt(TrackedShip ship) { return new int[] {PANEL_LEFT + listWidth - PAD - 3 - EYE_W / 2, rowAt(ship)[1]}; }

    /** Create shows its train map button only while there are tracks; then ours go next to it. */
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
