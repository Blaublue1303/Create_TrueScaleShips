package io.github.blaublue1303.truescaleships.mixin;

import io.github.blaublue1303.truescaleships.TrueScaleShips;
import java.util.List;
import net.sprocketgames.create_aeronautics_automated_logistics.client.map.ShipMapClientState;
import net.sprocketgames.create_aeronautics_automated_logistics.map.ShipMapMarker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Hides the fixed-size icons on the minimap while True Scale Ships draws outlines: Automated Logistics gets an empty
 * marker list, so it removes its own icons. It refreshes twice a second, so turning showOnMinimap off (or True Scale
 * Ships stopping after an error) brings its icons back by itself.
 */
@Mixin(targets = "net.sprocketgames.create_aeronautics_automated_logistics.client.map.JourneyMapShipPlugin", remap = false)
abstract class MinimapIconsMixin {
    @Redirect(method = "refresh", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/sprocketgames/create_aeronautics_automated_logistics/client/map/ShipMapClientState;markers()Ljava/util/List;"))
    private List<ShipMapMarker> truescale$hideIcons() {
        if (!TrueScaleShips.drawsMinimap()) return ShipMapClientState.markers();
        TrueScaleShips.hiddenMinimapRefreshes++;
        return List.of();
    }
}
