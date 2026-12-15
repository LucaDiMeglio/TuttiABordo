package com.example.tuttiabordo.data.source;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.tuttiabordo.data.repository.TransitRepository;
import com.example.tuttiabordo.domain.NearbyStopsFinder;
import com.example.tuttiabordo.domain.StopArrival;
import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.ServiceAlert;
import com.example.tuttiabordo.model.TripEvent;
import com.example.tuttiabordo.model.TripStatus;
import com.example.tuttiabordo.model.VehiclePosition;

import org.junit.Before;
import org.junit.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Unit test sul ciclo di vita delle corse in {@link LocalTransitRepository}
 * (avvio, avanzamento GPS, ritardi su singola corsa/linea, cancellazione, chiusura idempotente,
 * aggiornamento tracciato OSRM) e su {@link NearbyStopsFinder#findArrivalsForStop}.
 */
public class LocalTransitRepositoryLifecycleTest {

    private LocalTransitRepository repository;
    private BusLine line17;
    private ScheduledTrip firstTrip;

    @Before
    public void setUp() {
        repository = LocalTransitRepository.createInMemoryForTesting();
        line17 = repository.getLine("17A");
        firstTrip = repository.getTripsForLine("17A").get(0);
    }

    @Test
    public void startUpdateEndTrip_transitionsStatesAndClearsVehicle() {
        List<TripEvent> events = new ArrayList<>();
        repository.addListener(new TransitRepository.Listener() {
            @Override
            public void onTripEvent(TripEvent event) {
                events.add(event);
            }
        });

        repository.startTrip(firstTrip.getId());
        assertEquals(TripStatus.ACTIVE, repository.getTrip(firstTrip.getId()).getStatus());
        assertEquals(1, events.size());
        assertEquals(TripEvent.Type.STARTED, events.get(0).getType());

        repository.updateVehiclePosition(new VehiclePosition(
                firstTrip.getId(), line17.getId(), line17.getPath().get(0), 90f, 1000L));
        assertEquals(1, repository.getCurrentVehicles().size());

        repository.endTrip(firstTrip.getId());
        assertEquals(TripStatus.COMPLETED, repository.getTrip(firstTrip.getId()).getStatus());
        assertTrue(repository.getCurrentVehicles().isEmpty());

        // Chiamata idempotente su corsa già conclusa
        repository.endTrip(firstTrip.getId());
        assertEquals(TripStatus.COMPLETED, repository.getTrip(firstTrip.getId()).getStatus());
    }

    @Test(expected = IllegalStateException.class)
    public void startTrip_onCancelledTrip_throwsIllegalState() {
        repository.cancelTrip(firstTrip.getId(), "Guasto meccanico");
        repository.startTrip(firstTrip.getId());
    }

    @Test
    public void cancelTrip_marksCancelledPublishesAlertAndEmitsEvent() {
        List<TripEvent> events = new ArrayList<>();
        repository.addListener(new TransitRepository.Listener() {
            @Override
            public void onTripEvent(TripEvent event) {
                events.add(event);
            }
        });

        repository.startTrip(firstTrip.getId());
        repository.updateVehiclePosition(new VehiclePosition(
                firstTrip.getId(), line17.getId(), line17.getPath().get(0), 0f, 1000L));
        events.clear();

        repository.cancelTrip(firstTrip.getId(), "Viabilità interrotta");

        ScheduledTrip cancelled = repository.getTrip(firstTrip.getId());
        assertEquals(TripStatus.CANCELLED, cancelled.getStatus());
        assertEquals("Viabilità interrotta", cancelled.getCancellationReason());
        assertTrue(repository.getCurrentVehicles().isEmpty());
        assertEquals(1, events.size());
        assertEquals(TripEvent.Type.CANCELLED, events.get(0).getType());
        assertTrue(repository.getActiveAlerts().stream()
                .anyMatch(a -> firstTrip.getId().equals(a.getTripId())));
    }

    @Test
    public void publishAlert_withDelay_updatesTargetTripAndEmitsDelayedEvent() {
        List<TripEvent> events = new ArrayList<>();
        repository.addListener(new TransitRepository.Listener() {
            @Override
            public void onTripEvent(TripEvent event) {
                events.add(event);
            }
        });

        repository.startTrip(firstTrip.getId());
        events.clear();

        ServiceAlert delayAlert = new ServiceAlert(
                "alert-1", line17.getId(), firstTrip.getId(), "Traffico (+10 min)", 10,
                System.currentTimeMillis());
        repository.publishAlert(delayAlert);

        ScheduledTrip delayed = repository.getTrip(firstTrip.getId());
        assertEquals(TripStatus.DELAYED, delayed.getStatus());
        assertEquals(10, delayed.getDelayMinutes());
        assertEquals(1, events.size());
        assertEquals(TripEvent.Type.DELAYED, events.get(0).getType());
    }

    @Test
    public void publishAlert_withoutDelay_emitsServiceAlertWithoutChangingTripStatus() {
        List<TripEvent> events = new ArrayList<>();
        repository.addListener(new TransitRepository.Listener() {
            @Override
            public void onTripEvent(TripEvent event) {
                events.add(event);
            }
        });

        repository.startTrip(firstTrip.getId());
        events.clear();

        ServiceAlert detourAlert = new ServiceAlert(
                "alert-detour", line17.getId(), firstTrip.getId(),
                "Deviazione temporanea sul percorso", 0, System.currentTimeMillis());
        repository.publishAlert(detourAlert);

        ScheduledTrip trip = repository.getTrip(firstTrip.getId());
        assertEquals(TripStatus.ACTIVE, trip.getStatus());
        assertEquals(0, trip.getDelayMinutes());
        assertEquals(1, events.size());
        assertEquals(TripEvent.Type.SERVICE_ALERT, events.get(0).getType());
        assertEquals("Deviazione temporanea sul percorso", events.get(0).getMessage());
    }

    @Test
    public void endTrip_clearsAlertsForCompletedTripAndNotifiesListeners() {
        List<ServiceAlert> latestAlerts = new ArrayList<>();
        repository.addListener(new TransitRepository.Listener() {
            @Override
            public void onAlertsChanged(List<ServiceAlert> activeAlerts) {
                latestAlerts.clear();
                latestAlerts.addAll(activeAlerts);
            }
        });

        repository.startTrip(firstTrip.getId());
        long now = System.currentTimeMillis();
        repository.publishAlert(new ServiceAlert(
                "alert-delay", line17.getId(), firstTrip.getId(),
                "Ritardo accumulato (+20 min)", 20, now));
        repository.publishAlert(new ServiceAlert(
                "alert-detour", line17.getId(), firstTrip.getId(),
                "Deviazione temporanea sul percorso", 0, now));
        assertTrue(repository.getActiveAlerts().stream()
                .anyMatch(a -> firstTrip.getId().equals(a.getTripId())));

        repository.endTrip(firstTrip.getId());

        assertFalse(repository.getActiveAlerts().stream()
                .anyMatch(a -> firstTrip.getId().equals(a.getTripId())));
        assertFalse(latestAlerts.stream()
                .anyMatch(a -> firstTrip.getId().equals(a.getTripId())));
    }

    @Test
    public void publishAlert_detourAllowedOncePerTripAndResetsAfterEndTrip() {
        List<TripEvent> events = new ArrayList<>();
        repository.addListener(new TransitRepository.Listener() {
            @Override
            public void onTripEvent(TripEvent event) {
                events.add(event);
            }
        });

        repository.startTrip(firstTrip.getId());
        events.clear();

        long now = System.currentTimeMillis();
        repository.publishAlert(new ServiceAlert(
                "alert-detour-1", line17.getId(), firstTrip.getId(),
                "Deviazione temporanea sul percorso", 0, now));
        repository.publishAlert(new ServiceAlert(
                "alert-detour-2", line17.getId(), firstTrip.getId(),
                "Deviazione temporanea sul percorso", 0, now + 100));

        long detourCount = repository.getActiveAlerts().stream()
                .filter(a -> firstTrip.getId().equals(a.getTripId()) && a.getDelayMinutes() == 0)
                .count();
        assertEquals(1L, detourCount);
        assertEquals(1, events.size());

        // Alla fine della corsa l'avviso viene rimosso e, riavviandola, si può segnalare di nuovo una volta
        repository.endTrip(firstTrip.getId());
        repository.startTrip(firstTrip.getId());
        events.clear();

        repository.publishAlert(new ServiceAlert(
                "alert-detour-3", line17.getId(), firstTrip.getId(),
                "Deviazione temporanea sul percorso", 0, now + 200));
        assertEquals(1, events.size());
        assertEquals(TripEvent.Type.SERVICE_ALERT, events.get(0).getType());
    }

    @Test
    public void updateLineRoadPath_updatesLineAndNotifiesListeners() {
        List<BusLine> receivedLines = new ArrayList<>();
        repository.addListener(new TransitRepository.Listener() {
            @Override
            public void onLinesChanged(List<BusLine> lines) {
                receivedLines.clear();
                receivedLines.addAll(lines);
            }
        });

        List<GeoPoint> updatedPath = Arrays.asList(
                line17.getStops().get(0).getPosition(),
                new GeoPoint(40.7250, 14.7820),
                line17.getTerminus().getPosition());
        repository.updateLineRoadPath(line17.getId(), updatedPath);

        assertEquals(3, repository.getLine(line17.getId()).getPath().size());
        assertFalse(receivedLines.isEmpty());
    }

    @Test
    public void findArrivalsForStop_prioritizesLiveAndDeduplicatesScheduledTrip() {
        NearbyStopsFinder finder = new NearbyStopsFinder();
        BusStop targetStop = line17.getTerminus();
        repository.startTrip(firstTrip.getId());
        VehiclePosition livePos = new VehiclePosition(
                firstTrip.getId(), line17.getId(), line17.getStops().get(0).getPosition(), 0f, 1000L);

        List<StopArrival> arrivals = finder.findArrivalsForStop(
                targetStop,
                repository.getLines(),
                repository.getTrips(),
                Collections.singletonList(livePos),
                DayOfWeek.MONDAY,
                firstTrip.getDepartureMinute(),
                4);

        assertFalse(arrivals.isEmpty());
        assertTrue(arrivals.get(0).isLiveTracked());
        assertEquals(firstTrip.getId(), arrivals.get(0).getTripId());
        assertTrue(arrivals.size() <= 4);

        // Nessun duplicato programmato per la stessa corsa live
        long occurrences = arrivals.stream()
                .filter(a -> firstTrip.getId().equals(a.getTripId()))
                .count();
        assertEquals(1L, occurrences);
    }

    @Test
    public void cancelTrip_isScopedToSpecificDateAndDoesNotAffectTomorrow() {
        LocalDate today = LocalDate.now();
        LocalDate tomorrow = today.plusDays(1);

        repository.cancelTrip(firstTrip.getId(), today, "Guasto odierno");

        ScheduledTrip updated = repository.getTrip(firstTrip.getId());
        assertTrue(updated.isCancelledOn(today));
        assertFalse(updated.isCancelledOn(tomorrow));
        assertEquals(TripStatus.CANCELLED, updated.getStatusOn(today));
        assertEquals(TripStatus.SCHEDULED, updated.getStatusOn(tomorrow));

        // Cancellare un'altra corsa solo per domani lascia intatto lo stato di oggi
        ScheduledTrip secondTrip = repository.getTripsForLine("17A").get(1);
        repository.cancelTrip(secondTrip.getId(), tomorrow, "Sciopero di domani");

        ScheduledTrip secondUpdated = repository.getTrip(secondTrip.getId());
        assertFalse(secondUpdated.isCancelledOn(today));
        assertTrue(secondUpdated.isCancelledOn(tomorrow));
        assertEquals(TripStatus.SCHEDULED, secondUpdated.getStatusOn(today));
        assertEquals(TripStatus.CANCELLED, secondUpdated.getStatusOn(tomorrow));
    }

    @Test
    public void restoreTrip_clearsCancellationAlertAndEmitsRestoredEvent() {
        LocalDate today = LocalDate.now();
        List<TripEvent> events = new ArrayList<>();
        repository.addListener(new TransitRepository.Listener() {
            @Override
            public void onTripEvent(TripEvent event) {
                events.add(event);
            }
        });

        repository.cancelTrip(firstTrip.getId(), today, "Errore operativo");
        assertTrue(repository.getTrip(firstTrip.getId()).isCancelledOn(today));
        assertTrue(repository.getActiveAlerts().stream()
                .anyMatch(a -> firstTrip.getId().equals(a.getTripId())));
        events.clear();

        repository.restoreTrip(firstTrip.getId(), today);

        ScheduledTrip restored = repository.getTrip(firstTrip.getId());
        assertFalse(restored.isCancelledOn(today));
        assertEquals(TripStatus.SCHEDULED, restored.getStatusOn(today));
        assertEquals("", restored.getCancellationReasonOn(today));
        assertFalse(repository.getActiveAlerts().stream()
                .anyMatch(a -> firstTrip.getId().equals(a.getTripId())
                        && a.getId().startsWith("cancel-")));
        assertEquals(1, events.size());
        assertEquals(TripEvent.Type.RESTORED, events.get(0).getType());
    }

    @Test
    public void publishAlert_newDelayReplacesPreviousDelayAlertOnSameTrip() {
        repository.startTrip(firstTrip.getId());
        long now = System.currentTimeMillis();

        repository.publishAlert(new ServiceAlert(
                "alert-10", line17.getId(), firstTrip.getId(),
                "Traffico intenso (+10 min)", 10, now - 500));
        repository.publishAlert(new ServiceAlert(
                "alert-20", line17.getId(), firstTrip.getId(),
                "Ritardo accumulato (+20 min)", 20, now));

        List<ServiceAlert> tripAlerts = new ArrayList<>();
        for (ServiceAlert alert : repository.getActiveAlerts()) {
            if (firstTrip.getId().equals(alert.getTripId())) {
                tripAlerts.add(alert);
            }
        }
        assertEquals(1, tripAlerts.size());
        assertEquals("alert-20", tripAlerts.get(0).getId());
        assertEquals(20, tripAlerts.get(0).getDelayMinutes());
    }

    @Test
    public void cancelTrip_replacesPriorDelayAndDetourAlertsWithCancellationOnly() {
        repository.startTrip(firstTrip.getId());
        long now = System.currentTimeMillis();

        repository.publishAlert(new ServiceAlert(
                "alert-10", line17.getId(), firstTrip.getId(),
                "Traffico intenso (+10 min)", 10, now - 500));
        repository.publishAlert(new ServiceAlert(
                "alert-detour", line17.getId(), firstTrip.getId(),
                "Deviazione temporanea sul percorso", 0, now - 200));

        repository.cancelTrip(firstTrip.getId(), LocalDate.now(), "Guasto meccanico");

        List<ServiceAlert> tripAlerts = new ArrayList<>();
        for (ServiceAlert alert : repository.getActiveAlerts()) {
            if (firstTrip.getId().equals(alert.getTripId())) {
                tripAlerts.add(alert);
            }
        }
        assertEquals(1, tripAlerts.size());
        assertTrue(tripAlerts.get(0).getId().startsWith("cancel-"));
        assertTrue(tripAlerts.get(0).getMessage().contains("cancellata"));
    }
}
