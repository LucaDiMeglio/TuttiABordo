package com.example.tuttiabordo.domain;

import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.ServiceAlert;
import com.example.tuttiabordo.model.TripStatus;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Regole pure di dominio per filtraggio, deduplicazione e formattazione degli {@link ServiceAlert}:
 * <ul>
 *     <li>per ogni corsa attiva (o linea) mantiene solo l'avviso di ritardo più recente;</li>
 *     <li>su una corsa cancellata mantiene solo l'avviso di cancellazione ({@code cancel-*}),
 *         sopprimendo eventuali ritardi o deviazioni precedenti;</li>
 *     <li>esclude gli avvisi operativi delle corse non attive (es. concluse o non avviate);</li>
 *     <li>evita la duplicazione del suffisso {@code (+X min)} se il testo lo contiene già.</li>
 * </ul>
 */
public final class ServiceAlertPolicy {

    public static final String CANCELLATION_ID_PREFIX = "cancel-";

    private static final Pattern DELAY_TEXT_PATTERN =
            Pattern.compile("\\+\\s*\\d+\\s*min\\b", Pattern.CASE_INSENSITIVE);

    private ServiceAlertPolicy() {
    }

    /** @return {@code true} se l'avviso rappresenta la cancellazione di una corsa */
    public static boolean isCancellationAlert(ServiceAlert alert) {
        return alert != null && alert.getId().startsWith(CANCELLATION_ID_PREFIX);
    }

    /**
     * Formatta il testo dell'avviso aggiungendo {@code (+X min)} solo quando {@code delayMinutes > 0}
     * e il messaggio non include già l'indicazione del ritardo in minuti.
     */
    public static String formatDisplayMessage(ServiceAlert alert) {
        if (alert == null) {
            return "";
        }
        String message = alert.getMessage();
        int delayMinutes = alert.getDelayMinutes();
        if (delayMinutes <= 0 || DELAY_TEXT_PATTERN.matcher(message).find()) {
            return message;
        }
        return message + " (+" + delayMinutes + " min)";
    }

    /**
     * Normalizza un elenco di avvisi attivi applicando validità temporale, filtro per stato corsa
     * odierno e sostituzione dei ritardi precedenti con l'ultimo avviso pubblicato.
     *
     * @param rawAlerts avvisi grezzi (anche provenienti da cache/snapshot remoti)
     * @param tripsById mappa delle corse indicizzata per {@code tripId}
     * @param nowMillis timestamp corrente in millisecondi
     * @return lista immutabile ordinata dal più recente al meno recente
     */
    public static List<ServiceAlert> normalizeActiveAlerts(
            List<ServiceAlert> rawAlerts,
            Map<String, ScheduledTrip> tripsById,
            long nowMillis) {
        if (rawAlerts == null || rawAlerts.isEmpty()) {
            return Collections.emptyList();
        }

        List<ServiceAlert> ordered = new ArrayList<>(rawAlerts.size());
        for (ServiceAlert alert : rawAlerts) {
            if (alert != null && alert.isActiveAt(nowMillis)) {
                ordered.add(alert);
            }
        }
        if (ordered.isEmpty()) {
            return Collections.emptyList();
        }

        // Ordinamento stabile dal più recente al meno recente: a parità di timestamp
        // prevale l'elemento già in testa alla lista (ultimo inserito).
        ordered.sort((a, b) -> Long.compare(b.getCreatedAtMillis(), a.getCreatedAtMillis()));

        LocalDate today = LocalDate.now();
        Set<String> seenDelayScopes = new HashSet<>();
        Set<String> seenCancelledTrips = new HashSet<>();
        Set<String> seenNonDelayKeys = new HashSet<>();
        List<ServiceAlert> normalized = new ArrayList<>(ordered.size());

        for (ServiceAlert alert : ordered) {
            String tripId = alert.getTripId();
            boolean cancellation = isCancellationAlert(alert);

            if (tripId != null && tripsById != null) {
                ScheduledTrip trip = tripsById.get(tripId);
                if (trip != null) {
                    TripStatus statusToday = trip.getStatusOn(today);
                    if (cancellation) {
                        if (statusToday != TripStatus.CANCELLED) {
                            continue;
                        }
                    } else if (statusToday != TripStatus.ACTIVE && statusToday != TripStatus.DELAYED) {
                        // Gli avvisi operativi (ritardi, traffico, deviazioni) riguardano solo le corse attive.
                        continue;
                    }
                }
            }

            if (cancellation) {
                String scope = tripId != null ? "trip:" + tripId : "line:" + alert.getLineId();
                if (!seenCancelledTrips.add(scope)) {
                    continue;
                }
                normalized.add(alert);
                continue;
            }

            if (alert.getDelayMinutes() > 0) {
                String delayScope = tripId != null ? "trip:" + tripId : "line:" + alert.getLineId();
                if (!seenDelayScopes.add(delayScope)) {
                    continue;
                }
                normalized.add(alert);
                continue;
            }

            String nonDelayKey = (tripId != null ? "trip:" + tripId : "line:" + alert.getLineId())
                    + "|" + alert.getMessage().toLowerCase(Locale.ROOT);
            if (!seenNonDelayKeys.add(nonDelayKey)) {
                continue;
            }
            normalized.add(alert);
        }

        return Collections.unmodifiableList(normalized);
    }

    /**
     * Filtra e normalizza gli avvisi da mostrare nel banner della vista generale di una linea.
     */
    public static List<ServiceAlert> filterForLine(
            String lineId,
            List<ServiceAlert> alerts,
            List<ScheduledTrip> lineTrips,
            long nowMillis) {
        if (lineId == null || lineId.isEmpty() || alerts == null || alerts.isEmpty()) {
            return Collections.emptyList();
        }
        List<ServiceAlert> lineAlerts = new ArrayList<>();
        for (ServiceAlert alert : alerts) {
            if (alert != null && lineId.equals(alert.getLineId())) {
                lineAlerts.add(alert);
            }
        }
        if (lineAlerts.isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, ScheduledTrip> tripsById = new HashMap<>();
        if (lineTrips != null) {
            for (ScheduledTrip trip : lineTrips) {
                if (trip != null) {
                    tripsById.put(trip.getId(), trip);
                }
            }
        }
        return normalizeActiveAlerts(lineAlerts, tripsById, nowMillis);
    }
}
