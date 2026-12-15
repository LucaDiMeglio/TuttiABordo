package com.example.tuttiabordo.data.repository;

import com.example.tuttiabordo.model.UserRole;

/**
 * Gestione della sessione e dell'autenticazione per ruolo.
 */
public interface AuthRepository {

    /** Callback asincrono per il login autista, sempre consegnato sul Main Thread. */
    interface LoginCallback {
        void onSuccess();

        void onInvalidCredentials();

        void onNetworkError(String message);
    }

    /**
     * Verifica le credenziali dell'autista e, se valide, apre una sessione con ruolo {@link UserRole#DRIVER}.
     *
     * @return true se l'accesso è riuscito
     */
    boolean loginDriver(String username, String password);

    /**
     * Variante asincrona per l'accesso autista, sicura da invocare sul Main Thread.
     */
    default void loginDriverAsync(String username, String password, LoginCallback callback) {
        if (callback == null) {
            return;
        }
        if (loginDriver(username, password)) {
            callback.onSuccess();
        } else {
            callback.onInvalidCredentials();
        }
    }

    /** Apre una sessione anonima con ruolo {@link UserRole#PASSENGER}. */
    void enterAsPassenger();

    /** @return il ruolo della sessione corrente, oppure null se nessuna sessione è attiva */
    UserRole getCurrentRole();

    /** Chiude la sessione corrente. */
    void logout();
}
