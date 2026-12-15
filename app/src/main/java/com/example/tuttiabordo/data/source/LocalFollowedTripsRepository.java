package com.example.tuttiabordo.data.source;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.tuttiabordo.data.repository.FollowedTripsRepository;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Implementazione locale su {@link SharedPreferences} di {@link FollowedTripsRepository}.
 * Interrogata da {@link com.example.tuttiabordo.notification.TripNotificationManager} per decidere
 * quali {@code TripEvent} trasformare in notifiche Android di sistema.
 */
public final class LocalFollowedTripsRepository implements FollowedTripsRepository {

    private static final String PREFS_NAME = "tuttiabordo_followed_trips";
    private static final String KEY_FOLLOWED_IDS = "followed_trip_ids";

    private final SharedPreferences prefs;

    public LocalFollowedTripsRepository(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("Context obbligatorio");
        }
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    @Override
    public Set<String> getFollowedTripIds() {
        // Copia difensiva per non esporre la collezione interna di SharedPreferences.
        Set<String> stored = prefs.getStringSet(KEY_FOLLOWED_IDS, Collections.emptySet());
        return Collections.unmodifiableSet(new HashSet<>(stored));
    }

    @Override
    public boolean isFollowing(String tripId) {
        return tripId != null && getFollowedTripIds().contains(tripId);
    }

    @Override
    public boolean toggleFollow(String tripId) {
        if (tripId == null || tripId.trim().isEmpty()) {
            throw new IllegalArgumentException("Id corsa obbligatorio");
        }
        // Nuova istanza HashSet necessaria affinché apply() persista correttamente l'aggiornamento.
        Set<String> updated = new HashSet<>(prefs.getStringSet(KEY_FOLLOWED_IDS, Collections.emptySet()));
        boolean following;
        if (updated.contains(tripId)) {
            updated.remove(tripId);
            following = false;
        } else {
            updated.add(tripId);
            following = true;
        }
        prefs.edit().putStringSet(KEY_FOLLOWED_IDS, updated).apply();
        return following;
    }
}
