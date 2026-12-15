package com.example.tuttiabordo.data.remote;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.CrowdingLevel;
import com.example.tuttiabordo.model.CrowdingReport;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.ServiceAlert;
import com.example.tuttiabordo.model.ServiceDays;
import com.example.tuttiabordo.model.TripEvent;
import com.example.tuttiabordo.model.TripStatus;
import com.example.tuttiabordo.model.VehiclePosition;
import com.google.gson.Gson;

import org.junit.Test;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Unit test JUnit 4 per deserializzazione Gson e mapping DTO → modelli di dominio.
 */
public class TransitDtoMapperTest {

    private final Gson gson = new Gson();

    @Test
    public void mapsBootstrapStopsAndLineWithOffsets() {
        String json = "{"
                + "\"serverTimeMillis\":1700000000000,"
                + "\"stops\":["
                + "{\"id\":\"SA_FS\",\"name\":\"Salerno FS\",\"latitude\":40.6757,\"longitude\":14.7726},"
                + "{\"id\":\"UNISA_FIS\",\"name\":\"Fisciano\",\"latitude\":40.7731,\"longitude\":14.7893}"
                + "],"
                + "\"lines\":[{"
                + "\"id\":\"17A\",\"code\":\"17\",\"name\":\"Salerno -> Fisciano\","
                + "\"colorHex\":\"#1565C0\",\"averageSpeedKmh\":32.0,"
                + "\"stopIds\":[\"SA_FS\",\"UNISA_FIS\"],"
                + "\"stopOffsetMinutes\":[0,25],"
                + "\"path\":[{\"latitude\":40.6757,\"longitude\":14.7726},{\"latitude\":40.7731,\"longitude\":14.7893}]"
                + "}]}";

        ApiDtos.TransitBootstrapDto dto = gson.fromJson(json, ApiDtos.TransitBootstrapDto.class);
        Map<String, BusStop> stops = new LinkedHashMap<>();
        for (ApiDtos.BusStopDto s : dto.stops) {
            BusStop stop = TransitDtoMapper.toStop(s);
            assertNotNull(stop);
            stops.put(stop.getId(), stop);
        }

        BusLine line = TransitDtoMapper.toLine(dto.lines.get(0), stops);
        assertNotNull(line);
        assertEquals("17A", line.getId());
        assertEquals(2, line.getStops().size());
        assertTrue(line.hasExplicitStopOffsets());
        assertEquals(25, line.getStopOffsetMinutes(1));
    }

    @Test
    public void mapsTripWithLiveCrowdingAndEnums() {
        String json = "{"
                + "\"id\":\"17A-0700\",\"lineId\":\"17A\",\"departureMinute\":420,"
                + "\"serviceDays\":\"WEEKDAYS\",\"status\":\"DELAYED\","
                + "\"delayMinutes\":8,\"cancellationReason\":\"\",\"liveCrowdingLevel\":\"HIGH\""
                + "}";

        ApiDtos.ScheduledTripDto dto = gson.fromJson(json, ApiDtos.ScheduledTripDto.class);
        ScheduledTrip trip = TransitDtoMapper.toTrip(dto);

        assertNotNull(trip);
        assertEquals("17A-0700", trip.getId());
        assertEquals(ServiceDays.WEEKDAYS, trip.getServiceDays());
        assertEquals(TripStatus.DELAYED, trip.getStatus());
        assertEquals(8, trip.getDelayMinutes());
        assertEquals(CrowdingLevel.HIGH, trip.getLiveCrowdingLevel());
    }

    @Test
    public void mapsVehicleAlertCrowdingAndTripEvent() {
        ApiDtos.VehiclePositionDto vDto = gson.fromJson(
                "{\"tripId\":\"17A-0700\",\"lineId\":\"17A\",\"latitude\":40.75,\"longitude\":14.78,\"bearing\":120,\"timestampMillis\":1000}",
                ApiDtos.VehiclePositionDto.class);
        VehiclePosition vehicle = TransitDtoMapper.toVehicle(vDto);
        assertNotNull(vehicle);
        assertEquals(120f, vehicle.getBearing(), 0.01f);

        ApiDtos.ServiceAlertDto aDto = gson.fromJson(
                "{\"id\":\"a1\",\"lineId\":\"17A\",\"tripId\":\"17A-0700\",\"message\":\"Traffico\",\"delayMinutes\":5,\"createdAtMillis\":2000}",
                ApiDtos.ServiceAlertDto.class);
        ServiceAlert alert = TransitDtoMapper.toAlert(aDto);
        assertNotNull(alert);
        assertEquals(5, alert.getDelayMinutes());

        ApiDtos.CrowdingReportDto rDto = gson.fromJson(
                "{\"id\":\"r1\",\"tripId\":\"17A-0700\",\"lineId\":\"17A\",\"minuteOfDay\":420,\"level\":\"MEDIUM\",\"note\":\"Pieno\"}",
                ApiDtos.CrowdingReportDto.class);
        CrowdingReport report = TransitDtoMapper.toCrowdingReport(rDto);
        assertNotNull(report);
        assertEquals(CrowdingLevel.MEDIUM, report.getLevel());

        ScheduledTrip trip = new ScheduledTrip("17A-0700", "17A", 420);
        BusStop s1 = new BusStop("S1", "A", new com.example.tuttiabordo.model.GeoPoint(40.6, 14.7));
        BusStop s2 = new BusStop("S2", "B", new com.example.tuttiabordo.model.GeoPoint(40.7, 14.8));
        BusLine line = new BusLine("17A", "17", "A->B", "#000000", 30.0,
                java.util.Arrays.asList(s1, s2),
                java.util.Arrays.asList(s1.getPosition(), s2.getPosition()));

        ApiDtos.TripEventDto eDto = gson.fromJson(
                "{\"type\":\"STARTED\",\"tripId\":\"17A-0700\",\"lineId\":\"17A\",\"message\":\"Avviata\",\"delayMinutes\":0,\"emittedAtMillis\":3000}",
                ApiDtos.TripEventDto.class);
        TripEvent event = TransitDtoMapper.toTripEvent(
                eDto,
                Collections.singletonMap(trip.getId(), trip),
                Collections.singletonMap(line.getId(), line));
        assertNotNull(event);
        assertEquals(TripEvent.Type.STARTED, event.getType());
    }

    @Test
    public void returnsNullForInvalidPayloads() {
        ApiDtos.VehiclePositionDto badVehicle = gson.fromJson(
                "{\"tripId\":\"17A-0700\",\"lineId\":\"17A\",\"latitude\":999,\"longitude\":14.78,\"bearing\":0,\"timestampMillis\":1}",
                ApiDtos.VehiclePositionDto.class);
        assertNull(TransitDtoMapper.toVehicle(badVehicle));

        ApiDtos.CrowdingReportDto badReport = gson.fromJson(
                "{\"id\":\"r1\",\"tripId\":\"t1\",\"lineId\":\"17A\",\"minuteOfDay\":420,\"level\":\"UNKNOWN\",\"note\":\"\"}",
                ApiDtos.CrowdingReportDto.class);
        assertNull(TransitDtoMapper.toCrowdingReport(badReport));
    }
}
