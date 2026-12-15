package com.example.tuttiabordo.domain;

import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.TripStatus;
import com.example.tuttiabordo.model.VehiclePosition;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Calcola la timeline fermata-per-fermata di una corsa confrontando l'orario programmato
 * con quello stimato in tempo reale (posizione GPS via {@link EtaCalculator} e ritardo segnalato).
 * Classe Java pura (zero dipendenze Android), stateless e thread-safe.
 */
public final class TripScheduleCalculator {

    private final EtaCalculator etaCalculator = new EtaCalculator();

    /**
     * Genera la sequenza ordinata di {@link StopScheduleEntry} dal capolinea di partenza a quello
     * di arrivo, marcando ogni fermata come {@code PASSED}, {@code NEXT} o {@code UPCOMING}.
     *
     * @param trip               corsa di interesse
     * @param line               linea associata alla corsa
     * @param vehiclePosition    posizione GPS live del mezzo, oppure {@code null} se non in corsa
     * @param activeDelayMinutes eventuale ritardo segnalato tramite avviso attivo (&ge; 0)
     * @return vista non modificabile della timeline fermata per fermata
     * @throws IllegalArgumentException se una precondizione è violata
     */
    public List<StopScheduleEntry> calculate(ScheduledTrip trip, BusLine line,
                                             VehiclePosition vehiclePosition,
                                             int activeDelayMinutes) {
        if (trip == null || line == null) {
            throw new IllegalArgumentException("Corsa e linea sono obbligatorie");
        }
        if (!trip.getLineId().equals(line.getId())) {
            throw new IllegalArgumentException("La corsa " + trip.getId() + " non appartiene alla linea " + line.getId());
        }
        if (activeDelayMinutes < 0) {
            throw new IllegalArgumentException("Il ritardo attivo non può essere negativo");
        }

        List<BusStop> stops = line.getStops();
        List<StopScheduleEntry> entries = new ArrayList<>(stops.size());

        // Corsa cancellata: nessuna stima live né avanzamento attivo
        if (trip.getStatus() == TripStatus.CANCELLED) {
            for (BusStop stop : stops) {
                int scheduled = trip.getDepartureMinute() + etaCalculator.scheduledOffsetMinutes(line, stop);
                entries.add(new StopScheduleEntry(stop, scheduled, scheduled, 0, false, StopProgressStatus.UPCOMING));
            }
            return Collections.unmodifiableList(entries);
        }

        // Corsa completata: tutte le fermate risultano superate
        if (trip.getStatus() == TripStatus.COMPLETED) {
            for (BusStop stop : stops) {
                int scheduled = trip.getDepartureMinute() + etaCalculator.scheduledOffsetMinutes(line, stop);
                entries.add(new StopScheduleEntry(stop, scheduled, scheduled, 0, false, StopProgressStatus.PASSED));
            }
            return Collections.unmodifiableList(entries);
        }

        int effectiveDelay = Math.max(trip.getDelayMinutes(), activeDelayMinutes);
        boolean hasLiveTracking = vehiclePosition != null || trip.isLive() || effectiveDelay > 0;
        int nextIndex = vehiclePosition != null
                ? etaCalculator.nextStopIndex(line, vehiclePosition.getPosition())
                : -2; // -2 indica assenza GPS (distinto da -1 = capolinea raggiunto)

        for (int i = 0; i < stops.size(); i++) {
            BusStop stop = stops.get(i);
            int scheduled = trip.getDepartureMinute() + etaCalculator.scheduledOffsetMinutes(line, stop);
            StopProgressStatus progress = resolveProgress(i, nextIndex);
            int estimated = hasLiveTracking ? scheduled + effectiveDelay : scheduled;
            int delay = hasLiveTracking ? effectiveDelay : 0;

            entries.add(new StopScheduleEntry(stop, scheduled, estimated, delay, hasLiveTracking, progress));
        }
        return Collections.unmodifiableList(entries);
    }

    private static StopProgressStatus resolveProgress(int stopIndex, int nextIndex) {
        if (nextIndex == -2) {
            return StopProgressStatus.UPCOMING;
        }
        if (nextIndex == -1) {
            return StopProgressStatus.PASSED;
        }
        if (stopIndex < nextIndex) {
            return StopProgressStatus.PASSED;
        }
        if (stopIndex == nextIndex) {
            return StopProgressStatus.NEXT;
        }
        return StopProgressStatus.UPCOMING;
    }
}
