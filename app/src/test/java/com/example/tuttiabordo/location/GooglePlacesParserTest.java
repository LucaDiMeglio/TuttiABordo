package com.example.tuttiabordo.location;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.tuttiabordo.model.AddressSuggestion;

import org.junit.Test;

import java.util.List;

/**
 * Unit test per il parsing delle risposte JSON di Google Places API (New)
 * ({@code places:autocomplete} e {@code places/{placeId}}) e del fallback Photon,
 * inclusi casi malformati o vuoti senza crash.
 */
public class GooglePlacesParserTest {

    @Test
    public void parseAutocompleteResponse_validGooglePlacesNewJson_extractsSuggestions() {
        String json = "{\n"
                + "  \"suggestions\": [\n"
                + "    {\n"
                + "      \"placePrediction\": {\n"
                + "        \"placeId\": \"ChIJ_ViaIsolella1bFisciano\",\n"
                + "        \"text\": { \"text\": \"Via Isolella, 1/b, 84084 Fisciano SA, Italia\" },\n"
                + "        \"structuredFormat\": {\n"
                + "          \"mainText\": { \"text\": \"Via Isolella, 1/b\" },\n"
                + "          \"secondaryText\": { \"text\": \"84084 Fisciano SA, Italia\" }\n"
                + "        }\n"
                + "      }\n"
                + "    },\n"
                + "    {\n"
                + "      \"placePrediction\": {\n"
                + "        \"placeId\": \"ChIJ_CorsoGaribaldiSalerno\",\n"
                + "        \"structuredFormat\": {\n"
                + "          \"mainText\": { \"text\": \"Corso Giuseppe Garibaldi\" },\n"
                + "          \"secondaryText\": { \"text\": \"Salerno SA, Italia\" }\n"
                + "        }\n"
                + "      }\n"
                + "    }\n"
                + "  ]\n"
                + "}";

        List<AddressSuggestion> results = GooglePlacesParser.parseAutocompleteResponse(json);
        assertEquals(2, results.size());

        AddressSuggestion first = results.get(0);
        assertEquals("ChIJ_ViaIsolella1bFisciano", first.getPlaceId());
        assertEquals("Via Isolella, 1/b, 84084 Fisciano SA, Italia", first.getLabel());
        assertEquals("84084 Fisciano SA, Italia", first.getShortAddress());
        assertFalse(first.isCoordinatesResolved());
        assertFalse(first.isLocalStop());

        AddressSuggestion second = results.get(1);
        assertEquals("ChIJ_CorsoGaribaldiSalerno", second.getPlaceId());
        assertEquals("Corso Giuseppe Garibaldi, Salerno SA, Italia", second.getLabel());
        assertFalse(second.isCoordinatesResolved());
    }

    @Test
    public void parsePlaceDetailsResponse_validEssentialsJson_resolvesCoordinatesAndAddress() {
        AddressSuggestion pending = AddressSuggestion.pendingPlace(
                "ChIJ_ViaIsolella1bFisciano",
                "Via Isolella, 1/b, Fisciano",
                "Fisciano SA");

        String detailsJson = "{\n"
                + "  \"id\": \"ChIJ_ViaIsolella1bFisciano\",\n"
                + "  \"formattedAddress\": \"Via Isolella, 1/b, 84084 Fisciano SA, Italia\",\n"
                + "  \"location\": {\n"
                + "    \"latitude\": 40.768512,\n"
                + "    \"longitude\": 14.789534\n"
                + "  }\n"
                + "}";

        AddressSuggestion resolved = GooglePlacesParser.parsePlaceDetailsResponse(detailsJson, pending);
        assertNotNull(resolved);
        assertTrue(resolved.isCoordinatesResolved());
        assertEquals("Via Isolella, 1/b, 84084 Fisciano SA, Italia", resolved.getLabel());
        assertEquals(40.768512, resolved.getPosition().getLatitude(), 1e-6);
        assertEquals(14.789534, resolved.getPosition().getLongitude(), 1e-6);
    }

