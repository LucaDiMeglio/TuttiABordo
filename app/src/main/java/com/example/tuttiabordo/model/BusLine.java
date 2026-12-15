package com.example.tuttiabordo.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Linea di autobus <b>orientata</b>: la sequenza delle fermate va dal capolinea di partenza
 * a quello di arrivo. La direzione opposta è modellata come una linea distinta con lo stesso codice.
 * <p>
 * Ogni fermata ha un offset schedulato in minuti rispetto alla partenza dal capolinea ({@code stopOffsetMinutes}),
 * mentre {@code path} contiene i waypoint stradali usati per il disegno cartografico e il tracciamento live.
 */
public final class BusLine {

    private final String id;
    private final String code;
    private final String name;
    private final String colorHex;
    private final double averageSpeedKmh;
    private final List<BusStop> stops;
    private final List<Integer> stopOffsetMinutes;
    private final List<GeoPoint> path;

    /**
     * Costruttore compatibile che genera automaticamente offset nulli solo quando non forniti
     * (in tal caso {@link #hasExplicitStopOffsets()} restituisce {@code false}).
     */
    public BusLine(String id, String code, String name, String colorHex, double averageSpeedKmh,
                   List<BusStop> stops, List<GeoPoint> path) {
        this(id, code, name, colorHex, averageSpeedKmh, stops, null, path);
    }

    /**
     * @param id                identificativo univoco (es. "17A")
     * @param code              codice commerciale mostrato all'utente (es. "17")
     * @param name              descrizione breve della direzione (es. "Salerno → Fisciano")
     * @param colorHex          colore della linea in formato {@code #RRGGBB}
     * @param averageSpeedKmh   velocità commerciale media usata per stime ETA live
     * @param stops             fermate ordinate nel verso di percorrenza
     * @param stopOffsetMinutes minuti programmati da capolinea per ciascuna fermata (null se non definiti)
     * @param path              waypoint stradali del tracciato nel verso di percorrenza
     * @throws IllegalArgumentException se un parametro viola le precondizioni
     *                                  Precondizione: almeno 2 fermate, almeno 2 waypoint, velocità &gt; 0,
     *                                  e se {@code stopOffsetMinutes != null} deve avere stessa dimensione di
     *                                  {@code stops}, iniziare da 0 ed essere non decrescente.
     */
    public BusLine(String id, String code, String name, String colorHex, double averageSpeedKmh,
                   List<BusStop> stops, List<Integer> stopOffsetMinutes, List<GeoPoint> path) {
        requireText(id, "id");
        requireText(code, "code");
        requireText(name, "name");
        requireText(colorHex, "colorHex");
        if (!(averageSpeedKmh > 0)) {
            throw new IllegalArgumentException("La velocità media deve essere positiva");
        }
        if (stops == null || stops.size() < 2) {
            throw new IllegalArgumentException("Una linea richiede almeno due fermate");
        }
        if (path == null || path.size() < 2) {
            throw new IllegalArgumentException("Il tracciato richiede almeno due punti");
        }
        if (stopOffsetMinutes != null) {
            validateOffsets(stopOffsetMinutes, stops.size());
        }
        this.id = id;
        this.code = code;
        this.name = name;
        this.colorHex = colorHex;
        this.averageSpeedKmh = averageSpeedKmh;
        this.stops = Collections.unmodifiableList(new ArrayList<>(stops));
        this.stopOffsetMinutes = stopOffsetMinutes == null
                ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(stopOffsetMinutes));
        this.path = Collections.unmodifiableList(new ArrayList<>(path));
    }

    private static void validateOffsets(List<Integer> offsets, int expectedSize) {
        if (offsets.size() != expectedSize) {
            throw new IllegalArgumentException("Gli offset fermate devono corrispondere al numero di fermate");
        }
        int prev = -1;
        for (int i = 0; i < offsets.size(); i++) {
            Integer value = offsets.get(i);
            if (value == null || value < 0 || (i == 0 && value != 0) || value < prev) {
                throw new IllegalArgumentException("Offset fermate non validi all'indice " + i);
            }
            prev = value;
        }
    }

    private static void requireText(String value, String field) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("Campo obbligatorio: " + field);
        }
    }

    public String getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getColorHex() {
        return colorHex;
    }

    public double getAverageSpeedKmh() {
        return averageSpeedKmh;
    }

    /** @return vista non modificabile delle fermate ordinate */
    public List<BusStop> getStops() {
        return stops;
    }

    /** @return true se la linea dispone di offset espliciti per ciascuna fermata */
    public boolean hasExplicitStopOffsets() {
        return stopOffsetMinutes.size() == stops.size();
    }

    /** @return vista non modificabile degli offset in minuti (vuota se non specificati) */
    public List<Integer> getStopOffsetMinutes() {
        return stopOffsetMinutes;
    }

    /**
     * @param stopIndex indice della fermata in {@link #getStops()}
     * @return minuti schedulati dal capolinea, oppure -1 se gli offset espliciti non sono definiti
     * @throws IndexOutOfBoundsException se l'indice è fuori range
     */
    public int getStopOffsetMinutes(int stopIndex) {
        if (!hasExplicitStopOffsets()) {
            return -1;
        }
        return stopOffsetMinutes.get(stopIndex);
    }

    /** @return vista non modificabile dei waypoint del tracciato */
    public List<GeoPoint> getPath() {
        return path;
    }

    /** @return copia della linea con un tracciato stradale aggiornato (es. da OSRM) */
    public BusLine withPath(List<GeoPoint> updatedPath) {
        List<Integer> offsets = hasExplicitStopOffsets() ? stopOffsetMinutes : null;
        return new BusLine(id, code, name, colorHex, averageSpeedKmh, stops, offsets, updatedPath);
    }

    /** @return il capolinea di arrivo, usato come indicazione di direzione */
    public BusStop getTerminus() {
        return stops.get(stops.size() - 1);
    }

    /** @return indice della fermata nella sequenza, oppure -1 se la linea non la serve */
    public int indexOfStop(String stopId) {
        for (int i = 0; i < stops.size(); i++) {
            if (stops.get(i).getId().equals(stopId)) {
                return i;
            }
        }
        return -1;
    }

    public boolean servesStop(String stopId) {
        return indexOfStop(stopId) >= 0;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof BusLine)) return false;
        return id.equals(((BusLine) o).id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "Linea " + code + " " + name;
    }
}
