package com.example.tuttiabordo.location;

import com.example.tuttiabordo.model.AddressSuggestion;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.util.SimpleJsonParser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Parser 100% Java puro (senza dipendenze Android) per le risposte JSON di:
 * <ul>
 *     <li><b>Google Places API (New)</b> — {@code places:autocomplete} e {@code places/{placeId}};</li>
 *     <li><b>Photon (Komoot)</b> — fallback resiliente in caso di chiave assente o errore di quota/rete.</li>
 * </ul>
 * Gestisce in modo difensivo risposte vuote, campi mancanti o JSON malformati senza mai lanciare
 * eccezioni non controllate verso la UI.
 */
public final class GooglePlacesParser {

    private GooglePlacesParser() {
    }

    /**
     * Effettua il parsing della risposta JSON di {@code POST /v1/places:autocomplete}.
     * <p>
     * Precondizione: {@code json} può essere null, vuoto o malformato.
     * Postcondizione: restituisce una lista non modificabile (eventualmente vuota) di
     * {@link AddressSuggestion} con {@code placeId} e testo validi, senza mai lanciare eccezioni.
     */
    public static List<AddressSuggestion> parseAutocompleteResponse(String json) {
        if (json == null || json.trim().isEmpty()) {
            return Collections.emptyList();
        }
        try {
            Map<String, Object> root = SimpleJsonParser.parseObject(json);
            List<Object> suggestions = asList(root.get("suggestions"));
            if (suggestions == null || suggestions.isEmpty()) {
                return Collections.emptyList();
            }
            List<AddressSuggestion> results = new ArrayList<>();
            for (Object item : suggestions) {
                Map<String, Object> wrapper = asMap(item);
                if (wrapper == null) {
                    continue;
                }
                Map<String, Object> prediction = asMap(wrapper.get("placePrediction"));
                if (prediction == null) {
                    continue;
                }
                String placeId = asString(prediction.get("placeId"));
                if (placeId == null || placeId.trim().isEmpty()) {
                    continue;
                }

                String fullText = extractNestedText(asMap(prediction.get("text")));
                Map<String, Object> structured = asMap(prediction.get("structuredFormat"));
                String mainText = structured == null ? null : extractNestedText(asMap(structured.get("mainText")));
                String secondaryText = structured == null ? null : extractNestedText(asMap(structured.get("secondaryText")));

                String label = nonBlank(fullText)
                        ? fullText
                        : combine(mainText, secondaryText);
                if (!nonBlank(label)) {
                    continue;
                }
                String shortAddr = nonBlank(secondaryText) ? secondaryText : "";
                results.add(AddressSuggestion.pendingPlace(placeId, label, shortAddr));
            }
            return Collections.unmodifiableList(results);
        } catch (IllegalArgumentException e) {
            return Collections.emptyList();
        }
    }

