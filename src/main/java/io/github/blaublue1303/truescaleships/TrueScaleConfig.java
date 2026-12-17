package io.github.blaublue1303.truescaleships;

import net.neoforged.neoforge.common.ModConfigSpec;

final class TrueScaleConfig {
    static final ModConfigSpec.BooleanValue SHOW_NAMES;
    static final ModConfigSpec.BooleanValue SHOW_ON_MINIMAP;
    static final ModConfigSpec.IntValue MIN_PIXELS;
    static final ModConfigSpec.IntValue UNKNOWN_ICON_SIZE;
    static final ModConfigSpec SPEC;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        SHOW_NAMES = builder.comment("Always show the ship name. If off, the name only appears when hovering, like Create's trains.")
                .translation("truescale_ships.config.showNames").define("showNames", true);
        SHOW_ON_MINIMAP = builder.comment("Show ship outlines on the minimap.")
                .translation("truescale_ships.config.showOnMinimap").define("showOnMinimap", true);
        MIN_PIXELS = builder.comment("Ships that would be smaller than this on a zoomed out map are drawn as a dot of this size. 0 = always exact.")
                .translation("truescale_ships.config.minPixels").defineInRange("minPixels", 3, 0, 32);
        UNKNOWN_ICON_SIZE = builder.comment("Icon size for ships this client has never been close to.")
                .translation("truescale_ships.config.unknownIconSize").defineInRange("unknownIconSize", 14, 4, 64);
        SPEC = builder.build();
    }

    private TrueScaleConfig() {}
}
