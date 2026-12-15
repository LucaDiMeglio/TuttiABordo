package com.example.tuttiabordo.domain;

import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.TripStatus;
import com.example.tuttiabordo.model.VehiclePosition;
import com.example.tuttiabordo.util.GeoMath;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Calcola distanza a piedi e prossimi passaggi per le fermate attorno a una posizione data,
 * ordinandole per distanza crescente. Logica Java pura senza dipendenze Android.
 */
public final class NearbyStopsFinder {

    private final EtaCalculator etaCalculator = new EtaCalculator();

    /**
     * Ordina le fermate per distanza crescente da {@code origin} e individua per ciascuna
     * il prossimo pullman in arrivo, dando priorità ai mezzi tracciati live ({@link VehiclePosition})
     * rispetto alle corse solo programmate.
     *
     * @param origin    coordinate di riferimento dell'utente
     * @param stops     fermate della rete
     * @param lines     linee orientate della rete
     * @param trips     corse programmate
     * @param vehicles  posizioni GPS live correnti
     * @param dayOfWeek giorno della settimana corrente
     * @param nowMinute minuto corrente dalla mezzanotte in [0, 1439]
     * @return riepilogo delle fermate ordinate per distanza crescente
     * @throws IllegalArgumentException se una precondizione è violata
     */
    public List<NearbyStopInfo> findNearby(GeoPoint origin, List<BusStop> stops, List<BusLine> lines,
                                           List<ScheduledTrip> trips, List<VehiclePosition> vehicles,
                                           DayOfWeek dayOfWeek, int nowMinute) {
        if (origin == null || stops == null || lines == null || trips == null
                || vehicles == null || dayOfWeek == null) {
            throw new IllegalArgumentException("Origine, dataset e giorno sono obbligatori");
        }
        if (nowMinute < 0 || nowMinute >= 24 * 60) {
            throw new IllegalArgumentException("Orario corrente non valido: " + nowMinute);
        }

        Map<String, BusLine> linesById = new HashMap<>();
        for (BusLine line : lines) {
            linesById.put(line.getId(), line);
        }
        Map<String, ScheduledTrip> tripsById = new HashMap<>();
        for (ScheduledTrip trip : trips) {
            tripsById.put(trip.getId(), trip);
        }

        List<NearbyStopInfo> results = new ArrayList<>(stops.size());
        for (BusStop stop : stops) {
            double distance = GeoMath.distanceMeters(origin, stop.getPosition());
            int walkMeters = (int) Math.round(distance);
            int walkMinutes = etaCalculator.walkingMinutes(distance);

            List<BusLine> serving = new ArrayList<>();
            for (BusLine line : lines) {
                if (line.servesStop(stop.getId())) {
                    serving.add(line);
                }
            }

            ArrivalCandidate next = findBestArrival(stop, serving, linesById, trips, tripsById,
                    vehicles, dayOfWeek, nowMinute);

            if (next != null) {
                results.add(new NearbyStopInfo(stop, walkMeters, walkMinutes, serving,
                        next.line, next.tripId, next.scheduledMinute, next.estimatedMinute,
                        next.delayMinutes, next.etaMinutes, next.liveTracked));
            } else {
                results.add(new NearbyStopInfo(stop, walkMeters, walkMinutes, serving,
                        null, null, NearbyStopInfo.NO_TIME, NearbyStopInfo.NO_TIME,
                        0, NearbyStopInfo.NO_TIME, false));
            }
        }

        results.sort(Comparator.comparingInt(NearbyStopInfo::getDistanceMeters)
                .thenComparing(info -> info.getStop().getName()));
        return results;
    }

