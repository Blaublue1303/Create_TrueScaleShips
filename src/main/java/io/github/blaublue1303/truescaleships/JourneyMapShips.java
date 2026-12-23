package io.github.blaublue1303.truescaleships;

import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.IClientPlugin;
import journeymap.api.v2.client.display.Context;
import journeymap.api.v2.client.event.FullscreenRenderEvent;
import journeymap.api.v2.client.fullscreen.IFullscreen;
import journeymap.api.v2.client.util.UIState;
import journeymap.api.v2.common.JourneyMapPlugin;
import journeymap.api.v2.common.event.FullscreenEventRegistry;
import net.minecraft.client.Minecraft;

/** Only loaded by JourneyMap itself, so the mod also starts without JourneyMap. */
@JourneyMapPlugin(apiVersion = "2.0.0")
public final class JourneyMapShips implements IClientPlugin {
    @Override
    public void initialize(IClientAPI api) {
        MinimapOverlays.setApi(api);
        FullscreenEventRegistry.FULLSCREEN_RENDER_EVENT.subscribe(TrueScaleShips.ID, JourneyMapShips::render);
    }

    @Override
    public String getModId() { return TrueScaleShips.ID; }

    private static void render(FullscreenRenderEvent event) {
        if (!TrueScaleShips.active() || !LogisticsCompat.journeyMapEnabled()) return;
        IFullscreen fullscreen = event.getFullscreen();
        UIState state = fullscreen.getUiState();
        Minecraft mc = Minecraft.getInstance();
        if (state == null || state.ui != Context.UI.Fullscreen || !state.active || mc.level == null) return;
        double guiScale = (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
        FullscreenRenderer.render(new MapView(fullscreen.getScreen(), event.getGraphics(),
                state.dimension != null ? state.dimension : mc.level.dimension(),
                fullscreen.getCenterBlockX(true), fullscreen.getCenterBlockZ(true), state.blockSize / guiScale,
                event.getMouseX(), event.getMouseY(), fullscreen::centerOn));
    }
}
