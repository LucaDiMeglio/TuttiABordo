package com.example.tuttiabordo.domain;

import com.example.tuttiabordo.model.CrowdingLevel;

import java.util.Objects;

/**
 * Singola fonte di verità in dominio per priorità e testo del badge di affollamento:
 * il dato LIVE impostato dall'autista prevale sempre sullo storico ("Di solito ... affollato");
 * in assenza di entrambi restituisce {@link Source#NONE} così la UI nasconde il badge.
 */
public final class CrowdingPresentation {

    public enum Source {
        NONE,
        HISTORICAL,
        LIVE
    }

    private static final CrowdingPresentation EMPTY = new CrowdingPresentation(Source.NONE, null, "");

    private final Source source;
    private final CrowdingLevel level;
    private final String label;

    private CrowdingPresentation(Source source, CrowdingLevel level, String label) {
        this.source = source;
        this.level = level;
        this.label = label;
    }

    /**
     * Risolve lo stato di affollamento combinando il valore live (prioritario) e la previsione
     * storica; entrambi i parametri sono opzionali.
     */
    public static CrowdingPresentation resolve(CrowdingLevel liveCrowding, CrowdingForecast historical) {
        if (liveCrowding != null) {
            return new CrowdingPresentation(Source.LIVE, liveCrowding, liveLabel(liveCrowding));
        }
        if (historical != null && historical.hasData()) {
            CrowdingLevel level = historical.getLevel();
            return new CrowdingPresentation(Source.HISTORICAL, level, historicalLabel(level));
        }
        return EMPTY;
    }

    /**
     * Restituisce l'etichetta live esatta per il livello indicato.
     *
     * @throws IllegalArgumentException se {@code level} è null
     */
    public static String liveLabel(CrowdingLevel level) {
        if (level == null) {
            throw new IllegalArgumentException("Livello di affollamento obbligatorio");
        }
        switch (level) {
            case LOW:
                return "Poco affollato";
            case MEDIUM:
                return "Mediamente affollato";
            case HIGH:
            default:
                return "Molto affollato";
        }
    }

    /**
     * Restituisce l'etichetta storica esatta per il livello indicato.
     *
     * @throws IllegalArgumentException se {@code level} è null
     */
    public static String historicalLabel(CrowdingLevel level) {
        if (level == null) {
            throw new IllegalArgumentException("Livello di affollamento obbligatorio");
        }
        switch (level) {
            case LOW:
                return "Di solito poco affollato";
            case MEDIUM:
                return "Di solito mediamente affollato";
            case HIGH:
            default:
                return "Di solito molto affollato";
        }
    }

    public Source getSource() {
        return source;
    }

    public boolean isVisible() {
        return source != Source.NONE;
    }

    public boolean isLive() {
        return source == Source.LIVE;
    }

    /**
     * @return livello semantico di affollamento
     * @throws IllegalStateException se {@link #isVisible()} è {@code false}
     */
    public CrowdingLevel getLevel() {
        if (level == null) {
            throw new IllegalStateException("Nessun dato di affollamento disponibile");
        }
        return level;
    }

    /** @return etichetta pronta per la UI, oppure stringa vuota se {@link #isVisible()} è {@code false} */
    public String getLabel() {
        return label;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof CrowdingPresentation)) {
            return false;
        }
        CrowdingPresentation that = (CrowdingPresentation) o;
        return source == that.source
                && level == that.level
                && Objects.equals(label, that.label);
    }

    @Override
    public int hashCode() {
        return Objects.hash(source, level, label);
    }
}
