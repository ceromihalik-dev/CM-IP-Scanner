package de.cm.ipscanner;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Ein HTTP-Digest-Challenge des bereits per Zertifikat bestätigten Routers. */
final class FritzDigest {
    private static final String INVALID = "Die FRITZ!Box bietet keine unterstützte Digest-Anmeldung an.";
    private FritzDigest() {}

    static String response(String challenge, String user, String password, String method, String path)
            throws IOException {
        Map<String,String> p = parse(challenge);
        String realm = p.get("realm"), nonce = p.get("nonce");
        String algorithm = p.containsKey("algorithm") ? p.get("algorithm").toUpperCase(Locale.ROOT) : "MD5";
        if (realm == null || nonce == null || nonce.isEmpty()
                || (!"MD5".equals(algorithm) && !"SHA-256".equals(algorithm))) throw new IOException(INVALID);
        String qop = "", options = "", extra = "";
        if (p.containsKey("qop")) {
            for (String token : p.get("qop").split(",")) if ("auth".equalsIgnoreCase(token.trim())) qop = "auth";
            if (qop.isEmpty()) throw new IOException(INVALID);
            byte[] random = new byte[16];
            new SecureRandom().nextBytes(random);
            String cnonce = hex(random);
            options = ", qop=auth, nc=00000001, cnonce=" + quote(cnonce);
            extra = "00000001:" + cnonce + ":auth:";
        }
        // MD5 ist für ältere TR-064-Geräte vorgegeben. Die Verbindung erfordert zusätzlich TLS mit Pin.
        String a1 = hash(algorithm, user + ":" + realm + ":" + password);
        String a2 = hash(algorithm, method + ":" + path);
        String digest = hash(algorithm, a1 + ":" + nonce + ":" + extra + a2);
        return "Digest username=" + quote(user) + ", realm=" + quote(realm) + ", nonce=" + quote(nonce)
                + ", uri=" + quote(path) + ", response=" + quote(digest) + ", algorithm=" + algorithm + options
                + (p.containsKey("opaque") ? ", opaque=" + quote(p.get("opaque")) : "");
    }

    private static String hash(String algorithm, String text) throws IOException {
        try {
            return hex(MessageDigest.getInstance(algorithm).digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IOException(INVALID);
        }
    }

    static String hex(byte[] data) {
        char[] result = new char[data.length * 2];
        String letters = "0123456789abcdef";
        int pos = 0;
        for (byte value : data) {
            result[pos++] = letters.charAt((value >>> 4) & 15);
            result[pos++] = letters.charAt(value & 15);
        }
        return new String(result);
    }

    private static String quote(String text) throws IOException {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 32 || c == 127) throw new IOException(INVALID);
        }
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static Map<String,String> parse(String value) throws IOException {
        if (value == null || value.length() > 4096 || !value.regionMatches(true, 0, "Digest ", 0, 7))
            throw new IOException(INVALID);
        Map<String,String> params = new HashMap<>();
        int n = value.length();
        for (int pos = 7; pos < n;) {
            int eq = value.indexOf('=', pos);
            if (eq == -1) throw new IOException(INVALID);
            String key = value.substring(pos, eq).trim().toLowerCase(Locale.ROOT);
            if (!key.matches("[a-z][a-z0-9_-]*")) throw new IOException(INVALID);
            pos = eq + 1;
            while (pos < n && value.charAt(pos) == ' ') pos++;
            StringBuilder item = new StringBuilder();
            if (pos < n && value.charAt(pos) == '"') {
                pos++;
                boolean closed = false;
                while (pos < n) {
                    char c = value.charAt(pos++);
                    if (c == '"') { closed = true; break; }
                    if (c == '\\' && pos < n) c = value.charAt(pos++);
                    item.append(c);
                }
                if (!closed) throw new IOException(INVALID);
                while (pos < n && value.charAt(pos) == ' ') pos++;
            } else {
                while (pos < n && value.charAt(pos) != ',') item.append(value.charAt(pos++));
            }
            if (pos < n && value.charAt(pos++) != ',') throw new IOException(INVALID);
            if (params.put(key, item.toString().trim()) != null) throw new IOException(INVALID);
        }
        return params;
    }
}
