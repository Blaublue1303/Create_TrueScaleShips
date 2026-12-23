package io.github.blaublue1303.truescaleships;

/** Speed and direction of travel from a series of positions (no Minecraft classes). */
final class Motion {
    /** Faster than any vehicle: a teleport or a corrected position. */
    private static final double MAX_SPEED = 200;
    private static final double MIN_SPEED = 0.2;

    private double x, z;
    private long time;
    private boolean started;
    private double velocityX, velocityZ;

    /** Samples closer together than 200 ms are ignored, their speed would mostly be network jitter. */
    void sample(double newX, double newZ, long now) {
        double seconds = (now - time) / 1000.0;
        if (started && seconds < 0.2) return;
        if (started && seconds < 5) {
            double vx = (newX - x) / seconds, vz = (newZ - z) / seconds;
            if (Math.hypot(vx, vz) <= MAX_SPEED) {
                velocityX += (vx - velocityX) * 0.4;
                velocityZ += (vz - velocityZ) * 0.4;
            } else {
                velocityX = velocityZ = 0;
            }
        } else {
            velocityX = velocityZ = 0;
        }
        started = true;
        x = newX;
        z = newZ;
        time = now;
    }

    void reset() {
        started = false;
        velocityX = velocityZ = 0;
    }

    /** Blocks per second, 0 while standing. */
    double speed() {
        double speed = Math.hypot(velocityX, velocityZ);
        return speed < MIN_SPEED ? 0 : speed;
    }

    /** Map angle of the direction of travel: 0 = east, 90 degrees = south. */
    double heading() { return Math.atan2(velocityZ, velocityX); }
}
