package com.example.tuttiabordo;

import android.app.Application;

import com.example.tuttiabordo.data.repository.RepositoryProvider;
import com.example.tuttiabordo.notification.TripNotificationManager;

/**
 * Classe {@link Application} dell'app: prepara il repository di transito (remoto Azure o locale
 * in base a {@code BuildConfig.REMOTE_BACKEND_ENABLED}) e collega subito {@link TripNotificationManager}
 * così le notifiche delle corse seguite restano attive per l'intero ciclo di vita del processo.
 */
public class TuttiABordoApp extends Application {

    // Mantiene un riferimento forte al gestore notifiche per evitare la raccolta dal GC.
    @SuppressWarnings("FieldCanBeLocal")
    private TripNotificationManager notificationManager;

    @Override
    public void onCreate() {
        super.onCreate();
        // L'inizializzazione anticipata avvia subito bootstrap/SSE (o demo locale) prima del login.
        notificationManager = new TripNotificationManager(
                this,
                RepositoryProvider.transit(this),
                RepositoryProvider.followedTrips(this));
    }
}
