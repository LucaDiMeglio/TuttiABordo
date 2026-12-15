package com.example.tuttiabordo.data.source;

import android.content.SharedPreferences;

import com.example.tuttiabordo.model.CrowdingLevel;
import com.example.tuttiabordo.model.CrowdingReport;
import com.example.tuttiabordo.model.ServiceAlert;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Collaboratore package-private di {@link LocalTransitRepository} per la persistenza leggera
 * in JSON su {@link SharedPreferences} di report affollamento, avvisi e corse cancellate.
 * Quando {@code prefs == null} (unit test JVM in memoria) tutte le letture restituiscono
 * collezioni vuote e le scritture sono no-op sicure; le scritture reali girano su thread I/O dedicato.
 */
final class LocalTransitStore {

    static final String PREFS_NAME = "tuttiabordo_transit_data";
    private static final String KEY_USER_REPORTS = "user_crowding_reports";
    private static final String KEY_USER_ALERTS = "user_service_alerts";
    private static final String KEY_CANCELLED_TRIPS = "cancelled_trips";

    private final SharedPreferences prefs;
    private final ExecutorService ioExecutor;

    LocalTransitStore(SharedPreferences prefs) {
        this.prefs = prefs;
        this.ioExecutor = prefs == null ? null : Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "transit-local-io");
            t.setDaemon(true);
            return t;
        });
    }

    List<CrowdingReport> loadUserReports(Set<String> validLineIds) {
        if (prefs == null) {
            return Collections.emptyList();
        }
        String raw = prefs.getString(KEY_USER_REPORTS, null);
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyList();
        }
        List<CrowdingReport> loaded = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.getJSONObject(i);
                String lineId = obj.getString("lineId");
                if (!validLineIds.contains(lineId)) {
                    continue;
                }
                loaded.add(new CrowdingReport(
                        obj.getString("tripId"),
                        lineId,
                        obj.getInt("minuteOfDay"),
                        CrowdingLevel.valueOf(obj.getString("level")),
                        obj.optString("note", "")));
            }
        } catch (JSONException | IllegalArgumentException ignored) {
        }
        return loaded;
    }

    List<ServiceAlert> loadUserAlerts(Set<String> validLineIds, long nowMillis) {
        if (prefs == null) {
            return Collections.emptyList();
        }
        String raw = prefs.getString(KEY_USER_ALERTS, null);
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyList();
        }
        List<ServiceAlert> loaded = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.getJSONObject(i);
                String lineId = obj.getString("lineId");
                if (!validLineIds.contains(lineId)) {
                    continue;
                }
                String tripId = obj.has("tripId") ? obj.optString("tripId", "") : null;
                ServiceAlert alert = new ServiceAlert(
                        obj.getString("id"),
                        lineId,
                        tripId,
                        obj.getString("message"),
                        obj.getInt("delayMinutes"),
                        obj.getLong("createdAtMillis"));
                if (alert.isActiveAt(nowMillis)) {
                    loaded.add(alert);
                }
            }
        } catch (JSONException | IllegalArgumentException ignored) {
        }
        return loaded;
    }

    Map<String, Map<LocalDate, String>> loadCancelledTrips() {
        if (prefs == null) {
            return Collections.emptyMap();
        }
        String raw = prefs.getString(KEY_CANCELLED_TRIPS, null);
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyMap();
        }
        LocalDate today = LocalDate.now();
        Map<String, Map<LocalDate, String>> result = new HashMap<>();
        try {
            JSONObject obj = new JSONObject(raw);
            JSONArray names = obj.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    String tripId = names.getString(i);
                    Object value = obj.opt(tripId);
                    Map<LocalDate, String> byDate = new LinkedHashMap<>();
                    if (value instanceof JSONObject) {
                        JSONObject datesObj = (JSONObject) value;
                        JSONArray dateKeys = datesObj.names();
                        if (dateKeys != null) {
                            for (int j = 0; j < dateKeys.length(); j++) {
                                String isoDate = dateKeys.getString(j);
                                try {
                                    LocalDate parsed = LocalDate.parse(isoDate);
                                    if (!parsed.isBefore(today)) {
                                        byDate.put(parsed, datesObj.optString(isoDate, "Corsa cancellata"));
                                    }
                                } catch (DateTimeParseException ignored) {
                                }
                            }
                        }
                    } else if (value instanceof String) {
                        // Retrocompatibilità con vecchio formato (senza data): applica solo a oggi
                        byDate.put(today, (String) value);
                    }
                    if (!byDate.isEmpty()) {
                        result.put(tripId, byDate);
                    }
                }
            }
        } catch (JSONException ignored) {
        }
        return result;
    }

    void saveUserReportsAsync(List<CrowdingReport> userReports) {
        if (prefs == null || ioExecutor == null) {
            return;
        }
        ioExecutor.execute(() -> {
            JSONArray array = new JSONArray();
            for (CrowdingReport r : userReports) {
                JSONObject obj = new JSONObject();
                try {
                    obj.put("tripId", r.getTripId());
                    obj.put("lineId", r.getLineId());
                    obj.put("minuteOfDay", r.getMinuteOfDay());
                    obj.put("level", r.getLevel().name());
                    obj.put("note", r.getNote());
                    array.put(obj);
                } catch (JSONException ignored) {
                }
            }
            prefs.edit().putString(KEY_USER_REPORTS, array.toString()).apply();
        });
    }

    void saveUserAlertsAsync(List<ServiceAlert> userAlerts) {
        if (prefs == null || ioExecutor == null) {
            return;
        }
        ioExecutor.execute(() -> {
            JSONArray array = new JSONArray();
            for (ServiceAlert a : userAlerts) {
                JSONObject obj = new JSONObject();
                try {
                    obj.put("id", a.getId());
                    obj.put("lineId", a.getLineId());
                    if (a.getTripId() != null) {
                        obj.put("tripId", a.getTripId());
                    }
                    obj.put("message", a.getMessage());
                    obj.put("delayMinutes", a.getDelayMinutes());
                    obj.put("createdAtMillis", a.getCreatedAtMillis());
                    array.put(obj);
                } catch (JSONException ignored) {
                }
            }
            prefs.edit().putString(KEY_USER_ALERTS, array.toString()).apply();
        });
    }

    void saveCancelledTripsAsync(Map<String, Map<LocalDate, String>> cancelled) {
        if (prefs == null || ioExecutor == null) {
            return;
        }
        ioExecutor.execute(() -> {
            JSONObject obj = new JSONObject();
            for (Map.Entry<String, Map<LocalDate, String>> entry : cancelled.entrySet()) {
                Map<LocalDate, String> dates = entry.getValue();
                if (dates == null || dates.isEmpty()) {
                    continue;
                }
                JSONObject datesObj = new JSONObject();
                for (Map.Entry<LocalDate, String> dateEntry : dates.entrySet()) {
                    try {
                        datesObj.put(dateEntry.getKey().toString(), dateEntry.getValue());
                    } catch (JSONException ignored) {
                    }
                }
                try {
                    obj.put(entry.getKey(), datesObj);
                } catch (JSONException ignored) {
                }
            }
            prefs.edit().putString(KEY_CANCELLED_TRIPS, obj.toString()).apply();
        });
    }
}
