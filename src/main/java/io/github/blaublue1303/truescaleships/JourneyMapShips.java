package io.github.blaublue1303.truescaleships;

import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.IClientPlugin;
import journeymap.api.v2.common.JourneyMapPlugin;
import journeymap.api.v2.common.event.FullscreenEventRegistry;

@JourneyMapPlugin(apiVersion = "2.0.0")
public final class JourneyMapShips implements IClientPlugin {
    @Override
    public void initialize(IClientAPI api) {
        MinimapOverlays.setApi(api);
        FullscreenEventRegistry.FULLSCREEN_RENDER_EVENT.subscribe(TrueScaleShips.ID, FullscreenRenderer::render);
    }

    @Override
    public String getModId() { return TrueScaleShips.ID; }
}
