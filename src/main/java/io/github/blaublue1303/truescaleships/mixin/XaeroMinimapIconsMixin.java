package io.github.blaublue1303.truescaleships.mixin;

import io.github.blaublue1303.truescaleships.TrueScaleShips;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xaero.hud.minimap.element.render.MinimapElementRenderLocation;

/** Hides the fixed-size icons on Xaero's Minimap while True Scale Ships draws the ships (Automated Logistics 0.7.0+). */
@Mixin(targets = "net.sprocketgames.create_aeronautics_automated_logistics.client.map.XaeroMinimapShipMapCompat$ShipMarkerRenderer", remap = false)
abstract class XaeroMinimapIconsMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true, require = 0)
    private void truescale$hideIcons(MinimapElementRenderLocation location, CallbackInfoReturnable<Boolean> info) {
        if (TrueScaleShips.drawsXaeroMinimap()) {
            TrueScaleShips.hiddenXaeroMinimapIcons++;
            info.setReturnValue(false);
        }
    }
}
