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
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * The buttons at the top left of a fullscreen map, drawn like Create's train map button and placed next to it: routes
 * on/off, and the list of all ships. A click on a ship in the list moves the map there and follows the ship.
 */
final class MapControls {
    /** What the mouse is on. */
    record Hover(boolean routeButton, TrackedShip ship, List<Component> tooltip, int tooltipX, int tooltipY) {}

    private static final ResourceLocation WIDGETS = ResourceLocation.fromNamespaceAndPath("create", "textures/gui/widgets.png");
    private static final ResourceLocation ROUTE_ICON =
            ResourceLocation.fromNamespaceAndPath("create_aeronautics_automated_logistics", "textures/gui/blimp.png");
    private static final int LEFT = 3, TOP = 30, BUTTON_W = 33, BUTTON_H = 14, STEP = BUTTON_W + 3;
    private static final int LIST_TOP = TOP + BUTTON_H + 3, ROW = 11, MAX_ROWS = 14, MAX_NAME = 120;
    private static final int GOLD = 0xFFF4D78A, GRAY = 0xFFB0B0B0, WHITE = 0xFFFFFFFF, DARK = 0xFF85776B;

    private static boolean listOpen;
    private static int scroll;
    private static int routeX = -1, listX = -1;
    /** The list as it was drawn last: left edge, width, and one ship per visible row. */
    private static int listLeft, listWidth;
    private static List<TrackedShip> rows = List.of();
    private static int shipCount;

    private static Field createRailways, trackNetworks;
    private static boolean createLookupFailed;

    private MapControls() {}

    /** Draws everything; returns what the mouse is on, or null if it is not on the controls. */
    static Hover draw(MapView view) {
        GuiGraphics graphics = view.graphics();
        int x = createButtonShown() ? LEFT + STEP : LEFT;
        routeX = x;
        listX = TrueScaleConfig.isOn(TrueScaleConfig.SHOW_LIST_BUTTON) ? x + STEP : -1;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 300);
        drawButton(graphics, routeX, RouteOverlay.enabled());
        graphics.pose().pushPose();
        graphics.pose().translate(routeX + 3, TOP + 1, 0);
        graphics.pose().scale(12 / 56f, 12 / 56f, 1);
        graphics.blit(ROUTE_ICON, 0, 0, 0, 0, 56, 56, 56, 56);
        graphics.pose().popPose();
        if (listX >= 0) {
            drawButton(graphics, listX, listOpen);
            for (int i = 0; i < 3; i++) {
                graphics.fill(listX + 4, TOP + 3 + 3 * i, listX + 6, TOP + 5 + 3 * i, 0xFFE0D8C8);
                graphics.fill(listX + 7, TOP + 3 + 3 * i, listX + 14, TOP + 5 + 3 * i, 0xFFE0D8C8);
            }
        }
        rows = List.of();
        if (listX >= 0 && listOpen) drawList(view, graphics);
        graphics.pose().popPose();
        graphics.flush();

