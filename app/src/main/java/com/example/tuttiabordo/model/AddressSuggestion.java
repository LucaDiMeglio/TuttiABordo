package com.example.tuttiabordo.model;

/**
 * Suggerimento di indirizzo o fermata restituito dal servizio di autocompletamento
 * (Google Places API New, fallback Photon oppure fermate UNISA locali).
 * <p>
 * Classe immutabile e priva di dipendenze Android. Le coordinate geografiche possono
 * essere già risolte (fermate locali / Photon) oppure risolte al click tramite Place Details.
 */
public final class AddressSuggestion {

    private final String placeId;
    private final String label;
    private final String shortAddress;
    private final GeoPoint position;
    private final String localStopId;

    /**
     * Suggerimento proveniente da Google Places Autocomplete (coordinate ancora da risolvere).
     *
     * @throws IllegalArgumentException se {@code placeId} o {@code label} sono vuoti
     */
    public static AddressSuggestion pendingPlace(String placeId, String label, String shortAddress) {
        if (placeId == null || placeId.trim().isEmpty()) {
            throw new IllegalArgumentException("placeId obbligatorio per suggerimento Places");
        }
        return new AddressSuggestion(placeId.trim(), label, shortAddress, null, null);
    }

    /**
     * Suggerimento con coordinate già risolte (Place Details, fallback Photon o luogo salvato).
     *
     * @throws IllegalArgumentException se {@code label} è vuoto o {@code position} è null
     */
    public static AddressSuggestion resolvedAddress(String placeId, String label,
                                                    String shortAddress, GeoPoint position) {
        if (position == null) {
            throw new IllegalArgumentException("Coordinate obbligatorie per indirizzo risolto");
        }
        return new AddressSuggestion(placeId, label, shortAddress, position, null);
    }

    /**
     * Suggerimento corrispondente a una fermata UNISA locale (nessuna chiamata di rete).
     *
     * @throws IllegalArgumentException se {@code stop} è null
     */
    public static AddressSuggestion fromLocalStop(BusStop stop) {
        if (stop == null) {
            throw new IllegalArgumentException("Fermata obbligatoria");
        }
        return new AddressSuggestion(null, stop.getName(), "Fermata UNISA",
                stop.getPosition(), stop.getId());
    }

    private AddressSuggestion(String placeId, String label, String shortAddress,
                              GeoPoint position, String localStopId) {
        if (label == null || label.trim().isEmpty()) {
            throw new IllegalArgumentException("Etichetta indirizzo obbligatoria");
        }
        this.placeId = (placeId == null || placeId.trim().isEmpty()) ? null : placeId.trim();
        this.label = label.trim();
        this.shortAddress = shortAddress == null ? "" : shortAddress.trim();
        this.position = position;
        this.localStopId = (localStopId == null || localStopId.trim().isEmpty()) ? null : localStopId.trim();
    }

    /** @return identificativo Google Places, oppure {@code null} per fermate locali o fallback */
    public String getPlaceId() {
        return placeId;
    }

    /** @return descrizione completa dell'indirizzo mostrata all'utente */
    public String getLabel() {
        return label;
    }

    /** @return sottotitolo/indirizzo sintetico opzionale */
    public String getShortAddress() {
        return shortAddress;
    }

    /** @return true se le coordinate geografiche sono già state risolte */
    public boolean isCoordinatesResolved() {
        return position != null;
    }

    /**
     * @return posizione geografica risolta
     * @throws IllegalStateException se le coordinate non sono ancora state risolte
     */
    public GeoPoint getPosition() {
        if (position == null) {
            throw new IllegalStateException("Coordinate non ancora risolte per: " + label);
        }
        return position;
    }

    /** @return true se il suggerimento rappresenta una fermata UNISA del dataset locale */
    public boolean isLocalStop() {
        return localStopId != null;
    }

    /** @return id della fermata UNISA se {@link #isLocalStop()} è true, altrimenti {@code null} */
    public String getLocalStopId() {
        return localStopId;
    }

    /**
     * Restituisce una copia risolta con l'indirizzo formattato e le coordinate ottenute da Place Details.
     *
     * @throws IllegalArgumentException se {@code resolvedPosition} è null
     */
    public AddressSuggestion withResolvedPosition(String formattedAddress, GeoPoint resolvedPosition) {
        if (resolvedPosition == null) {
            throw new IllegalArgumentException("Coordinate risolte obbligatorie");
        }
        String finalLabel = (formattedAddress == null || formattedAddress.trim().isEmpty())
                ? label : formattedAddress.trim();
        return new AddressSuggestion(placeId, finalLabel, shortAddress, resolvedPosition, localStopId);
    }

    @Override
    public String toString() {
        return label;
    }
}
