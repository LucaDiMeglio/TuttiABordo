package com.example.tuttiabordo.util;

import com.example.tuttiabordo.model.GeoPoint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Decodificatore Java puro (senza dipendenze {@code android.*}) del formato standard
 * <em>Google Encoded Polyline</em> (precisione 1e-5, ~1,1 m) usato per memorizzare in forma
 * compatta i tracciati stradali reali delle linee universitarie UNISA.
 */
public final class PolylineDecoder {

    private PolylineDecoder() {
    }

    /**
     * Decodifica una stringa in formato Google Encoded Polyline nella sequenza ordinata di
     * {@link GeoPoint}.
     *
     * <p><b>Precondizione:</b> {@code encoded} non deve essere {@code null} né vuota e deve
     * rispettare la codifica ASCII (caratteri {@code >= 63}).</p>
     * <p><b>Postcondizione:</b> restituisce una lista non modificabile e non vuota di punti
     * geografici validi.</p>
     *
     * @param encoded stringa codificata in formato Google Encoded Polyline
     * @return lista non modificabile dei punti decodificati
     * @throws IllegalArgumentException se {@code encoded} è nulla, vuota o malformata
     */
    public static List<GeoPoint> decode(String encoded) {
        if (encoded == null || encoded.isEmpty()) {
            throw new IllegalArgumentException("Encoded polyline obbligatoria");
        }
        List<GeoPoint> points = new ArrayList<>();
        int index = 0;
        int len = encoded.length();
        int lat = 0;
        int lng = 0;

        while (index < len) {
            int[] latRes = nextDelta(encoded, index);
            lat += latRes[0];
            index = latRes[1];

            if (index >= len) {
                throw new IllegalArgumentException("Encoded polyline troncata prima della longitudine");
            }
            int[] lngRes = nextDelta(encoded, index);
            lng += lngRes[0];
            index = lngRes[1];

            points.add(new GeoPoint(lat / 1e5, lng / 1e5));
        }

        if (points.isEmpty()) {
            throw new IllegalArgumentException("Encoded polyline senza punti validi");
        }
        return Collections.unmodifiableList(points);
    }

    private static int[] nextDelta(String encoded, int startIndex) {
        int index = startIndex;
        int len = encoded.length();
        int result = 0;
        int shift = 0;
        int b;
        do {
            if (index >= len) {
                throw new IllegalArgumentException("Encoded polyline troncata");
            }
            b = encoded.charAt(index++) - 63;
            if (b < 0) {
                throw new IllegalArgumentException("Carattere non valido nella polyline");
            }
            result |= (b & 0x1f) << shift;
            shift += 5;
        } while (b >= 0x20);
        int delta = (result & 1) != 0 ? ~(result >> 1) : (result >> 1);
        return new int[]{delta, index};
    }
}
