package com.ahmed.izmiliwidget;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Minimal JSON parser/writer (no external deps; host-testable). */
public final class Json {
    private final String s; private int i;
    private Json(String s) { this.s = s; }

    public static Object parse(String text) {
        Json j = new Json(text == null ? "" : text);
        j.ws();
        Object v = j.value();
        j.ws();
        if (j.i != j.s.length()) throw new IllegalArgumentException("JSON: trailing data at " + j.i);
        return v;
    }

    private void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }
    private char peek() { if (i >= s.length()) throw new IllegalArgumentException("JSON: unexpected end"); return s.charAt(i); }

    private Object value() {
        ws();
        char c = peek();
        if (c == '{') return object();
        if (c == '[') return array();
        if (c == '"') return string();
        if (c == 't') { expect("true"); return Boolean.TRUE; }
        if (c == 'f') { expect("false"); return Boolean.FALSE; }
        if (c == 'n') { expect("null"); return null; }
        return number();
    }
    private void expect(String lit) {
        if (!s.startsWith(lit, i)) throw new IllegalArgumentException("JSON: expected " + lit);
        i += lit.length();
    }
    private Map<String, Object> object() {
        Map<String, Object> m = new LinkedHashMap<>();
        i++; ws();
        if (peek() == '}') { i++; return m; }
        while (true) {
            ws(); String k = string(); ws();
            if (peek() != ':') throw new IllegalArgumentException("JSON: expected ':'");
            i++; m.put(k, value()); ws();
            char c = peek(); i++;
            if (c == '}') return m;
            if (c != ',') throw new IllegalArgumentException("JSON: expected ','");
        }
    }
    private List<Object> array() {
        List<Object> l = new ArrayList<>();
        i++; ws();
        if (peek() == ']') { i++; return l; }
        while (true) {
            l.add(value()); ws();
            char c = peek(); i++;
            if (c == ']') return l;
            if (c != ',') throw new IllegalArgumentException("JSON: expected ','");
        }
    }
    private String string() {
        if (peek() != '"') throw new IllegalArgumentException("JSON: expected string");
        i++; StringBuilder b = new StringBuilder();
        while (i < s.length()) {
            char c = s.charAt(i++);
            if (c == '"') return b.toString();
            if (c == '\\') {
                if (i >= s.length()) break;
                char e = s.charAt(i++);
                switch (e) {
                    case 'n': b.append('\n'); break;
                    case 't': b.append('\t'); break;
                    case 'r': b.append('\r'); break;
                    case 'b': b.append('\b'); break;
                    case 'f': b.append('\f'); break;
                    case 'u': b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; break;
                    default: b.append(e);
                }
            } else b.append(c);
        }
        throw new IllegalArgumentException("JSON: unterminated string");
    }
    private Double number() {
        int start = i;
        while (i < s.length() && "-+0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
        if (start == i) throw new IllegalArgumentException("JSON: bad value at " + i);
        return Double.parseDouble(s.substring(start, i));
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> obj(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : new LinkedHashMap<>();
    }
    @SuppressWarnings("unchecked")
    public static List<Object> arr(Object o) {
        return o instanceof List ? (List<Object>) o : new ArrayList<>();
    }
    public static String str(Map<String, Object> m, String k, String def) {
        Object v = m.get(k); return v instanceof String ? (String) v : def;
    }
    public static double num(Map<String, Object> m, String k, double def) {
        Object v = m.get(k); return v instanceof Number ? ((Number) v).doubleValue() : def;
    }

    public static String write(Object o) {
        StringBuilder b = new StringBuilder(); write(o, b); return b.toString();
    }
    private static void write(Object o, StringBuilder b) {
        if (o == null) b.append("null");
        else if (o instanceof String) {
            b.append('"');
            for (char c : ((String) o).toCharArray()) {
                if (c == '"' || c == '\\') b.append('\\').append(c);
                else if (c == '\n') b.append("\\n");
                else if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                else b.append(c);
            }
            b.append('"');
        } else if (o instanceof Number || o instanceof Boolean) {
            if (o instanceof Double && ((Double) o) == Math.rint((Double) o) && !((Double) o).isInfinite())
                b.append(Long.toString(((Double) o).longValue()));
            else b.append(o.toString());
        } else if (o instanceof Map) {
            b.append('{'); boolean first = true;
            for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet()) {
                if (!first) b.append(','); first = false;
                write(String.valueOf(e.getKey()), b); b.append(':'); write(e.getValue(), b);
            }
            b.append('}');
        } else if (o instanceof List) {
            b.append('['); boolean first = true;
            for (Object v : (List<?>) o) { if (!first) b.append(','); first = false; write(v, b); }
            b.append(']');
        } else write(String.valueOf(o), b);
    }
}
