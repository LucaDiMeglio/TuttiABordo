package com.example.tuttiabordo.model;

import java.util.Objects;

/**
 * Fermata del trasporto pubblico universitario. Due fermate sono uguali se hanno lo stesso id.
 */
public final class BusStop {

    private final String id;
    private final String name;
    private final GeoPoint position;

    /**
     * @throws IllegalArgumentException se id o nome sono vuoti oppure la posizione è null
     */
    public BusStop(String id, String name, GeoPoint position) {
        if (id == null || id.trim().isEmpty()) {
            throw new IllegalArgumentException("Id fermata obbligatorio");
        }
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Nome fermata obbligatorio");
        }
        if (position == null) {
            throw new IllegalArgumentException("Posizione fermata obbligatoria");
        }
        this.id = id;
        this.name = name;
        this.position = position;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public GeoPoint getPosition() {
        return position;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof BusStop)) return false;
        return id.equals(((BusStop) o).id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return name;
    }
}
