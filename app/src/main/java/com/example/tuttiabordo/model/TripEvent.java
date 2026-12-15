package com.example.tuttiabordo.model;

/**
 * Evento operativo relativo a una corsa specifica (avvio, ritardo, cancellazione),
 * propagato dal repository agli osservatori (incluso il gestore notifiche).
 */
public final class TripEvent {

    public enum Type {
        STARTED,
        DELAYED,
        SERVICE_ALERT,
        CANCELLED,
        RESTORED,
        CROWDING_UPDATED
    }

    private final Type type;
    private final ScheduledTrip trip;
    private final BusLine line;
    private final String message;
    private final int delayMinutes;

    /**
     * @throws IllegalArgumentException se tipo, corsa, linea o messaggio non sono validi
     */
    public TripEvent(Type type, ScheduledTrip trip, BusLine line, String message, int delayMinutes) {
        if (type == null || trip == null || line == null) {
            throw new IllegalArgumentException("Tipo evento, corsa e linea sono obbligatori");
        }
        if (message == null || message.trim().isEmpty()) {
            throw new IllegalArgumentException("Messaggio evento obbligatorio");
        }
        if (delayMinutes < 0) {
            throw new IllegalArgumentException("Ritardo non può essere negativo");
        }
        this.type = type;
        this.trip = trip;
        this.line = line;
        this.message = message.trim();
        this.delayMinutes = delayMinutes;
    }

    public Type getType() {
        return type;
    }

    public ScheduledTrip getTrip() {
        return trip;
    }

    public BusLine getLine() {
        return line;
    }

    public String getMessage() {
        return message;
    }

    public int getDelayMinutes() {
        return delayMinutes;
    }
}
