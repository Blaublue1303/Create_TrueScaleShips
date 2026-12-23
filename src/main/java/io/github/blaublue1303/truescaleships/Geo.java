package io.github.blaublue1303.truescaleships;

import java.util.ArrayList;
import java.util.List;

/** Pure 2D math (no Minecraft classes), x = east, z = south. Affine = {ox, oz, ux, uz, vx, vz}. */
public final class Geo {
    private Geo() {}

    public static double mapX(double[] a, double u, double v) { return a[0] + a[2] * u + a[4] * v; }
    public static double mapZ(double[] a, double u, double v) { return a[1] + a[3] * u + a[5] * v; }

    /** World affine -> frame whose origin is (px, pz) and whose x axis points along yaw. */
    public static double[] toLocal(double[] a, double px, double pz, double yaw) {
        return rotate(new double[] {a[0] - px, a[1] - pz, a[2], a[3], a[4], a[5]}, -yaw);
    }

    public static double[] toWorld(double[] a, double px, double pz, double yaw) {
        double[] r = rotate(a, yaw);
        r[0] += px;
        r[1] += pz;
        return r;
    }

    private static double[] rotate(double[] a, double angle) {
        double c = Math.cos(angle), s = Math.sin(angle);
        double[] r = new double[6];
        for (int i = 0; i < 6; i += 2) {
            r[i] = c * a[i] - s * a[i + 1];
            r[i + 1] = s * a[i] + c * a[i + 1];
        }
        return r;
    }

    public static double wrap(double angle) {
        double a = angle % (2 * Math.PI);
        if (a > Math.PI) a -= 2 * Math.PI;
        if (a < -Math.PI) a += 2 * Math.PI;
        return a;
    }

    public static double lerpAngle(double from, double to, double t) { return from + wrap(to - from) * t; }

    /** Yaw for a travel direction; axisOffset is only known modulo 180 degrees, so stay close to the old yaw. */
    public static double yawForTravel(double travel, double axisOffset, double previousYaw) {
        double a = wrap(travel + axisOffset);
        double b = wrap(a + Math.PI);
        return Math.abs(wrap(a - previousYaw)) <= Math.abs(wrap(b - previousYaw)) ? a : b;
    }

    /** Axis-aligned bounds {minX, minZ, maxX, maxZ} of a w*h image under the affine, merged into box (may be null). */
    public static double[] bounds(double[] a, double w, double h, double[] box) {
        double[] r = box != null ? box : new double[] {1e300, 1e300, -1e300, -1e300};
        for (int i = 0; i < 4; i++) {
            double u = (i & 1) == 0 ? 0 : w, v = (i & 2) == 0 ? 0 : h;
            double x = mapX(a, u, v), z = mapZ(a, u, v);
            r[0] = Math.min(r[0], x);
            r[1] = Math.min(r[1], z);
            r[2] = Math.max(r[2], x);
            r[3] = Math.max(r[3], z);
        }
        return r;
    }

    /** The image point {u, v} that the affine puts at (x, z), or null if the image is squashed to a line. */
    public static double[] unmap(double[] a, double x, double z) {
        double det = a[2] * a[5] - a[4] * a[3];
        if (Math.abs(det) < 1e-9) return null;
        double dx = x - a[0], dz = z - a[1];
        return new double[] {(dx * a[5] - dz * a[4]) / det, (dz * a[2] - dx * a[3]) / det};
    }

    /** True if the world point is on the w*h image drawn with the affine. */
    public static boolean contains(double[] a, double w, double h, double x, double z) {
        double[] uv = unmap(a, x, z);
        return uv != null && uv[0] >= 0 && uv[1] >= 0 && uv[0] <= w && uv[1] <= h;
    }

    /** Outline of a minimap as a convex polygon: a rectangle, or 32 corners for a round one. */
    public static double[] window(double cx, double cy, double halfWidth, double halfHeight, boolean circle) {
        if (!circle) {
            return new double[] {cx - halfWidth, cy - halfHeight, cx + halfWidth, cy - halfHeight, cx + halfWidth, cy + halfHeight,
                    cx - halfWidth, cy + halfHeight};
        }
        double[] out = new double[64];
        for (int i = 0; i < 32; i++) {
            out[2 * i] = cx + halfWidth * Math.cos(i * Math.PI / 16);
            out[2 * i + 1] = cy + halfWidth * Math.sin(i * Math.PI / 16);
        }
        return out;
    }

    /** The part of a convex polygon inside a convex window whose corners run clockwise on screen (see window()). */
    public static double[] clip(double[] poly, double[] window) {
        double[] current = poly;
        for (int e = 0; e < window.length && current.length > 0; e += 2) {
            double ax = window[e], ay = window[e + 1], bx = window[(e + 2) % window.length], by = window[(e + 3) % window.length];
            double[] next = new double[current.length * 2 + 4];
            int n = 0;
            for (int i = 0; i < current.length; i += 2) {
                double px = current[i], py = current[i + 1];
                double qx = current[(i + 2) % current.length], qy = current[(i + 3) % current.length];
                double p = (bx - ax) * (py - ay) - (by - ay) * (px - ax), q = (bx - ax) * (qy - ay) - (by - ay) * (qx - ax);
                if (p >= 0) {
                    next[n++] = px;
                    next[n++] = py;
                }
                if (p >= 0 != q >= 0) {
                    double t = p / (p - q);
                    next[n++] = px + (qx - px) * t;
                    next[n++] = py + (qy - py) * t;
                }
            }
            current = java.util.Arrays.copyOf(next, n);
        }
        return current;
    }

