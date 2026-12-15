package com.example.tuttiabordo.domain;

import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.CrowdingReport;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.TripStatus;
import com.example.tuttiabordo.util.GeoMath;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Motore "Come arrivo a..." (Java puro): date origine, destinazione (fermata o coordinata
 * personalizzata Casa/Università), giorno della settimana e ora di partenza, propone soluzioni
 * dirette filtrando corse cancellate e giorni non validi e combinando tempi a piedi ({@link EtaCalculator})
 * con le previsioni di affollamento storico ({@link CrowdingAggregator}).
 */
public final class RoutePlanner {

    /** Massima distanza a piedi accettata per raggiungere la fermata di salita o dalla discesa. */
    public static final double MAX_WALK_METERS = 2000.0;

    /** Sotto questa distanza origine e destinazione sono considerate coincidenti. */
    public static final double SAME_PLACE_METERS = 50.0;

    private final List<BusLine> lines;
    private final Map<String, List<ScheduledTrip>> tripsByLine = new HashMap<>();
    private final List<CrowdingReport> reports;
    private final EtaCalculator etaCalculator = new EtaCalculator();
    private final CrowdingAggregator aggregator = new CrowdingAggregator();

    /**
     * @param lines   linee della rete
     * @param trips   corse programmate
     * @param reports storico dei report di affollamento
     * @throws IllegalArgumentException se una lista è null
     */
    public RoutePlanner(List<BusLine> lines, List<ScheduledTrip> trips, List<CrowdingReport> reports) {
        if (lines == null || trips == null || reports == null) {
            throw new IllegalArgumentException("Linee, corse e report sono obbligatori");
        }
        this.lines = new ArrayList<>(lines);
        this.reports = new ArrayList<>(reports);
        for (ScheduledTrip trip : trips) {
            tripsByLine.computeIfAbsent(trip.getLineId(), id -> new ArrayList<>()).add(trip);
        }
        for (List<ScheduledTrip> list : tripsByLine.values()) {
            list.sort(Comparator.comparingInt(ScheduledTrip::getDepartureMinute));
        }
    }

    /** @return true se origine e fermata di destinazione distano meno di {@link #SAME_PLACE_METERS} */
    public static boolean isAtDestination(GeoPoint origin, BusStop destination) {
        if (origin == null || destination == null) {
            throw new IllegalArgumentException("Origine e destinazione sono obbligatorie");
        }
        return isSamePlace(origin, destination.getPosition());
    }

    /** @return true se due coordinate distano meno di {@link #SAME_PLACE_METERS} */
    public static boolean isSamePlace(GeoPoint origin, GeoPoint destination) {
        if (origin == null || destination == null) {
            throw new IllegalArgumentException("Origine e destinazione sono obbligatorie");
        }
        return GeoMath.distanceMeters(origin, destination) < SAME_PLACE_METERS;
    }

    /**
     * Overload feriale di comodo (usa {@link DayOfWeek#MONDAY}) verso una fermata esatta.
     */
    public List<RouteOption> plan(GeoPoint origin, BusStop destination, int departureMinute) {
        return plan(origin, destination, DayOfWeek.MONDAY, departureMinute);
    }

    /**
     * Calcola le soluzioni dirette verso una fermata specifica in un dato giorno della settimana
     * (senza data di calendario esplicita, usa la validità dello stato odierno).
     *
     * @throws IllegalArgumentException se una precondizione è violata o origine e destinazione coincidono
     */
    public List<RouteOption> plan(GeoPoint origin, BusStop destination,
                                  DayOfWeek dayOfWeek, int departureMinute) {
        return planInternal(origin, destination, null, dayOfWeek, departureMinute);
    }

    /**
     * Calcola le soluzioni dirette verso una fermata specifica per una data di calendario precisa,
     * valutando cancellazioni e ritardi live esclusivamente per quella data.
     *
     * @throws IllegalArgumentException se una precondizione è violata o origine e destinazione coincidono
     */
    public List<RouteOption> plan(GeoPoint origin, BusStop destination,
                                  LocalDate date, int departureMinute) {
        if (date == null) {
            throw new IllegalArgumentException("La data è obbligatoria");
        }
        return planInternal(origin, destination, date, date.getDayOfWeek(), departureMinute);
    }

