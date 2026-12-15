package com.example.tuttiabordo.util;

import com.example.tuttiabordo.model.GeoPoint;

import java.util.List;

/**
 * Funzioni geometriche su coordinate geografiche (Java puro, senza dipendenze Android).
 */
public final class GeoMath {

    /** Raggio medio terrestre in metri. */
    public static final double EARTH_RADIUS_METERS = 6_371_000.0;

    private GeoMath() {
    }

    /**
     * Distanza sulla superficie terrestre tra due punti calcolata con la formula di Haversine.
     *
     * @return distanza in metri (&ge; 0)
     * @throws IllegalArgumentException se uno dei punti è null
     */
    public static double distanceMeters(GeoPoint a, GeoPoint b) {
        if (a == null || b == null) {
            throw new IllegalArgumentException("I punti non possono essere null");
        }
        double lat1 = Math.toRadians(a.getLatitude());
        double lat2 = Math.toRadians(b.getLatitude());
        double dLat = lat2 - lat1;
        double dLon = Math.toRadians(b.getLongitude() - a.getLongitude());
        // h = sin²(Δφ/2) + cos φ1 · cos φ2 · sin²(Δλ/2); d = 2R · asin(√h)
        double h = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * EARTH_RADIUS_METERS * Math.asin(Math.min(1.0, Math.sqrt(h)));
    }

    /**
     * @return lunghezza complessiva della polilinea in metri
     * @throws IllegalArgumentException se il tracciato è null o ha meno di 2 punti
     */
    public static double pathLengthMeters(List<GeoPoint> path) {
        requirePath(path);
        double total = 0;
        for (int i = 1; i < path.size(); i++) {
            total += distanceMeters(path.get(i - 1), path.get(i));
        }
        return total;
    }

    /**
     * Proietta un punto sulla polilinea e restituisce la distanza dall'inizio del tracciato fino
     * alla proiezione (ascissa curvilinea in [0, {@link #pathLengthMeters(List)}]).
     *
     * @throws IllegalArgumentException se il tracciato ha meno di 2 punti o il punto è null
     */
    public static double distanceAlongPath(List<GeoPoint> path, GeoPoint point) {
        requirePath(path);
        if (point == null) {
            throw new IllegalArgumentException("Il punto non può essere null");
        }
        double bestSquaredDistance = Double.MAX_VALUE;
        double bestAlong = 0;
        double travelled = 0;
        for (int i = 1; i < path.size(); i++) {
            GeoPoint a = path.get(i - 1);
            GeoPoint b = path.get(i);
            // Proiezione equirettangolare locale centrata in "a": per segmenti di pochi km
            // l'errore è trascurabile e il calcolo resta un semplice prodotto scalare in 2D.
            double cosLat = Math.cos(Math.toRadians(a.getLatitude()));
            double bx = Math.toRadians(b.getLongitude() - a.getLongitude()) * cosLat;
            double by = Math.toRadians(b.getLatitude() - a.getLatitude());
            double px = Math.toRadians(point.getLongitude() - a.getLongitude()) * cosLat;
            double py = Math.toRadians(point.getLatitude() - a.getLatitude());
            double segmentSquared = bx * bx + by * by;
            double t = segmentSquared == 0 ? 0 : (px * bx + py * by) / segmentSquared;
            t = Math.max(0, Math.min(1, t));
            double dx = px - t * bx;
            double dy = py - t * by;
            double squaredDistance = dx * dx + dy * dy;
            double segmentLength = distanceMeters(a, b);
            if (squaredDistance < bestSquaredDistance) {
                bestSquaredDistance = squaredDistance;
                bestAlong = travelled + t * segmentLength;
            }
            travelled += segmentLength;
        }
        return bestAlong;
    }

    /**
     * Restituisce il punto che si trova alla distanza indicata dall'inizio del tracciato.
     * Valori fuori dall'intervallo [0, lunghezza] vengono limitati agli estremi.
     *
     * @throws IllegalArgumentException se il tracciato non è valido
     */
    public static GeoPoint pointAtDistance(List<GeoPoint> path, double meters) {
        requirePath(path);
        if (meters <= 0) {
            return path.get(0);
        }
        double travelled = 0;
        for (int i = 1; i < path.size(); i++) {
            GeoPoint a = path.get(i - 1);
            GeoPoint b = path.get(i);
            double segment = distanceMeters(a, b);
            if (travelled + segment >= meters) {
                double fraction = segment == 0 ? 0 : (meters - travelled) / segment;
                return interpolate(a, b, fraction);
            }
            travelled += segment;
        }
        return path.get(path.size() - 1);
    }

    /** Interpolazione lineare tra due punti vicini (fraction in [0, 1]). */
    public static GeoPoint interpolate(GeoPoint a, GeoPoint b, double fraction) {
        double f = Math.max(0, Math.min(1, fraction));
        return new GeoPoint(
                a.getLatitude() + (b.getLatitude() - a.getLatitude()) * f,
                a.getLongitude() + (b.getLongitude() - a.getLongitude()) * f);
    }

    /**
     * Calcola l'angolo di direzione (bearing) da {@code from} verso {@code to} in gradi [0, 360).
     *
     * @throws IllegalArgumentException se uno dei punti è null
     */
    public static float bearingDegrees(GeoPoint from, GeoPoint to) {
        if (from == null || to == null) {
            throw new IllegalArgumentException("I punti non possono essere null");
        }
        if (from.equals(to)) {
            return 0f;
        }
        double lat1 = Math.toRadians(from.getLatitude());
        double lat2 = Math.toRadians(to.getLatitude());
        double dLon = Math.toRadians(to.getLongitude() - from.getLongitude());
        double y = Math.sin(dLon) * Math.cos(lat2);
        double x = Math.cos(lat1) * Math.sin(lat2)
                - Math.sin(lat1) * Math.cos(lat2) * Math.cos(dLon);
        double degrees = Math.toDegrees(Math.atan2(y, x));
        return (float) ((degrees + 360.0) % 360.0);
    }

    private static void requirePath(List<GeoPoint> path) {
        if (path == null || path.size() < 2) {
            throw new IllegalArgumentException("Il tracciato deve avere almeno due punti");
        }
    }
}
