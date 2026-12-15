package com.example.tuttiabordo.data.repository;

import java.util.Set;

/**
 * Preferiti dell'utente (linee e fermate), salvati in locale e consultabili anche offline.
 * Separato da {@link TransitRepository} perché rappresenta preferenze private del dispositivo,
 * mai sincronizzate sul backend condiviso.
 */
public interface FavoritesRepository {

    /** @return copia degli id delle linee preferite */
    Set<String> getFavoriteLineIds();

    /** @return copia degli id delle fermate preferite */
    Set<String> getFavoriteStopIds();

    boolean isFavoriteLine(String lineId);

    boolean isFavoriteStop(String stopId);

    /**
     * Aggiunge o rimuove la linea dai preferiti.
     *
     * @return true se dopo l'operazione la linea è tra i preferiti
     * @throws IllegalArgumentException se l'id è vuoto
     */
    boolean toggleFavoriteLine(String lineId);

    /**
     * Aggiunge o rimuove la fermata dai preferiti.
     *
     * @return true se dopo l'operazione la fermata è tra i preferiti
     * @throws IllegalArgumentException se l'id è vuoto
     */
    boolean toggleFavoriteStop(String stopId);
}
