package com.example.tuttiabordo.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.ServiceDays;
import com.example.tuttiabordo.model.TripStatus;
import com.example.tuttiabordo.util.TimeUtils;

import org.junit.Test;

import java.time.DayOfWeek;

/**
 * Unit test per le transizioni di stato immutabili di {@link ScheduledTrip} e
 * la validità settimanale di {@link ServiceDays}.
 */
public class ScheduledTripStatusTest {

    @Test
    public void statusTransitions_scheduledToActiveToDelayedToCancelled_preserveImmutability() {
        ScheduledTrip scheduled = new ScheduledTrip("17A-0800", "17A", TimeUtils.minuteOfDay(8, 0));
        assertEquals(TripStatus.SCHEDULED, scheduled.getStatus());
        assertFalse(scheduled.isLive());
        assertFalse(scheduled.isCancelled());

        ScheduledTrip active = scheduled.withStatus(TripStatus.ACTIVE);
        assertEquals(TripStatus.ACTIVE, active.getStatus());
        assertTrue(active.isLive());
        assertEquals(TripStatus.SCHEDULED, scheduled.getStatus());

        ScheduledTrip delayed = active.withDelay(10);
        assertEquals(TripStatus.DELAYED, delayed.getStatus());
        assertEquals(10, delayed.getDelayMinutes());
        assertTrue(delayed.isLive());

        ScheduledTrip cancelled = delayed.cancelled("Viabilità interrotta");
        assertEquals(TripStatus.CANCELLED, cancelled.getStatus());
        assertTrue(cancelled.isCancelled());
        assertFalse(cancelled.isLive());
        assertEquals(0, cancelled.getDelayMinutes());
        assertEquals("Viabilità interrotta", cancelled.getCancellationReason());

        // Applicare un ritardo a una corsa già cancellata non la riattiva
        ScheduledTrip stillCancelled = cancelled.withDelay(5);
        assertEquals(TripStatus.CANCELLED, stillCancelled.getStatus());
    }

    @Test
    public void serviceDays_includesMatchesWeekdaysSaturdayAndSunday() {
        assertTrue(ServiceDays.WEEKDAYS.includes(DayOfWeek.MONDAY));
        assertTrue(ServiceDays.WEEKDAYS.includes(DayOfWeek.FRIDAY));
        assertFalse(ServiceDays.WEEKDAYS.includes(DayOfWeek.SATURDAY));
        assertFalse(ServiceDays.WEEKDAYS.includes(DayOfWeek.SUNDAY));

        assertTrue(ServiceDays.WEEKDAYS_AND_SATURDAY.includes(DayOfWeek.SATURDAY));
        assertFalse(ServiceDays.WEEKDAYS_AND_SATURDAY.includes(DayOfWeek.SUNDAY));

        assertTrue(ServiceDays.DAILY.includes(DayOfWeek.SUNDAY));
    }

    @Test(expected = IllegalArgumentException.class)
    public void cancelled_blankReason_throws() {
        new ScheduledTrip("17A-0800", "17A", 480).cancelled("   ");
    }

    @Test(expected = IllegalArgumentException.class)
    public void withDelay_negativeMinutes_throws() {
        new ScheduledTrip("17A-0800", "17A", 480).withDelay(-1);
    }

    @Test(expected = IllegalArgumentException.class)
    public void withStatus_nullStatus_throws() {
        new ScheduledTrip("17A-0800", "17A", 480).withStatus(null);
    }
}
