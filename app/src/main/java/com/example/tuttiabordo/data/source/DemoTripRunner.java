package com.example.tuttiabordo.data.source;

import com.example.tuttiabordo.location.LocationProvider;
import com.example.tuttiabordo.location.SimulatedGpsProvider;
import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.model.VehiclePosition;
import com.example.tuttiabordo.util.GeoMath;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Gestore package-private dei simulatori GPS in background per le corse dimostrative avviate
 * in modalità offline da {@link LocalTransitRepository}.
 * Isola il ciclo di vita di {@link SimulatedGpsProvider}: avvio, aggiornamento a caldo del
 * tracciato stradale OSRM e arresto appena un autista prende in carico o cancella la corsa.
 */
final class DemoTripRunner {

    interface PositionSink {
        void onDemoPosition(VehiclePosition position);
    }

    private static final double DEMO_STEP_METERS = 90.0;
    private static final long DEMO_TICK_MS = 1500L;

    private final Map<String, ActiveDemo> activeDemos = new HashMap<>();

    void startDemoTrip(String tripId, BusLine line, double initialRatio, PositionSink sink) {
        double totalLength = GeoMath.pathLengthMeters(line.getPath());
        SimulatedGpsProvider simulator = new SimulatedGpsProvider(
                line, totalLength * initialRatio, DEMO_STEP_METERS, DEMO_TICK_MS, true);

        SimulatedGpsProvider previous;
        synchronized (activeDemos) {
            ActiveDemo prev = activeDemos.put(tripId, new ActiveDemo(line.getId(), simulator));
            previous = prev == null ? null : prev.simulator;
        }
        if (previous != null) {
            previous.stop();
        }

        simulator.start(new LocationProvider.Callback() {
            @Override
            public void onLocationUpdate(GeoPoint position, float bearing) {
                sink.onDemoPosition(new VehiclePosition(
                        tripId, line.getId(), position, bearing, System.currentTimeMillis()));
            }
        });
    }

    void stopDemoTrip(String tripId) {
        ActiveDemo removed;
        synchronized (activeDemos) {
            removed = activeDemos.remove(tripId);
        }
        if (removed != null) {
            removed.simulator.stop();
        }
    }

    void updateRoadPathForLine(String lineId, List<GeoPoint> roadPath) {
        List<SimulatedGpsProvider> matching = new ArrayList<>();
        synchronized (activeDemos) {
            for (ActiveDemo demo : activeDemos.values()) {
                if (lineId.equals(demo.lineId)) {
                    matching.add(demo.simulator);
                }
            }
        }
        for (SimulatedGpsProvider simulator : matching) {
            simulator.updatePath(roadPath);
        }
    }

    private static final class ActiveDemo {
        final String lineId;
        final SimulatedGpsProvider simulator;

        ActiveDemo(String lineId, SimulatedGpsProvider simulator) {
            this.lineId = lineId;
            this.simulator = simulator;
        }
    }
}
