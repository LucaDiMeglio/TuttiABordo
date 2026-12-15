package com.example.tuttiabordo.data.source;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.tuttiabordo.data.repository.UserPlacesRepository;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.model.SavedPlace;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Implementazione locale su {@link SharedPreferences} di {@link UserPlacesRepository}.
 * Serializza in JSON i luoghi personali Casa/Università (usati da Preferiti e RoutePlanner)
 * mantenendo sul solo dispositivo gli indirizzi privati dell'utente.
 */
public final class LocalUserPlacesRepository implements UserPlacesRepository {

    private static final String PREFS_NAME = "tuttiabordo_user_places";

    private final SharedPreferences prefs;

    public LocalUserPlacesRepository(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("Context obbligatorio");
        }
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    @Override
    public SavedPlace getPlace(SavedPlace.Type type) {
        if (type == null) {
            throw new IllegalArgumentException("Tipo luogo obbligatorio");
        }
        String raw = prefs.getString(keyFor(type), null);
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            JSONObject obj = new JSONObject(raw);
            return new SavedPlace(
                    type,
                    obj.getString("label"),
                    obj.getString("address"),
                    new GeoPoint(obj.getDouble("lat"), obj.getDouble("lon")));
        } catch (JSONException | IllegalArgumentException ignored) {
            // Un record corrotto non deve mai compromettere l'apertura delle schermate.
            return null;
        }
    }

    @Override
    public void savePlace(SavedPlace place) {
        if (place == null) {
            throw new IllegalArgumentException("Luogo da salvare obbligatorio");
        }
        JSONObject obj = new JSONObject();
        try {
            obj.put("label", place.getLabel());
            obj.put("address", place.getAddress());
            obj.put("lat", place.getPosition().getLatitude());
            obj.put("lon", place.getPosition().getLongitude());
        } catch (JSONException ignored) {
            return;
        }
        prefs.edit().putString(keyFor(place.getType()), obj.toString()).apply();
    }

    @Override
    public void clearPlace(SavedPlace.Type type) {
        if (type == null) {
            return;
        }
        prefs.edit().remove(keyFor(type)).apply();
    }

    private static String keyFor(SavedPlace.Type type) {
        return "place_" + type.name();
    }
}
