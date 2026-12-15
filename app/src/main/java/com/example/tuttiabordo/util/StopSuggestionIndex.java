package com.example.tuttiabordo.util;

import com.example.tuttiabordo.model.BusStop;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Indice locale immutabile in memoria (Java puro) per l'autocompletamento istantaneo di fermate
 * e comuni salvati nella rete universitaria.
 * <p>
 * Tutte le voci vengono normalizzate (minuscole, vocali accentate italiane, punteggiatura),
 * tokenizzate e ordinate alfabeticamente una sola volta alla costruzione; ogni ricerca
 * {@link #suggest(String)} esegue una singola scansione lineare O(N) senza regex né ordinamenti.
 */
public final class StopSuggestionIndex {

    private static final String[] EMPTY_TOKENS = new String[0];
    private static final int RANK_NONE = -1;
    private static final int RANK_FULL_PREFIX = 0;
    private static final int RANK_TOKEN_PREFIX = 1;
    private static final int RANK_SUBSTRING = 2;

    /** Singolo suggerimento restituito dall'indice (fermata o comune). */
    public static final class Entry {

        public enum Kind {
            MUNICIPALITY,
            STOP
        }

        private final String displayText;
        private final String queryText;
        private final Kind kind;

        Entry(String displayText, String queryText, Kind kind) {
            this.displayText = displayText;
            this.queryText = queryText;
            this.kind = kind;
        }

        /** Testo mostrato nella tendina dei suggerimenti (es. "Salerno (Comune)"). */
        public String getDisplayText() {
            return displayText;
        }

        /** Testo pulito inserito nel campo di ricerca al tap (es. "Salerno"). */
        public String getQueryText() {
            return queryText;
        }

        public Kind getKind() {
            return kind;
        }

        @Override
        public String toString() {
            return displayText;
        }
    }

    private static final class IndexedEntry {
        final Entry entry;
        final String normalized;
        final String[] tokens;

        IndexedEntry(Entry entry, String normalized, String[] tokens) {
            this.entry = entry;
            this.normalized = normalized;
            this.tokens = tokens;
        }

        int matchRank(String normalizedQuery, String[] queryTokens) {
            if (queryTokens.length == 0) {
                return RANK_NONE;
            }
            if (normalized.startsWith(normalizedQuery)) {
                return RANK_FULL_PREFIX;
            }
            boolean allTokenPrefixes = true;
            for (String qToken : queryTokens) {
                if (!anyTokenStartsWith(qToken)) {
                    allTokenPrefixes = false;
                    break;
                }
            }
            if (allTokenPrefixes) {
                return RANK_TOKEN_PREFIX;
            }
            for (String qToken : queryTokens) {
                if (!normalized.contains(qToken)) {
                    return RANK_NONE;
                }
            }
            return RANK_SUBSTRING;
        }

        private boolean anyTokenStartsWith(String prefix) {
            for (String token : tokens) {
                if (token.startsWith(prefix)) {
                    return true;
                }
            }
            return false;
        }
    }

    public static final StopSuggestionIndex EMPTY =
            new StopSuggestionIndex(Collections.emptyList());

    private final List<IndexedEntry> entries;

    private StopSuggestionIndex(List<IndexedEntry> entries) {
        this.entries = Collections.unmodifiableList(entries);
    }

    /**
     * Costruisce un indice a partire dalle fermate note.
     *
     * @param stops                 fermate della rete (può essere null o vuoto)
     * @param includeMunicipalities se {@code true}, estrae e indicizza anche i comuni distinti
     * @param municipalitySuffix    suffisso opzionale mostrato accanto al comune nella tendina
     *                              (es. {@code " (Comune)"}); se nullo/vuoto mostra solo il nome
     * @return indice pronto per ricerche istantanee thread-safe
     */
    public static StopSuggestionIndex fromStops(
            List<BusStop> stops,
            boolean includeMunicipalities,
            String municipalitySuffix
    ) {
        if (stops == null || stops.isEmpty()) {
            return EMPTY;
        }
        String suffix = municipalitySuffix == null ? "" : municipalitySuffix;
        List<IndexedEntry> municipalities = new ArrayList<>();
        List<IndexedEntry> stopEntries = new ArrayList<>();
        Set<String> seenMunicipalities = new HashSet<>();
        Set<String> seenStops = new HashSet<>();

        for (BusStop stop : stops) {
            if (stop == null || stop.getName() == null) {
                continue;
            }
            String stopName = stop.getName().trim();
            if (stopName.isEmpty()) {
                continue;
            }
            String normStop = normalize(stopName);
            if (!normStop.isEmpty() && seenStops.add(normStop)) {
                stopEntries.add(new IndexedEntry(
                        new Entry(stopName, stopName, Entry.Kind.STOP),
                        normStop,
                        splitTokens(normStop)));
            }
            if (includeMunicipalities) {
                String municipality = extractMunicipality(stopName);
                if (municipality != null) {
                    String normMuni = normalize(municipality);
                    if (!normMuni.isEmpty() && seenMunicipalities.add(normMuni)) {
                        municipalities.add(new IndexedEntry(
                                new Entry(municipality + suffix, municipality, Entry.Kind.MUNICIPALITY),
                                normMuni,
                                splitTokens(normMuni)));
                    }
                }
            }
        }

        Comparator<IndexedEntry> alphabetical =
                Comparator.comparing(e -> e.entry.getQueryText(), String.CASE_INSENSITIVE_ORDER);
        municipalities.sort(alphabetical);
        stopEntries.sort(alphabetical);

        // I comuni vengono scansionati prima delle fermate così a parità di rank compaiono in testa.
        List<IndexedEntry> combined = new ArrayList<>(municipalities.size() + stopEntries.size());
        combined.addAll(municipalities);
        combined.addAll(stopEntries);
        return new StopSuggestionIndex(combined);
    }

    /**
     * Restituisce i suggerimenti ordinati per rilevanza (prefisso completo → prefisso parola →
     * sottostringa) in una singola scansione lineare O(N).
     */
    public List<Entry> suggest(String query) {
        String normalizedQuery = normalize(query);
        String[] queryTokens = splitTokens(normalizedQuery);
        if (queryTokens.length == 0 || entries.isEmpty()) {
            return Collections.emptyList();
        }

        List<Entry> fullPrefix = new ArrayList<>();
        List<Entry> tokenPrefix = new ArrayList<>();
        List<Entry> substring = new ArrayList<>();

        for (IndexedEntry item : entries) {
            int rank = item.matchRank(normalizedQuery, queryTokens);
            if (rank == RANK_FULL_PREFIX) {
                fullPrefix.add(item.entry);
            } else if (rank == RANK_TOKEN_PREFIX) {
                tokenPrefix.add(item.entry);
            } else if (rank == RANK_SUBSTRING) {
                substring.add(item.entry);
            }
        }

        List<Entry> ordered = new ArrayList<>(
                fullPrefix.size() + tokenPrefix.size() + substring.size());
        ordered.addAll(fullPrefix);
        ordered.addAll(tokenPrefix);
        ordered.addAll(substring);
        return ordered;
    }

    /**
     * Verifica se un testo libero (nome fermata, linea o codice) soddisfa la query normalizzata
     * con la stessa tolleranza su maiuscole, accenti e punteggiatura usata dai suggerimenti.
     */
    public static boolean matchesNormalized(String candidate, String query) {
        String normQuery = normalize(query);
        if (normQuery.isEmpty()) {
            return true;
        }
        String normCandidate = normalize(candidate);
        if (normCandidate.isEmpty()) {
            return false;
        }
        if (normCandidate.contains(normQuery)) {
            return true;
        }
        for (String token : splitTokens(normQuery)) {
            if (!normCandidate.contains(token)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Estrae il nome del comune dalle fermate nel formato {@code "Comune - Località"},
     * escludendo prefissi non comunali come {@code "Campus ..."}.
     */
    static String extractMunicipality(String stopName) {
        int sep = stopName.indexOf(" - ");
        if (sep <= 0) {
            return null;
        }
        String prefix = stopName.substring(0, sep).trim();
        if (prefix.isEmpty() || prefix.regionMatches(true, 0, "Campus", 0, 6)) {
            return null;
        }
        return prefix;
    }

    /**
     * Normalizza in un singolo passaggio O(L) (senza regex) minuscole, vocali accentate italiane
     * e punteggiatura, collassando separatori multipli in un singolo spazio.
     */
    public static String normalize(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        boolean lastWasSpace = true;
        for (int i = 0; i < text.length(); i++) {
            char c = foldChar(Character.toLowerCase(text.charAt(i)));
            if (Character.isLetterOrDigit(c)) {
                sb.append(c);
                lastWasSpace = false;
            } else if (!lastWasSpace) {
                sb.append(' ');
                lastWasSpace = true;
            }
        }
        int len = sb.length();
        if (len > 0 && sb.charAt(len - 1) == ' ') {
            sb.setLength(len - 1);
        }
        return sb.toString();
    }

    private static char foldChar(char c) {
        switch (c) {
            case 'à':
            case 'á':
                return 'a';
            case 'è':
            case 'é':
                return 'e';
            case 'ì':
            case 'í':
                return 'i';
            case 'ò':
            case 'ó':
                return 'o';
            case 'ù':
            case 'ú':
                return 'u';
            default:
                return c;
        }
    }

    private static String[] splitTokens(String normalized) {
        if (normalized.isEmpty()) {
            return EMPTY_TOKENS;
        }
        return normalized.split(" ");
    }
}
