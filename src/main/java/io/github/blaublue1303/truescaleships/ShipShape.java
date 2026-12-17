package io.github.blaublue1303.truescaleships;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/** Top-down picture of one sub-level. One pixel = `step` blocks, colours are ABGR (NativeImage order), 0 = empty. */
public final class ShipShape {
    private static final Set<ShipShape> WITH_TEXTURE = new HashSet<>();
    private static int nextTexture;

    public final int width;
    public final int height;
    public final int step;
    public final int[] pixels;
    public final int hash;
    public final int averageRgb;
    /** Convex outline in pixel coordinates. */
    public final double[] hull;

    private ResourceLocation texture;
    private long lastUsed;

    public ShipShape(int width, int height, int step, int[] pixels) {
        this.width = width;
        this.height = height;
        this.step = step;
        this.pixels = pixels;
        this.hash = 31 * (31 * (31 * width + height) + step) + Arrays.hashCode(pixels);
        long r = 0, g = 0, b = 0, count = 0;
        List<double[]> corners = new ArrayList<>();
        for (int z = 0; z < height; z++) {
            int first = -1, last = -1;
            for (int x = 0; x < width; x++) {
                int c = pixels[z * width + x];
                if (c == 0) continue;
                if (first < 0) first = x;
                last = x;
                r += c & 255;
                g += c >> 8 & 255;
                b += c >> 16 & 255;
                count++;
            }
            if (first >= 0) {
                corners.add(new double[] {first, z});
                corners.add(new double[] {first, z + 1});
                corners.add(new double[] {last + 1, z});
                corners.add(new double[] {last + 1, z + 1});
            }
        }
        this.averageRgb = count == 0 ? 0x888888 : (int) (r / count) << 16 | (int) (g / count) << 8 | (int) (b / count);
        this.hull = Geo.hull(corners);
    }

    public boolean isEmpty() { return hull.length < 6; }

    public ResourceLocation texture() {
        lastUsed = System.currentTimeMillis();
        if (texture == null) {
            NativeImage image = new NativeImage(width, height, false);
            for (int z = 0; z < height; z++) {
                for (int x = 0; x < width; x++) image.setPixelRGBA(x, z, pixels[z * width + x]);
            }
            texture = ResourceLocation.fromNamespaceAndPath(TrueScaleShips.ID, "ship/" + nextTexture++);
            Minecraft.getInstance().getTextureManager().register(texture, new DynamicTexture(image));
            WITH_TEXTURE.add(this);
        }
        return texture;
    }

    /** Frees textures that have not been drawn for a while; they are rebuilt on demand. */
    public static void releaseUnused(long maxAgeMs) {
        long now = System.currentTimeMillis();
        for (Iterator<ShipShape> it = WITH_TEXTURE.iterator(); it.hasNext(); ) {
            ShipShape shape = it.next();
            if (now - shape.lastUsed < maxAgeMs) continue;
            Minecraft.getInstance().getTextureManager().release(shape.texture);
            shape.texture = null;
            it.remove();
        }
    }
}
