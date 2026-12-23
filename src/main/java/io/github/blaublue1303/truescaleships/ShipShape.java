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
    private static final int MAX_MINIMAP_PIECES = 4, MAX_MINIMAP_CORNERS = 48;
    private static int nextTexture;

    public final int width;
    public final int height;
    public final int step;
    public final int[] pixels;
    public final int hash;
    public final int averageRgb;
    /** Convex outline in pixel coordinates. */
    public final double[] hull;

    private List<double[]> outlines;
    private List<double[]> minimapOutlines;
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

    /** Real outer outlines in pixel coordinates, one per separate piece, biggest first. */
    List<double[]> outlines() {
        if (outlines == null) outlines = Outlines.trace(pixels, width, height);
        return outlines;
    }

    /** The outlines of the biggest pieces with few corners, for maps that only draw polygons. */
    List<double[]> minimapOutlines() {
        if (minimapOutlines == null) {
            List<double[]> result = new ArrayList<>();
            double biggest = 0;
            for (double[] outline : outlines()) {
                double area = Outlines.area(outline);
                biggest = Math.max(biggest, area);
                if (result.size() == MAX_MINIMAP_PIECES || area < biggest * 0.05) break;
                result.add(Outlines.simplify(outline, MAX_MINIMAP_CORNERS));
            }
            minimapOutlines = List.copyOf(result);
        }
        return minimapOutlines;
    }

    /**
     * Border as one rectangle per straight piece of the outline, {x0, y0, ... x3, y3} in pixel coordinates, reaching
     * ex / ey pixels to all sides. Draw the ship on top, then only the outer half stays visible.
     */
    List<double[]> borderQuads(double ex, double ey) {
        List<double[]> quads = new ArrayList<>();
        for (double[] outline : outlines()) {
            for (int i = 0; i < outline.length; i += 2) {
                double x0 = outline[i], y0 = outline[i + 1];
                double x1 = outline[(i + 2) % outline.length], y1 = outline[(i + 3) % outline.length];
                double left = Math.min(x0, x1) - ex, right = Math.max(x0, x1) + ex, top = Math.min(y0, y1) - ey, bottom = Math.max(y0, y1) + ey;
                quads.add(new double[] {left, top, left, bottom, right, bottom, right, top});
            }
        }
        return quads;
    }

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
