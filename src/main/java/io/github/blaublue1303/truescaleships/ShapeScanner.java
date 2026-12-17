package io.github.blaublue1303.truescaleships;

import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.MapColor;

/** Scans loaded ships from above, spread over many ticks so that huge builds do not cause a lag spike. */
public final class ShapeScanner {
    private static final int MAX_PIXELS_PER_SIDE = 1024;
    private static final int READS_PER_TICK = 40_000;
    private static final long RESCAN_MS = 60_000;
    private static final int GLASS = 0xB0E8D8C8;

    /** Plot-space block bounds the shape was scanned with, both ends inclusive. */
    public record Scan(ShipShape shape, int minX, int minY, int minZ, int maxX, int maxY, int maxZ, long time) {
        boolean matches(BoundingBox3ic b) {
            return b.minX() == minX && b.minY() == minY && b.minZ() == minZ
                    && b.maxX() == maxX && b.maxY() == maxY && b.maxZ() == maxZ;
        }
    }

    private final Map<UUID, Scan> scans = new HashMap<>();
    private final ArrayDeque<ClientSubLevel> queue = new ArrayDeque<>();
    private Job job;

    public Scan get(ClientSubLevel subLevel) { return scans.get(subLevel.getUniqueId()); }

    public void clear() {
        scans.clear();
        queue.clear();
        job = null;
    }

    public void retain(java.util.Set<UUID> loaded) { scans.keySet().retainAll(loaded); }

    public void request(ClientSubLevel subLevel) {
        if (!subLevel.isFinalized() || queue.contains(subLevel) || job != null && job.subLevel == subLevel) return;
        BoundingBox3ic bounds = subLevel.getPlot().getBoundingBox();
        if (bounds.maxX() < bounds.minX() || bounds.maxZ() < bounds.minZ()) return;
        Scan old = get(subLevel);
        if (old == null || !old.matches(bounds) || System.currentTimeMillis() - old.time > RESCAN_MS) queue.add(subLevel);
    }

    public void tick() {
        int budget = READS_PER_TICK;
        while (budget > 0) {
            if (job == null) {
                ClientSubLevel next = queue.poll();
                if (next == null) return;
                if (next.isRemoved()) continue;
                job = new Job(next);
            }
            if (job.subLevel.isRemoved()) {
                job = null;
                continue;
            }
            budget = job.run(budget);
            if (job.done()) {
                Scan scan = job.finish(get(job.subLevel));
                scans.put(job.subLevel.getUniqueId(), scan);
                job = null;
            }
        }
    }

    private static final class Job {
        final ClientSubLevel subLevel;
        final Long2ObjectOpenHashMap<LevelChunk> chunks = new Long2ObjectOpenHashMap<>();
        final int minX, minY, minZ, maxX, maxY, maxZ, step, width, height;
        final int[] tops;
        final int[] colors;
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int index;

        Job(ClientSubLevel subLevel) {
            this.subLevel = subLevel;
            BoundingBox3ic b = subLevel.getPlot().getBoundingBox();
            minX = b.minX(); minY = b.minY(); minZ = b.minZ();
            maxX = b.maxX(); maxY = b.maxY(); maxZ = b.maxZ();
            int sizeX = maxX - minX + 1, sizeZ = maxZ - minZ + 1;
            step = Math.max(1, (Math.max(sizeX, sizeZ) + MAX_PIXELS_PER_SIDE - 1) / MAX_PIXELS_PER_SIDE);
            width = (sizeX + step - 1) / step;
            height = (sizeZ + step - 1) / step;
            tops = new int[width * height];
            colors = new int[width * height];
            for (PlotChunkHolder holder : subLevel.getPlot().getLoadedChunks()) {
                LevelChunk chunk = holder.getChunk();
                if (chunk != null) chunks.put(chunk.getPos().toLong(), chunk);
            }
        }

        boolean done() { return index >= colors.length; }

        int run(int budget) {
            while (budget > 0 && !done()) {
                budget -= scanColumn(index);
                index++;
            }
            return budget;
        }

        /** Stores the packed map colour id + 1 of the topmost visible block, or -1 for glass-like blocks. */
        private int scanColumn(int i) {
            int x = Math.min(maxX, minX + i % width * step);
            int z = Math.min(maxZ, minZ + i / width * step);
            int reads = 1;
            LevelChunk chunk = chunks.get(ChunkPos.asLong(x >> 4, z >> 4));
            if (chunk == null) return reads;
            for (int y = maxY; y >= minY; y--) {
                if (chunk.isOutsideBuildHeight(y)) continue;
                LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
                if (section.hasOnlyAir()) {
                    y = SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(y));
                    continue;
                }
                reads++;
                BlockState state = section.getBlockState(x & 15, y & 15, z & 15);
                if (state.isAir()) continue;
                MapColor color = state.getMapColor(subLevel.getLevel(), pos.set(x, y, z));
                if (color == MapColor.NONE) {
                    if (colors[i] == 0) {
                        colors[i] = -1;
                        tops[i] = y;
                    }
                    continue;
                }
                colors[i] = color.id + 1;
                tops[i] = y;
                break;
            }
            return reads;
        }

        Scan finish(Scan old) {
            int[] pixels = new int[colors.length];
            for (int i = 0; i < pixels.length; i++) {
                if (colors[i] == 0) continue;
                if (colors[i] < 0) {
                    pixels[i] = GLASS;
                    continue;
                }
                // Same idea as vanilla maps: compare with the block to the north to get relief shading.
                int north = i - width;
                MapColor.Brightness light = MapColor.Brightness.NORMAL;
                if (north >= 0 && colors[north] != 0) {
                    if (tops[i] > tops[north]) light = MapColor.Brightness.HIGH;
                    else if (tops[i] < tops[north]) light = MapColor.Brightness.LOW;
                }
                pixels[i] = MapColor.byId(colors[i] - 1).calculateRGBColor(light);
            }
            darkenEdges(pixels);
            ShipShape shape = new ShipShape(width, height, step, pixels);
            if (old != null && old.shape.hash == shape.hash) shape = old.shape;
            return new Scan(shape, minX, minY, minZ, maxX, maxY, maxZ, System.currentTimeMillis());
        }

        /** Darker rim inside the hull: the ship stands out from the terrain without getting bigger. */
        private void darkenEdges(int[] pixels) {
            if (width < 5 || height < 5) return;
            for (int i = 0; i < pixels.length; i++) {
                if (colors[i] == 0) continue;
                int x = i % width, z = i / width;
                boolean edge = x == 0 || z == 0 || x == width - 1 || z == height - 1
                        || colors[i - 1] == 0 || colors[i + 1] == 0 || colors[i - width] == 0 || colors[i + width] == 0;
                if (!edge) continue;
                int c = pixels[i];
                pixels[i] = 0xFF000000 | (c >> 16 & 255) * 5 / 10 << 16 | (c >> 8 & 255) * 5 / 10 << 8 | (c & 255) * 5 / 10;
            }
        }
    }
}
