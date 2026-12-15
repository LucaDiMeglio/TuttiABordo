package com.example.tuttiabordo.data.source;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.tuttiabordo.data.repository.AuthRepository;
import com.example.tuttiabordo.model.UserRole;

/**
 * Autenticazione locale dimostrativa con credenziali pre-configurate per il ruolo Autista.
 * La sessione è salvata su {@link SharedPreferences} per sopravvivere ai riavvii dell'app.
 */
public final class LocalAuthRepository implements AuthRepository {

    /** Credenziali dimostrative per il login Autista in laboratorio/demo. */
    private static final String DEMO_DRIVER_USERNAME = "autista";
    private static final String DEMO_DRIVER_PASSWORD = "unisa";

    private static final String PREFS_NAME = "tuttiabordo_auth";
    private static final String KEY_ROLE = "current_role";

    private final SharedPreferences prefs;

    public LocalAuthRepository(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("Context obbligatorio");
        }
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    @Override
    public boolean loginDriver(String username, String password) {
        if (username == null || password == null) {
            return false;
        }
        boolean valid = DEMO_DRIVER_USERNAME.equalsIgnoreCase(username.trim())
                && DEMO_DRIVER_PASSWORD.equals(password);
        if (valid) {
            saveRole(UserRole.DRIVER);
        }
        return valid;
    }

    @Override
    public void enterAsPassenger() {
        saveRole(UserRole.PASSENGER);
    }

    @Override
    public UserRole getCurrentRole() {
        String value = prefs.getString(KEY_ROLE, null);
        if (value == null) {
            return null;
        }
        try {
            return UserRole.valueOf(value);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    @Override
    public void logout() {
        prefs.edit().remove(KEY_ROLE).apply();
    }

    private void saveRole(UserRole role) {
        prefs.edit().putString(KEY_ROLE, role.name()).apply();
    }
}
