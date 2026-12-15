package com.example.tuttiabordo.data.repository;

import java.util.Set;

/**
 * Persistenza locale delle corse su cui l'utente ha attivato le notifiche "Aggiornami".
 */
public interface FollowedTripsRepository {

    /** @return copia immutabile degli id delle corse seguite */
    Set<String> getFollowedTripIds();

    /** @return true se le notifiche sono attive per la corsa indicata */
    boolean isFollowing(String tripId);

    /**
     * Attiva o disattiva il monitoraggio notifiche per la corsa indicata.
     *
     * @return true se dopo l'operazione la corsa è seguita
     * @throws IllegalArgumentException se {@code tripId} è null o vuoto
     */
    boolean toggleFollow(String tripId);
}