    /**
     * Effettua il parsing della risposta JSON di {@code GET /v1/places/{placeId}}
     * (FieldMask Essentials: {@code id,formattedAddress,location}).
     * <p>
     * Precondizione: {@code baseSuggestion != null}; {@code json} può essere vuoto o malformato.
     * Postcondizione: restituisce un {@link AddressSuggestion} con coordinate risolte,
     * oppure {@code null} se la risposta è invalida o priva di coordinate valide.
     *
     * @throws IllegalArgumentException se {@code baseSuggestion} è null
     */
    public static AddressSuggestion parsePlaceDetailsResponse(String json,
                                                              AddressSuggestion baseSuggestion) {
        if (baseSuggestion == null) {
            throw new IllegalArgumentException("Suggerimento di partenza obbligatorio");
        }
        if (json == null || json.trim().isEmpty()) {
            return null;
        }
        try {
            Map<String, Object> root = SimpleJsonParser.parseObject(json);
            Map<String, Object> location = asMap(root.get("location"));
            if (location == null) {
                return null;
            }
            Double lat = asDouble(location.get("latitude"));
            Double lng = asDouble(location.get("longitude"));
            if (lat == null || lng == null) {
                return null;
            }
            GeoPoint point = new GeoPoint(lat, lng);
            String formattedAddress = asString(root.get("formattedAddress"));
            return baseSuggestion.withResolvedPosition(formattedAddress, point);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Effettua il parsing della risposta GeoJSON di fallback di Photon ({@code photon.komoot.io/api}).
     * <p>
     * Precondizione: {@code json} può essere null, vuoto o malformato.
     * Postcondizione: restituisce una lista non modificabile di suggerimenti con coordinate già risolte.
     */
    public static List<AddressSuggestion> parsePhotonResponse(String json) {
        if (json == null || json.trim().isEmpty()) {
            return Collections.emptyList();
        }
        try {
            Map<String, Object> root = SimpleJsonParser.parseObject(json);
            List<Object> features = asList(root.get("features"));
            if (features == null || features.isEmpty()) {
                return Collections.emptyList();
            }
            List<AddressSuggestion> results = new ArrayList<>();
            for (Object item : features) {
                Map<String, Object> feature = asMap(item);
                if (feature == null) {
                    continue;
                }
                Map<String, Object> geometry = asMap(feature.get("geometry"));
                Map<String, Object> props = asMap(feature.get("properties"));
                if (geometry == null || props == null) {
                    continue;
                }
                List<Object> coords = asList(geometry.get("coordinates"));
                if (coords == null || coords.size() < 2) {
                    continue;
                }
                Double lon = asDouble(coords.get(0));
                Double lat = asDouble(coords.get(1));
                if (lat == null || lon == null) {
                    continue;
                }

                String label = buildPhotonLabel(props);
                if (!nonBlank(label)) {
                    continue;
                }
                String city = asString(props.get("city"));
                String shortAddr = nonBlank(city) ? city : "";
                results.add(AddressSuggestion.resolvedAddress(
                        null, label, shortAddr, new GeoPoint(lat, lon)));
            }
            return Collections.unmodifiableList(results);
        } catch (IllegalArgumentException e) {
            return Collections.emptyList();
        }
    }

    private static String buildPhotonLabel(Map<String, Object> props) {
        String name = asString(props.get("name"));
        String street = asString(props.get("street"));
        String house = asString(props.get("housenumber"));
        String city = asString(props.get("city"));
        String county = asString(props.get("county"));

        StringBuilder sb = new StringBuilder();
        if (nonBlank(street)) {
            sb.append(street.trim());
            if (nonBlank(house)) {
                sb.append(", ").append(house.trim());
            }
        } else if (nonBlank(name)) {
            sb.append(name.trim());
        }

        String locality = nonBlank(city) ? city.trim() : (nonBlank(county) ? county.trim() : "");
        if (!locality.isEmpty()) {
            if (sb.length() > 0 && !sb.toString().toLowerCase().contains(locality.toLowerCase())) {
                sb.append(", ");
                sb.append(locality);
            } else if (sb.length() == 0) {
                sb.append(locality);
            }
        }
        return sb.toString();
    }

    private static String extractNestedText(Map<String, Object> map) {
        return map == null ? null : asString(map.get("text"));
    }

    private static String combine(String primary, String secondary) {
        if (!nonBlank(primary)) {
            return nonBlank(secondary) ? secondary.trim() : "";
        }
        if (!nonBlank(secondary)) {
            return primary.trim();
        }
        return primary.trim() + ", " + secondary.trim();
    }

    private static boolean nonBlank(String s) {
        return s != null && !s.trim().isEmpty();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object obj) {
        return obj instanceof Map ? (Map<String, Object>) obj : null;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> asList(Object obj) {
        return obj instanceof List ? (List<Object>) obj : null;
    }

    private static String asString(Object obj) {
        return obj instanceof String ? (String) obj : null;
    }

    private static Double asDouble(Object obj) {
        return obj instanceof Number ? ((Number) obj).doubleValue() : null;
    }
}
