package com.example.tuttiabordo.data.source;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.tuttiabordo.data.repository.FavoritesRepository;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Implementazione locale di {@link FavoritesRepository} basata su {@link SharedPreferences}.
 * Le copie difensive garantiscono che le collezioni interne di SharedPreferences non vengano
 * mai mutate direttamente.
 */
public final class LocalFavoritesRepository implements FavoritesRepository {

    private static final String PREFS_NAME = "tuttiabordo_favorites";
    private static final String KEY_LINES = "favorite_lines";
    private static final String KEY_STOPS = "favorite_stops";

    private final SharedPreferences prefs;

    public LocalFavoritesRepository(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("Context obbligatorio");
        }
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    @Override
    public Set<String> getFavoriteLineIds() {
        return readCopy(KEY_LINES);
    }

    @Override
    public Set<String> getFavoriteStopIds() {
        return readCopy(KEY_STOPS);
    }

    @Override
    public boolean isFavoriteLine(String lineId) {
        return lineId != null && readCopy(KEY_LINES).contains(lineId);
    }

    @Override
    public boolean isFavoriteStop(String stopId) {
        return stopId != null && readCopy(KEY_STOPS).contains(stopId);
    }

    @Override
    public boolean toggleFavoriteLine(String lineId) {
        requireId(lineId, "Id linea obbligatorio");
        return toggle(KEY_LINES, lineId);
    }

    @Override
    public boolean toggleFavoriteStop(String stopId) {
        requireId(stopId, "Id fermata obbligatorio");
        return toggle(KEY_STOPS, stopId);
    }

    private Set<String> readCopy(String key) {
        // Copia difensiva: Android sconsiglia di modificare o esporre il Set restituito da getStringSet.
        Set<String> stored = prefs.getStringSet(key, Collections.emptySet());
        return Collections.unmodifiableSet(new HashSet<>(stored));
    }

    private boolean toggle(String key, String value) {
        // Crea una nuova istanza HashSet affinché SharedPreferences rilevi la modifica al salvataggio.
        Set<String> updated = new HashSet<>(prefs.getStringSet(key, Collections.emptySet()));
        boolean nowFavorite;
        if (updated.contains(value)) {
            updated.remove(value);
            nowFavorite = false;
        } else {
            updated.add(value);
            nowFavorite = true;
        }
        prefs.edit().putStringSet(key, updated).apply();
        return nowFavorite;
    }

    private static void requireId(String id, String message) {
        if (id == null || id.trim().isEmpty()) {
            throw new IllegalArgumentException(message);
        }
    }
}
