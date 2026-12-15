package com.example.tuttiabordo.data.remote;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.tuttiabordo.model.UserRole;

/**
 * Archivio persistente locale (basato su {@link SharedPreferences} private dell'app) per la
 * sessione corrente dell'utente e per il token JWT dell'autista.
 *
 * <p>Scelte progettuali:
 * <ul>
 *   <li>I passeggeri non richiedono autenticazione sul backend: viene salvato solo il ruolo
 *       {@link UserRole#PASSENGER} e vengono rimossi eventuali residui di token autista.</li>
 *   <li>Per gli autisti viene salvata anche la scadenza ({@code expiresAtMillis}) restituita
 *       da {@code /api/v1/auth/login}, così il client può invalidare proattivamente una sessione
 *       scaduta prima ancora di inviare chiamate protette che fallirebbero con HTTP 401.</li>
 * </ul>
 */
public final class TokenStore {

    private static final String PREFS_NAME = "tuttiabordo_auth";
    private static final String KEY_ROLE = "current_role";
    private static final String KEY_TOKEN = "jwt_token";
    private static final String KEY_EXPIRES_AT = "jwt_expires_at";
    private static final String KEY_DRIVER_ID = "driver_id";
    private static final String KEY_DRIVER_NAME = "driver_name";

    private final SharedPreferences prefs;

    public TokenStore(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("Context obbligatorio");
        }
        // Usa sempre l'ApplicationContext per evitare memory leak di Activity.
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /**
     * Salva in modo atomico i dati della sessione autista al termine del login remoto.
     *
     * @param token           JWT Bearer firmato dal backend
     * @param driverId        identificativo dell'autista
     * @param fullName        nominativo leggibile dell'autista
     * @param expiresAtMillis istante di scadenza del token in epoch millisecondi
     */
    public void saveDriverSession(String token, String driverId, String fullName, long expiresAtMillis) {
        prefs.edit()
                .putString(KEY_ROLE, UserRole.DRIVER.name())
                .putString(KEY_TOKEN, token)
                .putString(KEY_DRIVER_ID, driverId)
                .putString(KEY_DRIVER_NAME, fullName)
                .putLong(KEY_EXPIRES_AT, expiresAtMillis)
                .apply();
    }

    /**
     * Imposta la modalità passeggero ripulendo qualsiasi credenziale autista precedente,
     * così l'app non invia più header {@code Authorization} residui.
     */
    public void savePassengerSession() {
        prefs.edit()
                .putString(KEY_ROLE, UserRole.PASSENGER.name())
                .remove(KEY_TOKEN)
                .remove(KEY_DRIVER_ID)
                .remove(KEY_DRIVER_NAME)
                .remove(KEY_EXPIRES_AT)
                .apply();
    }

    /**
     * Restituisce il token JWT solo se presente e non ancora scaduto rispetto all'orologio locale.
     *
     * @return il token valido pronto per l'header {@code Authorization: Bearer ...},
     *         oppure {@code null} se assente o scaduto
     */
    public String getValidToken() {
        String token = prefs.getString(KEY_TOKEN, null);
        long expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L);
        if (token == null || token.trim().isEmpty()) {
            return null;
        }
        // Verifica client-side della scadenza per evitare chiamate destinate a 401.
        if (expiresAt > 0L && System.currentTimeMillis() >= expiresAt) {
            return null;
        }
        return token;
    }

    /**
     * Restituisce il ruolo attivo della sessione salvata.
     *
     * <p>Se il ruolo salvato è {@link UserRole#DRIVER} ma il JWT risulta scaduto o mancante,
     * la sessione viene automaticamente azzerata tramite {@link #clear()} e viene restituito
     * {@code null}, forzando il ritorno alla schermata di scelta ruolo/login.
     *
     * @return il ruolo corrente valido, oppure {@code null} se nessuna sessione è attiva
     */
    public UserRole getCurrentRole() {
        String value = prefs.getString(KEY_ROLE, null);
        if (value == null) {
            return null;
        }
        try {
            UserRole role = UserRole.valueOf(value);
            if (role == UserRole.DRIVER && getValidToken() == null) {
                clear();
                return null;
            }
            return role;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /**
     * Rimuove completamente ruolo e credenziali JWT (usato al logout o alla scadenza del token).
     */
    public void clear() {
        prefs.edit()
                .remove(KEY_ROLE)
                .remove(KEY_TOKEN)
                .remove(KEY_DRIVER_ID)
                .remove(KEY_DRIVER_NAME)
                .remove(KEY_EXPIRES_AT)
                .apply();
    }
}
