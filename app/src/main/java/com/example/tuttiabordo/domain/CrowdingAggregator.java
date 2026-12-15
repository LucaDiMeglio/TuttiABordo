package com.example.tuttiabordo.domain;

import com.example.tuttiabordo.model.CrowdingLevel;
import com.example.tuttiabordo.model.CrowdingReport;

import java.util.List;

/**
 * Aggrega i report storici di affollamento per linea e fascia oraria di un'ora (0..23),
 * classificando la media dei punteggi (Basso=1, Medio=2, Alto=3) sui terzi uguali [1, 5/3),
 * [5/3, 7/3), [7/3, 3]. Classe Java pura, stateless e thread-safe.
 */
public final class CrowdingAggregator {

    private static final double LOW_UPPER_BOUND = 5.0 / 3.0;
    private static final double MEDIUM_UPPER_BOUND = 7.0 / 3.0;

    /**
     * @param minuteOfDay minuti dalla mezzanotte
     * @return fascia oraria (0..23) che contiene il minuto indicato
     * @throws IllegalArgumentException se il minuto è fuori da [0, 1439]
     */
    public static int hourSlotOf(int minuteOfDay) {
        if (minuteOfDay < 0 || minuteOfDay >= 24 * 60) {
            throw new IllegalArgumentException("Minuto del giorno non valido: " + minuteOfDay);
        }
        return minuteOfDay / 60;
    }

    /**
     * Converte un punteggio medio nel livello di affollamento corrispondente.
     *
     * @param averageScore punteggio medio in [1, 3]
     * @return livello discreto {@link CrowdingLevel}
     * @throws IllegalArgumentException se il punteggio è {@code NaN} o fuori da [1, 3]
     */
    public static CrowdingLevel classify(double averageScore) {
        if (Double.isNaN(averageScore) || averageScore < 1 || averageScore > 3) {
            throw new IllegalArgumentException("Punteggio medio fuori intervallo: " + averageScore);
        }
        if (averageScore < LOW_UPPER_BOUND) {
            return CrowdingLevel.LOW;
        }
        if (averageScore < MEDIUM_UPPER_BOUND) {
            return CrowdingLevel.MEDIUM;
        }
        return CrowdingLevel.HIGH;
    }

    /**
     * Calcola la previsione di affollamento per una linea nella fascia oraria indicata (0..23).
     * Se nessun report corrisponde, restituisce una previsione vuota ({@code hasData() == false}).
     *
     * @param reports  report storici disponibili (di qualsiasi linea)
     * @param lineId   linea di interesse
     * @param hourSlot fascia oraria (0..23)
     * @return previsione aggregata con numero di campioni e punteggio medio
     * @throws IllegalArgumentException se una precondizione è violata
     */
    public CrowdingForecast forecast(List<CrowdingReport> reports, String lineId, int hourSlot) {
        if (reports == null) {
            throw new IllegalArgumentException("La lista dei report non può essere null");
        }
        if (lineId == null || lineId.trim().isEmpty()) {
            throw new IllegalArgumentException("Id linea obbligatorio");
        }
        if (hourSlot < 0 || hourSlot > 23) {
            throw new IllegalArgumentException("Fascia oraria non valida: " + hourSlot);
        }
        int count = 0;
        int scoreSum = 0;
        for (CrowdingReport report : reports) {
            if (report == null) {
                throw new IllegalArgumentException("La lista contiene report null");
            }
            if (report.getLineId().equals(lineId) && hourSlotOf(report.getMinuteOfDay()) == hourSlot) {
                count++;
                scoreSum += report.getLevel().getScore();
            }
        }
        if (count == 0) {
            return CrowdingForecast.noData(hourSlot);
        }
        double average = (double) scoreSum / count;
        return new CrowdingForecast(hourSlot, count, average, classify(average));
    }

    /**
     * Risolve la presentazione pronta per la UI dando priorità al dato live dell'autista
     * rispetto alla previsione storica.
     * <p>
     * Precondizione: {@code liveCrowding} e {@code historical} possono essere {@code null}.
     * Postcondizione: restituisce un {@link CrowdingPresentation} non null con fonte e testo coerenti.
     *
     * @param liveCrowding livello live segnalato dall'autista (può essere {@code null})
     * @param historical   previsione storica della fascia oraria (può essere {@code null})
     * @return presentazione unificata pronta per la UI
     */
    public static CrowdingPresentation resolvePresentation(CrowdingLevel liveCrowding,
                                                           CrowdingForecast historical) {
        return CrowdingPresentation.resolve(liveCrowding, historical);
    }
}
