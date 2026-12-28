package io.github.blaublue1303.truescaleships;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Next station, way left and trail. */
class TripTest {
    private static final double EAST = 0, SOUTH = Math.PI / 2, WEST = Math.PI;
    private static final Trip.Path OUT = new Trip.Path("Harbour", new double[] {0, 0, 100, 0, 100, 50});
    private static final Trip.Path BACK = new Trip.Path("Dock", new double[] {100, 50, 100, 0, 0, 0});

    @Test
    void wayLeftFollowsTheRouteAroundItsBend() {
        Trip trip = Trip.find(List.of(OUT), 40, 1, EAST, 10);
        assertEquals("Harbour", trip.station());
        assertEquals(110, trip.remaining(), 1e-6);
        assertEquals(11, trip.seconds(), 1e-6);
        assertEquals(20, Trip.find(List.of(OUT), 100, 30, SOUTH, 10).remaining(), 1e-6);
    }

    @Test
    void directionTellsTheWayThereFromTheWayBack() {
        assertEquals("Harbour", Trip.find(List.of(OUT, BACK), 40, 0, EAST, 5).station());
        Trip back = Trip.find(List.of(OUT, BACK), 40, 0, WEST, 5);
        assertEquals("Dock", back.station());
        assertEquals(40, back.remaining(), 1e-6);
    }

    @Test
    void noGuessWithoutAFittingRoute() {
        assertNull(Trip.find(List.of(), 40, 0, EAST, 5));
        assertNull(Trip.find(List.of(OUT), 40, 0, EAST, 0), "standing");
        assertNull(Trip.find(List.of(OUT), 40, 40, EAST, 5), "too far away from the route");
        assertNull(Trip.find(List.of(OUT), 40, 0, WEST, 5), "wrong direction");
    }

    @Test
    void noGuessWhileTwoStationsArePossible() {
        Trip.Path other = new Trip.Path("Mine", new double[] {0, 0, 60, 0, 60, -80});
        assertNull(Trip.find(List.of(OUT, other), 40, 0, EAST, 5));
        assertEquals("Harbour", Trip.find(List.of(OUT, other), 80, 0, EAST, 5).station());
        // two recordings of the same trip are no problem
        assertNotNull(Trip.find(List.of(OUT, OUT), 40, 0, EAST, 5));
    }

    @Test
    void timeIsWrittenLikeAClock() {
        assertEquals("0:05", new Trip("", 0, 5).time());
        assertEquals("1:20", new Trip("", 0, 79.6).time());
        assertEquals("1:02:05", new Trip("", 0, 3725).time());
    }

    @Test
    void trailForgetsOldPointsAndIgnoresTeleports() {
        Trail trail = new Trail();
        assertEquals(0, trail.line(0, 0).length);
        trail.add(0, 0, 0, 1000);
        trail.add(1, 0, 100, 1000);
        trail.add(10, 0, 500, 1000);
        assertArrayEquals(new double[] {0, 0, 10, 0, 12, 0}, trail.line(12, 0));
        trail.add(20, 0, 1200, 1000);
        assertArrayEquals(new double[] {10, 0, 20, 0, 21, 0}, trail.line(21, 0));
        trail.add(5000, 0, 1300, 1000);
        assertEquals(1, trail.size());
    }
}
