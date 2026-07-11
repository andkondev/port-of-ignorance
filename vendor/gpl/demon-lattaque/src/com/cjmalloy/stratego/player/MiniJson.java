/*
    This file is part of Stratego.

    Stratego is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Stratego is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with Stratego.  If not, see <http://www.gnu.org/licenses/>.
*/

package com.cjmalloy.stratego.player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Small dependency-free JSON codec used by the JSONL process protocol. */
final class MiniJson
{
    private MiniJson() {}

    static Object parse(String source)
    {
        Parser parser = new Parser(source);
        Object value = parser.value();
        parser.space();
        if (!parser.end())
            throw new IllegalArgumentException("Unexpected JSON at offset " + parser.at);
        return value;
    }

    static String stringify(Object value)
    {
        StringBuilder out = new StringBuilder();
        write(out, value);
        return out.toString();
    }

    private static void write(StringBuilder out, Object value)
    {
        if (value == null) {
            out.append("null");
        } else if (value instanceof String) {
            quote(out, (String)value);
        } else if (value instanceof Number || value instanceof Boolean) {
            out.append(value.toString());
        } else if (value instanceof Map) {
            out.append('{');
            boolean comma = false;
            for (Object raw : ((Map<?, ?>)value).entrySet()) {
                Map.Entry<?, ?> entry = (Map.Entry<?, ?>)raw;
                if (comma) out.append(',');
                quote(out, String.valueOf(entry.getKey()));
                out.append(':');
                write(out, entry.getValue());
                comma = true;
            }
            out.append('}');
        } else if (value instanceof Iterable) {
            out.append('[');
            boolean comma = false;
            for (Object item : (Iterable<?>)value) {
                if (comma) out.append(',');
                write(out, item);
                comma = true;
            }
            out.append(']');
        } else {
            throw new IllegalArgumentException("Cannot encode " + value.getClass());
        }
    }

    private static void quote(StringBuilder out, String value)
    {
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
            case '"': out.append("\\\""); break;
            case '\\': out.append("\\\\"); break;
            case '\b': out.append("\\b"); break;
            case '\f': out.append("\\f"); break;
            case '\n': out.append("\\n"); break;
            case '\r': out.append("\\r"); break;
            case '\t': out.append("\\t"); break;
            default:
                if (c < 0x20) {
                    String hex = Integer.toHexString(c);
                    out.append("\\u");
                    for (int z = hex.length(); z < 4; z++) out.append('0');
                    out.append(hex);
                } else out.append(c);
            }
        }
        out.append('"');
    }

    private static final class Parser
    {
        final String source;
        int at;

        Parser(String source) { this.source = source; }
        boolean end() { return at >= source.length(); }
        void space() {
            while (!end() && Character.isWhitespace(source.charAt(at))) at++;
        }
        char take() {
            if (end()) throw error("Unexpected end of JSON");
            return source.charAt(at++);
        }
        IllegalArgumentException error(String message) {
            return new IllegalArgumentException(message + " at offset " + at);
        }

        Object value()
        {
            space();
            if (end()) throw error("Expected JSON value");
            char c = source.charAt(at);
            if (c == '{') return object();
            if (c == '[') return array();
            if (c == '"') return string();
            if (c == 't') return literal("true", Boolean.TRUE);
            if (c == 'f') return literal("false", Boolean.FALSE);
            if (c == 'n') return literal("null", null);
            if (c == '-' || (c >= '0' && c <= '9')) return number();
            throw error("Expected JSON value");
        }

        Object literal(String text, Object value)
        {
            if (!source.regionMatches(at, text, 0, text.length()))
                throw error("Expected " + text);
            at += text.length();
            return value;
        }

        Map<String, Object> object()
        {
            take();
            Map<String, Object> result = new LinkedHashMap<String, Object>();
            space();
            if (!end() && source.charAt(at) == '}') { at++; return result; }
            while (true) {
                space();
                if (end() || source.charAt(at) != '"') throw error("Expected object key");
                String key = string();
                space();
                if (take() != ':') throw error("Expected colon");
                result.put(key, value());
                space();
                char delimiter = take();
                if (delimiter == '}') return result;
                if (delimiter != ',') throw error("Expected comma or object end");
            }
        }

        List<Object> array()
        {
            take();
            List<Object> result = new ArrayList<Object>();
            space();
            if (!end() && source.charAt(at) == ']') { at++; return result; }
            while (true) {
                result.add(value());
                space();
                char delimiter = take();
                if (delimiter == ']') return result;
                if (delimiter != ',') throw error("Expected comma or array end");
            }
        }

        String string()
        {
            if (take() != '"') throw error("Expected string");
            StringBuilder out = new StringBuilder();
            while (true) {
                char c = take();
                if (c == '"') return out.toString();
                if (c != '\\') { out.append(c); continue; }
                char escaped = take();
                switch (escaped) {
                case '"': out.append('"'); break;
                case '\\': out.append('\\'); break;
                case '/': out.append('/'); break;
                case 'b': out.append('\b'); break;
                case 'f': out.append('\f'); break;
                case 'n': out.append('\n'); break;
                case 'r': out.append('\r'); break;
                case 't': out.append('\t'); break;
                case 'u':
                    if (at + 4 > source.length()) throw error("Bad unicode escape");
                    out.append((char)Integer.parseInt(source.substring(at, at + 4), 16));
                    at += 4;
                    break;
                default: throw error("Bad string escape");
                }
            }
        }

        Number number()
        {
            int start = at;
            if (source.charAt(at) == '-') at++;
            while (!end() && Character.isDigit(source.charAt(at))) at++;
            boolean decimal = false;
            if (!end() && source.charAt(at) == '.') {
                decimal = true; at++;
                while (!end() && Character.isDigit(source.charAt(at))) at++;
            }
            if (!end() && (source.charAt(at) == 'e' || source.charAt(at) == 'E')) {
                decimal = true; at++;
                if (!end() && (source.charAt(at) == '+' || source.charAt(at) == '-')) at++;
                while (!end() && Character.isDigit(source.charAt(at))) at++;
            }
            String token = source.substring(start, at);
            return decimal ? Double.valueOf(token) : Long.valueOf(token);
        }
    }
}
