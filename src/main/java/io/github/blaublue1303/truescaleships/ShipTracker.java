package io.github.blaublue1303.truescaleships;

import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import dev.ryanhcode.sable.companion.SableCompanion;
import net.sprocketgames.create_aeronautics_automated_logistics.block.entity.ShipTransponderBlockEntity;
import net.sprocketgames.create_aeronautics_automated_logistics.client.map.ShipMapClientState;
import net.sprocketgames.create_aeronautics_automated_logistics.map.ShipMapMarker;

/** Connects the markers of Automated Logistics with the loaded Sable ships. Client thread only. */
public final class ShipTracker {
    public static final ShipTracker INSTANCE = new ShipTracker();
    private static final int MAX_PARTS = 64;

    private record Found(ClientSubLevel subLevel, BlockPos pos) {}

    private final ShapeScanner scanner = new ShapeScanner();
    private final Map<UUID, TrackedShip> ships = new HashMap<>();
    private List<ShipMapMarker> lastMarkers = List.of();
    private ClientLevel lastLevel;
    private int ticks;

    private ShipTracker() {}

    public Collection<TrackedShip> ships() { return ships.values(); }

    /** All ships except those the player has hidden. */
    List<TrackedShip> shown() { return ships.values().stream().filter(ship -> !TrueScaleConfig.isHidden(ship)).toList(); }

    /** The switches in the config of Automated Logistics still decide on which maps ships are shown. */
    public static boolean enabled() {
        return MapMods.JOURNEYMAP && LogisticsCompat.journeyMapEnabled() || MapMods.XAERO && LogisticsCompat.xaeroEnabled();
    }

    public void tick() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != lastLevel) {
            ships.values().forEach(TrackedShip::clearLive);
            scanner.clear();
            lastLevel = level;
        }
        if (level == null) {
            ships.clear();
            lastMarkers = List.of();
            updateMinimap();
            return;
        }
        ticks++;
        List<ShipMapMarker> markers = enabled() ? ShipMapClientState.markers() : List.of();
        if (markers != lastMarkers) {
            lastMarkers = markers;
            updateMarkers(level, markers);
        }
        if (ticks % 20 == 0) findLoadedShips(level);
        scanner.tick();
        for (TrackedShip ship : ships.values()) {
            ship.tickLive();
            if (ticks % 20 == 10) ship.refreshSnapshot();
        }
        if (ticks % 10 == 0) {
            long now = System.currentTimeMillis(), trailAge = TrueScaleConfig.get(TrueScaleConfig.TRAIL_MINUTES) * 60_000L;
            for (TrackedShip ship : ships.values()) ship.tickTravel(now, trailAge);
        }
        if (ticks % 4 == 0) updateMinimap();
        if (ticks % 200 == 0) ShipShape.releaseUnused(30_000);
    }

    private void updateMinimap() {
        if (MapMods.JOURNEYMAP) MinimapOverlays.update(LogisticsCompat.journeyMapEnabled() ? shown() : List.of());
    }

    private void updateMarkers(ClientLevel level, List<ShipMapMarker> markers) {
        Set<UUID> present = new HashSet<>();
        for (ShipMapMarker original : markers) {
            ShipMapMarker marker = inWorld(level, original);
            present.add(marker.transponderId());
            TrackedShip ship = ships.get(marker.transponderId());
            if (ship == null) ships.put(marker.transponderId(), new TrackedShip(marker, scanner));
            else ship.updateMarker(marker);
        }
        ships.values().removeIf(ship -> {
            if (present.contains(ship.id)) return false;
            ship.clearLive();
            return true;
        });
    }

    /**
     * A ship that was never seen moving is reported at its transponder block, which is a position inside Sable's plot
     * storage for ships. Move such positions to where the ship really is, if the client has it loaded.
     */
    private static ShipMapMarker inWorld(ClientLevel level, ShipMapMarker marker) {
        if (!marker.dimension().equals(level.dimension())) return marker;
        Vec3 projected = SableCompanion.INSTANCE.projectOutOfSubLevel(level, marker.position());
        if (projected == null || projected.distanceToSqr(marker.position()) < 1e-6) return marker;
        return new ShipMapMarker(marker.transponderId(), marker.shipName(), marker.transportMode(), marker.dimension(), projected, marker.state());
    }

    private void findLoadedShips(ClientLevel level) {
        ClientSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || ships.isEmpty()) {
            scanner.retain(Set.of());
            return;
        }
        Map<UUID, Found> transponders = new HashMap<>();
        Map<UUID, UUID> shipOfSubLevel = new HashMap<>();
        Set<UUID> loaded = new HashSet<>();
        for (ClientSubLevel subLevel : container.getAllSubLevels()) {
            if (subLevel == null || subLevel.isRemoved()) continue;
            loaded.add(subLevel.getUniqueId());
            for (PlotChunkHolder holder : subLevel.getPlot().getLoadedChunks()) {
                LevelChunk chunk = holder.getChunk();
                if (chunk == null) continue;
                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    if (blockEntity instanceof ShipTransponderBlockEntity transponder && ships.containsKey(transponder.transponderId())) {
                        transponders.put(transponder.transponderId(), new Found(subLevel, transponder.getBlockPos()));
                        shipOfSubLevel.putIfAbsent(subLevel.getUniqueId(), transponder.transponderId());
                    }
                }
            }
        }
        scanner.retain(loaded);
        for (TrackedShip ship : ships.values()) {
            Found found = transponders.get(ship.id);
            if (found == null || !ship.marker().dimension().equals(level.dimension())) {
                if (ship.isLive()) TrueScaleShips.LOGGER.info("Ship \"{}\" ({}) left the loaded area, drawing it from memory", ship.marker().shipName(), ship.id);
                ship.clearLive();
            }
            else {
                List<ClientSubLevel> parts = connectedParts(found.subLevel, ship.id, shipOfSubLevel);
                if (!ship.isLive()) {
                    TrueScaleShips.LOGGER.info("Ship \"{}\" ({}) is loaded: {} part(s)", ship.marker().shipName(), ship.id, parts.size());
                }
                ship.setLive(found.subLevel, found.pos, parts);
            }
        }
    }

    /** The body with the transponder plus everything attached to it (wagons, bogeys, ...), but not other ships docked to it. */
    private static List<ClientSubLevel> connectedParts(ClientSubLevel main, UUID shipId, Map<UUID, UUID> shipOfSubLevel) {
        Set<ClientSubLevel> parts = new LinkedHashSet<>();
        ArrayDeque<ClientSubLevel> open = new ArrayDeque<>();
        parts.add(main);
        open.add(main);
        while (!open.isEmpty() && parts.size() < MAX_PARTS) {
            for (BlockEntitySubLevelActor actor : open.poll().getPlot().getBlockEntityActors()) {
                Iterable<SubLevel> connections = actor.sable$getConnectionDependencies();
                if (connections == null) continue;
                for (SubLevel connection : connections) {
                    if (!(connection instanceof ClientSubLevel part) || part.isRemoved()) continue;
                    UUID owner = shipOfSubLevel.get(part.getUniqueId());
                    if (owner != null && !owner.equals(shipId) && part != main) continue;
                    if (parts.add(part)) open.add(part);
                }
            }
        }
        return new ArrayList<>(parts);
    }
}
