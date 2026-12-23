package io.github.blaublue1303.truescaleships;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Outline tracing, clipping to the minimap, and speed; plain math without the game. */
class OutlinesTest {
    private static final double EPS = 1e-9;

    private static int[] picture(String... rows) {
        int[] pixels = new int[rows.length * rows[0].length()];
        for (int i = 0; i < pixels.length; i++) pixels[i] = rows[i / rows[0].length()].charAt(i % rows[0].length()) == '#' ? 1 : 0;
        return pixels;
    }

    @Test
    void catamaranKeepsTheGapBetweenItsHulls() {
        List<double[]> loops = Outlines.trace(picture("######", "..##..", "######"), 6, 3);
        assertEquals(1, loops.size());
        assertEquals(14, Outlines.area(loops.get(0)), EPS);
        assertEquals(12, loops.get(0).length / 2);
    }

    @Test
    void holesAreIgnoredAndPiecesSeparated() {
        List<double[]> ring = Outlines.trace(picture("###", "#.#", "###"), 3, 3);
        assertEquals(1, ring.size());
        assertEquals(9, Outlines.area(ring.get(0)), EPS);
        assertEquals(4, ring.get(0).length / 2);

        List<double[]> two = Outlines.trace(picture("##..", "##..", "...#"), 4, 3);
        assertEquals(2, two.size());
        assertEquals(4, Outlines.area(two.get(0)), EPS);
        assertEquals(1, Outlines.area(two.get(1)), EPS);

        // pixels that only touch at a corner stay two separate squares, without a crossing outline
        List<double[]> corner = Outlines.trace(picture("#.", ".#"), 2, 2);
        assertEquals(2, corner.size());
        assertEquals(1, Outlines.area(corner.get(0)), EPS);
        assertTrue(Outlines.trace(new int[12], 4, 3).isEmpty());
    }

    @Test
    void everyPictureIsCoveredExactly() {
        Random random = new Random(5);
        for (int round = 0; round < 300; round++) {
            int w = 1 + random.nextInt(12), h = 1 + random.nextInt(12);
            int[] pixels = new int[w * h];
            for (int i = 0; i < pixels.length; i++) pixels[i] = random.nextInt(3);
            List<double[]> loops = Outlines.trace(pixels, w, h);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int inside = 0;
                    for (double[] loop : loops) if (inside(loop, x + 0.5, y + 0.5)) inside++;
                    if (pixels[y * w + x] != 0) assertEquals(1, inside, "ship pixel inside one outline");
                }
            }
        }
    }

    private static boolean inside(double[] poly, double x, double y) {
        boolean in = false;
        for (int i = 0, j = poly.length - 2; i < poly.length; j = i, i += 2) {
            if (poly[i + 1] > y != poly[j + 1] > y && x < (poly[j] - poly[i]) * (y - poly[i + 1]) / (poly[j + 1] - poly[i + 1]) + poly[i]) in = !in;
        }
        return in;
    }

    @Test
    void simplifiedOutlineStaysClose() {
        // a round balloon, 101 pixels wide: hundreds of corners
        int size = 101;
        int[] pixels = new int[size * size];
        for (int i = 0; i < pixels.length; i++) pixels[i] = Math.hypot(i % size - 50, i / size - 50) <= 50 ? 1 : 0;
        double[] exact = Outlines.trace(pixels, size, size).get(0);
        double[] simple = Outlines.simplify(exact, 48);
        assertTrue(exact.length / 2 > 100);
        assertTrue(simple.length / 2 <= 48 && simple.length / 2 >= 8, "corners: " + simple.length / 2);
        assertEquals(1, Outlines.area(simple) / Outlines.area(exact), 0.05);
        double[] square = {0, 0, 9, 0, 9, 4, 0, 4};
        assertArrayEquals(square, Outlines.simplify(square, 48));
    }

    @Test
    void thinDiagonalShipDoesNotCollapse() {
        int size = 200;
        int[] pixels = new int[size * size];
        for (int i = 0; i < size; i++) {
            pixels[i * size + i] = 1;
            if (i + 1 < size) pixels[i * size + i + 1] = 1;
        }
        double[] simple = Outlines.simplify(Outlines.trace(pixels, size, size).get(0), 48);
        assertTrue(simple.length >= 6 && simple.length / 2 <= 48);
        assertTrue(Outlines.area(simple) > 50, "area " + Outlines.area(simple));
    }

    @Test
    void clippingToTheMinimap() {
        double[] square = Geo.window(0, 0, 10, 10, false);
        assertArrayEquals(new double[] {5, -5, 10, -5, 10, 5, 5, 5}, sorted(Geo.clip(new double[] {5, -5, 5, 5, 20, 5, 20, -5}, square)), EPS);
        assertEquals(0, Geo.clip(new double[] {11, 0, 12, 0, 12, 1}, square).length);
        double[] within = {-1, -1, -1, 1, 1, 1, 1, -1};
        assertArrayEquals(within, Geo.clip(within, Geo.window(0, 0, 10, 10, true)), EPS);
        double round = Outlines.area(Geo.clip(new double[] {-50, -50, -50, 50, 50, 50, 50, -50}, Geo.window(3, 4, 10, 10, true)));
        assertEquals(Math.PI * 100, round, 3);
        assertArrayEquals(new double[] {3, 4}, Geo.unmap(new double[] {10, 20, 0, 2, -2, 0}, 10 - 8, 20 + 6), EPS);
    }

    /** The same polygon, clockwise from its top left corner. */
    private static double[] sorted(double[] poly) {
        int n = poly.length / 2, start = 0;
        double signed = 0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            signed += poly[2 * i] * poly[2 * j + 1] - poly[2 * j] * poly[2 * i + 1];
            if (poly[2 * i] + poly[2 * i + 1] < poly[2 * start] + poly[2 * start + 1]) start = i;
        }
        double[] out = new double[poly.length];
        for (int i = 0; i < n; i++) {
            int from = Math.floorMod(signed >= 0 ? start + i : start - i, n);
            out[2 * i] = poly[2 * from];
            out[2 * i + 1] = poly[2 * from + 1];
        }
        return out;
    }

    @Test
    void speedAndDirection() {
        Motion motion = new Motion();
        for (int i = 0; i <= 20; i++) motion.sample(100 + i * 5, 50 - i * 5, 1000 + i * 500L);
        assertEquals(Math.hypot(10, 10), motion.speed(), 0.01);
        assertEquals(1, Geo.compass(motion.heading()), "north-east");
        for (int i = 1; i <= 20; i++) motion.sample(200, -50, 11000 + i * 500L);
        assertEquals(0, motion.speed());
        motion.sample(9000, 9000, 21500);
        assertEquals(0, motion.speed(), "a teleport is not a speed");
        assertEquals(2, Geo.compass(0), "east");
        assertEquals(4, Geo.compass(Math.PI / 2), "south");
        assertEquals(6, Geo.compass(-Math.PI), "west");
        assertEquals(0, Geo.compass(-Math.PI / 2), "north");
    }
}
