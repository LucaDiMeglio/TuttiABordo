package com.example.tuttiabordo.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.example.tuttiabordo.model.CrowdingLevel;
import com.example.tuttiabordo.model.CrowdingReport;

import org.junit.Test;

import java.util.Collections;
import java.util.List;

/**
 * Unit test per la logica centralizzata di presentazione dell'affollamento
 * ({@link CrowdingPresentation} e {@link CrowdingAggregator#resolvePresentation}).
 */
public class CrowdingPresentationTest {

    @Test
    public void resolve_noLiveAndNoHistorical_isHidden() {
        CrowdingPresentation fromNulls = CrowdingPresentation.resolve(null, null);
        assertEquals(CrowdingPresentation.Source.NONE, fromNulls.getSource());
        assertFalse(fromNulls.isVisible());
        assertFalse(fromNulls.isLive());
        assertEquals("", fromNulls.getLabel());

        CrowdingPresentation fromEmptyForecast = CrowdingPresentation.resolve(null, CrowdingForecast.noData(8));
        assertEquals(CrowdingPresentation.Source.NONE, fromEmptyForecast.getSource());
        assertFalse(fromEmptyForecast.isVisible());
        assertEquals("", fromEmptyForecast.getLabel());
    }

    @Test(expected = IllegalStateException.class)
    public void getLevel_whenNone_throwsIllegalState() {
        CrowdingPresentation.resolve(null, CrowdingForecast.noData(8)).getLevel();
    }

    @Test
    public void resolve_historicalOnly_returnsExactItalianLabelsWithoutSampleCount() {
        CrowdingAggregator aggregator = new CrowdingAggregator();

        CrowdingForecast lowHist = aggregator.forecast(
                List.of(new CrowdingReport("r1", "17A", 8 * 60, CrowdingLevel.LOW, "")), "17A", 8);
        CrowdingPresentation pLow = CrowdingPresentation.resolve(null, lowHist);
        assertEquals(CrowdingPresentation.Source.HISTORICAL, pLow.getSource());
        assertTrue(pLow.isVisible());
        assertFalse(pLow.isLive());
        assertEquals(CrowdingLevel.LOW, pLow.getLevel());
        assertEquals("Di solito poco affollato", pLow.getLabel());
        assertFalse(pLow.getLabel().toLowerCase().contains("campion"));

        CrowdingForecast medHist = aggregator.forecast(
                List.of(new CrowdingReport("r2", "17A", 9 * 60, CrowdingLevel.MEDIUM, "")), "17A", 9);
        CrowdingPresentation pMed = CrowdingPresentation.resolve(null, medHist);
        assertEquals(CrowdingLevel.MEDIUM, pMed.getLevel());
        assertEquals("Di solito mediamente affollato", pMed.getLabel());

        CrowdingForecast highHist = aggregator.forecast(
                List.of(new CrowdingReport("r3", "17A", 10 * 60, CrowdingLevel.HIGH, "")), "17A", 10);
        CrowdingPresentation pHigh = CrowdingPresentation.resolve(null, highHist);
        assertEquals(CrowdingLevel.HIGH, pHigh.getLevel());
        assertEquals("Di solito molto affollato", pHigh.getLabel());
    }

    @Test
    public void resolve_liveOnly_returnsExactItalianLiveLabels() {
        CrowdingPresentation low = CrowdingPresentation.resolve(CrowdingLevel.LOW, CrowdingForecast.noData(9));
        assertEquals(CrowdingPresentation.Source.LIVE, low.getSource());
        assertTrue(low.isVisible());
        assertTrue(low.isLive());
        assertEquals(CrowdingLevel.LOW, low.getLevel());
        assertEquals("Poco affollato", low.getLabel());

        CrowdingPresentation med = CrowdingPresentation.resolve(CrowdingLevel.MEDIUM, null);
        assertEquals(CrowdingLevel.MEDIUM, med.getLevel());
        assertEquals("Mediamente affollato", med.getLabel());

        CrowdingPresentation high = CrowdingPresentation.resolve(CrowdingLevel.HIGH, null);
        assertEquals(CrowdingLevel.HIGH, high.getLevel());
        assertEquals("Molto affollato", high.getLabel());
    }

    @Test
    public void resolve_liveOverridesHistorical() {
        CrowdingAggregator aggregator = new CrowdingAggregator();
        CrowdingForecast highHistorical = aggregator.forecast(
                Collections.singletonList(new CrowdingReport("r1", "17A", 8 * 60, CrowdingLevel.HIGH, "")),
                "17A", 8);

        CrowdingPresentation presentation = CrowdingAggregator.resolvePresentation(CrowdingLevel.LOW, highHistorical);
        assertEquals(CrowdingPresentation.Source.LIVE, presentation.getSource());
        assertTrue(presentation.isVisible());
        assertTrue(presentation.isLive());
        assertEquals(CrowdingLevel.LOW, presentation.getLevel());
        assertEquals("Poco affollato", presentation.getLabel());
    }

    @Test
    public void equalsAndHashCode_safeForEmptyLiveAndHistorical() {
        CrowdingPresentation emptyA = CrowdingPresentation.resolve(null, null);
        CrowdingPresentation emptyB = CrowdingPresentation.resolve(null, CrowdingForecast.noData(10));
        CrowdingPresentation liveLowA = CrowdingPresentation.resolve(CrowdingLevel.LOW, null);
        CrowdingPresentation liveLowB = CrowdingPresentation.resolve(CrowdingLevel.LOW, CrowdingForecast.noData(10));
        CrowdingPresentation liveHigh = CrowdingPresentation.resolve(CrowdingLevel.HIGH, null);

        assertEquals(emptyA, emptyB);
        assertEquals(emptyA.hashCode(), emptyB.hashCode());
        assertEquals(liveLowA, liveLowB);
        assertEquals(liveLowA.hashCode(), liveLowB.hashCode());
        assertNotEquals(emptyA, liveLowA);
        assertNotEquals(liveLowA, liveHigh);
    }
}
