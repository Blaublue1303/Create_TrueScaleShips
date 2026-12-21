package io.github.blaublue1303.truescaleships;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

/** Remembered look of a whole vehicle, relative to its transponder and its own yaw. */
public record Snapshot(List<Part> parts) {
    public record Part(ShipShape shape, double[] local) {}

    public int hash() {
        int h = parts.size();
        for (Part part : parts) h = h * 31 + part.shape.hash;
        return h;
    }

    /** {minX, minZ, maxX, maxZ} in the vehicle's own frame. */
    public double[] bounds() {
        double[] box = null;
        for (Part part : parts) box = Geo.bounds(part.local, part.shape.width, part.shape.height, box);
        return box;
    }

    public record Stored(Snapshot snapshot, double yaw, double axisCos, double axisSin) {}

    private static Path file(UUID id) {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("truescale_ships").resolve(id + ".nbt");
    }

    /** Removes remembered shapes that were not written for 90 days (ships that no longer exist). */
    public static void cleanOld() {
        Path dir = Minecraft.getInstance().gameDirectory.toPath().resolve("truescale_ships");
        Util.ioPool().execute(() -> {
            synchronized (Snapshot.class) {
                if (!Files.isDirectory(dir)) return;
                long limit = System.currentTimeMillis() - 90L * 24 * 3600 * 1000;
                try (var files = Files.list(dir)) {
                    files.filter(p -> p.getFileName().toString().endsWith(".nbt")).forEach(p -> {
                        try {
                            if (Files.getLastModifiedTime(p).toMillis() < limit) Files.deleteIfExists(p);
                        } catch (IOException ignored) {
                        }
                    });
                } catch (IOException ignored) {
                }
            }
        });
    }

    public static void save(UUID id, Stored stored) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("version", 1);
        tag.putDouble("yaw", stored.yaw);
        tag.putDouble("axisCos", stored.axisCos);
        tag.putDouble("axisSin", stored.axisSin);
        ListTag list = new ListTag();
        for (Part part : stored.snapshot.parts) {
            CompoundTag p = new CompoundTag();
            p.putInt("w", part.shape.width);
            p.putInt("h", part.shape.height);
            p.putInt("step", part.shape.step);
            p.putIntArray("pixels", part.shape.pixels);
            for (int i = 0; i < 6; i++) p.putDouble("a" + i, part.local[i]);
            list.add(p);
        }
        tag.put("parts", list);
        Path file = file(id);
        Util.ioPool().execute(() -> {
            synchronized (Snapshot.class) {
                try {
                    Files.createDirectories(file.getParent());
                    Path temp = file.resolveSibling(file.getFileName() + ".tmp");
                    NbtIo.writeCompressed(tag, temp);
                    Files.move(temp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException exception) {
                    try {
                        Files.deleteIfExists(file.resolveSibling(file.getFileName() + ".tmp"));
                    } catch (IOException ignored) {
                    }
                    TrueScaleShips.LOGGER.warn("Could not save the map shape of ship {}", id, exception);
                }
            }
        });
    }

    /** Reads in the background; the callback runs on the client thread and only if something was found. */
    public static void load(UUID id, java.util.function.Consumer<Stored> callback) {
        Path file = file(id);
        Util.ioPool().execute(() -> {
            Stored stored;
            synchronized (Snapshot.class) {
                if (!Files.isRegularFile(file)) return;
                try {
                    stored = parse(NbtIo.readCompressed(file, NbtAccounter.create(64L << 20)));
                } catch (IOException | RuntimeException exception) {
                    TrueScaleShips.LOGGER.warn("Could not read the map shape of ship {}", id, exception);
                    return;
                }
            }
            if (stored != null) Minecraft.getInstance().execute(() -> callback.accept(stored));
        });
    }

    private static Stored parse(CompoundTag tag) {
        List<Part> parts = new ArrayList<>();
        for (Tag entry : tag.getList("parts", Tag.TAG_COMPOUND)) {
            CompoundTag p = (CompoundTag) entry;
            int w = p.getInt("w"), h = p.getInt("h");
            int[] pixels = p.getIntArray("pixels");
            if (w <= 0 || h <= 0 || pixels.length != w * h) continue;
            double[] local = new double[6];
            for (int i = 0; i < 6; i++) local[i] = p.getDouble("a" + i);
            parts.add(new Part(new ShipShape(w, h, Math.max(1, p.getInt("step")), pixels), local));
        }
        return parts.isEmpty() ? null
                : new Stored(new Snapshot(List.copyOf(parts)), tag.getDouble("yaw"), tag.getDouble("axisCos"), tag.getDouble("axisSin"));
    }
}