    private List<RouteOption> planInternal(GeoPoint origin, BusStop destination,
                                           LocalDate date, DayOfWeek dayOfWeek,
                                           int departureMinute) {
        validateTimeAndDay(dayOfWeek, departureMinute);
        if (isAtDestination(origin, destination)) {
            throw new IllegalArgumentException("Origine e destinazione coincidono");
        }
        double directWalk = GeoMath.distanceMeters(origin, destination.getPosition());
        List<RouteOption> options = new ArrayList<>();
        for (BusLine line : lines) {
            int destinationIndex = line.indexOfStop(destination.getId());
            if (destinationIndex <= 0) {
                continue;
            }
            RouteOption option = buildOption(line, origin, destination.getPosition(),
                    destinationIndex, 0.0, directWalk, date, dayOfWeek, departureMinute);
            if (option != null) {
                options.add(option);
            }
        }
        options.sort(RoutePlanner::compareOptions);
        return options;
    }

    /**
     * Calcola le soluzioni dirette verso una coordinata libera (es. Casa/Università), scegliendo
     * per ogni linea la fermata di discesa più vicina entro {@link #MAX_WALK_METERS}.
     *
     * @throws IllegalArgumentException se una precondizione è violata o i punti coincidono
     */
    public List<RouteOption> planToPoint(GeoPoint origin, GeoPoint destinationPoint,
                                         DayOfWeek dayOfWeek, int departureMinute) {
        return planToPointInternal(origin, destinationPoint, null, dayOfWeek, departureMinute);
    }

    /**
     * Calcola le soluzioni dirette verso una coordinata libera per una data di calendario precisa,
     * valutando cancellazioni e ritardi live esclusivamente per quella data.
     *
     * @throws IllegalArgumentException se una precondizione è violata o i punti coincidono
     */
    public List<RouteOption> planToPoint(GeoPoint origin, GeoPoint destinationPoint,
                                         LocalDate date, int departureMinute) {
        if (date == null) {
            throw new IllegalArgumentException("La data è obbligatoria");
        }
        return planToPointInternal(origin, destinationPoint, date, date.getDayOfWeek(), departureMinute);
    }

    private List<RouteOption> planToPointInternal(GeoPoint origin, GeoPoint destinationPoint,
                                                  LocalDate date, DayOfWeek dayOfWeek,
                                                  int departureMinute) {
        validateTimeAndDay(dayOfWeek, departureMinute);
        if (isSamePlace(origin, destinationPoint)) {
            throw new IllegalArgumentException("Origine e destinazione coincidono");
        }
        double directWalk = GeoMath.distanceMeters(origin, destinationPoint);
        List<RouteOption> options = new ArrayList<>();
        for (BusLine line : lines) {
            int destIndex = nearestStopIndex(line.getStops(), 1, line.getStops().size(), destinationPoint);
            if (destIndex <= 0) {
                continue;
            }
            double alightingWalk = GeoMath.distanceMeters(
                    line.getStops().get(destIndex).getPosition(), destinationPoint);
            if (alightingWalk > MAX_WALK_METERS) {
                continue;
            }
            RouteOption option = buildOption(line, origin, destinationPoint,
                    destIndex, alightingWalk, directWalk, date, dayOfWeek, departureMinute);
            if (option != null) {
                options.add(option);
            }
        }
        options.sort(RoutePlanner::compareOptions);
        return options;
    }

