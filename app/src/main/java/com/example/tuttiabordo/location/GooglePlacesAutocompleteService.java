package com.example.tuttiabordo.location;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import com.example.tuttiabordo.BuildConfig;
import com.example.tuttiabordo.model.AddressSuggestion;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.util.SimpleJsonParser;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Implementazione di {@link AddressAutocompleteService} basata su <b>Google Places API (New)</b>
 * strettamente confinata alla fascia gratuita <i>Essentials</i>:
 * <ul>
 *     <li>{@code POST places:autocomplete} con {@code sessionToken} UUID v4 e {@code locationBias}
 *         circolare su Fisciano/Salerno ({@code 40.771, 14.791}, raggio 25 km);</li>
 *     <li>{@code GET places/{placeId}} invocato <b>solo</b> alla selezione del suggerimento, con
 *         FieldMask minimale {@code id,formattedAddress,location};</li>
 *     <li>Match immediato sulle fermate UNISA locali (zero chiamate di rete);</li>
 *     <li>Fallback trasparente su Photon ({@code photon.komoot.io}) se {@code MAPS_API_KEY} è
 *         assente o in caso di errore HTTP/rete/quota;</li>
 *     <li>Coda dedicata separata per Place Details, scarto immediato delle query obsolete e
 *         cache LRU in memoria per ridurre latenza e quota API.</li>
 * </ul>
 */
public final class GooglePlacesAutocompleteService implements AddressAutocompleteService {

    private static final String AUTOCOMPLETE_URL = "https://places.googleapis.com/v1/places:autocomplete";
    private static final String DETAILS_URL_PREFIX = "https://places.googleapis.com/v1/places/";
    private static final String AUTOCOMPLETE_FIELD_MASK =
            "suggestions.placePrediction.placeId,suggestions.placePrediction.text.text,suggestions.placePrediction.structuredFormat";
    private static final String DETAILS_FIELD_MASK = "id,formattedAddress,location";

    private static final double BIAS_LAT = 40.771;
    private static final double BIAS_LON = 14.791;
    private static final double BIAS_RADIUS_METERS = 25000.0;
    private static final int MAX_LOCAL_STOPS = 3;
    private static final int MAX_CACHE_ENTRIES = 40;
    private static final int CONNECT_TIMEOUT_MS = 4500;
    private static final int READ_TIMEOUT_MS = 5500;

