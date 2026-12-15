package com.example.tuttiabordo.model;

import java.util.Locale;

/**
 * Coordinata geografica immutabile (WGS84) indipendente dalle API Android/Google.
 * <p>
 * Viene usata da {@code model}, {@code domain} e {@code util} al posto di {@code LatLng}
 * per mantenere la logica di dominio in Java puro e testabile con JUnit.
 */
public final class GeoPoint {

    private final double latitude;
    private final double longitude;

    /**
     * @param latitude  latitudine in gradi decimali
     * @param longitude longitudine in gradi decimali
     * @throws IllegalArgumentException se le coordinate sono fuori dal dominio valido
     *                                  Precondizione: -90 &le; latitude &le; 90 e -180 &le; longitude &le; 180.
     */
    public GeoPoint(double latitude, double longitude) {
        if (Double.isNaN(latitude) || latitude < -90 || latitude > 90) {
            throw new IllegalArgumentException("Latitudine non valida: " + latitude);
        }
        if (Double.isNaN(longitude) || longitude < -180 || longitude > 180) {
            throw new IllegalArgumentException("Longitudine non valida: " + longitude);
        }
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public double getLatitude() {
        return latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof GeoPoint)) return false;
        GeoPoint other = (GeoPoint) o;
        return Double.compare(latitude, other.latitude) == 0
                && Double.compare(longitude, other.longitude) == 0;
    }

    @Override
    public int hashCode() {
        long bits = Double.doubleToLongBits(latitude) * 31 + Double.doubleToLongBits(longitude);
        return (int) (bits ^ (bits >>> 32));
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "(%.5f, %.5f)", latitude, longitude);
    }
}
