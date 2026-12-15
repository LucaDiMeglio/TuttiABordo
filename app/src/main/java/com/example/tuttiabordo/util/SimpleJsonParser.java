package com.example.tuttiabordo.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Parser JSON minimale conforme a RFC 8259 in 100% Java puro (zero dipendenze Android).
 * <p>
 * Consente il parsing deterministico delle risposte REST (es. Google Places API New e Photon)
 * e la loro verifica tramite unit test JUnit sulla JVM senza librerie esterne.
 */
public final class SimpleJsonParser {

    private final String src;
    private int pos;

    private SimpleJsonParser(String src) {
        this.src = src;
        this.pos = 0;
    }

    /**
     * Effettua il parsing di un documento JSON restituendo {@link Map}, {@link List},
     * {@link String}, {@link Double}, {@link Boolean} o {@code null}.
     * <p>
     * Precondizione: {@code json != null} e stringa JSON sintatticamente valida.
     * Postcondizione: restituisce la struttura ad albero corrispondente senza caratteri residui.
     *
     * @throws IllegalArgumentException se {@code json} è null, vuoto o malformato
     */
    public static Object parse(String json) {
        if (json == null || json.trim().isEmpty()) {
            throw new IllegalArgumentException("Contenuto JSON vuoto o null");
        }
        SimpleJsonParser parser = new SimpleJsonParser(json);
        Object value = parser.readValue();
        parser.skipWhitespace();
        if (parser.pos != parser.src.length()) {
            throw new IllegalArgumentException("Caratteri inattesi alla posizione " + parser.pos);
        }
        return value;
    }

    /**
     * Effettua il parsing di un oggetto JSON di primo livello.
     *
     * @throws IllegalArgumentException se il contenuto non è un oggetto JSON valido
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String json) {
        Object parsed = parse(json);
        if (!(parsed instanceof Map)) {
            throw new IllegalArgumentException("Atteso oggetto JSON di primo livello");
        }
        return (Map<String, Object>) parsed;
    }

    /** Codifica una stringa come letterale JSON quotato con escape dei caratteri speciali. */
    public static String quote(String text) {
        if (text == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder(text.length() + 4);
        sb.append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\b':
                    sb.append("\\b");
                    break;
                case '\f':
                    sb.append("\\f");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                    break;
            }
        }
        sb.append('"');
        return sb.toString();
    }

    private Object readValue() {
        skipWhitespace();
        if (pos >= src.length()) {
            throw new IllegalArgumentException("Fine inattesa del JSON");
        }
        char c = src.charAt(pos);
        if (c == '{') {
            return readObject();
        }
        if (c == '[') {
            return readArray();
        }
        if (c == '"') {
            return readString();
        }
        if (c == 't' && src.startsWith("true", pos)) {
            pos += 4;
            return Boolean.TRUE;
        }
        if (c == 'f' && src.startsWith("false", pos)) {
            pos += 5;
            return Boolean.FALSE;
        }
        if (c == 'n' && src.startsWith("null", pos)) {
            pos += 4;
            return null;
        }
        if (c == '-' || (c >= '0' && c <= '9')) {
            return readNumber();
        }
        throw new IllegalArgumentException("Token JSON non valido alla posizione " + pos);
    }

    private Map<String, Object> readObject() {
        pos++; // '{'
        Map<String, Object> map = new LinkedHashMap<>();
        skipWhitespace();
        if (pos < src.length() && src.charAt(pos) == '}') {
            pos++;
            return map;
        }
        while (true) {
            skipWhitespace();
            if (pos >= src.length() || src.charAt(pos) != '"') {
                throw new IllegalArgumentException("Attesa chiave stringa alla posizione " + pos);
            }
            String key = readString();
            skipWhitespace();
            if (pos >= src.length() || src.charAt(pos) != ':') {
                throw new IllegalArgumentException("Atteso ':' alla posizione " + pos);
            }
            pos++;
            Object value = readValue();
            map.put(key, value);
            skipWhitespace();
            if (pos >= src.length()) {
                throw new IllegalArgumentException("Oggetto JSON non terminato");
            }
            char next = src.charAt(pos++);
            if (next == '}') {
                return map;
            }
            if (next != ',') {
                throw new IllegalArgumentException("Atteso ',' o '}' alla posizione " + (pos - 1));
            }
        }
    }

    private List<Object> readArray() {
        pos++; // '['
        List<Object> list = new ArrayList<>();
        skipWhitespace();
        if (pos < src.length() && src.charAt(pos) == ']') {
            pos++;
            return list;
        }
        while (true) {
            list.add(readValue());
            skipWhitespace();
            if (pos >= src.length()) {
                throw new IllegalArgumentException("Array JSON non terminato");
            }
            char next = src.charAt(pos++);
            if (next == ']') {
                return list;
            }
            if (next != ',') {
                throw new IllegalArgumentException("Atteso ',' o ']' alla posizione " + (pos - 1));
            }
        }
    }

    private String readString() {
        pos++; // '"'
        StringBuilder sb = new StringBuilder();
        while (pos < src.length()) {
            char c = src.charAt(pos++);
            if (c == '"') {
                return sb.toString();
            }
            if (c == '\\') {
                if (pos >= src.length()) {
                    throw new IllegalArgumentException("Sequenza escape incompleta");
                }
                char esc = src.charAt(pos++);
                switch (esc) {
                    case '"':
                    case '\\':
                    case '/':
                        sb.append(esc);
                        break;
                    case 'b':
                        sb.append('\b');
                        break;
                    case 'f':
                        sb.append('\f');
                        break;
                    case 'n':
                        sb.append('\n');
                        break;
                    case 'r':
                        sb.append('\r');
                        break;
                    case 't':
                        sb.append('\t');
                        break;
                    case 'u':
                        if (pos + 4 > src.length()) {
                            throw new IllegalArgumentException("Sequenza unicode incompleta");
                        }
                        String hex = src.substring(pos, pos + 4);
                        try {
                            sb.append((char) Integer.parseInt(hex, 16));
                        } catch (NumberFormatException e) {
                            throw new IllegalArgumentException("Codice unicode non valido: " + hex);
                        }
                        pos += 4;
                        break;
                    default:
                        throw new IllegalArgumentException("Carattere escape non valido: \\" + esc);
                }
            } else {
                sb.append(c);
            }
        }
        throw new IllegalArgumentException("Stringa JSON non terminata");
    }

    private Double readNumber() {
        int start = pos;
        if (src.charAt(pos) == '-') {
            pos++;
        }
        while (pos < src.length() && isNumberChar(src.charAt(pos))) {
            pos++;
        }
        String token = src.substring(start, pos);
        try {
            return Double.parseDouble(token);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Numero JSON non valido: " + token);
        }
    }

    private static boolean isNumberChar(char c) {
        return (c >= '0' && c <= '9') || c == '.' || c == 'e' || c == 'E' || c == '+' || c == '-';
    }

    private void skipWhitespace() {
        while (pos < src.length()) {
            char c = src.charAt(pos);
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
                pos++;
            } else {
                break;
            }
        }
    }
}
