package io.github.blaublue1303.truescaleships;

import java.util.Locale;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Client settings, editable in game under Mods > Create: True Scale Ships > Config. */
final class TrueScaleConfig {
    enum NameMode { ABOVE, INSIDE, HOVER }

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
        ROUTE_COLOR = builder.comment("Colour of the routes, as #RRGGBB.")
                .translation("truescale_ships.config.routeColor").define("routeColor", "#7CC4FF", TrueScaleConfig::isColor);
        ROUTE_WIDTH = builder.comment("Width of the route lines in GUI pixels.")
                .translation("truescale_ships.config.routeWidth").defineInRange("routeWidth", 2.0, 0.5, 8.0);
        ROUTE_OPACITY = builder.comment("How opaque the route lines are. 1.0 = solid, lower = see-through.")
                .translation("truescale_ships.config.routeOpacity").defineInRange("routeOpacity", 1.0, 0.1, 1.0);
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

    /** Config values throw before the config is loaded; then the default is used. */
    static double get(ModConfigSpec.DoubleValue value) {
        try {
            return value.get();
        } catch (IllegalStateException notLoaded) {
            return value.getDefault();
        }
    }
}
