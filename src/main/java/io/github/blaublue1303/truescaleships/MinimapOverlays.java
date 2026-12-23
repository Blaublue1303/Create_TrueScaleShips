package io.github.blaublue1303.truescaleships;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.display.Context;
import journeymap.api.v2.client.display.MarkerOverlay;
import journeymap.api.v2.client.display.Overlay;
import journeymap.api.v2.client.display.PolygonOverlay;
import journeymap.api.v2.client.model.MapImage;
import journeymap.api.v2.client.model.MapPolygon;
import journeymap.api.v2.client.model.ShapeProperties;
import journeymap.api.v2.client.model.TextProperties;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Minimap version: JourneyMap offers no drawing event there, so ships are coloured outlines in block coordinates. */
final class MinimapOverlays {
    private static final class Entry {
        final List<Overlay> overlays = new ArrayList<>();
        List<int[]> outlines = List.of();
        ResourceKey<Level> dimension;
        String name;
        List<Integer> colors = List.of();
        String style = "";
    }

    private static final Map<UUID, Entry> ENTRIES = new HashMap<>();
    private static IClientAPI api;
    private static boolean failed;

    private MinimapOverlays() {}

    static void setApi(IClientAPI value) { api = value; }

    /** For the in-game self test: number of overlays currently shown. */
    static int shownOverlays() {
        int count = 0;
        for (Entry entry : ENTRIES.values()) count += entry.overlays.size();
        return count;
    }

    static boolean failed() { return failed; }

    static void removeAll() {
        if (api != null) {
            for (Entry entry : ENTRIES.values()) entry.overlays.forEach(api::remove);
        }
        ENTRIES.clear();
    }

    static void update(Collection<TrackedShip> ships) {
        if (api == null || failed || !TrueScaleShips.active()) return;
        try {
            Set<UUID> present = new HashSet<>();
            if (Minecraft.getInstance().level != null && FullscreenRenderer.showOnMinimap()) {
                for (TrackedShip ship : ships) {
                    present.add(ship.id);
                    update(ship, ENTRIES.computeIfAbsent(ship.id, id -> new Entry()));
                }
            }
            for (Iterator<Map.Entry<UUID, Entry>> it = ENTRIES.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<UUID, Entry> entry = it.next();
                if (present.contains(entry.getKey())) continue;
                entry.getValue().overlays.forEach(api::remove);
                it.remove();
            }
        } catch (Exception exception) {
            failed = true;
            try {
                removeAll();
            } catch (Exception ignored) {
                // nothing more to do
            }
            TrueScaleShips.LOGGER.warn("JourneyMap rejected a ship outline, minimap outlines are off for this session", exception);
        }
    }

    private static void update(TrackedShip ship, Entry entry) throws Exception {
        TrackedShip.View view = ship.view(false).enlarged(TrueScaleConfig.get(TrueScaleConfig.SIZE_SCALE));
        List<int[]> outlines = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        for (TrackedShip.DrawPart part : view.parts()) {
            for (double[] outline : part.shape().minimapOutlines()) {
                double[] world = new double[outline.length];
                for (int i = 0; i < outline.length; i += 2) {
                    world[i] = Geo.mapX(part.world(), outline[i], outline[i + 1]);
                    world[i + 1] = Geo.mapZ(part.world(), outline[i], outline[i + 1]);
                }
                outlines.add(Geo.blockPolygon(world));
                colors.add(part.shape().averageRgb);
            }
        }
        boolean unknown = outlines.isEmpty();
        if (unknown) {
            outlines.add(new int[] {(int) Math.floor(view.x()), (int) Math.floor(view.z())});
            colors.add(-1);
        }
        TrueScaleConfig.NameMode nameMode = FullscreenRenderer.nameMode();
        String name = nameMode == TrueScaleConfig.NameMode.HOVER ? "" : ship.marker().shipName();
        float nameScale = (float) TrueScaleConfig.get(TrueScaleConfig.NAME_SCALE);
        float strokeWidth = (float) TrueScaleConfig.get(TrueScaleConfig.OUTLINE_WIDTH);
        int strokeColor = TrueScaleConfig.rgb(TrueScaleConfig.OUTLINE_COLOR, 0x1A1A1A);
        String style = nameMode + "/" + nameScale + "/" + strokeWidth + "/" + strokeColor;
        ResourceKey<Level> dimension = ship.marker().dimension();
        boolean rebuild = !dimension.equals(entry.dimension) || !name.equals(entry.name) || !colors.equals(entry.colors)
                || !style.equals(entry.style);
        if (rebuild) {
            entry.overlays.forEach(api::remove);
            entry.overlays.clear();
        }
        for (int i = 0; i < outlines.size(); i++) {
            int[] points = outlines.get(i);
            if (!rebuild && Arrays.equals(points, entry.outlines.get(i))) continue;
            Overlay overlay;
            if (unknown) {
                BlockPos pos = new BlockPos(points[0], 64, points[1]);
                if (rebuild) {
                    overlay = new MarkerOverlay(TrueScaleShips.ID, pos,
                            new MapImage(FullscreenRenderer.icon(ship.marker()), 56, 56).setDisplayWidth(14).setDisplayHeight(14).centerAnchors());
                } else {
                    overlay = ((MarkerOverlay) entry.overlays.get(i)).setPoint(pos);
                }
            } else {
                List<BlockPos> blocks = new ArrayList<>();
                for (int p = 0; p < points.length; p += 2) blocks.add(new BlockPos(points[p], 64, points[p + 1]));
                MapPolygon polygon = new MapPolygon(blocks);
                if (rebuild) {
                    overlay = new PolygonOverlay(TrueScaleShips.ID, dimension, new ShapeProperties()
                            .setFillColor(colors.get(i)).setFillOpacity(0.85f)
                            .setStrokeColor(strokeColor).setStrokeOpacity(strokeWidth > 0 ? 0.95f : 0f)
                            .setStrokeWidth(Math.max(strokeWidth, 0.01f)), polygon);
                } else {
                    overlay = ((PolygonOverlay) entry.overlays.get(i)).setOuterArea(polygon);
                }
            }
            if (rebuild) {
                overlay.setDimension(dimension).setOverlayGroupName("Automated Logistics").setDisplayOrder(10_000).setActiveUIs(Context.UI.Minimap);
                if (i == 0 && !name.isBlank()) {
                    overlay.setLabel(name).setTextProperties(new TextProperties().setColor(0xF4D78A).setBackgroundColor(0)
                            .setBackgroundOpacity(0.5f).setFontShadow(false).setScale(nameScale)
                            .setOffsetY(nameMode == TrueScaleConfig.NameMode.INSIDE ? 0 : -12).setActiveUIs(Context.UI.Minimap));
                }
                entry.overlays.add(overlay);
            }
            overlay.flagForRerender();
            api.show(overlay);
        }
        entry.outlines = outlines;
        entry.colors = colors;
        entry.name = name;
        entry.style = style;
        entry.dimension = dimension;
    }
}
