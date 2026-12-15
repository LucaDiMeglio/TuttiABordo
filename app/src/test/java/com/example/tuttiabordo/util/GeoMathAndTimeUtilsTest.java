package com.example.tuttiabordo.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.example.tuttiabordo.model.GeoPoint;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Unit test su classi di equivalenza e valori limite per {@link GeoMath} e {@link TimeUtils}.
 */
public class GeoMathAndTimeUtilsTest {

    private static final GeoPoint ORIGIN = new GeoPoint(40.7000, 14.7000);
    private static final GeoPoint NORTH = new GeoPoint(40.7100, 14.7000);
    private static final GeoPoint EAST = new GeoPoint(40.7000, 14.7100);
    private static final GeoPoint SOUTH = new GeoPoint(40.6900, 14.7000);
    private static final GeoPoint WEST = new GeoPoint(40.7000, 14.6900);

    @Test
    public void distanceMeters_samePointIsZeroAndSymmetric() {
        assertEquals(0.0, GeoMath.distanceMeters(ORIGIN, ORIGIN), 1e-6);
        double d1 = GeoMath.distanceMeters(ORIGIN, NORTH);
        double d2 = GeoMath.distanceMeters(NORTH, ORIGIN);
        assertEquals(d1, d2, 1e-6);
        // 0.01 gradi di latitudine ≈ 1111 m
        assertEquals(1111.9, d1, 5.0);
    }

    @Test
    public void pointAtDistance_clampsBelowZeroAndAboveLength() {
        List<GeoPoint> path = Arrays.asList(ORIGIN, NORTH);
        double total = GeoMath.pathLengthMeters(path);

        assertEquals(ORIGIN, GeoMath.pointAtDistance(path, -10.0));
        assertEquals(ORIGIN, GeoMath.pointAtDistance(path, 0.0));
        assertEquals(NORTH, GeoMath.pointAtDistance(path, total + 500.0));

        GeoPoint mid = GeoMath.pointAtDistance(path, total / 2.0);
        assertEquals(40.7050, mid.getLatitude(), 1e-4);
        assertEquals(14.7000, mid.getLongitude(), 1e-4);
    }

    @Test
    public void distanceAlongPath_staysWithinPathBounds() {
        List<GeoPoint> path = Arrays.asList(ORIGIN, NORTH);
        double total = GeoMath.pathLengthMeters(path);

        assertEquals(0.0, GeoMath.distanceAlongPath(path, SOUTH), 1e-3);
        assertEquals(total, GeoMath.distanceAlongPath(path, new GeoPoint(40.7200, 14.7000)), 1e-3);
        double midAlong = GeoMath.distanceAlongPath(path, new GeoPoint(40.7050, 14.7010));
        assertTrue(midAlong > 0 && midAlong < total);
    }

    @Test
    public void bearingDegrees_matchesFourCardinalDirections() {
        assertEquals(0f, GeoMath.bearingDegrees(ORIGIN, ORIGIN), 0.1f);
        assertEquals(0f, GeoMath.bearingDegrees(ORIGIN, NORTH), 1.0f);
        assertEquals(90f, GeoMath.bearingDegrees(ORIGIN, EAST), 1.0f);
        assertEquals(180f, GeoMath.bearingDegrees(ORIGIN, SOUTH), 1.0f);
        assertEquals(270f, GeoMath.bearingDegrees(ORIGIN, WEST), 1.0f);
    }

    @Test(expected = IllegalArgumentException.class)
    public void pathLengthMeters_singlePoint_throws() {
        GeoMath.pathLengthMeters(Collections.singletonList(ORIGIN));
    }

    @Test
    public void timeUtils_formatHandlesBoundariesAndWrapAround() {
        assertEquals("00:00", TimeUtils.format(0));
        assertEquals("08:05", TimeUtils.format(TimeUtils.minuteOfDay(8, 5)));
        assertEquals("23:59", TimeUtils.format(1439));
        assertEquals("00:00", TimeUtils.format(1440));
        assertEquals("00:15", TimeUtils.format(1455));
        assertEquals("23:59", TimeUtils.format(-1));
    }

    @Test(expected = IllegalArgumentException.class)
    public void timeUtils_invalidHour_throws() {
        TimeUtils.minuteOfDay(24, 0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void timeUtils_invalidMinute_throws() {
        TimeUtils.minuteOfDay(12, 60);
    }
}
