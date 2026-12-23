package io.github.blaublue1303.truescaleships;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Traces the real outline of a pixel picture (no Minecraft classes). Holes inside a ship are ignored. */
final class Outlines {
    private Outlines() {}

    /**
     * Closed outer outlines, one per group of pixels that touch at an edge, biggest group first. Each is a flat
     * {x0, y0, x1, y1, ...} list of corners in pixel coordinates, with straight runs merged.
     */
    static List<double[]> trace(int[] pixels, int width, int height) {
        // Grid with a border of one empty cell: 0 = hole, 1 = filled, 2 = outside.
        int w = width + 2, h = height + 2;
        byte[] cells = new byte[w * h];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (pixels[y * width + x] != 0) cells[(y + 1) * w + x + 1] = 1;
            }
        }
        floodOutside(cells, w, h);
        // Directed edges with the ship on their right hand side (y grows downwards), stored at their start corner.
        // Bits: 1 = +x, 2 = +y, 4 = -x, 8 = -y.
        byte[] edges = new byte[w * h];
        for (int y = 1; y < h - 1; y++) {
            for (int x = 1; x < w - 1; x++) {
                int i = y * w + x;
                if (cells[i] != 1) continue;
                if (cells[i - w] == 2) edges[i] |= 1;
                if (cells[i + 1] == 2) edges[i + 1] |= 2;
                if (cells[i + w] == 2) edges[i + w + 1] |= 4;
                if (cells[i - 1] == 2) edges[i + w] |= 8;
            }
        }
        List<double[]> loops = new ArrayList<>();
        for (int i = 0; i < edges.length; i++) {
            while (edges[i] != 0) loops.add(follow(edges, i, w));
        }
        loops.sort((a, b) -> Double.compare(area(b), area(a)));
        return loops;
    }

    private static void floodOutside(byte[] cells, int w, int h) {
        int[] stack = new int[256];
        int size = 0;
        stack[size++] = 0;
        cells[0] = 2;
        while (size > 0) {
            int i = stack[--size];
            int x = i % w, y = i / w;
            if (size + 4 > stack.length) stack = Arrays.copyOf(stack, stack.length * 2);
            if (x > 0 && cells[i - 1] == 0) { cells[i - 1] = 2; stack[size++] = i - 1; }
            if (x < w - 1 && cells[i + 1] == 0) { cells[i + 1] = 2; stack[size++] = i + 1; }
            if (y > 0 && cells[i - w] == 0) { cells[i - w] = 2; stack[size++] = i - w; }
            if (y < h - 1 && cells[i + w] == 0) { cells[i + w] = 2; stack[size++] = i + w; }
        }
    }

    private static double[] follow(byte[] edges, int start, int w) {
        double[] out = new double[16];
        int n = 0;
        int at = start, direction = Integer.numberOfTrailingZeros(edges[start]), previous = -1;
        do {
            edges[at] &= (byte) ~(1 << direction);
            if (direction != previous) {
                if (n + 2 > out.length) out = Arrays.copyOf(out, out.length * 2);
                out[n++] = at % w - 1;
                out[n++] = at / w - 1;
            }
            previous = direction;
            at += switch (direction) {
                case 0 -> 1;
                case 1 -> w;
                case 2 -> -1;
                default -> -w;
            };
            if (at == start) break;
            // Turning right first keeps pixels that only touch at a corner in separate outlines.
            for (int turn : new int[] {1, 0, 3}) {
                int next = direction + turn & 3;
                if ((edges[at] & 1 << next) != 0) {
                    direction = next;
                    break;
                }
            }
        } while (true);
        return Arrays.copyOf(out, n);
    }

    static double area(double[] poly) {
        double sum = 0;
        int n = poly.length / 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            sum += poly[2 * i] * poly[2 * j + 1] - poly[2 * j] * poly[2 * i + 1];
        }
        return Math.abs(sum) / 2;
    }

    /** The same closed outline with at most maxPoints corners; no dropped corner is further away than needed for that. */
    static double[] simplify(double[] poly, int maxPoints) {
        double tolerance = 0.75;
        double[] result = poly;
        while (result.length / 2 > maxPoints) {
            result = simplify(poly, tolerance);
            tolerance *= 1.5;
        }
        return result;
    }

    /** Douglas-Peucker for a closed line, split at the first corner and the corner furthest away from it. */
    static double[] simplify(double[] poly, double tolerance) {
        int n = poly.length / 2;
        if (n < 5) return poly;
        int far = 0;
        double best = -1;
        for (int i = 1; i < n; i++) {
            double d = Math.hypot(poly[2 * i] - poly[0], poly[2 * i + 1] - poly[1]);
            if (d > best) {
                best = d;
                far = i;
            }
        }
        boolean[] keep = new boolean[n + 1];
        keep[0] = keep[far] = true;
        // explicit stack: outlines of huge ships are too long for recursion
        List<int[]> open = new ArrayList<>(List.of(new int[] {0, far}, new int[] {far, n}));
        while (!open.isEmpty()) {
            int[] range = open.remove(open.size() - 1);
            int a = range[0], b = range[1], split = -1;
            double max = tolerance;
            for (int i = a + 1; i < b; i++) {
                double d = Geo.distanceToSegment(poly[2 * i], poly[2 * i + 1], poly[2 * a], poly[2 * a + 1], poly[2 * (b % n)], poly[2 * (b % n) + 1]);
                if (d > max) {
                    max = d;
                    split = i;
                }
            }
            if (split < 0) continue;
            keep[split] = true;
            open.add(new int[] {a, split});
            open.add(new int[] {split, b});
        }
        double[] out = new double[n * 2];
        int size = 0;
        for (int i = 0; i < n; i++) {
            if (!keep[i]) continue;
            out[size++] = poly[2 * i];
            out[size++] = poly[2 * i + 1];
        }
        // A thin ship can collapse to a line; then the exact outline is the better answer.
        return size < 6 ? poly.length / 2 <= 64 ? poly : hullOf(poly) : Arrays.copyOf(out, size);
    }

    private static double[] hullOf(double[] poly) {
        List<double[]> points = new ArrayList<>();
        for (int i = 0; i < poly.length; i += 2) points.add(new double[] {poly[i], poly[i + 1]});
        return Geo.hull(points);
    }
}
