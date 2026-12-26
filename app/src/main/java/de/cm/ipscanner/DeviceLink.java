package de.cm.ipscanner;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Nur lokale HTTP(S)-Links zur bereits ausgewählten IP. Keine Namensauflösung. */
final class DeviceLink {
    private static final int MAX_URL = 1024;
    private static final Pattern FRITZ = Pattern.compile(
            "(?<![a-z0-9.])fritz[! ._-]*(?:wlan[ ._-]*)?(box|repeater)"
            + "(?:[ ._-]*([0-9]{3,4})(?![0-9])(?:[ ._-]*(ax|ac|e|cable|fiber|fibre|lte|5g|pro)(?![a-z0-9]))?)?(?![a-z0-9])");
    private static final Pattern CM = Pattern.compile(
            "(?<![a-z0-9])cm[ ._-]*(dry[ ._-]*vent|step[ ._-]*control|radio)(?![a-z0-9])");
    private static final Pattern ESP = Pattern.compile(
            "(?<![a-z0-9])esp[ _-]*(8266|32(?:[ _-]*(?:s[23]|c[2356]|h2|p4|cam))?)(?![a-z0-9])");

    private DeviceLink() {}

    static String manual(String ip, String input) {
        Ipv4Plan.create(ip, 32);
        if (input == null || input.isEmpty()) return "";
        if (input.length() > MAX_URL) throw invalid();
        rejectControls(input);
        String value = input.trim();
        if (value.isEmpty()) return "";
        if (value.startsWith("/")) value = "http://" + ip + value;
        else if (value.startsWith(ip)) value = "http://" + value;
        try {
            URI uri = new URI(value).parseServerAuthority();
            String scheme = uri.getScheme();
            if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                throw new IllegalArgumentException("Nur HTTP und HTTPS sind möglich.");
            if (!ip.equals(uri.getHost()) || uri.getRawUserInfo() != null)
                throw new IllegalArgumentException("Die Webadresse muss zur ausgewählten IP " + ip + " gehören.");
            int port = uri.getPort();
            if (!uri.getRawAuthority().equals(ip + (port == -1 ? "" : ":" + port))) throw invalid();
            boolean https = "https".equalsIgnoreCase(scheme);
            String base = origin(ip, https, port == -1 ? (https ? 443 : 80) : port);
            String path = uri.getRawPath();
            rejectControls(uri.getPath());
            rejectControls(uri.getQuery());
            rejectControls(uri.getFragment());
            if (uri.getPath().startsWith("//")) throw invalid();
            String result = new URI(base + (path.isEmpty() ? "/" : path)
                    + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery())
                    + (uri.getRawFragment() == null ? "" : "#" + uri.getRawFragment())).toASCIIString();
            if (result.length() > MAX_URL) throw invalid();
            return result;
        } catch (URISyntaxException badUrl) {
            throw invalid();
        }
    }

    /** Das Gerät darf den Pfad, aber weder Schema noch Zieladresse ersetzen. */
    static String advertised(String ip, boolean https, int port, String path) {
        Ipv4Plan.create(ip, 32);
        String base = origin(ip, https, port);
        if (path == null || !path.startsWith("/") || path.length() > MAX_URL) return base + "/";
        try {
            return manual(ip, base + path);
        } catch (IllegalArgumentException unsafePath) {
            return base + "/";
        }
    }

    private static String origin(String ip, boolean https, int port) {
        if (port < 1 || port > 65535)
            throw new IllegalArgumentException("Der Port muss zwischen 1 und 65535 liegen.");
        boolean standard = port == (https ? 443 : 80);
        return (https ? "https://" : "http://") + ip + (standard ? "" : ":" + port);
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Gib eine gültige Webadresse oder einen Pfad wie /start ein.");
    }

    private static boolean unsafe(int c) {
        int type = Character.getType(c);
        return Character.isISOControl(c) || type == Character.FORMAT || type == Character.SURROGATE
                || type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR || c == 0xfffd;
    }

    private static void rejectControls(String text) {
        if (text == null) return;
        for (int i = 0; i < text.length();) {
            int c = text.codePointAt(i);
            if (unsafe(c) || c == '\\') throw invalid();
            i += Character.charCount(c);
        }
    }

    /** Kürzt in Unicode-Codepunkten. In der Oberfläche nur als Text anzeigen. */
    static String clean(String raw, int max) {
        if (raw == null || max < 1) return "";
        StringBuilder text = new StringBuilder();
        int remaining = max;
        boolean space = false;
        for (int i = 0; i < raw.length() && remaining > 0;) {
            int c = raw.codePointAt(i);
            i += Character.charCount(c);
            if (Character.isSpaceChar(c) || Character.isWhitespace(c)) {
                space = text.length() != 0;
            } else if (!unsafe(c)) {
                if (space) {
                    if (remaining < 2) break;
                    text.append(' ');
                    remaining--;
                    space = false;
                }
                text.appendCodePoint(c);
                remaining--;
            }
        }
        return text.toString();
    }

    /** Unverbindlicher Hinweis aus dem angekündigten Namen, keine Geräteidentifikation. */
    static String model(String raw) {
        String text = clean(raw, 512).toLowerCase(Locale.ROOT);
        Matcher fritz = FRITZ.matcher(text);
        if (fritz.find()) {
            String label = "box".equals(fritz.group(1)) ? "FRITZ!Box" : "FRITZ!Repeater";
            if (fritz.group(2) != null) label += " " + fritz.group(2);
            String suffix = fritz.group(3);
            if (suffix == null) return label;
            if ("e".equals(suffix)) return label + "E";
            if (suffix.length() > 3 || "pro".equals(suffix))
                return label + " " + Character.toUpperCase(suffix.charAt(0)) + suffix.substring(1);
            return label + " " + suffix.toUpperCase(Locale.ROOT);
        }
        Matcher cm = CM.matcher(text);
        if (cm.find()) {
            if (cm.group(1).startsWith("dry")) return "CM DryVent";
            if (cm.group(1).startsWith("step")) return "CM StepControl";
            return "CM Radio";
        }
        Matcher esp = ESP.matcher(text);
        if (!esp.find()) return "";
        String board = esp.group(1).replaceAll("[ _-]", "").toUpperCase(Locale.ROOT);
        if (board.equals("8266")) return "ESP8266";
        return board.length() == 2 ? "ESP32" : "ESP32-" + board.substring(2);
    }
}
