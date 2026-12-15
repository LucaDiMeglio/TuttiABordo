package com.example.tuttiabordo.data.source;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.example.tuttiabordo.data.repository.TransitRepository;
import com.example.tuttiabordo.model.CrowdingLevel;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.TripEvent;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Unit test per l'aggiornamento in tempo reale dell'affollamento live su {@link LocalTransitRepository}
 * e la propagazione verso gli Observer ({@code onTripsChanged} e {@code onTripEvent(CROWDING_UPDATED)}).
 */
public class LocalTransitRepositoryLiveCrowdingTest {

    private LocalTransitRepository repository;
    private String targetTripId;

    @Before
    public void setUp() {
        repository = LocalTransitRepository.createInMemoryForTesting();
        List<ScheduledTrip> line17Trips = repository.getTripsForLine("17A");
        assertFalse(line17Trips.isEmpty());
        targetTripId = line17Trips.get(0).getId();
    }

    @Test
    public void updateLiveCrowding_updatesTripAndNotifiesObserversWithCrowdingEvent() {
        List<TripEvent> receivedEvents = new ArrayList<>();
        List<ScheduledTrip> latestSnapshot = new ArrayList<>();

        TransitRepository.Listener listener = new TransitRepository.Listener() {
            @Override
            public void onTripsChanged(List<ScheduledTrip> trips) {
                latestSnapshot.clear();
                latestSnapshot.addAll(trips);
            }

            @Override
            public void onTripEvent(TripEvent event) {
                receivedEvents.add(event);
            }
        };

        repository.addListener(listener);
        repository.startTrip(targetTripId);
        receivedEvents.clear();

        repository.updateLiveCrowding(targetTripId, CrowdingLevel.HIGH);

        ScheduledTrip updated = repository.getTrip(targetTripId);
        assertTrue(updated.hasLiveCrowding());
        assertEquals(CrowdingLevel.HIGH, updated.getLiveCrowdingLevel());

        // Verifica notifica onTripsChanged
        ScheduledTrip inSnapshot = null;
        for (ScheduledTrip t : latestSnapshot) {
            if (targetTripId.equals(t.getId())) {
                inSnapshot = t;
                break;
            }
        }
        assertNotNull(inSnapshot);
        assertEquals(CrowdingLevel.HIGH, inSnapshot.getLiveCrowdingLevel());

        // Verifica evento di dominio per la notifica push Android
        assertEquals(1, receivedEvents.size());
        TripEvent event = receivedEvents.get(0);
        assertEquals(TripEvent.Type.CROWDING_UPDATED, event.getType());
        assertEquals(targetTripId, event.getTrip().getId());
        assertEquals("Affollamento aggiornato in diretta: Molto affollato", event.getMessage());

        // Verifica successivo cambio livello a LOW
        repository.updateLiveCrowding(targetTripId, CrowdingLevel.LOW);
        assertEquals(CrowdingLevel.LOW, repository.getTrip(targetTripId).getLiveCrowdingLevel());
        assertEquals(2, receivedEvents.size());
        assertEquals("Affollamento aggiornato in diretta: Poco affollato", receivedEvents.get(1).getMessage());
    }

    @Test(expected = IllegalStateException.class)
    public void updateLiveCrowding_onCancelledTrip_throwsIllegalState() {
        repository.cancelTrip(targetTripId, "Guasto meccanico");
        repository.updateLiveCrowding(targetTripId, CrowdingLevel.MEDIUM);
    }

    @Test(expected = IllegalArgumentException.class)
    public void updateLiveCrowding_nullLevel_throwsIllegalArgument() {
        repository.startTrip(targetTripId);
        repository.updateLiveCrowding(targetTripId, null);
    }

    @Test(expected = IllegalArgumentException.class)
    public void updateLiveCrowding_unknownTripId_throwsIllegalArgument() {
        repository.updateLiveCrowding("UNKNOWN_TRIP", CrowdingLevel.LOW);
    }
}
