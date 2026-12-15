package com.example.tuttiabordo.domain;

import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.util.GeoMath;

import java.util.List;
import java.util.OptionalInt;

/**
 * Calcola tempi stimati di arrivo (ETA) e avanzamento di un mezzo lungo la polilinea della linea.
 * Usa la distanza lungo il percorso (ascissa curvilinea) tramite {@link GeoMath} e non la linea
 * d'aria, evitando errori su strade tortuose o doppie carreggiate. Classe stateless e thread-safe.
 */
public final class EtaCalculator {

    /** Velocità media di un pedone, usata per i tratti a piedi. */
    public static final double WALKING_SPEED_KMH = 4.8;

    /**
     * Tolleranza entro cui un mezzo è considerato "alla fermata": assorbe l'imprecisione GPS
     * e la distanza tra la fermata reale e il tracciato.
     */
    static final double STOP_TOLERANCE_METERS = 40.0;

    /**
     * Converte una distanza in minuti di viaggio, arrotondando per eccesso.
     *
     * @param distanceMeters distanza da percorrere in metri
     * @param speedKmh       velocità media in km/h
     * @return minuti interi necessari (0 se la distanza è nulla)
     * @throws IllegalArgumentException se la distanza è negativa o la velocità non è positiva
     *                                  Precondizione: distanceMeters &ge; 0 e speedKmh &gt; 0.
     */
    public int minutesFor(double distanceMeters, double speedKmh) {
        if (Double.isNaN(distanceMeters) || distanceMeters < 0) {
            throw new IllegalArgumentException("La distanza non può essere negativa");
        }
        if (Double.isNaN(speedKmh) || speedKmh <= 0) {
            throw new IllegalArgumentException("La velocità deve essere positiva");
        }
        double metersPerMinute = speedKmh * 1000.0 / 60.0;
        return (int) Math.ceil(distanceMeters / metersPerMinute);
    }

    /**
     * Converte una distanza pedonale in minuti usando {@link #WALKING_SPEED_KMH}.
     *
     * @param distanceMeters distanza a piedi in metri (&ge; 0)
     * @return minuti necessari a percorrere a piedi la distanza indicata
     * @throws IllegalArgumentException se {@code distanceMeters < 0} o {@code NaN}
     */
    public int walkingMinutes(double distanceMeters) {
        return minutesFor(distanceMeters, WALKING_SPEED_KMH);
    }

    /**
     * Stima i minuti necessari al mezzo per raggiungere una fermata della sua linea.
     * Restituisce minuti &ge; 0 se la fermata è davanti al mezzo o entro {@link #STOP_TOLERANCE_METERS},
     * altrimenti {@link OptionalInt#empty()} se il mezzo l'ha già superata.
     *
     * @param line        linea su cui viaggia il mezzo
     * @param busPosition posizione attuale del mezzo
     * @param stop        fermata di interesse
     * @return minuti stimati, oppure {@link OptionalInt#empty()} se il mezzo ha già superato la fermata
     * @throws IllegalArgumentException se un parametro è null o la linea non serve la fermata
     */
    public OptionalInt etaToStop(BusLine line, GeoPoint busPosition, BusStop stop) {
        requireNonNull(line, busPosition, stop);
        if (!line.servesStop(stop.getId())) {
            throw new IllegalArgumentException("La linea " + line.getId() + " non serve " + stop.getId());
        }
        double remaining = remainingMeters(line, busPosition, stop);
        // Oltre -40 m la fermata è considerata superata (la tolleranza assorbe il rumore GPS alla palina).
        if (remaining < -STOP_TOLERANCE_METERS) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(minutesFor(Math.max(0, remaining), line.getAverageSpeedKmh()));
    }

    /**
     * Distanza lungo il percorso tra la posizione del mezzo e la fermata.
     *
     * @param line        linea di riferimento
     * @param busPosition posizione attuale del mezzo
     * @param stop        fermata di interesse
     * @return metri residui; valore negativo se la fermata è già stata superata
     * @throws IllegalArgumentException se un parametro è null
     */
    public double remainingMeters(BusLine line, GeoPoint busPosition, BusStop stop) {
        requireNonNull(line, busPosition, stop);
        List<GeoPoint> path = line.getPath();
        return GeoMath.distanceAlongPath(path, stop.getPosition())
                - GeoMath.distanceAlongPath(path, busPosition);
    }

    /**
     * Minuti di percorrenza programmati dal capolinea di partenza fino alla fermata.
     * Se la linea definisce offset espliciti da tabella usa quelli, altrimenti li stima
     * geometricamente con la velocità commerciale della linea.
     *
     * @param line linea di riferimento
     * @param stop fermata servita dalla linea
     * @return offset schedulato in minuti dal capolinea (&ge; 0)
     * @throws IllegalArgumentException se un parametro è null o la linea non serve la fermata
     */
    public int scheduledOffsetMinutes(BusLine line, BusStop stop) {
        if (line == null || stop == null) {
            throw new IllegalArgumentException("Linea e fermata sono obbligatorie");
        }
        int index = line.indexOfStop(stop.getId());
        if (index < 0) {
            throw new IllegalArgumentException("La linea " + line.getId() + " non serve " + stop.getId());
        }
        if (line.hasExplicitStopOffsets()) {
            return line.getStopOffsetMinutes(index);
        }
        double along = GeoMath.distanceAlongPath(line.getPath(), stop.getPosition());
        return minutesFor(along, line.getAverageSpeedKmh());
    }

    /**
     * Individua la prossima fermata non ancora raggiunta dal mezzo.
     *
     * @param line        linea percorsa dal mezzo
     * @param busPosition posizione attuale del mezzo
     * @return indice della prossima fermata, oppure -1 se il mezzo è al capolinea di arrivo
     * @throws IllegalArgumentException se un parametro è null
     */
    public int nextStopIndex(BusLine line, GeoPoint busPosition) {
        if (line == null || busPosition == null) {
            throw new IllegalArgumentException("Linea e posizione sono obbligatorie");
        }
        double busAlong = GeoMath.distanceAlongPath(line.getPath(), busPosition);
        List<BusStop> stops = line.getStops();
        for (int i = 0; i < stops.size(); i++) {
            double stopAlong = GeoMath.distanceAlongPath(line.getPath(), stops.get(i).getPosition());
            if (stopAlong > busAlong + STOP_TOLERANCE_METERS) {
                return i;
            }
        }
        return -1;
    }

    private static void requireNonNull(BusLine line, GeoPoint position, BusStop stop) {
        if (line == null || position == null || stop == null) {
            throw new IllegalArgumentException("Linea, posizione e fermata sono obbligatorie");
        }
    }
}
