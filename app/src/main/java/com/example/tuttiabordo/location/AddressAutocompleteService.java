package com.example.tuttiabordo.location;

import com.example.tuttiabordo.model.AddressSuggestion;

import java.util.List;

/**
 * Servizio disaccoppiato per l'autocompletamento di indirizzi e la risoluzione on-demand delle
 * coordinate geografiche al click dell'utente.
 * Tutte le chiamate di rete girano in background e consegnano i callback sul Main Thread.
 */
public interface AddressAutocompleteService {

    /** Callback asincrono per i suggerimenti di autocompletamento. */
    interface SuggestionsCallback {
        /** @param suggestions elenco ordinato di suggerimenti (mai null, eventualmente vuoto) */
        void onSuggestions(List<AddressSuggestion> suggestions);
    }

    /** Callback asincrono per la risoluzione definitiva di un suggerimento selezionato. */
    interface DetailsCallback {
        /** @param resolved suggerimento con coordinate geografiche risolte */
        void onDetailsResolved(AddressSuggestion resolved);

        /** @param reason descrizione leggibile dell'eventuale errore di risoluzione */
        void onError(String reason);
    }

    /**
     * Cerca suggerimenti combinando le fermate UNISA locali e indirizzi reali esterni.
     * Invoca {@code callback.onSuggestions(...)} sul Main Thread.
     *
     * @throws IllegalArgumentException se {@code callback} è null
     */
    void searchSuggestions(String query, SuggestionsCallback callback);

    /**
     * Risolve le coordinate definitive del suggerimento selezionato (zero chiamate di rete se
     * già presenti) e notifica {@code onDetailsResolved} o {@code onError} sul Main Thread.
     *
     * @throws IllegalArgumentException se {@code suggestion} o {@code callback} sono null
     */
    void resolvePlaceDetails(AddressSuggestion suggestion, DetailsCallback callback);
}