    @Test
    public void parsePhotonResponse_validGeoJson_resolvesCoordinatesInLatLonOrder() {
        String photonJson = "{\n"
                + "  \"type\": \"FeatureCollection\",\n"
                + "  \"features\": [\n"
                + "    {\n"
                + "      \"type\": \"Feature\",\n"
                + "      \"geometry\": { \"type\": \"Point\", \"coordinates\": [14.7895, 40.7685] },\n"
                + "      \"properties\": {\n"
                + "        \"street\": \"Via Isolella\",\n"
                + "        \"housenumber\": \"1/b\",\n"
                + "        \"city\": \"Fisciano\"\n"
                + "      }\n"
                + "    }\n"
                + "  ]\n"
                + "}";

        List<AddressSuggestion> results = GooglePlacesParser.parsePhotonResponse(photonJson);
        assertEquals(1, results.size());
        AddressSuggestion item = results.get(0);
        assertTrue(item.isCoordinatesResolved());
        assertEquals("Via Isolella, 1/b, Fisciano", item.getLabel());
        assertEquals(40.7685, item.getPosition().getLatitude(), 1e-6);
        assertEquals(14.7895, item.getPosition().getLongitude(), 1e-6);
    }

    @Test
    public void parseAutocompleteResponse_emptyOrMalformedJson_returnsEmptyWithoutCrash() {
        assertTrue(GooglePlacesParser.parseAutocompleteResponse(null).isEmpty());
        assertTrue(GooglePlacesParser.parseAutocompleteResponse("").isEmpty());
        assertTrue(GooglePlacesParser.parseAutocompleteResponse("   ").isEmpty());
        assertTrue(GooglePlacesParser.parseAutocompleteResponse("{}").isEmpty());
        assertTrue(GooglePlacesParser.parseAutocompleteResponse("{\"suggestions\": []}").isEmpty());
        assertTrue(GooglePlacesParser.parseAutocompleteResponse("{invalid json").isEmpty());
        assertTrue(GooglePlacesParser.parseAutocompleteResponse("[1, 2, 3]").isEmpty());
        assertTrue(GooglePlacesParser.parseAutocompleteResponse(
                "{\"suggestions\": [{\"placePrediction\": {\"text\": {\"text\": \"Senza ID\"}}}]}").isEmpty());
    }

    @Test
    public void parsePlaceDetailsResponse_emptyOrMissingLocation_returnsNullWithoutCrash() {
        AddressSuggestion pending = AddressSuggestion.pendingPlace("id-1", "Via Roma, Salerno", "");

        assertNull(GooglePlacesParser.parsePlaceDetailsResponse(null, pending));
        assertNull(GooglePlacesParser.parsePlaceDetailsResponse("", pending));
        assertNull(GooglePlacesParser.parsePlaceDetailsResponse("{}", pending));
        assertNull(GooglePlacesParser.parsePlaceDetailsResponse("{malformed", pending));
        assertNull(GooglePlacesParser.parsePlaceDetailsResponse(
                "{\"id\":\"id-1\",\"formattedAddress\":\"Via Roma\"}", pending));
        assertNull(GooglePlacesParser.parsePlaceDetailsResponse(
                "{\"location\":{\"latitude\":999.0,\"longitude\":14.7}}", pending));
    }

    @Test
    public void parsePhotonResponse_emptyOrMalformedJson_returnsEmptyWithoutCrash() {
        assertTrue(GooglePlacesParser.parsePhotonResponse(null).isEmpty());
        assertTrue(GooglePlacesParser.parsePhotonResponse("").isEmpty());
        assertTrue(GooglePlacesParser.parsePhotonResponse("{broken").isEmpty());
        assertTrue(GooglePlacesParser.parsePhotonResponse("{\"features\": [{}]}").isEmpty());
    }
}