    /** Compass direction of a map angle (0 = east, 90 degrees = south): 0 = north, 1 = north-east, ... 7 = north-west. */
    public static int compass(double angle) { return Math.floorMod((int) Math.round(angle / (Math.PI / 4)) + 2, 8); }

    /** Convex hull, flat {x0, z0, x1, z1, ...}. */
    public static double[] hull(List<double[]> input) {
        List<double[]> pts = new ArrayList<>(input);
        pts.sort((p, q) -> p[0] != q[0] ? Double.compare(p[0], q[0]) : Double.compare(p[1], q[1]));
        int n = pts.size();
        if (n < 3) return new double[0];
        double[][] hull = new double[2 * n][];
        int k = 0;
        for (int i = 0; i < n; i++) {
            while (k >= 2 && cross(hull[k - 2], hull[k - 1], pts.get(i)) <= 0) k--;
            hull[k++] = pts.get(i);
        }
        for (int i = n - 2, t = k + 1; i >= 0; i--) {
            while (k >= t && cross(hull[k - 2], hull[k - 1], pts.get(i)) <= 0) k--;
            hull[k++] = pts.get(i);
        }
        double[] out = new double[Math.max(0, k - 1) * 2];
        for (int i = 0; i < k - 1; i++) {
            out[2 * i] = hull[i][0];
            out[2 * i + 1] = hull[i][1];
        }
        return out;
    }

    private static double cross(double[] o, double[] a, double[] b) {
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]);
    }

    /**
     * Rounds a polygon to whole blocks, drops duplicates, orders it counter-clockwise as seen on a north-up map and
     * starts at the south-west corner (what JourneyMap expects). Degenerate polygons become a 2x2 square.
     */
    public static int[] blockPolygon(double[] poly) {
        List<int[]> pts = new ArrayList<>();
        double cx = 0, cz = 0;
        int n = poly.length / 2;
        for (int i = 0; i < n; i++) {
            cx += poly[2 * i] / n;
            cz += poly[2 * i + 1] / n;
            int[] p = {(int) Math.round(poly[2 * i]), (int) Math.round(poly[2 * i + 1])};
            if (pts.isEmpty() || pts.get(pts.size() - 1)[0] != p[0] || pts.get(pts.size() - 1)[1] != p[1]) pts.add(p);
        }
        while (pts.size() > 1 && pts.get(0)[0] == pts.get(pts.size() - 1)[0] && pts.get(0)[1] == pts.get(pts.size() - 1)[1]) {
            pts.remove(pts.size() - 1);
        }
        long area2 = 0;
        for (int i = 0; i < pts.size(); i++) {
            int[] p = pts.get(i), q = pts.get((i + 1) % pts.size());
            area2 += (long) p[0] * q[1] - (long) q[0] * p[1];
        }
        if (pts.size() < 3 || area2 == 0) {
            int x = (int) Math.floor(cx), z = (int) Math.floor(cz);
            return new int[] {x - 1, z + 1, x + 1, z + 1, x + 1, z - 1, x - 1, z - 1};
        }
        // z grows downwards on the map, so a positive area is clockwise there.
        if (area2 > 0) java.util.Collections.reverse(pts);
        int start = 0;
        for (int i = 1; i < pts.size(); i++) {
            int[] p = pts.get(i), s = pts.get(start);
            if ((long) p[1] - p[0] > (long) s[1] - s[0]) start = i;
        }
        int[] out = new int[pts.size() * 2];
        for (int i = 0; i < pts.size(); i++) {
            int[] p = pts.get((start + i) % pts.size());
            out[2 * i] = p[0];
            out[2 * i + 1] = p[1];
        }
        return out;
    }

    /** The same affine, enlarged by factor k around the world point (cx, cz). */
    public static double[] scaleAbout(double[] a, double cx, double cz, double k) {
        return new double[] {cx + (a[0] - cx) * k, cz + (a[1] - cz) * k, a[2] * k, a[3] * k, a[4] * k, a[5] * k};
    }

    /** Distance from (px, py) to the segment (ax, ay)-(bx, by). */
    public static double distanceToSegment(double px, double py, double ax, double ay, double bx, double by) {
        double dx = bx - ax, dy = by - ay;
        double len2 = dx * dx + dy * dy;
        double t = len2 < 1e-12 ? 0 : Math.clamp(((px - ax) * dx + (py - ay) * dy) / len2, 0.0, 1.0);
        return Math.hypot(px - (ax + t * dx), py - (ay + t * dy));
    }
}