    /**
     * Calcola l'elenco ordinato dei prossimi passaggi (prima GPS live ordinati per ETA,
     * poi corse programmate residue non duplicate della giornata) per una specifica fermata.
     * <p>
     * Precondizione: parametri non null, {@code 0 <= nowMinute <= 1439}, {@code maxResults > 0}.
     * Postcondizione: restituisce al più {@code maxResults} arrivi non cancellati.
     *
     * @param stop       fermata di interesse
     * @param lines      linee della rete
     * @param trips      corse programmate
     * @param vehicles   veicoli con posizione GPS live
     * @param dayOfWeek  giorno della settimana
     * @param nowMinute  minuto corrente dalla mezzanotte in [0, 1439]
     * @param maxResults numero massimo di passaggi da restituire (&gt; 0)
     * @return lista ordinata dei prossimi passaggi alla fermata
     * @throws IllegalArgumentException se una precondizione è violata
     */
    public List<StopArrival> findArrivalsForStop(BusStop stop, List<BusLine> lines,
                                                 List<ScheduledTrip> trips,
                                                 List<VehiclePosition> vehicles,
                                                 DayOfWeek dayOfWeek, int nowMinute,
                                                 int maxResults) {
        if (stop == null || lines == null || trips == null || vehicles == null || dayOfWeek == null) {
            throw new IllegalArgumentException("Fermata, dataset e giorno sono obbligatori");
        }
        if (nowMinute < 0 || nowMinute >= 24 * 60 || maxResults <= 0) {
            throw new IllegalArgumentException("Orario corrente o limite risultati non validi");
        }

        Map<String, BusLine> linesById = new HashMap<>();
        for (BusLine line : lines) {
            linesById.put(line.getId(), line);
        }
        Map<String, ScheduledTrip> tripsById = new HashMap<>();
        for (ScheduledTrip trip : trips) {
            tripsById.put(trip.getId(), trip);
        }

        List<StopArrival> liveArrivals = new ArrayList<>();
        Set<String> liveTripIds = new HashSet<>();
        for (VehiclePosition vehicle : vehicles) {
            BusLine line = linesById.get(vehicle.getLineId());
            if (line == null || !line.servesStop(stop.getId())) {
                continue;
            }
            ScheduledTrip trip = tripsById.get(vehicle.getTripId());
            if (trip != null && trip.isCancelled()) {
                continue;
            }
            OptionalInt etaOpt = etaCalculator.etaToStop(line, vehicle.getPosition(), stop);
            if (!etaOpt.isPresent()) {
                continue;
            }
            int eta = etaOpt.getAsInt();
            int delay = trip != null ? trip.getDelayMinutes() : 0;
            int passMinute = nowMinute + eta;
            liveArrivals.add(new StopArrival(line, vehicle.getTripId(), eta, passMinute, delay, true));
            liveTripIds.add(vehicle.getTripId());
        }
        liveArrivals.sort(Comparator.comparingInt(StopArrival::getEtaMinutes));

        List<StopArrival> scheduledArrivals = new ArrayList<>();
        for (ScheduledTrip trip : trips) {
            if (trip.isCancelled() || liveTripIds.contains(trip.getId()) || !trip.isValidOn(dayOfWeek)) {
                continue;
            }
            BusLine line = linesById.get(trip.getLineId());
            if (line == null || !line.servesStop(stop.getId())) {
                continue;
            }
            int passMinute = trip.getDepartureMinute()
                    + etaCalculator.scheduledOffsetMinutes(line, stop)
                    + trip.getDelayMinutes();
            if (passMinute < nowMinute) {
                continue;
            }
            scheduledArrivals.add(new StopArrival(
                    line, trip.getId(), passMinute - nowMinute, passMinute, trip.getDelayMinutes(), false));
        }
        scheduledArrivals.sort(Comparator.comparingInt(StopArrival::getPassMinute));

        List<StopArrival> combined = new ArrayList<>(Math.min(maxResults, liveArrivals.size() + scheduledArrivals.size()));
        for (StopArrival arrival : liveArrivals) {
            if (combined.size() >= maxResults) {
                break;
            }
            combined.add(arrival);
        }
        for (StopArrival arrival : scheduledArrivals) {
            if (combined.size() >= maxResults) {
                break;
            }
            combined.add(arrival);
        }
        return combined;
    }

    private ArrivalCandidate findBestArrival(BusStop stop, List<BusLine> servingLines,
                                             Map<String, BusLine> linesById,
                                             List<ScheduledTrip> trips,
                                             Map<String, ScheduledTrip> tripsById,
                                             List<VehiclePosition> vehicles,
                                             DayOfWeek dayOfWeek, int nowMinute) {
        ArrivalCandidate bestLive = null;
        for (VehiclePosition vehicle : vehicles) {
            BusLine line = linesById.get(vehicle.getLineId());
            if (line == null || !line.servesStop(stop.getId())) {
                continue;
            }
            ScheduledTrip trip = tripsById.get(vehicle.getTripId());
            if (trip != null && trip.isCancelled()) {
                continue;
            }
            OptionalInt etaOpt = etaCalculator.etaToStop(line, vehicle.getPosition(), stop);
            if (!etaOpt.isPresent()) {
                continue;
            }
            int etaMin = etaOpt.getAsInt();
            int offset = etaCalculator.scheduledOffsetMinutes(line, stop);
            int delay = trip != null ? trip.getDelayMinutes() : 0;
            int scheduled = trip != null ? trip.getDepartureMinute() + offset : nowMinute + etaMin;
            int estimated = trip != null ? scheduled + delay : nowMinute + etaMin;
            if (bestLive == null || etaMin < bestLive.etaMinutes) {
                bestLive = new ArrivalCandidate(line, vehicle.getTripId(),
                        scheduled, estimated, delay, etaMin, true);
            }
        }
        if (bestLive != null) {
            return bestLive;
        }

        // Nessun mezzo live in avvicinamento: cerca la prossima partenza schedulata valida nel giorno
        ArrivalCandidate bestScheduled = null;
        for (ScheduledTrip trip : trips) {
            if (trip.getStatus() == TripStatus.CANCELLED || !trip.isValidOn(dayOfWeek)) {
                continue;
            }
            BusLine line = linesById.get(trip.getLineId());
            if (line == null || !servingLines.contains(line)) {
                continue;
            }
            int scheduled = trip.getDepartureMinute() + etaCalculator.scheduledOffsetMinutes(line, stop);
            int estimated = scheduled + trip.getDelayMinutes();
            if (estimated < nowMinute) {
                continue;
            }
            int etaMin = estimated - nowMinute;
            if (bestScheduled == null || estimated < bestScheduled.estimatedMinute) {
                bestScheduled = new ArrivalCandidate(line, trip.getId(),
                        scheduled, estimated, trip.getDelayMinutes(), etaMin, false);
            }
        }
        return bestScheduled;
    }

    private static final class ArrivalCandidate {
        final BusLine line;
        final String tripId;
        final int scheduledMinute;
        final int estimatedMinute;
        final int delayMinutes;
        final int etaMinutes;
        final boolean liveTracked;

        ArrivalCandidate(BusLine line, String tripId, int scheduledMinute, int estimatedMinute,
                         int delayMinutes, int etaMinutes, boolean liveTracked) {
            this.line = line;
            this.tripId = tripId;
            this.scheduledMinute = scheduledMinute;
            this.estimatedMinute = estimatedMinute;
            this.delayMinutes = delayMinutes;
            this.etaMinutes = etaMinutes;
            this.liveTracked = liveTracked;
        }
    }
}
