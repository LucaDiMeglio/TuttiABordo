package com.example.tuttiabordo.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;
import java.util.Map;

/**
 * Unit test per {@link SimpleJsonParser}: tipi RFC 8259, escape Unicode, numeri scientifici,
 * round-trip di {@code quote()} e gestione di input malformati/vuoti.
 */
public class SimpleJsonParserTest {

    @Test
    @SuppressWarnings("unchecked")
    public void parseObject_nestedStructuresAndTypes() {
        String json = "{\"name\":\"Campus UNISA\",\"count\":42,\"ratio\":-3.5e1,"
                + "\"active\":true,\"disabled\":false,\"empty\":null,"
                + "\"tags\":[\"17\",\"11\",{\"nested\":1}]}";

        Map<String, Object> root = SimpleJsonParser.parseObject(json);
        assertEquals("Campus UNISA", root.get("name"));
        assertEquals(42.0, ((Number) root.get("count")).doubleValue(), 1e-9);
        assertEquals(-35.0, ((Number) root.get("ratio")).doubleValue(), 1e-9);
        assertEquals(Boolean.TRUE, root.get("active"));
        assertEquals(Boolean.FALSE, root.get("disabled"));
        assertNull(root.get("empty"));

        List<Object> tags = (List<Object>) root.get("tags");
        assertEquals(3, tags.size());
        assertEquals("17", tags.get(0));
        Map<String, Object> nested = (Map<String, Object>) tags.get(2);
        assertEquals(1.0, ((Number) nested.get("nested")).doubleValue(), 1e-9);
    }

    @Test
    public void parse_handlesStandardAndUnicodeEscapes() {
        String json = "{\"msg\":\"Citt\\u00e0 \\\"Salerno\\\"\\nLinea\\t17\\\\A\"}";
        Map<String, Object> root = SimpleJsonParser.parseObject(json);
        assertEquals("Città \"Salerno\"\nLinea\t17\\A", root.get("msg"));
    }

    @Test
    public void quote_roundTripsSpecialCharacters() {
        String original = "Via \"Roma\" 10\nFisciano\t\\UNISA";
        String quoted = SimpleJsonParser.quote(original);
        Object parsed = SimpleJsonParser.parse(quoted);
        assertEquals(original, parsed);
        assertEquals("null", SimpleJsonParser.quote(null));
    }

    @Test(expected = IllegalArgumentException.class)
    public void parse_nullInput_throws() {
        SimpleJsonParser.parse(null);
    }

    @Test(expected = IllegalArgumentException.class)
    public void parse_blankInput_throws() {
        SimpleJsonParser.parse("   ");
    }

    @Test(expected = IllegalArgumentException.class)
    public void parse_trailingGarbage_throws() {
        SimpleJsonParser.parse("{\"a\":1} trailing");
    }

    @Test(expected = IllegalArgumentException.class)
    public void parse_unterminatedString_throws() {
        SimpleJsonParser.parse("{\"a\":\"unterminated}");
    }

    @Test(expected = IllegalArgumentException.class)
    public void parseObject_onArrayRoot_throws() {
        SimpleJsonParser.parseObject("[1, 2, 3]");
    }

    @Test
    public void parse_emptyContainers() {
        Map<String, Object> emptyObj = SimpleJsonParser.parseObject("{}");
        assertTrue(emptyObj.isEmpty());
        Object emptyArr = SimpleJsonParser.parse("[]");
        assertTrue(emptyArr instanceof List && ((List<?>) emptyArr).isEmpty());
    }
}
