package com.example.tuttiabordo.location;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import com.example.tuttiabordo.model.GeoPoint;

import org.junit.Test;

import java.util.List;

/**
 * Unit test per il parsing GeoJSON OSRM di {@link RoadRouteResolver#parseGeoJsonCoordinates(String)}.
 */
public class RoadRouteResolverParserTest {

    @Test
    public void parseGeoJsonCoordinates_convertsLonLatOrderToGeoPoints() {
        String osrmJson = "{"
                + "\"code\":\"Ok\","
                + "\"routes\":[{\"geometry\":{\"type\":\"LineString\",\"coordinates\":["
                + "[14.7726,40.6757],[14.7850,40.7200],[14.7912,40.7711]"
                + "]}}]}";

        List<GeoPoint> points = RoadRouteResolver.parseGeoJsonCoordinates(osrmJson);
        assertNotNull(points);
        assertEquals(3, points.size());
        assertEquals(40.6757, points.get(0).getLatitude(), 1e-6);
        assertEquals(14.7726, points.get(0).getLongitude(), 1e-6);
        assertEquals(40.7711, points.get(2).getLatitude(), 1e-6);
        assertEquals(14.7912, points.get(2).getLongitude(), 1e-6);
    }

    @Test
    public void parseGeoJsonCoordinates_nonOkCode_returnsNull() {
        String errorJson = "{\"code\":\"NoRoute\",\"routes\":[]}";
        assertNull(RoadRouteResolver.parseGeoJsonCoordinates(errorJson));
    }

    @Test
    public void parseGeoJsonCoordinates_lessThanTwoPoints_returnsNull() {
        String singlePointJson = "{\"code\":\"Ok\",\"routes\":[{\"geometry\":{\"coordinates\":[[14.77,40.67]]}}]}";
        assertNull(RoadRouteResolver.parseGeoJsonCoordinates(singlePointJson));
    }

    @Test
    public void parseGeoJsonCoordinates_malformedOrBlank_returnsNull() {
        assertNull(RoadRouteResolver.parseGeoJsonCoordinates(null));
        assertNull(RoadRouteResolver.parseGeoJsonCoordinates("   "));
        assertNull(RoadRouteResolver.parseGeoJsonCoordinates("{not-valid-json"));
    }
}
