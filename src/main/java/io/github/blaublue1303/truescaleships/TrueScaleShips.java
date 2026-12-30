package io.github.blaublue1303.truescaleships;

import com.mojang.logging.LogUtils;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/** Client only. On a dedicated server this class is never loaded. */
@Mod(value = TrueScaleShips.ID, dist = Dist.CLIENT)
public final class TrueScaleShips {
    public static final String ID = "truescale_ships";
    static final Logger LOGGER = LogUtils.getLogger();
    private static volatile boolean failed;
    /** How often the mixins hid an icon of Automated Logistics; the in-game self test checks that they work. */
    public static int hiddenFullscreenFrames, hiddenMinimapRefreshes, hiddenXaeroFrames, hiddenXaeroMinimapIcons;

    private static boolean cleaned;

    public TrueScaleShips(ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, TrueScaleConfig.SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class, SettingsScreen::new);
        NeoForge.EVENT_BUS.addListener(TrueScaleShips::onClientTick);
        NeoForge.EVENT_BUS.addListener(FullscreenRenderer::onMouseButton);
        NeoForge.EVENT_BUS.addListener(FullscreenRenderer::onMouseDragged);
        NeoForge.EVENT_BUS.addListener(FullscreenRenderer::onMouseScrolled);
        if (MapMods.XAERO_WORLD_MAP) NeoForge.EVENT_BUS.addListener(XaeroWorldMap::onScreenRender);
        if (!MapMods.JOURNEYMAP && !MapMods.XAERO) LOGGER.warn("Neither JourneyMap nor Xaero's maps are installed, there is no map to draw ships on");
        if (SelfTest.enabled()) NeoForge.EVENT_BUS.addListener(SelfTest::onClientTick);
        LOGGER.info("True Scale Ships loaded");
    }

    /**
     * False after an unexpected error. Then the mod draws nothing and the mixins let Automated Logistics draw its own
     * icons again, so the ships never vanish from the map.
     */
    public static boolean active() { return !failed; }

    /** True while the mod draws the ships on Xaero's Minimap. */
    public static boolean drawsXaeroMinimap() { return !failed && XaeroMinimapShips.draws(); }

    /** True while the mod draws the minimap outlines; otherwise Automated Logistics keeps its minimap icons. */
    public static boolean drawsMinimap() {
        if (failed || MinimapOverlays.failed()) return false;
        try {
            return TrueScaleConfig.SHOW_ON_MINIMAP.get();
        } catch (IllegalStateException configNotLoaded) {
            return true;
        }
    }

    /** Turns the mod off for this session instead of crashing the game or closing the map. */
    static void disable(String where, Throwable error) {
        if (failed) return;
        failed = true;
        LOGGER.error("True Scale Ships stopped for this session ({}). Automated Logistics shows its own icons again.", where, error);
        try {
            if (MapMods.JOURNEYMAP) MinimapOverlays.removeAll();
        } catch (RuntimeException | LinkageError ignored) {
            // the map mod is broken too, nothing left to clean up
        }
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        if (failed) return;
        try {
            if (!cleaned) {
                cleaned = true;
                Snapshot.cleanOld();
            }
            if (MapMods.XAERO_MINIMAP) XaeroMinimapShips.register();
            ShipTracker.INSTANCE.tick();
            FullscreenRenderer.tick();
        } catch (RuntimeException | LinkageError exception) {
            disable("client tick", exception);
        }
    }
}
