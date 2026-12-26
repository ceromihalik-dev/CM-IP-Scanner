package de.cm.ipscanner;

import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Enges JSON-Profil für die lokale Sicherung. Androids JSONTokener akzeptiert
 * u.a. Kommentare, doppelte Schlüssel und alternative Zahlenschreibweisen.
 * Hier gibt es ausschließlich Objekte, Listen, Text, boolesche Werte und
 * nichtnegative ganze Zahlen. Die Grenzen gelten vor dem Aufbau des Baums.
 */
final class ProfileJson {
    private final String data;
    private int pos, remaining = 90000;

    private ProfileJson(String data) { this.data = data; }

    static JSONObject read(String source) {
        if (source == null || source.length() > Profiles.MAX_BYTES
                || source.getBytes(StandardCharsets.UTF_8).length > Profiles.MAX_BYTES)
            throw new IllegalArgumentException("Die Sicherungsdatei darf höchstens 4 MiB groß sein.");
        ProfileJson reader = new ProfileJson(source);
        try {
            Object root = reader.value(0);
            reader.space();
            if (!(root instanceof JSONObject) || reader.pos != source.length()) throw invalid();
            return (JSONObject)root;
        } catch (JSONException malformed) {
            throw invalid();
        }
    }

    static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Ungültige oder unvollständige CM-IP-Scanner-Sicherung.");
    }

    private void space() {
        while (pos < data.length() && " \r\n\t".indexOf(data.charAt(pos)) >= 0) ++pos;
    }

    private boolean take(char ch) {
        space();
        if (pos == data.length() || data.charAt(pos) != ch) return false;
        ++pos;
        return true;
    }

    private Object value(int depth) throws JSONException {
        if (depth > 5 || --remaining < 0) throw invalid();
        if (take('{')) {
            JSONObject object = new JSONObject();
            if (take('}')) return object;
            do {
                String key = string();
                if (key.length() > 40 || object.length() >= 20 || object.has(key) || !take(':'))
                    throw invalid();
                object.put(key, value(depth + 1));
            } while (take(','));
            if (!take('}')) throw invalid();
            return object;
        }
        if (take('[')) {
            JSONArray array = new JSONArray();
            if (take(']')) return array;
            do {
                if (array.length() >= Profiles.MAX_DEVICES) throw invalid();
                array.put(value(depth + 1));
            } while (take(','));
            if (!take(']')) throw invalid();
            return array;
        }
        if (data.startsWith("true", pos)) { pos += 4; return true; }
        if (data.startsWith("false", pos)) { pos += 5; return false; }
        if (pos == data.length()) throw invalid();
        if (data.charAt(pos) == '"') return string();
        int first = pos;
        while (pos < data.length() && data.charAt(pos) >= '0' && data.charAt(pos) <= '9') ++pos;
        if (first == pos || pos - first > 15 || (pos > first + 1 && data.charAt(first) == '0'))
            throw invalid();
        return Long.parseLong(data.substring(first, pos));
    }

    private String string() {
        if (!take('"')) throw invalid();
        StringBuilder text = new StringBuilder();
        while (pos < data.length()) {
            char c = data.charAt(pos++);
            if (c == '"') return text.toString();
            if (c < 32 || text.length() >= 1024) throw invalid();
            if (c == '\\') {
                if (pos == data.length()) throw invalid();
                c = data.charAt(pos++);
                if (c == 'u') {
                    if (pos + 4 > data.length()) throw invalid();
                    int point = 0;
                    for (int i = 0; i < 4; ++i) {
                        char digit = data.charAt(pos++);
                        int n = Character.digit(digit, 16);
                        if (n < 0 || digit > 127) throw invalid();
                        point = (point << 4) + n;
                    }
                    c = (char)point;
                } else {
                    int i = "\"\\/bfnrt".indexOf(c);
                    if (i < 0) throw invalid();
                    c = "\"\\/\b\f\n\r\t".charAt(i);
                }
            }
            text.append(c);
        }
        throw invalid();
    }
}
