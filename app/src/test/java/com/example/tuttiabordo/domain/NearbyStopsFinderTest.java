package com.example.tuttiabordo.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.ServiceDays;
import com.example.tuttiabordo.model.VehiclePosition;
import com.example.tuttiabordo.util.TimeUtils;

import org.junit.Before;
import org.junit.Test;

import java.time.DayOfWeek;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Unit test per {@link NearbyStopsFinder}: ordinamento per distanza crescente, calcolo minuti
 * a piedi, priorità ai mezzi GPS live, esclusione corse cancellate e filtro per giorno.
 */
public class NearbyStopsFinderTest {

    private NearbyStopsFinder finder;
    private BusStop stopNear;
    private BusStop stopMid;
    private BusStop stopFar;
    private BusLine line;

    @Before
    public void setUp() {
        finder = new NearbyStopsFinder();
        stopNear = new BusStop("S1", "Fermata Vicina", new GeoPoint(40.7010, 14.7700));
        stopMid = new BusStop("S2", "Fermata Media", new GeoPoint(40.7100, 14.7700));
        stopFar = new BusStop("S3", "Fermata Lontana", new GeoPoint(40.7300, 14.7700));

        line = new BusLine("L1", "17", "S1 → S3", "#0D47A1", 30.0,
                Arrays.asList(stopNear, stopMid, stopFar),
                Arrays.asList(0, 10, 25),
                Arrays.asList(stopNear.getPosition(), stopMid.getPosition(), stopFar.getPosition()));
    }

    @Test
    public void findNearby_ordersByAscendingDistanceAndComputesWalkMinutes() {
        GeoPoint origin = new GeoPoint(40.7000, 14.7700);
        ScheduledTrip trip = new ScheduledTrip("T1", "L1", TimeUtils.minuteOfDay(8, 30), ServiceDays.DAILY);

        List<NearbyStopInfo> result = finder.findNearby(
                origin,
                Arrays.asList(stopFar, stopNear, stopMid),
                Collections.singletonList(line),
                Collections.singletonList(trip),
                Collections.emptyList(),
                DayOfWeek.MONDAY,
                TimeUtils.minuteOfDay(8, 0));

        assertEquals(3, result.size());
        assertEquals("S1", result.get(0).getStop().getId());
        assertEquals("S2", result.get(1).getStop().getId());
        assertEquals("S3", result.get(2).getStop().getId());
        assertTrue(result.get(0).getDistanceMeters() < result.get(1).getDistanceMeters());
        assertTrue(result.get(1).getDistanceMeters() < result.get(2).getDistanceMeters());
        assertTrue(result.get(0).getWalkMinutes() >= 1);
    }

    @Test
    public void findNearby_prioritizesLiveGpsBusOverScheduledTrip() {
        GeoPoint origin = stopMid.getPosition();
        ScheduledTrip liveTrip = new ScheduledTrip("T_LIVE", "L1", TimeUtils.minuteOfDay(8, 0), ServiceDays.DAILY)
                .withDelay(4);
        ScheduledTrip laterTrip = new ScheduledTrip("T_LATER", "L1", TimeUtils.minuteOfDay(9, 0), ServiceDays.DAILY);
        VehiclePosition livePos = new VehiclePosition("T_LIVE", "L1", stopNear.getPosition(), 0f, 1000L);

        List<NearbyStopInfo> result = finder.findNearby(
                origin,
                Collections.singletonList(stopMid),
                Collections.singletonList(line),
                Arrays.asList(liveTrip, laterTrip),
                Collections.singletonList(livePos),
                DayOfWeek.MONDAY,
                TimeUtils.minuteOfDay(8, 5));

        NearbyStopInfo info = result.get(0);
        assertTrue(info.hasNextArrival());
        assertTrue(info.isLiveTracked());
        assertEquals("T_LIVE", info.getNextTripId());
        assertEquals(4, info.getNextDelayMinutes());
    }

    @Test
    public void findNearby_ignoresCancelledTripsAndFiltersByServiceDays() {
        GeoPoint origin = stopNear.getPosition();
        ScheduledTrip cancelled = new ScheduledTrip("T_CANC", "L1", TimeUtils.minuteOfDay(8, 10), ServiceDays.DAILY)
                .cancelled("Guasto");
        ScheduledTrip weekdayOnly = new ScheduledTrip("T_WD", "L1", TimeUtils.minuteOfDay(8, 20), ServiceDays.WEEKDAYS);

        List<NearbyStopInfo> sundayResult = finder.findNearby(
                origin,
                Collections.singletonList(stopNear),
                Collections.singletonList(line),
                Arrays.asList(cancelled, weekdayOnly),
                Collections.emptyList(),
                DayOfWeek.SUNDAY,
                TimeUtils.minuteOfDay(8, 0));

        assertFalse(sundayResult.get(0).hasNextArrival());

        List<NearbyStopInfo> mondayResult = finder.findNearby(
                origin,
                Collections.singletonList(stopNear),
                Collections.singletonList(line),
                Arrays.asList(cancelled, weekdayOnly),
                Collections.emptyList(),
                DayOfWeek.MONDAY,
                TimeUtils.minuteOfDay(8, 0));

        assertTrue(mondayResult.get(0).hasNextArrival());
        assertEquals("T_WD", mondayResult.get(0).getNextTripId());
    }

    @Test(expected = IllegalArgumentException.class)
    public void findNearby_nullOrigin_throws() {
        finder.findNearby(null, Collections.singletonList(stopNear), Collections.singletonList(line),
                Collections.emptyList(), Collections.emptyList(), DayOfWeek.MONDAY, 480);
    }

    @Test(expected = IllegalArgumentException.class)
    public void findNearby_invalidNowMinute_throws() {
        finder.findNearby(stopNear.getPosition(), Collections.singletonList(stopNear),
                Collections.singletonList(line), Collections.emptyList(), Collections.emptyList(),
                DayOfWeek.MONDAY, 1440);
    }
}
