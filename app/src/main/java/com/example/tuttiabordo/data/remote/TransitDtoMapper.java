package com.example.tuttiabordo.data.remote;

import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.CrowdingLevel;
import com.example.tuttiabordo.model.CrowdingReport;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.ServiceAlert;
import com.example.tuttiabordo.model.ServiceDays;
import com.example.tuttiabordo.model.TripEvent;
import com.example.tuttiabordo.model.TripStatus;
import com.example.tuttiabordo.model.VehiclePosition;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Livello anti-corruzione (Anti-Corruption Layer) che converte i DTO JSON serializzati dal backend
 * nei modelli di dominio immutabili dell'app Android (e viceversa per i tracciati stradali).
 *
 * <p>Approccio difensivo: i costruttori dei modelli di dominio validano rigorosamente i propri
 * invarianti (coordinate valide, campi non vuoti, ecc.) lanciando {@link IllegalArgumentException}.
 * Questo mapper intercetta tali eccezioni e restituisce {@code null} per il singolo elemento
 * malformato, impedendo che un payload inatteso o una futura estensione di enum lato server
 * mandi in crash l'intera app durante il bootstrap o uno stream SSE.
 */
public final class TransitDtoMapper {

    private TransitDtoMapper() {
    }

    /**
     * Converte una fermata DTO in {@link BusStop}; restituisce {@code null} se mancano campi
     * obbligatori o se latitudine/longitudine sono fuori intervallo geografico.
     */
    public static BusStop toStop(ApiDtos.BusStopDto dto) {
        if (dto == null) {
            return null;
        }
        try {
            return new BusStop(dto.id, dto.name, new GeoPoint(dto.latitude, dto.longitude));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /**
     * Ricostruisce una {@link BusLine} risolvendo gli {@code stopIds} nella mappa delle fermate
     * già mappate ({@code stopsById}).
     *
     * <p>Fallback geometrico: se la polilinea {@code path} ricevuta contiene meno di 2 punti
     * validi, ripiega automaticamente sulla spezzata costruita dalle coordinate delle fermate
     * della linea, così la mappa può comunque disegnare il percorso. Gli {@code stopOffsetMinutes}
     * vengono accettati solo se allineati 1-a-1 al numero di fermate.
     */
    public static BusLine toLine(ApiDtos.BusLineDto dto, Map<String, BusStop> stopsById) {
        if (dto == null || dto.stopIds == null || stopsById == null) {
            return null;
        }
        List<BusStop> stops = new ArrayList<>();
        for (String stopId : dto.stopIds) {
            BusStop stop = stopsById.get(stopId);
            if (stop == null) {
                // Riferimento a una fermata mancante: scarta la linea incompleta.
                return null;
            }
            stops.add(stop);
        }
        List<GeoPoint> path = new ArrayList<>();
        if (dto.path != null) {
            for (ApiDtos.GeoPointDto p : dto.path) {
                if (p != null) {
                    try {
                        path.add(new GeoPoint(p.latitude, p.longitude));
                    } catch (IllegalArgumentException ignored) {
                        // Salta eventuale punto fuori range
                    }
                }
            }
        }
        if (path.size() < 2) {
            // Fallback sulla spezzata tra fermate se il server non ha ancora un percorso stradale valido.
            path.clear();
            for (BusStop stop : stops) {
                path.add(stop.getPosition());
            }
        }
        List<Integer> offsets = (dto.stopOffsetMinutes != null
                && dto.stopOffsetMinutes.size() == stops.size())
                ? dto.stopOffsetMinutes
                : null;
        try {
            return new BusLine(dto.id, dto.code, dto.name, dto.colorHex,
                    dto.averageSpeedKmh, stops, offsets, path);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /**
     * Converte una corsa DTO in {@link ScheduledTrip}, applicando fallback sicuri per enum
     * eventualmente sconosciuti e normalizzando eventuali ritardi negativi a zero.
     */
    public static ScheduledTrip toTrip(ApiDtos.ScheduledTripDto dto) {
        if (dto == null) {
            return null;
        }
        ServiceDays days = parseEnum(ServiceDays.class, dto.serviceDays, ServiceDays.WEEKDAYS_AND_SATURDAY);
        TripStatus status = parseEnum(TripStatus.class, dto.status, TripStatus.SCHEDULED);
        CrowdingLevel liveCrowding = parseEnum(CrowdingLevel.class, dto.liveCrowdingLevel, null);
        Map<LocalDate, String> cancelledDates = new LinkedHashMap<>();
        if (dto.cancelledDates != null) {
            for (Map.Entry<String, String> entry : dto.cancelledDates.entrySet()) {
                if (entry.getKey() == null) {
                    continue;
                }
                try {
                    LocalDate date = LocalDate.parse(entry.getKey().trim());
                    cancelledDates.put(date, entry.getValue() == null ? "" : entry.getValue().trim());
                } catch (DateTimeParseException ignored) {
                }
            }
        }
        try {
            return new ScheduledTrip(
                    dto.id,
                    dto.lineId,
                    dto.departureMinute,
                    days,
                    status,
                    Math.max(0, dto.delayMinutes),
                    dto.cancellationReason,
                    liveCrowding,
                    cancelledDates);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /**
     * Converte un aggiornamento GPS DTO nel modello {@link VehiclePosition}.
     */
    public static VehiclePosition toVehicle(ApiDtos.VehiclePositionDto dto) {
        if (dto == null) {
            return null;
        }
        try {
            return new VehiclePosition(
                    dto.tripId,
                    dto.lineId,
                    new GeoPoint(dto.latitude, dto.longitude),
                    dto.bearing,
                    dto.timestampMillis);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /**
     * Converte un avviso di servizio DTO in {@link ServiceAlert}, clampando il ritardo a {@code >= 0}.
     */
    public static ServiceAlert toAlert(ApiDtos.ServiceAlertDto dto) {
        if (dto == null) {
            return null;
        }
        try {
            return new ServiceAlert(
                    dto.id,
                    dto.lineId,
                    dto.tripId,
                    dto.message,
                    Math.max(0, dto.delayMinutes),
                    dto.createdAtMillis);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /**
     * Converte una segnalazione storica di affollamento; scarta il record se il livello
     * di affollamento non corrisponde ad alcun valore noto di {@link CrowdingLevel}.
     */
    public static CrowdingReport toCrowdingReport(ApiDtos.CrowdingReportDto dto) {
        if (dto == null) {
            return null;
        }
        CrowdingLevel level = parseEnum(CrowdingLevel.class, dto.level, null);
        if (level == null) {
            return null;
        }
        try {
            return new CrowdingReport(dto.tripId, dto.lineId, dto.minuteOfDay, level, dto.note);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /**
     * Converte un evento push {@code TRIP_EVENT} risolvendo gli ID di corsa e linea nelle
     * istanze di dominio presenti nella cache locale; se corsa, linea o tipo evento non sono
     * risolvibili l'evento viene scartato senza errori.
     */
    public static TripEvent toTripEvent(ApiDtos.TripEventDto dto,
                                        Map<String, ScheduledTrip> tripsById,
                                        Map<String, BusLine> linesById) {
        if (dto == null || tripsById == null || linesById == null) {
            return null;
        }
        TripEvent.Type type = parseEnum(TripEvent.Type.class, dto.type, null);
        ScheduledTrip trip = tripsById.get(dto.tripId);
        BusLine line = linesById.get(dto.lineId);
        if (type == null || trip == null || line == null) {
            return null;
        }
        try {
            return new TripEvent(type, trip, line, dto.message, Math.max(0, dto.delayMinutes));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /**
     * Converte una lista di {@link GeoPoint} di dominio nel formato DTO richiesto dall'endpoint
     * {@code PUT /api/v1/driver/lines/{lineId}/road-path}.
     */
    public static List<ApiDtos.GeoPointDto> toGeoPointDtos(List<GeoPoint> points) {
        List<ApiDtos.GeoPointDto> out = new ArrayList<>();
        if (points != null) {
            for (GeoPoint p : points) {
                if (p != null) {
                    out.add(new ApiDtos.GeoPointDto(p.getLatitude(), p.getLongitude()));
                }
            }
        }
        return out;
    }

    /**
     * Parsing tollerante agli errori per gli enum provenienti dal JSON remoto: restituisce
     * {@code fallback} se il valore è nullo, vuoto o non riconosciuto (forward compatibility).
     */
    private static <E extends Enum<E>> E parseEnum(Class<E> enumType, String raw, E fallback) {
        if (raw == null || raw.trim().isEmpty()) {
            return fallback;
        }
        try {
            return Enum.valueOf(enumType, raw.trim());
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }
}