        int mx = view.mouseX(), my = view.mouseY();
        if (onButton(routeX, mx, my)) {
            return new Hover(true, null, List.of(Component.translatable(
                    RouteOverlay.enabled() ? "truescale_ships.routes.hide" : "truescale_ships.routes.show")), mx, my + 16);
        }
        if (onButton(listX, mx, my)) {
            return new Hover(false, null, List.of(Component.translatable(listOpen ? "truescale_ships.list.hide" : "truescale_ships.list.show")), mx, my + 16);
        }
        if (!onList(mx, my)) return null;
        if (onHeader(my)) return new Hover(false, null, List.of(Component.translatable("truescale_ships.list.sort")), listLeft + listWidth, my);
        TrackedShip ship = rowAt(my);
        if (ship == null) return new Hover(false, null, List.of(), mx, my);
        boolean reachable = ship.located() && ship.marker().dimension().equals(view.dimension());
        // beside the list, so that it covers no row
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(ship.marker().shipName()));
        Component trip = FullscreenRenderer.tripLine(ship);
        if (trip != null) lines.add(trip);
        lines.add(Component.translatable(reachable ? "truescale_ships.list.follow" : "truescale_ships.list.unreachable").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(TrueScaleConfig.isHidden(ship) ? "truescale_ships.list.show_ship" : "truescale_ships.list.hide_ship")
                .withStyle(ChatFormatting.GRAY));
        return new Hover(false, ship, lines, listLeft + listWidth, my);
    }

    /** Create's panel without its rail icon: left edge, stretched empty middle, right part with the switch. */
    private static void drawButton(GuiGraphics graphics, int x, boolean on) {
        RenderSystem.enableBlend();
        graphics.blit(WIDGETS, x, TOP, 2, BUTTON_H, 219, 4, 2, BUTTON_H, 256, 256);
        graphics.blit(WIDGETS, x + 2, TOP, 15, BUTTON_H, 238, 4, 1, BUTTON_H, 256, 256);
        graphics.blit(WIDGETS, x + 17, TOP, BUTTON_W - 17, BUTTON_H, 236, 4, BUTTON_W - 17, BUTTON_H, 256, 256);
        graphics.blit(WIDGETS, x + 18, TOP + 3, 219, on ? 19 : 27, 12, 7, 256, 256);
    }

    private static void drawList(MapView view, GuiGraphics graphics) {
        Font font = Minecraft.getInstance().font;
        List<TrackedShip> ships = new ArrayList<>(ShipTracker.INSTANCE.ships());
        boolean byDistance = TrueScaleConfig.get(TrueScaleConfig.LIST_SORT) == TrueScaleConfig.ListSort.DISTANCE;
        Comparator<TrackedShip> order = Comparator.comparing((TrackedShip ship) -> ship.marker().shipName(), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(ship -> ship.id);
        if (byDistance) {
            Map<TrackedShip, Double> distances = new HashMap<>();
            for (TrackedShip ship : ships) distances.put(ship, ship.distanceToPlayer());
            // -1 = another dimension, those come last
            order = Comparator.comparingDouble((TrackedShip ship) -> distances.get(ship) < 0 ? Double.MAX_VALUE : distances.get(ship)).thenComparing(order);
        }
        ships.sort(order);
        shipCount = ships.size();
        int visible = Math.max(1, Math.min(MAX_ROWS, (view.height() - LIST_TOP - 40) / ROW - 1));
        scroll = Math.clamp(scroll, 0, Math.max(0, ships.size() - visible));
        List<TrackedShip> shown = ships.subList(scroll, Math.min(ships.size(), scroll + visible));

        List<String> names = new ArrayList<>(), details = new ArrayList<>();
        Component empty = Component.translatable("truescale_ships.list.empty");
        Component nameHeader = Component.translatable("truescale_ships.list.name"), distanceHeader = Component.translatable("truescale_ships.list.distance");
        int nameWidth = font.width(nameHeader), detailWidth = font.width(distanceHeader);
        for (TrackedShip ship : shown) {
            String name = ship.marker().shipName();
            if (font.width(name) > MAX_NAME) name = font.plainSubstrByWidth(name, MAX_NAME - font.width("...")) + "...";
            String detail = detail(ship);
            names.add(name);
            details.add(detail);
            nameWidth = Math.max(nameWidth, font.width(name));
            detailWidth = Math.max(detailWidth, font.width(detail));
        }
        listLeft = LEFT;
        listWidth = shown.isEmpty() ? font.width(empty) + 10 : 12 + nameWidth + 8 + detailWidth + 6;
        int height = (shown.isEmpty() ? 1 : shown.size() + 1) * ROW + 4;
        graphics.fill(listLeft - 1, LIST_TOP - 1, listLeft + listWidth + 1, LIST_TOP + height + 1, 0xFF2A211B);
        graphics.fill(listLeft, LIST_TOP, listLeft + listWidth, LIST_TOP + height, 0xE0483A30);
        if (shown.isEmpty()) graphics.drawString(font, empty, listLeft + 5, LIST_TOP + 4, GRAY, false);
        rows = List.copyOf(shown);
        if (!shown.isEmpty()) {
            if (onList(view.mouseX(), view.mouseY()) && onHeader(view.mouseY())) graphics.fill(listLeft, LIST_TOP, listLeft + listWidth, LIST_TOP + ROW, 0x30FFFFFF);
            graphics.drawString(font, nameHeader, listLeft + 12, LIST_TOP + 2, byDistance ? GRAY : WHITE, false);
            graphics.drawString(font, distanceHeader, listLeft + listWidth - 5 - font.width(distanceHeader), LIST_TOP + 2, byDistance ? WHITE : GRAY, false);
            graphics.fill(listLeft + 3, LIST_TOP + ROW, listLeft + listWidth - 3, LIST_TOP + ROW + 1, 0xFF7A6552);
        }
        TrackedShip hovered = onList(view.mouseX(), view.mouseY()) ? rowAt(view.mouseY()) : null;
        for (int i = 0; i < shown.size(); i++) {
            TrackedShip ship = shown.get(i);
            int y = rowTop(i);
            boolean hidden = TrueScaleConfig.isHidden(ship);
            boolean here = ship.located() && ship.marker().dimension().equals(view.dimension());
            if (ship == hovered) graphics.fill(listLeft, y, listLeft + listWidth, y + ROW, 0x30FFFFFF);
            if (ship.id.equals(FullscreenRenderer.followed())) graphics.fill(listLeft, y, listLeft + 2, y + ROW, GOLD);
            graphics.fill(listLeft + 4, y + 2, listLeft + 10, y + 8, 0xFF1A1A1A);
            graphics.fill(listLeft + 5, y + 3, listLeft + 9, y + 7, hidden ? 0xFF483A30 : 0xFF000000 | ship.averageRgb());
            graphics.drawString(font, names.get(i), listLeft + 12, y + 2, hidden ? DARK : here ? GOLD : GRAY, false);
            graphics.drawString(font, details.get(i), listLeft + listWidth - 5 - font.width(details.get(i)), y + 2, hidden ? DARK : GRAY, false);
        }
        if (ships.size() > shown.size()) {
            int track = height - 4 - ROW, thumb = Math.max(6, track * shown.size() / ships.size());
            int top = rowTop(0) + (track - thumb) * scroll / (ships.size() - shown.size());
            graphics.fill(listLeft + listWidth - 2, top, listLeft + listWidth - 1, top + thumb, GOLD);
        }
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

    private static boolean onList(double x, double y) {
        return listX >= 0 && listOpen && x >= listLeft && x < listLeft + listWidth && y >= LIST_TOP
                && y < LIST_TOP + (rows.isEmpty() ? 1 : rows.size() + 1) * ROW + 4;
    }

    /** The top row with the column names; an empty list has none. */
    private static boolean onHeader(double y) { return !rows.isEmpty() && y < rowTop(0); }

    private static int rowTop(int row) { return LIST_TOP + 2 + (row + 1) * ROW; }

    private static TrackedShip rowAt(double y) {
        int row = (int) Math.floor((y - rowTop(0)) / ROW);
        return row >= 0 && row < rows.size() ? rows.get(row) : null;
    }

    static boolean contains(double x, double y) { return onButton(routeX, x, y) || onButton(listX, x, y) || onList(x, y); }

    static void click(MapView view, double x, double y) {
        if (onButton(routeX, x, y)) {
            toggle(TrueScaleConfig.SHOW_ROUTES);
        } else if (onButton(listX, x, y)) {
            listOpen = !listOpen;
        } else if (onHeader(y)) {
            boolean byName = TrueScaleConfig.get(TrueScaleConfig.LIST_SORT) == TrueScaleConfig.ListSort.NAME;
            TrueScaleConfig.LIST_SORT.set(byName ? TrueScaleConfig.ListSort.DISTANCE : TrueScaleConfig.ListSort.NAME);
            TrueScaleConfig.LIST_SORT.save();
            scroll = 0;
        } else {
            TrackedShip ship = rowAt(y);
            if (ship == null || !ship.located() || !ship.marker().dimension().equals(view.dimension())) return;
            FullscreenRenderer.follow(ship);
        }
        playClick();
    }

    /** Hides the ship of a row on all maps, or shows it again. */
    static void rightClick(double x, double y) {
        TrackedShip ship = onList(x, y) ? rowAt(y) : null;
        if (ship == null) return;
        TrueScaleConfig.toggleHidden(ship);
        if (ship.id.equals(FullscreenRenderer.followed())) FullscreenRenderer.stopFollowing();
        playClick();
    }

    private static void playClick() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
    }

    private static void toggle(ModConfigSpec.BooleanValue value) {
        value.set(!TrueScaleConfig.isOn(value));
        value.save();
    }

    /** True if the list used the mouse wheel. */
    static boolean scroll(double x, double y, double delta) {
        if (!onList(x, y)) return false;
        scroll = Math.clamp(scroll - (int) Math.signum(delta), 0, Math.max(0, shipCount - rows.size()));
        return true;
    }

    /** For the in-game self test: {x, y} in the middle of the routes button, the list button, and the row of a ship. */
    static int[] routeButtonAt() { return new int[] {routeX + BUTTON_W / 2, TOP + BUTTON_H / 2}; }

    static int[] listButtonAt() { return new int[] {listX + BUTTON_W / 2, TOP + BUTTON_H / 2}; }

    static int[] headerAt() { return new int[] {listLeft + listWidth / 2, LIST_TOP + ROW / 2}; }

    static int[] rowAt(TrackedShip ship) {
        int row = rows.indexOf(ship);
        return row < 0 ? null : new int[] {listLeft + listWidth / 2, rowTop(row) + ROW / 2};
    }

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
