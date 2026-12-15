package com.example.tuttiabordo.location;

import com.example.tuttiabordo.model.GeoPoint;

/**
 * Strategia di acquisizione della posizione del veicolo (Strategy Pattern).
 * Consente a {@link com.example.tuttiabordo.ui.driver.DriverConsoleActivity} e
 * {@link DriverTrackingService} di alternare GPS reale ({@link RealGpsProvider}) e simulatore
 * lungo polilinea ({@link SimulatedGpsProvider}) senza modificare la logica chiamante.
 */
public interface LocationProvider {

    /**
     * Callback invocata ad ogni nuovo fix acquisito; le implementazioni consegnano sul Main Thread.
     */
    interface Callback {
        /**
         * @param position nuova coordinata acquisita
         * @param bearing  direzione di marcia in gradi [0, 360)
         */
        void onLocationUpdate(GeoPoint position, float bearing);

        /** Notifica un errore recuperabile (es. permesso GPS negato o provider non disponibile). */
        default void onLocationError(String reason) {
        }

        /** Segnala il raggiungimento del capolinea (usato dal simulatore non ciclico). */
        default void onRouteCompleted() {
        }
    }

    /**
     * Avvia la ricezione degli aggiornamenti di posizione finché non viene invocato {@link #stop()}.
     *
     * @throws IllegalArgumentException se {@code callback} è null
     */
    void start(Callback callback);

    /** Arresta gli aggiornamenti e rilascia le risorse associate (operazione idempotente). */
    void stop();

    /** @return true se il provider sta emettendo aggiornamenti */
    boolean isRunning();
}
