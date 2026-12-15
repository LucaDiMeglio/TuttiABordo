package com.example.tuttiabordo.data.remote;

import com.google.gson.annotations.SerializedName;

import java.util.List;
import java.util.Map;

/**
 * DTO JSON condivisi con il backend Spring Boot.
 * I campi usano {@link SerializedName} per restare sicuri anche con R8 attivo.
 */
public final class ApiDtos {

    private ApiDtos() {
    }

    public static final class LoginRequest {
        @SerializedName("username")
        public final String username;
        @SerializedName("password")
        public final String password;

        public LoginRequest(String username, String password) {
            this.username = username;
            this.password = password;
        }
    }

    public static final class LoginResponse {
        @SerializedName("token")
        public String token;
        @SerializedName("role")
        public String role;
        @SerializedName("driverId")
        public String driverId;
        @SerializedName("fullName")
        public String fullName;
        @SerializedName("expiresAtMillis")
        public long expiresAtMillis;
    }

    public static final class GeoPointDto {
        @SerializedName("latitude")
        public double latitude;
        @SerializedName("longitude")
        public double longitude;

        public GeoPointDto() {
        }

        public GeoPointDto(double latitude, double longitude) {
            this.latitude = latitude;
            this.longitude = longitude;
        }
    }

    public static final class BusStopDto {
        @SerializedName("id")
        public String id;
        @SerializedName("name")
        public String name;
        @SerializedName("latitude")
        public double latitude;
        @SerializedName("longitude")
        public double longitude;
    }

    public static final class BusLineDto {
        @SerializedName("id")
        public String id;
        @SerializedName("code")
        public String code;
        @SerializedName("name")
        public String name;
        @SerializedName("colorHex")
        public String colorHex;
        @SerializedName("averageSpeedKmh")
        public double averageSpeedKmh;
        @SerializedName("stopIds")
        public List<String> stopIds;
        @SerializedName("stopOffsetMinutes")
        public List<Integer> stopOffsetMinutes;
        @SerializedName("path")
        public List<GeoPointDto> path;
    }

    public static final class ScheduledTripDto {
        @SerializedName("id")
        public String id;
        @SerializedName("lineId")
        public String lineId;
        @SerializedName("departureMinute")
        public int departureMinute;
        @SerializedName("serviceDays")
        public String serviceDays;
        @SerializedName("status")
        public String status;
        @SerializedName("delayMinutes")
        public int delayMinutes;
        @SerializedName("cancellationReason")
        public String cancellationReason;
        @SerializedName("liveCrowdingLevel")
        public String liveCrowdingLevel;
        @SerializedName("cancelledDates")
        public Map<String, String> cancelledDates;
    }

    public static final class VehiclePositionDto {
        @SerializedName("tripId")
        public String tripId;
        @SerializedName("lineId")
        public String lineId;
        @SerializedName("latitude")
        public double latitude;
        @SerializedName("longitude")
        public double longitude;
        @SerializedName("bearing")
        public float bearing;
        @SerializedName("timestampMillis")
        public long timestampMillis;
    }

    public static final class VehicleRemovedDto {
        @SerializedName("tripId")
        public String tripId;
    }

    public static final class ServiceAlertDto {
        @SerializedName("id")
        public String id;
        @SerializedName("lineId")
        public String lineId;
        @SerializedName("tripId")
        public String tripId;
        @SerializedName("message")
        public String message;
        @SerializedName("delayMinutes")
        public int delayMinutes;
        @SerializedName("createdAtMillis")
        public long createdAtMillis;
    }

    public static final class CrowdingReportDto {
        @SerializedName("id")
        public String id;
        @SerializedName("tripId")
        public String tripId;
        @SerializedName("lineId")
        public String lineId;
        @SerializedName("minuteOfDay")
        public int minuteOfDay;
        @SerializedName("level")
        public String level;
        @SerializedName("note")
        public String note;
    }

    public static final class TripEventDto {
        @SerializedName("type")
        public String type;
        @SerializedName("tripId")
        public String tripId;
        @SerializedName("lineId")
        public String lineId;
        @SerializedName("message")
        public String message;
        @SerializedName("delayMinutes")
        public int delayMinutes;
        @SerializedName("emittedAtMillis")
        public long emittedAtMillis;
    }

    public static final class TransitBootstrapDto {
        @SerializedName("serverTimeMillis")
        public long serverTimeMillis;
        @SerializedName("stops")
        public List<BusStopDto> stops;
        @SerializedName("lines")
        public List<BusLineDto> lines;
        @SerializedName("trips")
        public List<ScheduledTripDto> trips;
        @SerializedName("vehicles")
        public List<VehiclePositionDto> vehicles;
        @SerializedName("activeAlerts")
        public List<ServiceAlertDto> activeAlerts;
        @SerializedName("crowdingReports")
        public List<CrowdingReportDto> crowdingReports;
    }

    public static final class UpdatePositionRequest {
        @SerializedName("latitude")
        public final double latitude;
        @SerializedName("longitude")
        public final double longitude;
        @SerializedName("bearing")
        public final float bearing;
        @SerializedName("timestampMillis")
        public final long timestampMillis;

        public UpdatePositionRequest(double latitude, double longitude, float bearing, long timestampMillis) {
            this.latitude = latitude;
            this.longitude = longitude;
            this.bearing = bearing;
            this.timestampMillis = timestampMillis;
        }
    }

    public static final class UpdateCrowdingRequest {
        @SerializedName("level")
        public final String level;

        public UpdateCrowdingRequest(String level) {
            this.level = level;
        }
    }

    public static final class CancelTripRequest {
        @SerializedName("reason")
        public final String reason;
        @SerializedName("serviceDate")
        public final String serviceDate;

        public CancelTripRequest(String reason, String serviceDate) {
            this.reason = reason;
            this.serviceDate = serviceDate;
        }
    }

    public static final class RestoreTripRequest {
        @SerializedName("serviceDate")
        public final String serviceDate;

        public RestoreTripRequest(String serviceDate) {
            this.serviceDate = serviceDate;
        }
    }

    public static final class PublishAlertRequest {
        @SerializedName("lineId")
        public final String lineId;
        @SerializedName("tripId")
        public final String tripId;
        @SerializedName("message")
        public final String message;
        @SerializedName("delayMinutes")
        public final int delayMinutes;

        public PublishAlertRequest(String lineId, String tripId, String message, int delayMinutes) {
            this.lineId = lineId;
            this.tripId = tripId;
            this.message = message;
            this.delayMinutes = delayMinutes;
        }
    }

    public static final class CreateCrowdingReportRequest {
        @SerializedName("tripId")
        public final String tripId;
        @SerializedName("lineId")
        public final String lineId;
        @SerializedName("minuteOfDay")
        public final int minuteOfDay;
        @SerializedName("level")
        public final String level;
        @SerializedName("note")
        public final String note;

        public CreateCrowdingReportRequest(String tripId, String lineId, int minuteOfDay,
                                           String level, String note) {
            this.tripId = tripId;
            this.lineId = lineId;
            this.minuteOfDay = minuteOfDay;
            this.level = level;
            this.note = note;
        }
    }

    public static final class UpdateRoadPathRequest {
        @SerializedName("path")
        public final List<GeoPointDto> path;

        public UpdateRoadPathRequest(List<GeoPointDto> path) {
            this.path = path;
        }
    }
}
