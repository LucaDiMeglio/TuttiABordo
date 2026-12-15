package com.example.tuttiabordo.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/**
 * Unit test su invarianti, copie difensive e valori limite dei modelli di dominio
 * ({@link BusLine}, {@link ServiceAlert}, {@link GeoPoint}, {@link SavedPlace}).
 */
public class ModelPreconditionsTest {

    private static final BusStop S1 = new BusStop("S1", "Salerno", new GeoPoint(40.675, 14.772));
    private static final BusStop S2 = new BusStop("S2", "Fisciano", new GeoPoint(40.771, 14.791));
    private static final List<BusStop> STOPS = Arrays.asList(S1, S2);
    private static final List<GeoPoint> PATH = Arrays.asList(S1.getPosition(), S2.getPosition());

    @Test
    public void busLine_withPath_preservesExplicitStopOffsets() {
        BusLine original = new BusLine("17A", "17", "Salerno -> Fisciano", "#0D47A1",
                32.0, STOPS, Arrays.asList(0, 28), PATH);
        List<GeoPoint> newPath = Arrays.asList(
                S1.getPosition(), new GeoPoint(40.720, 14.780), S2.getPosition());

        BusLine updated = original.withPath(newPath);
        assertTrue(updated.hasExplicitStopOffsets());
        assertEquals(28, updated.getStopOffsetMinutes(1));
        assertEquals(3, updated.getPath().size());
    }

    @Test(expected = IllegalArgumentException.class)
    public void busLine_nonZeroFirstOffset_throws() {
        new BusLine("17A", "17", "Dir", "#0D47A1", 30.0, STOPS, Arrays.asList(2, 28), PATH);
    }

    @Test(expected = IllegalArgumentException.class)
    public void busLine_decreasingOffsets_throws() {
        new BusLine("17A", "17", "Dir", "#0D47A1", 30.0, STOPS, Arrays.asList(0, -1), PATH);
    }

    @Test(expected = IllegalArgumentException.class)
    public void busLine_mismatchedOffsetsSize_throws() {
        new BusLine("17A", "17", "Dir", "#0D47A1", 30.0, STOPS, Arrays.asList(0, 10, 20), PATH);
    }

    @Test
    public void serviceAlert_isActiveAt_respectsExactValidityBoundaries() {
        long created = 1_700_000_000_000L;
        ServiceAlert alert = new ServiceAlert("a1", "17A", "t1", "Traffico", 10, created);

        assertFalse(alert.isActiveAt(created - 1));
        assertTrue(alert.isActiveAt(created));
        assertTrue(alert.isActiveAt(created + ServiceAlert.VALIDITY_MILLIS - 1));
        assertFalse(alert.isActiveAt(created + ServiceAlert.VALIDITY_MILLIS));
    }

    @Test(expected = IllegalArgumentException.class)
    public void serviceAlert_negativeDelay_throws() {
        new ServiceAlert("a1", "17A", "Ritardo", -1, 1000L);
    }

    @Test(expected = IllegalArgumentException.class)
    public void geoPoint_outOfRangeLatitude_throws() {
        new GeoPoint(91.0, 14.7);
    }

    @Test(expected = IllegalArgumentException.class)
    public void geoPoint_outOfRangeLongitude_throws() {
        new GeoPoint(40.7, -181.0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void savedPlace_blankAddress_throws() {
        new SavedPlace(SavedPlace.Type.HOME, "Casa", "   ", S1.getPosition());
    }
}
