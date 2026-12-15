package com.example.tuttiabordo.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.util.GeoMath;

import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.OptionalInt;

/**
 * Unit test Black-Box (classi di equivalenza, valori limite) e White-Box (branch principali)
 * per {@link EtaCalculator}.
 */
public class EtaCalculatorTest {

    private EtaCalculator calculator;
    private BusStop stopA;
    private BusStop stopB;
    private BusStop stopC;
    private BusStop externalStop;
    private BusLine line;

    @Before
    public void setUp() {
        calculator = new EtaCalculator();
        // Tre fermate allineate lungo un meridiano: ~1112 m tra A e B, ~1112 m tra B e C
        stopA = new BusStop("A", "Capolinea A", new GeoPoint(40.7000, 14.7700));
        stopB = new BusStop("B", "Fermata B", new GeoPoint(40.7100, 14.7700));
        stopC = new BusStop("C", "Capolinea C", new GeoPoint(40.7200, 14.7700));
        externalStop = new BusStop("X", "Fermata Esterna", new GeoPoint(40.8000, 14.8000));

        // Velocità 30 km/h = 500 m/min
        line = new BusLine("L1", "17", "A → C", "#E53935", 30.0,
                Arrays.asList(stopA, stopB, stopC),
                Arrays.asList(stopA.getPosition(), stopB.getPosition(), stopC.getPosition()));
    }

    // --- minutesFor: valori limite e classi di equivalenza ----------------------------------

    @Test
    public void minutesFor_zeroDistance_returnsZero() {
        assertEquals(0, calculator.minutesFor(0.0, 30.0));
    }

    @Test
    public void minutesFor_exactAndFractionalDistance_roundsUp() {
        // 30 km/h = 500 m/min
        assertEquals(2, calculator.minutesFor(1000.0, 30.0));
        assertEquals(3, calculator.minutesFor(1001.0, 30.0));
    }

    @Test
    public void walkingMinutes_usesStandardWalkingSpeed() {
        // 4.8 km/h = 80 m/min
        assertEquals(5, calculator.walkingMinutes(400.0));
        assertEquals(6, calculator.walkingMinutes(401.0));
    }

    @Test(expected = IllegalArgumentException.class)
    public void minutesFor_negativeDistance_throws() {
        calculator.minutesFor(-1.0, 30.0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void minutesFor_zeroSpeed_throws() {
        calculator.minutesFor(500.0, 0.0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void minutesFor_negativeSpeed_throws() {
        calculator.minutesFor(500.0, -10.0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void minutesFor_nanDistance_throws() {
        calculator.minutesFor(Double.NaN, 30.0);
    }

    // --- etaToStop & remainingMeters ---------------------------------------------------------

    @Test
    public void etaToStop_busApproachingStop_returnsExpectedMinutes() {
        OptionalInt eta = calculator.etaToStop(line, stopA.getPosition(), stopB);
        assertTrue(eta.isPresent());
        double expectedMeters = GeoMath.distanceMeters(stopA.getPosition(), stopB.getPosition());
        assertEquals(calculator.minutesFor(expectedMeters, 30.0), eta.getAsInt());
    }

    @Test
    public void etaToStop_busAtStopWithinTolerance_returnsZero() {
        // 20 m oltre la fermata B: ancora entro la tolleranza STOP_TOLERANCE_METERS (40 m)
        GeoPoint slightlyPastB = new GeoPoint(40.71018, 14.7700);
        OptionalInt eta = calculator.etaToStop(line, slightlyPastB, stopB);
        assertTrue(eta.isPresent());
        assertEquals(0, eta.getAsInt());
    }

    @Test
    public void etaToStop_busPastStopBeyondTolerance_returnsEmpty() {
        // Mezzo fermo a C: ha superato B di ~1112 m
        OptionalInt eta = calculator.etaToStop(line, stopC.getPosition(), stopB);
        assertFalse(eta.isPresent());
    }

    @Test(expected = IllegalArgumentException.class)
    public void etaToStop_unservedStop_throws() {
        calculator.etaToStop(line, stopA.getPosition(), externalStop);
    }

    @Test(expected = IllegalArgumentException.class)
    public void etaToStop_nullLine_throws() {
        calculator.etaToStop(null, stopA.getPosition(), stopB);
    }

    // --- scheduledOffsetMinutes & nextStopIndex ---------------------------------------------

    @Test
    public void scheduledOffsetMinutes_firstStopIsZeroAndLaterStopsIncrease() {
        int offsetA = calculator.scheduledOffsetMinutes(line, stopA);
        int offsetB = calculator.scheduledOffsetMinutes(line, stopB);
        int offsetC = calculator.scheduledOffsetMinutes(line, stopC);

        assertEquals(0, offsetA);
        assertTrue(offsetB > offsetA);
        assertTrue(offsetC > offsetB);
    }

    @Test(expected = IllegalArgumentException.class)
    public void scheduledOffsetMinutes_unservedStop_throws() {
        calculator.scheduledOffsetMinutes(line, externalStop);
    }

    @Test
    public void nextStopIndex_tracksProgressUntilTerminus() {
        // Al capolinea di partenza A la prossima fermata è B (indice 1)
        assertEquals(1, calculator.nextStopIndex(line, stopA.getPosition()));

        // A metà tra B e C la prossima fermata è C (indice 2)
        GeoPoint betweenBandC = new GeoPoint(40.7150, 14.7700);
        assertEquals(2, calculator.nextStopIndex(line, betweenBandC));

        // Al capolinea di arrivo C non ci sono altre fermate (-1)
        assertEquals(-1, calculator.nextStopIndex(line, stopC.getPosition()));
    }

    @Test(expected = IllegalArgumentException.class)
    public void nextStopIndex_nullPosition_throws() {
        calculator.nextStopIndex(line, null);
    }
}
