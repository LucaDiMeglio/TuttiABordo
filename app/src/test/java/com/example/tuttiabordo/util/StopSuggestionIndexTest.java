package com.example.tuttiabordo.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.GeoPoint;

import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/**
 * Unit test per {@link StopSuggestionIndex}: estrazione comuni/fermate, normalizzazione
 * di accenti/punteggiatura e ranking prefisso completo → prefisso parola → sottostringa.
 */
public class StopSuggestionIndexTest {

    private List<BusStop> sampleStops;

    @Before
    public void setUp() {
        sampleStops = Arrays.asList(
                new BusStop("SA_FS", "Salerno - Stazione FS", new GeoPoint(40.675, 14.772)),
                new BusStop("SA_CONC", "Salerno - P.zza della Concordia", new GeoPoint(40.675, 14.769)),
                new BusStop("UNISA_FIS", "Campus Fisciano - Terminal Bus", new GeoPoint(40.773, 14.791)),
                new BusStop("NOC_INF", "Nocera Inferiore - P.zza Diaz", new GeoPoint(40.744, 14.642)),
                new BusStop("FIS_CTR", "Fisciano - Centro", new GeoPoint(40.774, 14.799)),
                new BusStop("CAVA_ST", "Cava de' Tirreni - Stazione", new GeoPoint(40.701, 14.706))
        );
    }

    @Test
    public void suggest_withMunicipalities_prioritizesMunicipalityBeforeStopsOnPrefix() {
        StopSuggestionIndex index = StopSuggestionIndex.fromStops(sampleStops, true, " (Comune)");

        List<StopSuggestionIndex.Entry> results = index.suggest("sal");
        assertEquals(3, results.size());
        assertEquals(StopSuggestionIndex.Entry.Kind.MUNICIPALITY, results.get(0).getKind());
        assertEquals("Salerno", results.get(0).getQueryText());
        assertEquals("Salerno (Comune)", results.get(0).getDisplayText());
        assertEquals(StopSuggestionIndex.Entry.Kind.STOP, results.get(1).getKind());
        assertEquals(StopSuggestionIndex.Entry.Kind.STOP, results.get(2).getKind());
    }

    @Test
    public void suggest_withoutMunicipalities_returnsOnlyStops() {
        StopSuggestionIndex index = StopSuggestionIndex.fromStops(sampleStops, false, null);

        List<StopSuggestionIndex.Entry> results = index.suggest("salerno");
        assertEquals(2, results.size());
        for (StopSuggestionIndex.Entry entry : results) {
            assertEquals(StopSuggestionIndex.Entry.Kind.STOP, entry.getKind());
        }
    }

    @Test
    public void suggest_excludesCampusPrefixFromMunicipalities() {
        assertNull(StopSuggestionIndex.extractMunicipality("Campus Fisciano - Terminal Bus"));
        assertEquals("Salerno", StopSuggestionIndex.extractMunicipality("Salerno - Stazione FS"));
        assertEquals("Cava de' Tirreni",
                StopSuggestionIndex.extractMunicipality("Cava de' Tirreni - Stazione"));
    }

    @Test
    public void suggest_handlesPunctuationAndAccentsAndWordPrefixRanking() {
        StopSuggestionIndex index = StopSuggestionIndex.fromStops(sampleStops, true, " (Comune)");

        // Ricerca su parola interna ("concordia") trova la fermata esatta
        List<StopSuggestionIndex.Entry> concordia = index.suggest("concòrdia");
        assertEquals(1, concordia.size());
        assertEquals("Salerno - P.zza della Concordia", concordia.get(0).getQueryText());

        // "fisc" matcha prima il comune Fisciano e "Fisciano - Centro" (prefisso completo),
        // poi "Campus Fisciano - Terminal Bus" (prefisso di parola interna)
        List<StopSuggestionIndex.Entry> fisc = index.suggest("fisc");
        assertEquals(3, fisc.size());
        assertEquals("Fisciano", fisc.get(0).getQueryText());
        assertEquals("Fisciano - Centro", fisc.get(1).getQueryText());
        assertEquals("Campus Fisciano - Terminal Bus", fisc.get(2).getQueryText());

        // Apostrofi e punteggiatura ignorati
        List<StopSuggestionIndex.Entry> cava = index.suggest("cava de tirreni");
        assertEquals(2, cava.size());
        assertEquals("Cava de' Tirreni", cava.get(0).getQueryText());
    }

    @Test
    public void matchesNormalized_matchesMultiTokenQueriesAccentsAndPunctuation() {
        assertTrue(StopSuggestionIndex.matchesNormalized(
                "Salerno - P.zza della Concordia", "p zza concordia"));
        assertTrue(StopSuggestionIndex.matchesNormalized(
                "Cava de' Tirreni - Stazione", "cava stazione"));
        assertFalse(StopSuggestionIndex.matchesNormalized(
                "Salerno - Stazione FS", "nocera"));
    }
}
