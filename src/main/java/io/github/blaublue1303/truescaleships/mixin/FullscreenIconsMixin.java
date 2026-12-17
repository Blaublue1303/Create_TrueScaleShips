package io.github.blaublue1303.truescaleships.mixin;

import io.github.blaublue1303.truescaleships.TrueScaleShips;
import journeymap.api.v2.client.event.FullscreenRenderEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides the fixed-size icons on the fullscreen map while True Scale Ships draws the ships. */
@Mixin(targets = "net.sprocketgames.create_aeronautics_automated_logistics.client.map.JourneyMapFullscreenOverlayRenderer", remap = false)
abstract class FullscreenIconsMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private static void truescale$hideIcons(FullscreenRenderEvent event, CallbackInfo info) {
        if (TrueScaleShips.active()) {
            TrueScaleShips.hiddenFullscreenFrames++;
            info.cancel();
        }
    }
}
