package com.example.tuttiabordo.model;

/**
 * Luogo salvato dall'utente (Casa o Lavoro) utilizzabile come origine o destinazione rapida
 * nella pianificazione del percorso.
 */
public final class SavedPlace {

    public enum Type {
        HOME,
        WORK
    }

    private final Type type;
    private final String label;
    private final String address;
    private final GeoPoint position;

    /**
     * @param type     categoria del luogo ({@link Type#HOME} o {@link Type#WORK})
     * @param label    etichetta mostrata nella UI (es. "Casa")
     * @param address  indirizzo testuale leggibile
     * @param position coordinata geografica risolta
     * @throws IllegalArgumentException se un parametro obbligatorio è null o vuoto
     */
    public SavedPlace(Type type, String label, String address, GeoPoint position) {
        if (type == null) {
            throw new IllegalArgumentException("Tipo luogo obbligatorio");
        }
        if (label == null || label.trim().isEmpty()) {
            throw new IllegalArgumentException("Etichetta obbligatoria");
        }
        if (address == null || address.trim().isEmpty()) {
            throw new IllegalArgumentException("Indirizzo obbligatorio");
        }
        if (position == null) {
            throw new IllegalArgumentException("Posizione geografica obbligatoria");
        }
        this.type = type;
        this.label = label.trim();
        this.address = address.trim();
        this.position = position;
    }

    public Type getType() {
        return type;
    }

    public String getLabel() {
        return label;
    }

    public String getAddress() {
        return address;
    }

    public GeoPoint getPosition() {
        return position;
    }
}
