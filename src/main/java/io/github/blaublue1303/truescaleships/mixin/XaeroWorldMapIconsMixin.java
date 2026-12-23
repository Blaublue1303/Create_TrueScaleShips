package io.github.blaublue1303.truescaleships.mixin;

import io.github.blaublue1303.truescaleships.TrueScaleShips;
import io.github.blaublue1303.truescaleships.XaeroWorldMap;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides the fixed-size icons on Xaero's World Map while True Scale Ships draws the ships (Automated Logistics 0.7.0+). */
@Mixin(targets = "net.sprocketgames.create_aeronautics_automated_logistics.client.map.XaeroWorldMapShipMapCompat", remap = false)
abstract class XaeroWorldMapIconsMixin {
    @Inject(method = "renderLargeMapOverlay", at = @At("HEAD"), cancellable = true, require = 0)
    private static void truescale$hideIcons(ScreenEvent.Render.Post event, CallbackInfo info) {
        if (XaeroWorldMap.draws()) {
            TrueScaleShips.hiddenXaeroFrames++;
            info.cancel();
        }
    }
}
