package com.example.tuttiabordo.model;

/**
 * Posizione live di un mezzo impegnato in una corsa, completa di direzione di marcia ({@code bearing}).
 * Immutabile: ogni aggiornamento GPS produce una nuova istanza.
 */
public final class VehiclePosition {

    private final String tripId;
    private final String lineId;
    private final GeoPoint position;
    private final float bearing;
    private final long timestampMillis;

    public VehiclePosition(String tripId, String lineId, GeoPoint position, long timestampMillis) {
        this(tripId, lineId, position, 0f, timestampMillis);
    }

    /**
     * @param bearing direzione di marcia in gradi in [0, 360)
     * @throws IllegalArgumentException se un riferimento obbligatorio è null o vuoto
     */
    public VehiclePosition(String tripId, String lineId, GeoPoint position,
                           float bearing, long timestampMillis) {
        if (tripId == null || tripId.isEmpty() || lineId == null || lineId.isEmpty()) {
            throw new IllegalArgumentException("Id corsa e id linea sono obbligatori");
        }
        if (position == null) {
            throw new IllegalArgumentException("Posizione obbligatoria");
        }
        this.tripId = tripId;
        this.lineId = lineId;
        this.position = position;
        float normalized = Float.isNaN(bearing) ? 0f : ((bearing % 360f) + 360f) % 360f;
        this.bearing = normalized;
        this.timestampMillis = timestampMillis;
    }

    public String getTripId() {
        return tripId;
    }

    public String getLineId() {
        return lineId;
    }

    public GeoPoint getPosition() {
        return position;
    }

    /** @return direzione di marcia in gradi (0 = Nord, 90 = Est) */
    public float getBearing() {
        return bearing;
    }

    public long getTimestampMillis() {
        return timestampMillis;
    }
}
