package io.github.blaublue1303.truescaleships;

import net.neoforged.fml.ModList;

/** Which map mods are installed. Classes of a map mod may only be touched after checking this. */
final class MapMods {
    static final boolean JOURNEYMAP = ModList.get().isLoaded("journeymap");
    static final boolean XAERO_WORLD_MAP = ModList.get().isLoaded("xaeroworldmap");
    static final boolean XAERO_MINIMAP = ModList.get().isLoaded("xaerominimap");
    static final boolean XAERO = XAERO_WORLD_MAP || XAERO_MINIMAP;

    private MapMods() {}
}
