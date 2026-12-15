package com.example.tuttiabordo.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.ServiceDays;
import com.example.tuttiabordo.model.TripStatus;
import com.example.tuttiabordo.model.VehiclePosition;
import com.example.tuttiabordo.util.TimeUtils;

import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/**
 * Unit test Black-Box e White-Box per {@link TripScheduleCalculator}:
 * verifica calcolo tempi programmati vs stimati, ritardi, stato avanzamento fermate
 * (PASSED / NEXT / UPCOMING) e gestione corse CANCELLED / COMPLETED.
 */
public class TripScheduleCalculatorTest {

    private TripScheduleCalculator calculator;
    private BusStop stopA;
    private BusStop stopB;
    private BusStop stopC;
    private BusLine line;

    @Before
    public void setUp() {
        calculator = new TripScheduleCalculator();
        stopA = new BusStop("A", "Salerno Stazione", new GeoPoint(40.7000, 14.7700));
        stopB = new BusStop("B", "Baronissi", new GeoPoint(40.7100, 14.7700));
        stopC = new BusStop("C", "Campus Fisciano", new GeoPoint(40.7200, 14.7700));

        line = new BusLine("L17", "17", "Salerno → Fisciano", "#0D47A1", 30.0,
                Arrays.asList(stopA, stopB, stopC),
                Arrays.asList(0, 12, 25),
                Arrays.asList(stopA.getPosition(), stopB.getPosition(), stopC.getPosition()));
    }

    @Test
    public void calculate_scheduledTripWithoutGps_usesExplicitStopOffsetsAndUpcomingStatus() {
        ScheduledTrip trip = new ScheduledTrip("T1", "L17", TimeUtils.minuteOfDay(8, 0));

        List<StopScheduleEntry> entries = calculator.calculate(trip, line, null, 0);

        assertEquals(3, entries.size());
        assertEquals(TimeUtils.minuteOfDay(8, 0), entries.get(0).getScheduledMinute());
        assertEquals(TimeUtils.minuteOfDay(8, 12), entries.get(1).getScheduledMinute());
        assertEquals(TimeUtils.minuteOfDay(8, 25), entries.get(2).getScheduledMinute());
        for (StopScheduleEntry e : entries) {
            assertFalse(e.hasLiveEstimate());
            assertEquals(0, e.getDelayMinutes());
            assertEquals(StopProgressStatus.UPCOMING, e.getProgressStatus());
        }
    }

    @Test
    public void calculate_liveBusWithPositiveDelay_marksPassedNextUpcomingAndAddsDelay() {
        ScheduledTrip trip = new ScheduledTrip("T2", "L17", TimeUtils.minuteOfDay(8, 0))
                .withDelay(5);
        // Bus tra A e B -> A è PASSED, B è NEXT, C è UPCOMING
        VehiclePosition pos = new VehiclePosition("T2", "L17", new GeoPoint(40.7040, 14.7700), 0f, 1000L);

        List<StopScheduleEntry> entries = calculator.calculate(trip, line, pos, 0);

        assertEquals(StopProgressStatus.PASSED, entries.get(0).getProgressStatus());
        assertEquals(StopProgressStatus.NEXT, entries.get(1).getProgressStatus());
        assertEquals(StopProgressStatus.UPCOMING, entries.get(2).getProgressStatus());

        assertTrue(entries.get(1).hasLiveEstimate());
        assertEquals(5, entries.get(1).getDelayMinutes());
        assertEquals(TimeUtils.minuteOfDay(8, 17), entries.get(1).getEstimatedMinute());
        assertEquals(TimeUtils.minuteOfDay(8, 30), entries.get(2).getEstimatedMinute());
    }

    @Test
    public void calculate_activeAlertDelayGreaterThanTripDelay_takesMaxDelay() {
        ScheduledTrip trip = new ScheduledTrip("T3", "L17", TimeUtils.minuteOfDay(9, 0))
                .withDelay(5);
        List<StopScheduleEntry> entries = calculator.calculate(trip, line, null, 15);

        assertTrue(entries.get(0).hasLiveEstimate());
        assertEquals(15, entries.get(0).getDelayMinutes());
        assertEquals(TimeUtils.minuteOfDay(9, 15), entries.get(0).getEstimatedMinute());
    }

    @Test
    public void calculate_busAtTerminus_marksAllStopsPassed() {
        ScheduledTrip trip = new ScheduledTrip("T4", "L17", TimeUtils.minuteOfDay(8, 0))
                .withStatus(TripStatus.ACTIVE);
        VehiclePosition atTerminus = new VehiclePosition("T4", "L17", stopC.getPosition(), 0f, 1000L);

        List<StopScheduleEntry> entries = calculator.calculate(trip, line, atTerminus, 0);
        for (StopScheduleEntry e : entries) {
            assertEquals(StopProgressStatus.PASSED, e.getProgressStatus());
        }
    }

    @Test
    public void calculate_cancelledTrip_disablesLiveEstimate() {
        ScheduledTrip cancelled = new ScheduledTrip("T5", "L17", TimeUtils.minuteOfDay(10, 0),
                ServiceDays.DAILY, TripStatus.ACTIVE, 10, "")
                .cancelled("Guasto meccanico");

        List<StopScheduleEntry> entries = calculator.calculate(cancelled, line, null, 10);

        assertEquals(3, entries.size());
        for (StopScheduleEntry e : entries) {
            assertFalse(e.hasLiveEstimate());
            assertEquals(0, e.getDelayMinutes());
            assertEquals(StopProgressStatus.UPCOMING, e.getProgressStatus());
        }
    }

    @Test
    public void calculate_completedTrip_marksAllStopsPassed() {
        ScheduledTrip completed = new ScheduledTrip("T6", "L17", TimeUtils.minuteOfDay(7, 30))
                .withStatus(TripStatus.COMPLETED);

        List<StopScheduleEntry> entries = calculator.calculate(completed, line, null, 0);

        for (StopScheduleEntry e : entries) {
            assertEquals(StopProgressStatus.PASSED, e.getProgressStatus());
            assertFalse(e.hasLiveEstimate());
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void calculate_mismatchedLineId_throws() {
        ScheduledTrip other = new ScheduledTrip("T7", "OTHER_LINE", TimeUtils.minuteOfDay(8, 0));
        calculator.calculate(other, line, null, 0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void calculate_negativeActiveDelay_throws() {
        ScheduledTrip trip = new ScheduledTrip("T8", "L17", TimeUtils.minuteOfDay(8, 0));
        calculator.calculate(trip, line, null, -5);
    }

    @Test(expected = IllegalArgumentException.class)
    public void calculate_nullTrip_throws() {
        calculator.calculate(null, line, null, 0);
    }
}
