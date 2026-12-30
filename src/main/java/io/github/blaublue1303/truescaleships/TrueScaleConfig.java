package io.github.blaublue1303.truescaleships;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Client settings, editable in game under Mods > Create: True Scale Ships > Config. */
final class TrueScaleConfig {
    enum NameMode { ABOVE, INSIDE, HOVER }
    enum RouteColors { PER_SHIP, SINGLE }
    enum TrailMode { SELECTED, ALL, OFF }
    enum ListSort { NAME, DISTANCE }

    static final ModConfigSpec.DoubleValue SIZE_SCALE;
    static final ModConfigSpec.DoubleValue OUTLINE_WIDTH;
    static final ModConfigSpec.ConfigValue<String> OUTLINE_COLOR;
    static final ModConfigSpec.EnumValue<NameMode> NAMES;
    static final ModConfigSpec.DoubleValue NAME_SCALE;
    static final ModConfigSpec.BooleanValue SHOW_ON_MINIMAP;
    static final ModConfigSpec.BooleanValue SHOW_ROUTES;
    static final ModConfigSpec.ConfigValue<String> ROUTE_COLOR;
    static final ModConfigSpec.DoubleValue ROUTE_WIDTH;
    static final ModConfigSpec.IntValue MIN_PIXELS;
    static final ModConfigSpec.IntValue UNKNOWN_ICON_SIZE;
    static final ModConfigSpec.DoubleValue ROUTE_OPACITY;
    static final ModConfigSpec.BooleanValue SHOW_DIRECTION;
    static final ModConfigSpec.BooleanValue SHOW_LIST_BUTTON;
    static final ModConfigSpec.EnumValue<RouteColors> ROUTE_COLORS;
    static final ModConfigSpec.BooleanValue ROUTE_ARROWS;
    static final ModConfigSpec.BooleanValue STATION_NAMES;
    static final ModConfigSpec.BooleanValue CLICK_TO_FOLLOW;
    static final ModConfigSpec.EnumValue<TrailMode> TRAIL;
    static final ModConfigSpec.IntValue TRAIL_MINUTES;
    static final ModConfigSpec.EnumValue<ListSort> LIST_SORT;
    static final ModConfigSpec.ConfigValue<List<? extends String>> HIDDEN_SHIPS;
    static final ModConfigSpec SPEC;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.translation("truescale_ships.config.ships").push("ships");
        SIZE_SCALE = builder.comment("Draws every ship this much bigger than it really is, so it is easier to see. 1.0 = exact size.")
                .translation("truescale_ships.config.sizeScale").defineInRange("sizeScale", 1.25, 1.0, 4.0);
        OUTLINE_WIDTH = builder.comment("Width of the border around each ship in GUI pixels. 0 = no border.")
                .translation("truescale_ships.config.outlineWidth").defineInRange("outlineWidth", 1.5, 0.0, 8.0);
        OUTLINE_COLOR = builder.comment("Colour of the border, as #RRGGBB.")
                .translation("truescale_ships.config.outlineColor").define("outlineColor", "#1A1A1A", TrueScaleConfig::isColor);
        SHOW_ON_MINIMAP = builder.comment("Show ship outlines on the minimap.")
                .translation("truescale_ships.config.showOnMinimap").define("showOnMinimap", true);
        MIN_PIXELS = builder.comment("Ships that would be smaller than this on a zoomed out map are drawn as a dot of this size. 0 = always exact.")
                .translation("truescale_ships.config.minPixels").defineInRange("minPixels", 3, 0, 32);
        UNKNOWN_ICON_SIZE = builder.comment("Icon size for ships this client has never been close to.")
                .translation("truescale_ships.config.unknownIconSize").defineInRange("unknownIconSize", 14, 4, 64);
        SHOW_DIRECTION = builder.comment("Small arrow in the direction of travel next to moving ships on the fullscreen map.")
                .translation("truescale_ships.config.showDirection").define("showDirection", true);
        SHOW_LIST_BUTTON = builder.comment("Button on the fullscreen map that opens a list of all ships.")
                .translation("truescale_ships.config.showListButton").define("showListButton", true);
        LIST_SORT = builder.comment("Order of the ship list. Also switched with a click on the top row of the list.")
                .translation("truescale_ships.config.listSort").defineEnum("listSort", ListSort.NAME);
        CLICK_TO_FOLLOW = builder.comment("A click on a ship on the fullscreen map follows it.")
                .translation("truescale_ships.config.clickToFollow").define("clickToFollow", true);
        TRAIL = builder.comment("The way a ship has travelled, on the fullscreen map. SELECTED: only for the ship you point at or follow.")
                .translation("truescale_ships.config.trail").defineEnum("trail", TrailMode.SELECTED);
        TRAIL_MINUTES = builder.comment("How many minutes of travel the trail shows.")
                .translation("truescale_ships.config.trailMinutes").defineInRange("trailMinutes", 5, 1, 60);
        HIDDEN_SHIPS = builder.comment("Ids of the ships hidden with a right-click in the ship list.")
                .translation("truescale_ships.config.hiddenShips")
                .defineListAllowEmpty("hiddenShips", List.of(), () -> "", value -> value instanceof String);
        builder.pop();

