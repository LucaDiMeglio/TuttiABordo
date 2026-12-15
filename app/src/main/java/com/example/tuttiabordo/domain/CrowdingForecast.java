package com.example.tuttiabordo.domain;

import com.example.tuttiabordo.model.CrowdingLevel;

/**
 * Previsione di affollamento per una linea in una fascia oraria, ottenuta aggregando i report storici.
 * Se non ci sono campioni la previsione è "senza dati" e il livello non è disponibile.
 */
public final class CrowdingForecast {

    private final int hourSlot;
    private final int sampleCount;
    private final double averageScore;
    private final CrowdingLevel level;

    CrowdingForecast(int hourSlot, int sampleCount, double averageScore, CrowdingLevel level) {
        this.hourSlot = hourSlot;
        this.sampleCount = sampleCount;
        this.averageScore = averageScore;
        this.level = level;
    }

    static CrowdingForecast noData(int hourSlot) {
        return new CrowdingForecast(hourSlot, 0, 0, null);
    }

    /** @return fascia oraria di riferimento (0..23, es. 8 = 08:00–08:59) */
    public int getHourSlot() {
        return hourSlot;
    }

    /** @return numero di report storici su cui si basa la previsione */
    public int getSampleCount() {
        return sampleCount;
    }

    /** @return punteggio medio in [1, 3], oppure 0 se non ci sono dati */
    public double getAverageScore() {
        return averageScore;
    }

    public boolean hasData() {
        return sampleCount > 0;
    }

    /**
     * @return livello di affollamento previsto
     * @throws IllegalStateException se non ci sono dati storici ({@link #hasData()} è false)
     */
    public CrowdingLevel getLevel() {
        if (level == null) {
            throw new IllegalStateException("Nessun dato storico per la fascia " + hourSlot);
        }
        return level;
    }
}
