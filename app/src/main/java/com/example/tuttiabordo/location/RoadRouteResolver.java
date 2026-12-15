package com.example.tuttiabordo.location;

import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.util.SimpleJsonParser;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Servizio disaccoppiato che risolve il tracciato stradale reale tra le fermate di una
 * {@link BusLine} interrogando l'endpoint pubblico OSRM ({@code router.project-osrm.org}) su
 * thread background con cache in memoria per {@code lineId}.
 * Se la rete è assente o OSRM non risponde entro i timeout, il fallimento viene assorbito
 * silenziosamente mantenendo attivo il tracciato statico di fallback già presente sulla linea.
 */
public final class RoadRouteResolver {

    public interface Callback {
        /** Invocata su thread background solo se OSRM ha restituito un tracciato stradale valido. */
        void onRoadPathResolved(String lineId, List<GeoPoint> roadPath);
    }

    private static final String[] OSRM_BASES = {
            "https://router.project-osrm.org/route/v1/driving/",
            "https://routing.openstreetmap.de/routed-car/route/v1/driving/"
    };
    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 7000;

    private final ConcurrentHashMap<String, List<GeoPoint>> cache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Boolean> inFlight = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "osrm-route-resolver");
        t.setDaemon(true);
        return t;
    });

    /**
     * Risolve in modo asincrono il percorso stradale per la linea indicata.
     * Se il risultato per quella sequenza di fermate è già in cache, invoca immediatamente
     * la callback; altrimenti interroga OSRM (con endpoint secondario di fallback).
     *
     * @param line     linea di cui calcolare il tracciato stradale tra le fermate
     * @param callback destinatario del tracciato risolto
     * @throws IllegalArgumentException se {@code line} o {@code callback} sono null
     */
    public void resolveAsync(BusLine line, Callback callback) {
        if (line == null || callback == null) {
            throw new IllegalArgumentException("Linea e callback sono obbligatorie");
        }
        String cacheKey = buildCacheKey(line);
        List<GeoPoint> cached = cache.get(cacheKey);
        if (cached != null) {
            callback.onRoadPathResolved(line.getId(), cached);
            return;
        }
        if (inFlight.putIfAbsent(cacheKey, Boolean.TRUE) != null) {
            return;
        }
        List<BusStop> stopsSnapshot = line.getStops();
        String lineId = line.getId();
        executor.execute(() -> {
            try {
                List<GeoPoint> resolved = fetchFromOsrm(stopsSnapshot);
                if (resolved != null && resolved.size() >= 2) {
                    List<GeoPoint> immutable = Collections.unmodifiableList(resolved);
                    cache.put(cacheKey, immutable);
                    callback.onRoadPathResolved(lineId, immutable);
                }
            } finally {
                inFlight.remove(cacheKey);
            }
        });
    }

    private List<GeoPoint> fetchFromOsrm(List<BusStop> stops) {
        for (String baseUrl : OSRM_BASES) {
            List<GeoPoint> resolved = fetchFromEndpoint(baseUrl, stops);
            if (resolved != null && resolved.size() >= 2) {
                return resolved;
            }
        }
        return null;
    }

    private List<GeoPoint> fetchFromEndpoint(String baseUrl, List<BusStop> stops) {
        HttpURLConnection conn = null;
        try {
            String urlString = buildRequestUrl(baseUrl, stops);
            conn = (HttpURLConnection) new URL(urlString).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", "TuttiABordo-UNISA/1.0");

            if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                return null;
            }

            StringBuilder body = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    body.append(line);
                }
            }
            return parseGeoJsonCoordinates(body.toString());
        } catch (Exception ignored) {
            // Fallback silenzioso sull'endpoint successivo o sul tracciato statico della linea
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String buildCacheKey(BusLine line) {
        StringBuilder sb = new StringBuilder(line.getId());
        for (BusStop stop : line.getStops()) {
            GeoPoint p = stop.getPosition();
            sb.append('|').append(String.format(Locale.US, "%.4f,%.4f",
                    p.getLatitude(), p.getLongitude()));
        }
        return sb.toString();
    }

    private static String buildRequestUrl(String baseUrl, List<BusStop> stops) {
        StringBuilder coords = new StringBuilder(baseUrl);
        for (int i = 0; i < stops.size(); i++) {
            GeoPoint p = stops.get(i).getPosition();
            if (i > 0) {
                coords.append(';');
            }
            // OSRM usa l'ordine longitudine,latitudine
            coords.append(String.format(Locale.US, "%.6f,%.6f", p.getLongitude(), p.getLatitude()));
        }
        coords.append("?overview=full&geometries=geojson");
        return coords.toString();
    }

    /**
     * Estrae la sequenza di {@link GeoPoint} dalla risposta GeoJSON di OSRM (100% Java puro).
     *
     * @param jsonText corpo JSON della risposta OSRM
     * @return lista ordinata di punti oppure {@code null} se la risposta è invalida o incompleta
     */
    @SuppressWarnings("unchecked")
    static List<GeoPoint> parseGeoJsonCoordinates(String jsonText) {
        if (jsonText == null || jsonText.trim().isEmpty()) {
            return null;
        }
        try {
            Map<String, Object> root = SimpleJsonParser.parseObject(jsonText);
            Object codeObj = root.get("code");
            if (!(codeObj instanceof String) || !"Ok".equalsIgnoreCase((String) codeObj)) {
                return null;
            }
            Object routesObj = root.get("routes");
            if (!(routesObj instanceof List)) {
                return null;
            }
            List<Object> routes = (List<Object>) routesObj;
            if (routes.isEmpty() || !(routes.get(0) instanceof Map)) {
                return null;
            }
            Map<String, Object> firstRoute = (Map<String, Object>) routes.get(0);
            Object geometryObj = firstRoute.get("geometry");
            if (!(geometryObj instanceof Map)) {
                return null;
            }
            Object coordsObj = ((Map<String, Object>) geometryObj).get("coordinates");
            if (!(coordsObj instanceof List)) {
                return null;
            }
            List<Object> coordinates = (List<Object>) coordsObj;
            if (coordinates.size() < 2) {
                return null;
            }
            List<GeoPoint> points = new ArrayList<>(coordinates.size());
            for (Object item : coordinates) {
                if (!(item instanceof List)) {
                    return null;
                }
                List<Object> pair = (List<Object>) item;
                if (pair.size() < 2 || !(pair.get(0) instanceof Number) || !(pair.get(1) instanceof Number)) {
                    return null;
                }
                double lon = ((Number) pair.get(0)).doubleValue();
                double lat = ((Number) pair.get(1)).doubleValue();
                points.add(new GeoPoint(lat, lon));
            }
            return points;
        } catch (Exception ignored) {
            return null;
        }
    }
}