    private final String apiKey;
    private final String androidPackageName;
    private final String androidCertSha1;
    private final List<BusStop> localStops;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService searchExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "places-autocomplete-search");
        t.setDaemon(true);
        return t;
    });
    private final ExecutorService detailsExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "places-autocomplete-details");
        t.setDaemon(true);
        return t;
    });

    private final AtomicInteger searchSequence = new AtomicInteger(0);
    private final Object cacheLock = new Object();
    private final Map<String, List<AddressSuggestion>> searchCache = createLruMap();
    private final Map<String, AddressSuggestion> detailsCache = createLruMap();

    private final Object sessionLock = new Object();
    private String sessionToken = UUID.randomUUID().toString();

    public GooglePlacesAutocompleteService(Context context, List<BusStop> localStops) {
        if (context == null || localStops == null) {
            throw new IllegalArgumentException("Context e fermate locali sono obbligatori");
        }
        Context appContext = context.getApplicationContext();
        this.apiKey = BuildConfig.MAPS_API_KEY == null ? "" : BuildConfig.MAPS_API_KEY.trim();
        this.androidPackageName = appContext.getPackageName();
        this.androidCertSha1 = extractAppSigningSha1(appContext);
        this.localStops = Collections.unmodifiableList(new ArrayList<>(localStops));
    }

    private static <K, V> Map<K, V> createLruMap() {
        return new LinkedHashMap<>(MAX_CACHE_ENTRIES + 1, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > MAX_CACHE_ENTRIES;
            }
        };
    }

    @Override
    public void searchSuggestions(String query, SuggestionsCallback callback) {
        if (callback == null) {
            throw new IllegalArgumentException("SuggestionsCallback obbligatoria");
        }
        String trimmed = query == null ? "" : query.trim();
        if (trimmed.length() < 3) {
            searchSequence.incrementAndGet();
            mainHandler.post(() -> callback.onSuggestions(Collections.emptyList()));
            return;
        }

        final String cacheKey = trimmed.toLowerCase(Locale.ROOT);
        List<AddressSuggestion> cached;
        synchronized (cacheLock) {
            cached = searchCache.get(cacheKey);
        }
        if (cached != null) {
            mainHandler.post(() -> callback.onSuggestions(cached));
            return;
        }

        final int seq = searchSequence.incrementAndGet();
        final String tokenSnapshot = getCurrentSessionToken();
        searchExecutor.execute(() -> {
            if (seq != searchSequence.get()) {
                return;
            }
            List<AddressSuggestion> combined = new ArrayList<>();
            List<AddressSuggestion> matchedStops = matchLocalStops(trimmed);
            combined.addAll(matchedStops);

            boolean remoteSucceeded;
            List<AddressSuggestion> remote = queryGooglePlacesAutocomplete(trimmed, tokenSnapshot);
            if (remote != null) {
                remoteSucceeded = true;
            } else {
                if (seq != searchSequence.get()) {
                    return;
                }
                // Chiave assente o errore di rete/autorizzazione/quota: fallback trasparente su Photon
                remote = queryPhotonFallback(trimmed);
                remoteSucceeded = remote != null && !remote.isEmpty();
            }
            if (remote != null) {
                for (AddressSuggestion s : remote) {
                    if (!containsSameLabel(combined, s.getLabel())) {
                        combined.add(s);
                    }
                }
            }

            List<AddressSuggestion> result = Collections.unmodifiableList(combined);
            if (remoteSucceeded) {
                synchronized (cacheLock) {
                    searchCache.put(cacheKey, result);
                }
            }
            if (seq != searchSequence.get()) {
                return;
            }
            mainHandler.post(() -> callback.onSuggestions(result));
        });
    }

    @Override
    public void resolvePlaceDetails(AddressSuggestion suggestion, DetailsCallback callback) {
        if (suggestion == null || callback == null) {
            throw new IllegalArgumentException("Suggerimento e callback sono obbligatori");
        }
        if (suggestion.isCoordinatesResolved()) {
            mainHandler.post(() -> callback.onDetailsResolved(suggestion));
            return;
        }
        String placeId = suggestion.getPlaceId();
        if (placeId == null) {
            mainHandler.post(() -> callback.onError("Impossibile risolvere le coordinate per questo indirizzo."));
            return;
        }

        AddressSuggestion cached;
        synchronized (cacheLock) {
            cached = detailsCache.get(placeId);
        }
        if (cached != null && cached.isCoordinatesResolved()) {
            mainHandler.post(() -> callback.onDetailsResolved(cached));
            return;
        }

        final String tokenSnapshot = consumeAndRotateSessionToken();
        detailsExecutor.execute(() -> {
            AddressSuggestion resolved = queryGooglePlaceDetails(suggestion, tokenSnapshot);
            if (resolved == null) {
                // Fallback su Photon per recuperare le coordinate se Details fallisce
                List<AddressSuggestion> fallback = queryPhotonFallback(suggestion.getLabel());
                if (fallback != null && !fallback.isEmpty() && fallback.get(0).isCoordinatesResolved()) {
                    resolved = suggestion.withResolvedPosition(
                            suggestion.getLabel(), fallback.get(0).getPosition());
                }
            }

            if (resolved != null && resolved.isCoordinatesResolved()) {
                synchronized (cacheLock) {
                    detailsCache.put(placeId, resolved);
                }
            }

            final AddressSuggestion finalResolved = resolved;
            mainHandler.post(() -> {
                if (finalResolved != null && finalResolved.isCoordinatesResolved()) {
                    callback.onDetailsResolved(finalResolved);
                } else {
                    callback.onError("Impossibile recuperare le coordinate dell'indirizzo selezionato.");
                }
            });
        });
    }

    private List<AddressSuggestion> matchLocalStops(String query) {
        String lower = query.toLowerCase(Locale.ROOT);
        String[] tokens = lower.split("\\s+");
        List<AddressSuggestion> matches = new ArrayList<>();
        for (BusStop stop : localStops) {
            String stopName = stop.getName().toLowerCase(Locale.ROOT);
            boolean allMatch = true;
            for (String token : tokens) {
                if (!token.isEmpty() && !stopName.contains(token)) {
                    allMatch = false;
                    break;
                }
            }
            if (allMatch) {
                matches.add(AddressSuggestion.fromLocalStop(stop));
                if (matches.size() >= MAX_LOCAL_STOPS) {
                    break;
                }
            }
        }
        return matches;
    }

    /**
     * @return lista dei suggerimenti Google Places (anche vuota se HTTP 200),
     * oppure {@code null} se occorre attivare il fallback Photon
     */
    private List<AddressSuggestion> queryGooglePlacesAutocomplete(String query, String sessionToken) {
        if (!hasUsableApiKey()) {
            return null;
        }
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(AUTOCOMPLETE_URL).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("X-Goog-Api-Key", apiKey);
            conn.setRequestProperty("X-Goog-FieldMask", AUTOCOMPLETE_FIELD_MASK);
            applyAndroidRestrictionHeaders(conn);

            String body = "{"
                    + "\"input\":" + SimpleJsonParser.quote(query) + ","
                    + "\"languageCode\":\"it\","
                    + "\"includedRegionCodes\":[\"it\"],"
                    + "\"sessionToken\":" + SimpleJsonParser.quote(sessionToken) + ","
                    + "\"locationBias\":{\"circle\":{\"center\":{"
                    + "\"latitude\":" + BIAS_LAT + ","
                    + "\"longitude\":" + BIAS_LON + "},"
                    + "\"radius\":" + BIAS_RADIUS_METERS + "}}"
                    + "}";

            byte[] payload = body.getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
            }

            if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                return null;
            }
            String response = readStream(conn.getInputStream());
            return GooglePlacesParser.parseAutocompleteResponse(response);
        } catch (IOException e) {
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private AddressSuggestion queryGooglePlaceDetails(AddressSuggestion suggestion, String sessionToken) {
        if (!hasUsableApiKey()) {
            return null;
        }
        HttpURLConnection conn = null;
        try {
            String encodedId = URLEncoder.encode(suggestion.getPlaceId(), "UTF-8");
            String encodedToken = URLEncoder.encode(sessionToken, "UTF-8");
            String url = DETAILS_URL_PREFIX + encodedId
                    + "?languageCode=it&sessionToken=" + encodedToken;

            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("X-Goog-Api-Key", apiKey);
            conn.setRequestProperty("X-Goog-FieldMask", DETAILS_FIELD_MASK);
            applyAndroidRestrictionHeaders(conn);

            if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                return null;
            }
            String response = readStream(conn.getInputStream());
            return GooglePlacesParser.parsePlaceDetailsResponse(response, suggestion);
        } catch (IOException e) {
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private List<AddressSuggestion> queryPhotonFallback(String query) {
        HttpURLConnection conn = null;
        try {
            String encoded = URLEncoder.encode(query, "UTF-8");
            String url = String.format(Locale.US,
                    "https://photon.komoot.io/api/?q=%s&lat=%.3f&lon=%.3f&limit=5&lang=it",
                    encoded, BIAS_LAT, BIAS_LON);

            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", "TuttiABordo-UNISA-Android/1.0");

            if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                return Collections.emptyList();
            }
            String response = readStream(conn.getInputStream());
            return GooglePlacesParser.parsePhotonResponse(response);
        } catch (IOException e) {
            return Collections.emptyList();
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private void applyAndroidRestrictionHeaders(HttpURLConnection conn) {
        if (androidPackageName != null && !androidPackageName.isEmpty()) {
            conn.setRequestProperty("X-Android-Package", androidPackageName);
        }
        if (androidCertSha1 != null && !androidCertSha1.isEmpty()) {
            conn.setRequestProperty("X-Android-Cert", androidCertSha1);
        }
    }

    private boolean hasUsableApiKey() {
        return !apiKey.isEmpty() && !"MISSING_MAPS_API_KEY".equals(apiKey);
    }

    private String getCurrentSessionToken() {
        synchronized (sessionLock) {
            return sessionToken;
        }
    }

    private String consumeAndRotateSessionToken() {
        synchronized (sessionLock) {
            String current = sessionToken;
            sessionToken = UUID.randomUUID().toString();
            return current;
        }
    }

    private static boolean containsSameLabel(List<AddressSuggestion> list, String label) {
        for (AddressSuggestion s : list) {
            if (s.getLabel().equalsIgnoreCase(label)) {
                return true;
            }
        }
        return false;
    }

    private static String readStream(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
        }
        return sb.toString();
    }

    @SuppressWarnings("deprecation")
    private static String extractAppSigningSha1(Context context) {
        try {
            PackageManager pm = context.getPackageManager();
            String pkg = context.getPackageName();
            Signature[] signatures = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageInfo info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
                SigningInfo signingInfo = info.signingInfo;
                if (signingInfo != null) {
                    signatures = signingInfo.hasMultipleSigners()
                            ? signingInfo.getApkContentsSigners()
                            : signingInfo.getSigningCertificateHistory();
                }
            } else {
                PackageInfo info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES);
                signatures = info.signatures;
            }
            if (signatures == null || signatures.length == 0) {
                return null;
            }
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] digest = md.digest(signatures[0].toByteArray());
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(String.format(Locale.US, "%02X", b & 0xFF));
            }
            return hex.toString();
        } catch (PackageManager.NameNotFoundException | NoSuchAlgorithmException e) {
            return null;
        }
    }
}
