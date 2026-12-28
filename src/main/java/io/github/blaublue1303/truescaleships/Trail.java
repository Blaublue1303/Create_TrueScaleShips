package io.github.blaublue1303.truescaleships;

import java.util.ArrayDeque;

/** The way a ship has travelled in the last minutes (no Minecraft classes). */
final class Trail {
    private record Point(double x, double z, long time) {}

    private static final double STEP = 3, JUMP = 256;
    private static final int MAX_POINTS = 4000;

    private final ArrayDeque<Point> points = new ArrayDeque<>();

    void add(double x, double z, long now, long maxAge) {
        while (!points.isEmpty() && (now - points.peekFirst().time > maxAge || points.size() >= MAX_POINTS)) points.removeFirst();
        Point last = points.peekLast();
        if (last != null) {
            double distance = Math.hypot(x - last.x, z - last.z);
            if (distance < STEP) return;
            // a teleport or a corrected position, not a way the ship took
            if (distance > JUMP) points.clear();
        }
        points.addLast(new Point(x, z, now));
    }

    void clear() { points.clear(); }

    int size() { return points.size(); }

    /** x0, z0, x1, z1, ... from the oldest point to where the ship is now; empty if it did not move. */
    double[] line(double x, double z) {
        if (points.isEmpty()) return new double[0];
        double[] line = new double[points.size() * 2 + 2];
        int n = 0;
        for (Point point : points) {
            line[n++] = point.x;
            line[n++] = point.z;
        }
        line[n++] = x;
        line[n] = z;
        return line;
    }
}
