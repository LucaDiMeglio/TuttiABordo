package com.example.tuttiabordo.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.ServiceAlert;
import com.example.tuttiabordo.model.ServiceDays;
import com.example.tuttiabordo.model.TripStatus;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Unit test per {@link ServiceAlertPolicy}: formattazione anti-duplicato del ritardo,
 * sostituzione dell'ultimo avviso di ritardo, precedenza cancellazione e filtro corse attive.
 */
public class ServiceAlertPolicyTest {

    @Test
    public void formatDisplayMessage_doesNotDuplicateExistingDelaySuffix() {
        ServiceAlert traffic10 = new ServiceAlert(
                "a1", "17A", "17A-0800", "Traffico intenso (+10 min)", 10, 1000L);
        ServiceAlert delay20 = new ServiceAlert(
                "a2", "17A", "17A-0800", "Ritardo accumulato (+20 min)", 20, 2000L);
        ServiceAlert withoutTag = new ServiceAlert(
                "a3", "83A", null, "Lavori stradali su SS266", 5, 3000L);
        ServiceAlert detour = new ServiceAlert(
                "a4", "17A", "17A-0800", "Deviazione temporanea sul percorso", 0, 4000L);

        assertEquals("Traffico intenso (+10 min)", ServiceAlertPolicy.formatDisplayMessage(traffic10));
        assertEquals("Ritardo accumulato (+20 min)", ServiceAlertPolicy.formatDisplayMessage(delay20));
        assertEquals("Lavori stradali su SS266 (+5 min)", ServiceAlertPolicy.formatDisplayMessage(withoutTag));
        assertEquals("Deviazione temporanea sul percorso", ServiceAlertPolicy.formatDisplayMessage(detour));
    }

    @Test
    public void normalizeActiveAlerts_keepsOnlyLatestDelayPerActiveTrip() {
        long now = 10_000L;
        ScheduledTrip activeTrip = new ScheduledTrip("17A-0800", "17A", 480, ServiceDays.DAILY)
                .withStatus(TripStatus.ACTIVE)
                .withDelay(20);
        Map<String, ScheduledTrip> trips = Collections.singletonMap(activeTrip.getId(), activeTrip);

        ServiceAlert older10 = new ServiceAlert(
                "a1", "17A", activeTrip.getId(), "Traffico intenso (+10 min)", 10, now - 2000L);
        ServiceAlert newer20 = new ServiceAlert(
                "a2", "17A", activeTrip.getId(), "Ritardo accumulato (+20 min)", 20, now - 1000L);
        ServiceAlert detour = new ServiceAlert(
                "a3", "17A", activeTrip.getId(), "Deviazione temporanea sul percorso", 0, now - 1500L);

        List<ServiceAlert> result = ServiceAlertPolicy.normalizeActiveAlerts(
                Arrays.asList(older10, newer20, detour), trips, now);

        assertEquals(2, result.size());
        assertEquals("a2", result.get(0).getId());
        assertEquals("a3", result.get(1).getId());
    }

    @Test
    public void normalizeActiveAlerts_cancelledTripShowsOnlyCancellationAlert() {
        long now = 10_000L;
        ScheduledTrip cancelledTrip = new ScheduledTrip("17A-0800", "17A", 480, ServiceDays.DAILY)
                .cancelled("Guasto meccanico");
        Map<String, ScheduledTrip> trips = Collections.singletonMap(cancelledTrip.getId(), cancelledTrip);

        ServiceAlert oldDelay = new ServiceAlert(
                "a1", "17A", cancelledTrip.getId(), "Traffico intenso (+10 min)", 10, now - 3000L);
        ServiceAlert oldDetour = new ServiceAlert(
                "a2", "17A", cancelledTrip.getId(), "Deviazione temporanea sul percorso", 0, now - 2000L);
        ServiceAlert cancelAlert = new ServiceAlert(
                "cancel-1234", "17A", cancelledTrip.getId(), "Corsa 08:00 cancellata: Guasto meccanico", 0, now - 500L);

        List<ServiceAlert> result = ServiceAlertPolicy.normalizeActiveAlerts(
                Arrays.asList(oldDelay, oldDetour, cancelAlert), trips, now);

        assertEquals(1, result.size());
        assertEquals("cancel-1234", result.get(0).getId());
    }

    @Test
    public void filterForLine_excludesAlertsOfCompletedAndInactiveTrips() {
        long now = 10_000L;
        ScheduledTrip completedTrip = new ScheduledTrip("17A-0700", "17A", 420, ServiceDays.DAILY)
                .withStatus(TripStatus.COMPLETED);
        ScheduledTrip scheduledTrip = new ScheduledTrip("17A-0900", "17A", 540, ServiceDays.DAILY);
        ScheduledTrip activeTrip = new ScheduledTrip("17A-0800", "17A", 480, ServiceDays.DAILY)
                .withStatus(TripStatus.ACTIVE)
                .withDelay(10);

        List<ServiceAlert> alerts = Arrays.asList(
                new ServiceAlert("a-done", "17A", completedTrip.getId(), "Ritardo accumulato (+20 min)", 20, now - 1000L),
                new ServiceAlert("a-sched", "17A", scheduledTrip.getId(), "Traffico intenso (+10 min)", 10, now - 1000L),
                new ServiceAlert("a-active", "17A", activeTrip.getId(), "Traffico intenso (+10 min)", 10, now - 500L),
                new ServiceAlert("a-other-line", "11A", "11A-0800", "Traffico intenso (+10 min)", 10, now - 500L));

        List<ServiceAlert> visible = ServiceAlertPolicy.filterForLine(
                "17A", alerts, Arrays.asList(completedTrip, scheduledTrip, activeTrip), now);

        assertEquals(1, visible.size());
        assertEquals("a-active", visible.get(0).getId());
    }

    @Test
    public void normalizeActiveAlerts_hidesCompletedTripAlertsCompletely() {
        long now = 10_000L;
        ScheduledTrip completedTrip = new ScheduledTrip("17A-0700", "17A", 420, ServiceDays.DAILY)
                .withStatus(TripStatus.COMPLETED);
        Map<String, ScheduledTrip> trips = new HashMap<>();
        trips.put(completedTrip.getId(), completedTrip);

        ServiceAlert delayAlert = new ServiceAlert(
                "a1", "17A", completedTrip.getId(), "Traffico intenso (+10 min)", 10, now - 500L);
        ServiceAlert detourAlert = new ServiceAlert(
                "a2", "17A", completedTrip.getId(), "Deviazione temporanea sul percorso", 0, now - 400L);

        List<ServiceAlert> result = ServiceAlertPolicy.normalizeActiveAlerts(
                Arrays.asList(delayAlert, detourAlert), trips, now);

        assertTrue(result.isEmpty());
    }
}
