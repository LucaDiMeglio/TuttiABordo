package com.example.tuttiabordo.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.example.tuttiabordo.data.source.UnisaDatasetFactory;
import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.GeoPoint;

import org.junit.Test;

import java.util.List;

/**
 * Unit test JUnit per {@link PolylineDecoder} e verifica di integrità dei tracciati stradali
 * reali di tutte le 8 linee UNISA (coordinate in Campania, aderenza a capolinea e SA_CONC a terra).
 */
public class PolylineDecoderTest {

    @Test
    public void decodeStandardGoogleSample() {
        // Esempio ufficiale Google Encoded Polyline Algorithm:
        // (38.5, -120.2), (40.7, -120.95), (43.252, -126.453)
        List<GeoPoint> points = PolylineDecoder.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@");
        assertEquals(3, points.size());
        assertEquals(38.5, points.get(0).getLatitude(), 1e-5);
        assertEquals(-120.2, points.get(0).getLongitude(), 1e-5);
        assertEquals(40.7, points.get(1).getLatitude(), 1e-5);
        assertEquals(-120.95, points.get(1).getLongitude(), 1e-5);
        assertEquals(43.252, points.get(2).getLatitude(), 1e-5);
        assertEquals(-126.453, points.get(2).getLongitude(), 1e-5);
    }

    @Test(expected = IllegalArgumentException.class)
    public void decodeRejectsEmptyString() {
        PolylineDecoder.decode("");
    }

    @Test(expected = IllegalArgumentException.class)
    public void decodeRejectsTruncatedPolyline() {
        PolylineDecoder.decode("_p~iF");
    }

    @Test
    public void allUnisaLinesHaveRealisticRoadPathsAndValidConcordiaStop() {
        List<BusLine> lines = UnisaDatasetFactory.createLines();
        assertEquals(8, lines.size());

        for (BusLine line : lines) {
            List<GeoPoint> path = line.getPath();
            assertTrue("Linea " + line.getId() + " deve avere >= 50 punti stradali, trovati " + path.size(),
                    path.size() >= 50);

            for (GeoPoint p : path) {
                assertTrue("Latitudine fuori area UNISA/Salerno su " + line.getId(),
                        p.getLatitude() > 40.60 && p.getLatitude() < 40.85);
                assertTrue("Longitudine fuori area UNISA/Salerno su " + line.getId(),
                        p.getLongitude() > 14.55 && p.getLongitude() < 14.90);
            }

            BusStop firstStop = line.getStops().get(0);
            BusStop lastStop = line.getStops().get(line.getStops().size() - 1);
            double startDist = GeoMath.distanceMeters(firstStop.getPosition(), path.get(0));
            double endDist = GeoMath.distanceMeters(lastStop.getPosition(), path.get(path.size() - 1));
            assertTrue("Inizio tracciato " + line.getId() + " troppo lontano dal capolinea: " + startDist + "m",
                    startDist < 150.0);
            assertTrue("Fine tracciato " + line.getId() + " troppo lontana dal capolinea: " + endDist + "m",
                    endDist < 150.0);

            if ("11A".equals(line.getId())) {
                assertEquals("SA_CONC", firstStop.getId());
                assertEquals(40.6738, firstStop.getPosition().getLatitude(), 1e-4);
                assertEquals(14.7705, firstStop.getPosition().getLongitude(), 1e-4);
            }
        }
    }
}
