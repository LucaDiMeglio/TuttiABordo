package com.example.tuttiabordo.domain;

import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.ScheduledTrip;

/**
 * Soluzione di viaggio proposta da {@link RoutePlanner}: tratto a piedi fino alla fermata di salita,
 * corsa consigliata, fermata di discesa ed eventuale tratto a piedi finale (per destinazioni Casa/Lavoro).
 * Oggetto valore immutabile.
 */
public final class RouteOption {

    /** Valore usato per gli orari quando non ci sono altre corse disponibili nel giorno scelto. */
    public static final int NO_TIME = -1;

    private final BusLine line;
    private final BusStop boardingStop;
    private final BusStop alightingStop;
    private final int walkMeters;
    private final int walkMinutes;
    private final int alightingWalkMeters;
    private final int alightingWalkMinutes;
    private final ScheduledTrip trip;
    private final int boardingMinute;
    private final int arrivalMinute;
    private final CrowdingForecast crowding;

    RouteOption(BusLine line, BusStop boardingStop, BusStop alightingStop,
                int walkMeters, int walkMinutes,
                int alightingWalkMeters, int alightingWalkMinutes,
                ScheduledTrip trip, int boardingMinute, int arrivalMinute,
                CrowdingForecast crowding) {
        this.line = line;
        this.boardingStop = boardingStop;
        this.alightingStop = alightingStop;
        this.walkMeters = walkMeters;
        this.walkMinutes = walkMinutes;
        this.alightingWalkMeters = alightingWalkMeters;
        this.alightingWalkMinutes = alightingWalkMinutes;
        this.trip = trip;
        this.boardingMinute = boardingMinute;
        this.arrivalMinute = arrivalMinute;
        this.crowding = crowding;
    }

    public BusLine getLine() {
        return line;
    }

    public BusStop getBoardingStop() {
        return boardingStop;
    }

    public BusStop getAlightingStop() {
        return alightingStop;
    }

    public int getWalkMeters() {
        return walkMeters;
    }

    public int getWalkMinutes() {
        return walkMinutes;
    }

    /** @return metri a piedi dalla fermata di discesa alla destinazione finale (0 se fermata esatta) */
    public int getAlightingWalkMeters() {
        return alightingWalkMeters;
    }

    /** @return minuti a piedi dalla fermata di discesa alla destinazione finale */
    public int getAlightingWalkMinutes() {
        return alightingWalkMinutes;
    }

    /** @return true se esiste ancora una corsa utile nel giorno scelto */
    public boolean hasTrip() {
        return trip != null;
    }

    /** @return corsa consigliata, oppure null se {@link #hasTrip()} è false */
    public ScheduledTrip getTrip() {
        return trip;
    }

    /** @return orario di passaggio alla fermata di salita, oppure {@link #NO_TIME} */
    public int getBoardingMinute() {
        return boardingMinute;
    }

    /** @return orario di arrivo alla fermata di discesa, oppure {@link #NO_TIME} */
    public int getArrivalMinute() {
        return arrivalMinute;
    }

    /** @return orario di arrivo alla destinazione finale (incluso tratto finale a piedi) */
    public int getFinalArrivalMinute() {
        return hasTrip() ? arrivalMinute + alightingWalkMinutes : NO_TIME;
    }

    /** @return minuti a bordo, oppure {@link #NO_TIME} se non c'è una corsa */
    public int getRideMinutes() {
        return hasTrip() ? arrivalMinute - boardingMinute : NO_TIME;
    }

    /** @return affollamento previsto per la fascia oraria della corsa (o dell'orario richiesto) */
    public CrowdingForecast getCrowding() {
        return crowding;
    }

    /**
     * @return presentazione unificata dell'affollamento (priorità al dato live della corsa
     * rispetto allo storico; nascosta se nessun dato è disponibile)
     */
    public CrowdingPresentation getCrowdingPresentation() {
        return CrowdingPresentation.resolve(
                trip != null ? trip.getLiveCrowdingLevel() : null, crowding);
    }
}
