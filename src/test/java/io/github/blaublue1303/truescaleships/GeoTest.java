package io.github.blaublue1303.truescaleships;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ryanhcode.sable.companion.math.Pose3d;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Random;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

/** Size, rotation, hover and minimap outline of a 60x12 ship in many random Sable poses (plot far away, like Sable). */
class GeoTest {
    private static final double EPS = 1e-6;

    @Test
    void shapesKeepTheirTrueSizeAndRotation() throws Exception {
        int w = 60, h = 12;
        int[] pixels = new int[w * h];
        Arrays.fill(pixels, 0xFF336699);
        ShipShape shape = new ShipShape(w, h, 1, pixels);
        assertEquals(8, shape.hull.length);
        assertEquals(0x996633, shape.averageRgb);

        int x0 = 20480000, y0 = 100, z0 = 20480000;
        ShapeScanner.Scan scan = new ShapeScanner.Scan(shape, x0, y0, z0, x0 + w - 1, y0 + 9, z0 + h - 1, 0L);
        Method affine = TrackedShip.class.getDeclaredMethod("affine", dev.ryanhcode.sable.companion.math.Pose3dc.class, ShapeScanner.Scan.class);
        Method yaw = TrackedShip.class.getDeclaredMethod("yaw", dev.ryanhcode.sable.companion.math.Pose3dc.class);
        affine.setAccessible(true);
        yaw.setAccessible(true);

        Random random = new Random(1);
        for (int i = 0; i < 200; i++) {
            double angle = random.nextDouble() * 6.28 - 3.14;
            Pose3d pose = new Pose3d(new Vector3d(1234.5, 80, -9876.5), new Quaterniond().rotateY(angle),
                    new Vector3d(x0 + 30, y0 + 5, z0 + 6), new Vector3d(1, 1, 1));
            double[] a = (double[]) affine.invoke(null, pose, scan);

            Vec3 corner = pose.transformPosition(new Vec3(x0 + w, y0 + 5, z0 + h));
            assertEquals(corner.x, Geo.mapX(a, w, h), EPS);
            assertEquals(corner.z, Geo.mapZ(a, w, h), EPS);
            assertEquals(60, Math.hypot(a[2] * w, a[3] * w), EPS, "length");
            assertEquals(12, Math.hypot(a[4] * h, a[5] * h), EPS, "width");

            double y = (double) yaw.invoke(null, pose);
            double[] back = Geo.toWorld(Geo.toLocal(a, 1200, -9900, y), 1200, -9900, y);
            assertArrayEquals(a, back, EPS);
            double[] box = Geo.bounds(Geo.toLocal(a, 1200, -9900, y), w, h, null);
            assertEquals(60, box[2] - box[0], EPS);
            assertEquals(12, box[3] - box[1], EPS);

            assertTrue(Geo.contains(a, w, h, 1234.5, -9876.5), "hover centre");
            assertFalse(Geo.contains(a, w, h, 1234.5 + 61, -9876.5), "hover outside");

            double[] world = new double[8];
            for (int k = 0; k < 8; k += 2) {
                world[k] = Geo.mapX(a, shape.hull[k], shape.hull[k + 1]);
                world[k + 1] = Geo.mapZ(a, shape.hull[k], shape.hull[k + 1]);
            }
            int[] polygon = Geo.blockPolygon(world);
            double area = 0;
            int n = polygon.length / 2;
            for (int k = 0; k < n; k++) {
                int q = (k + 1) % n;
                area += (double) polygon[2 * k] * polygon[2 * q + 1] - (double) polygon[2 * q] * polygon[2 * k + 1];
            }
            assertTrue(area < 0, "counter-clockwise on the map");
            assertEquals(720, -area / 2, 80, "outline area");

            // driving backwards along its own axis must not flip the shape
            assertEquals(0, Geo.wrap(Geo.yawForTravel(y + Math.PI, 0, y) - y), EPS);
        }
    }

    @Test
    void degenerateShapes() {
        assertEquals(8, Geo.blockPolygon(new double[] {5.1, 5.1, 5.2, 5.1, 5.2, 5.2}).length);
        assertTrue(new ShipShape(4, 4, 1, new int[16]).isEmpty());
    }

    @Test
    void angles() {
        assertEquals(-Math.PI / 2, Geo.wrap(3 * Math.PI / 2), EPS);
        assertEquals(Math.PI - 0.1, Geo.lerpAngle(Math.PI - 0.1, -Math.PI + 0.1, 0) , EPS);
        assertEquals(Math.PI, Math.abs(Geo.lerpAngle(Math.PI - 0.1, -Math.PI + 0.1, 0.5)), EPS);
    }

    @Test
    void borderLiesOutsideInBothWindingOrders() {
        double[] square = {0, 0, 10, 0, 10, 10, 0, 10};
        double[] reversed = {0, 10, 10, 10, 10, 0, 0, 0};
        double[] ring = Geo.outerRing(square, 2);
        assertArrayEquals(new double[] {-2, -2, 12, -2, 12, 12, -2, 12}, ring, EPS);
        assertArrayEquals(new double[] {-2, 12, 12, 12, 12, -2, -2, -2}, Geo.outerRing(reversed, 2), EPS);
        // a very sharp corner is capped at three widths
        double[] spike = Geo.outerRing(new double[] {0, 0, 100, 1, 0, 2}, 1);
        assertTrue(Math.hypot(spike[2] - 100, spike[3] - 1) <= 3 + EPS, "mitre capped");
    }

    @Test
    void enlargingKeepsTheCentre() {
        double[] a = {10, 20, 1, 0, 0, 1};
        double[] big = Geo.scaleAbout(a, 15, 22.5, 1.5);
        assertEquals(15, Geo.mapX(big, 5, 2.5), EPS);
        assertEquals(22.5, Geo.mapZ(big, 5, 2.5), EPS);
        assertEquals(15, Math.hypot(big[2] * 10, big[3] * 10), EPS);
        assertEquals(1, Geo.distanceToSegment(5, 1, 0, 0, 10, 0), EPS);
        assertEquals(5, Geo.distanceToSegment(13, 4, 0, 0, 10, 0), EPS);
    }
}
