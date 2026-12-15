package com.example.tuttiabordo.data.repository;

import com.example.tuttiabordo.model.SavedPlace;

/**
 * Persistenza locale dei luoghi rapidi dell'utente (Casa e Lavoro) usati nel pianificatore percorso.
 */
public interface UserPlacesRepository {

    /** @return il luogo salvato per il tipo indicato, oppure {@code null} se non ancora impostato */
    SavedPlace getPlace(SavedPlace.Type type);

    /**
     * Salva o aggiorna il luogo personale dell'utente.
     *
     * @throws IllegalArgumentException se {@code place} è null
     */
    void savePlace(SavedPlace place);

    /** Rimuove il luogo salvato per il tipo indicato. */
    void clearPlace(SavedPlace.Type type);
}