    private RouteOption buildOption(BusLine line, GeoPoint origin, GeoPoint destinationPoint,
                                    int destinationIndex, double alightingWalk, double directWalk,
                                    LocalDate date, DayOfWeek dayOfWeek, int departureMinute) {
        int boardingIndex = nearestStopIndex(line.getStops(), 0, destinationIndex, origin);
        if (boardingIndex < 0) {
            return null;
        }
        BusStop boarding = line.getStops().get(boardingIndex);
        BusStop alighting = line.getStops().get(destinationIndex);

        double boardingWalk = GeoMath.distanceMeters(origin, boarding.getPosition());
        // Scarta la soluzione se camminare fino/dalla fermata supera la soglia o conviene andare a piedi
        if (boardingWalk > MAX_WALK_METERS || (boardingWalk + alightingWalk) >= directWalk) {
            return null;
        }

        int walkMinutes = etaCalculator.walkingMinutes(boardingWalk);
        int alightingWalkMinutes = alightingWalk <= 0 ? 0 : etaCalculator.walkingMinutes(alightingWalk);
        int boardingOffset = etaCalculator.scheduledOffsetMinutes(line, boarding);
        int arrivalOffset = etaCalculator.scheduledOffsetMinutes(line, alighting);

        boolean applyLiveDelay = date == null || date.equals(LocalDate.now());
        ScheduledTrip trip = firstReachableTrip(
                line.getId(), date, dayOfWeek, applyLiveDelay,
                boardingOffset, departureMinute + walkMinutes);

        int effectiveDelay = (trip == null || !applyLiveDelay) ? 0 : trip.getDelayMinutes();
        int boardingMinute = trip == null
                ? RouteOption.NO_TIME
                : trip.getDepartureMinute() + boardingOffset + effectiveDelay;
        int arrivalMinute = trip == null
                ? RouteOption.NO_TIME
                : trip.getDepartureMinute() + arrivalOffset + effectiveDelay;

        int referenceMinute = trip == null
                ? departureMinute
                : Math.min(boardingMinute, 24 * 60 - 1);
        CrowdingForecast crowding = aggregator.forecast(
                reports, line.getId(), CrowdingAggregator.hourSlotOf(referenceMinute));

        return new RouteOption(
                line, boarding, alighting,
                (int) Math.round(boardingWalk), walkMinutes,
                (int) Math.round(alightingWalk), alightingWalkMinutes,
                trip, boardingMinute, arrivalMinute, crowding);
    }

    private static int nearestStopIndex(List<BusStop> stops, int fromInclusive, int toExclusive,
                                        GeoPoint target) {
        if (fromInclusive >= toExclusive) {
            return -1;
        }
        int bestIndex = fromInclusive;
        double bestDistance = GeoMath.distanceMeters(target, stops.get(fromInclusive).getPosition());
        for (int i = fromInclusive + 1; i < toExclusive; i++) {
            double distance = GeoMath.distanceMeters(target, stops.get(i).getPosition());
            if (distance < bestDistance) {
                bestDistance = distance;
                bestIndex = i;
            }
        }
        return bestIndex;
    }

    /** Prima corsa non cancellata nella data richiesta, valida nel giorno scelto e raggiungibile a piedi. */
    private ScheduledTrip firstReachableTrip(String lineId, LocalDate date, DayOfWeek dayOfWeek,
                                             boolean applyLiveDelay, int boardingOffset,
                                             int earliestBoardingMinute) {
        List<ScheduledTrip> trips = tripsByLine.get(lineId);
        if (trips == null) {
            return null;
        }
        for (ScheduledTrip trip : trips) {
            boolean cancelled = date != null
                    ? trip.isCancelledOn(date)
                    : trip.getStatus() == TripStatus.CANCELLED;
            if (cancelled || !trip.isValidOn(dayOfWeek)) {
                continue;
            }
            int delay = applyLiveDelay ? trip.getDelayMinutes() : 0;
            int effectiveBoarding = trip.getDepartureMinute() + boardingOffset + delay;
            if (effectiveBoarding >= earliestBoardingMinute) {
                return trip;
            }
        }
        return null;
    }

    private static void validateTimeAndDay(DayOfWeek dayOfWeek, int departureMinute) {
        if (dayOfWeek == null) {
            throw new IllegalArgumentException("Giorno della settimana obbligatorio");
        }
        if (departureMinute < 0 || departureMinute >= 24 * 60) {
            throw new IllegalArgumentException("Orario di partenza non valido: " + departureMinute);
        }
    }

    private static int compareOptions(RouteOption a, RouteOption b) {
        if (a.hasTrip() != b.hasTrip()) {
            return a.hasTrip() ? -1 : 1;
        }
        if (a.hasTrip()) {
            int byArrival = Integer.compare(a.getFinalArrivalMinute(), b.getFinalArrivalMinute());
            if (byArrival != 0) {
                return byArrival;
            }
        }
        return Integer.compare(
                a.getWalkMeters() + a.getAlightingWalkMeters(),
                b.getWalkMeters() + b.getAlightingWalkMeters());
    }
}
