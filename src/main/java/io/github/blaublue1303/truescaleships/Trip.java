package io.github.blaublue1303.truescaleships;

import java.util.List;
import java.util.Locale;

/**
 * Where a moving ship is heading, estimated from its recorded routes (no Minecraft classes): Automated Logistics does
 * not tell clients which route a ship is on, but a ship follows its recording exactly.
 */
record Trip(String station, double remaining, double seconds) {
    /** A recorded route as x0, z0, x1, z1, ... from its start to the station. */
    record Path(String station, double[] xz) {}

    /** Further away from the recording than this, the ship is not on that route. */
    private static final double MAX_OFFSET = 12;
    /** Recordings to different stations that are this close to each other cannot be told apart. */
    private static final double AMBIGUOUS = 1;

    /** The trip of a ship at (x, z), or null if no route fits or if it could be going to two different stations. */
    static Trip find(List<Path> paths, double x, double z, double heading, double speed) {
        if (speed <= 0) return null;
        Path best = null;
        double bestOffset = MAX_OFFSET, remaining = 0;
        double[][] found = new double[paths.size()][];
        for (int i = 0; i < found.length; i++) {
            found[i] = locate(paths.get(i).xz(), x, z, heading);
            if (found[i] == null || found[i][0] >= bestOffset) continue;
            best = paths.get(i);
            bestOffset = found[i][0];
            remaining = found[i][1];
        }
        if (best == null || best.station().isBlank()) return null;
        for (int i = 0; i < found.length; i++) {
            if (found[i] != null && found[i][0] <= bestOffset + AMBIGUOUS && !paths.get(i).station().equals(best.station())) return null;
        }
        return new Trip(best.station(), remaining, remaining / speed);
    }

    /** {distance to the line, way left to its end} at the nearest piece that goes in the ship's direction, or null. */
    private static double[] locate(double[] xz, double x, double z, double heading) {
        double hx = Math.cos(heading), hz = Math.sin(heading);
        double after = 0, bestOffset = Double.MAX_VALUE, remaining = 0;
        for (int i = xz.length - 4; i >= 0; i -= 2) {
            double dx = xz[i + 2] - xz[i], dz = xz[i + 3] - xz[i + 1], length = Math.hypot(dx, dz);
            if (length < 1e-6) continue;
            if (dx * hx + dz * hz > 0.5 * length) {
                double t = Math.clamp(((x - xz[i]) * dx + (z - xz[i + 1]) * dz) / (length * length), 0.0, 1.0);
                double offset = Math.hypot(x - xz[i] - t * dx, z - xz[i + 1] - t * dz);
                if (offset < bestOffset) {
                    bestOffset = offset;
                    remaining = after + (1 - t) * length;
                }
            }
            after += length;
        }
        return bestOffset == Double.MAX_VALUE ? null : new double[] {bestOffset, remaining};
    }

    /** 1:05 or 1:02:05. */
    String time() {
        long s = Math.round(seconds);
        return s < 3600 ? String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }
}