        builder.translation("truescale_ships.config.labels").push("names");
        NAMES = builder.comment("Where the ship name is shown: ABOVE the ship, INSIDE the ship, or only on HOVER.")
                .translation("truescale_ships.config.names").defineEnum("names", NameMode.ABOVE);
        NAME_SCALE = builder.comment("Size of the ship names (1.0 = normal text size).")
                .translation("truescale_ships.config.nameScale").defineInRange("nameScale", 0.75, 0.25, 3.0);
        builder.pop();

        builder.translation("truescale_ships.config.routeSection").push("routes");
        SHOW_ROUTES = builder.comment("Show the recorded routes of Automated Logistics on the fullscreen map. Also switched with the button on the map.")
                .translation("truescale_ships.config.showRoutes").define("showRoutes", true);
        ROUTE_COLORS = builder.comment("PER_SHIP: the routes of every ship have their own colour. SINGLE: all routes use routeColor.")
                .translation("truescale_ships.config.routeColors").defineEnum("routeColors", RouteColors.PER_SHIP);
        ROUTE_COLOR = builder.comment("Colour of the routes with routeColors = SINGLE, as #RRGGBB.")
                .translation("truescale_ships.config.routeColor").define("routeColor", "#7CC4FF", TrueScaleConfig::isColor);
        ROUTE_WIDTH = builder.comment("Width of the route lines in GUI pixels.")
                .translation("truescale_ships.config.routeWidth").defineInRange("routeWidth", 2.0, 0.5, 8.0);
        ROUTE_OPACITY = builder.comment("How opaque the route lines are. 1.0 = solid, lower = see-through.")
                .translation("truescale_ships.config.routeOpacity").defineInRange("routeOpacity", 1.0, 0.1, 1.0);
        ROUTE_ARROWS = builder.comment("Small arrows along the routes in the direction of travel.")
                .translation("truescale_ships.config.routeArrows").define("routeArrows", true);
        STATION_NAMES = builder.comment("Names of the stations at the ends of the routes, where there is room for them.")
                .translation("truescale_ships.config.stationNames").define("stationNames", true);
        builder.pop();
        SPEC = builder.build();
    }

    private TrueScaleConfig() {}

    static boolean isColor(Object value) {
        return value instanceof String s && s.matches("#?[0-9a-fA-F]{6}");
    }

    /** Parses #RRGGBB; falls back to the given colour for anything else. */
    static int rgb(ModConfigSpec.ConfigValue<String> value, int fallback) {
        try {
            String s = value.get().trim();
            if (s.startsWith("#")) s = s.substring(1);
            return s.length() == 6 ? Integer.parseInt(s.toLowerCase(Locale.ROOT), 16) : fallback;
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    static boolean isOn(ModConfigSpec.BooleanValue value) {
        try {
            return value.get();
        } catch (IllegalStateException notLoaded) {
            return value.getDefault();
        }
    }

    /** The value, or its default before the config is loaded. */
    static <T> T get(ModConfigSpec.ConfigValue<T> value) {
        try {
            return value.get();
        } catch (IllegalStateException notLoaded) {
            return value.getDefault();
        }
    }

    private static long changedAt;

    /** Settings are written half a second after the last change, not for every pixel a slider moves. */
    static void changed() { changedAt = System.currentTimeMillis(); }

    static void tick() { if (System.currentTimeMillis() - changedAt > 500) saveNow(); }

    static void saveNow() {
        if (changedAt == 0) return;
        changedAt = 0;
        SPEC.save();
    }

    static boolean isHidden(TrackedShip ship) { return get(HIDDEN_SHIPS).contains(ship.key); }

    static void toggleHidden(TrackedShip ship) {
        List<String> ids = new ArrayList<>(get(HIDDEN_SHIPS));
        if (!ids.remove(ship.key)) ids.add(ship.key);
        HIDDEN_SHIPS.set(ids);
        changed();
    }

    /** Config values throw before the config is loaded; then the default is used. */
    static double get(ModConfigSpec.DoubleValue value) {
        try {
            return value.get();
        } catch (IllegalStateException notLoaded) {
            return value.getDefault();
        }
    }
}
