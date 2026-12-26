package de.cm.ipscanner;

/** Nur künstliche Adressen und Namen. Ruft keine Geräte oder Webseiten auf. */
public final class DeviceLinkTest {
    private static final String IP = "192.168.178.1";
    private static final String HTTP = "http://" + IP;
    private static final String HTTPS = "https://" + IP;
    private static int checks;

    private static void equal(String expected, String actual) {
        if (!expected.equals(actual))
            throw new AssertionError("Erwartet „" + expected + "“, erhalten „" + actual + "“");
        checks++;
    }

    private static void invalid(Runnable test) {
        try {
            test.run();
            throw new AssertionError("Ungültige Adresse akzeptiert, Prüfung " + (checks + 1));
        } catch (IllegalArgumentException expected) {
            if (expected.getMessage() == null || expected.getMessage().isEmpty()) throw expected;
            checks++;
        }
    }

    public static void main(String[] args) {
        equal("", DeviceLink.manual(IP, ""));
        equal("", DeviceLink.manual(IP, "   "));
        equal(HTTP + "/", DeviceLink.manual(IP, IP));
        equal(HTTP + "/ui", DeviceLink.manual(IP, " /ui "));
        equal(HTTP + ":8080/ui", DeviceLink.manual(IP, IP + ":8080/ui"));
        equal(HTTP + "/?a=b#start", DeviceLink.manual(IP, HTTP + ":80?a=b#start"));
        equal(HTTPS + "/%C3%BC?x=A%20B", DeviceLink.manual(IP, "HTTPS://" + IP + ":443/ü?x=A%20B"));
        equal(HTTPS + ":65535/#top", DeviceLink.manual(IP, HTTPS + ":65535#top"));
        equal("http://10.0.0.1:1/", DeviceLink.manual("10.0.0.1", "10.0.0.1:1"));
        String tooLong = "/" + new String(new char[1024]).replace('\0', 'x');
        for (String bad : new String[] {
                "192.168.178.10", "https://192.168.178.2", "http://fritz.box", HTTP + ".example.org",
                HTTP + ".", HTTP + "%2eexample.org", HTTP + "@example.org", HTTP + ":80@example.org",
                "https://me:pass@" + IP, "http://@" + IP, "http://" + IP + "@" + IP,
                "http:///example.org", "http:" + IP, "ftp://" + IP, "javascript:alert(1)", "file:///etc",
                "ui", "//" + IP, "//example.org", HTTP + "//example.org", "/%2fother", "/\\other",
                "/%5Cother", "/x y", "/x%2", "/x\ny", "/x\u202e", "/%0D%0A", "/?a=%00", "/#%E2%80%AE",
                "/\ud800", "/%ff", tooLong, HTTP + ":", HTTP + ":0", HTTP + ":080", HTTP + ":+80",
                HTTP + ":-1", HTTP + ":65536", HTTP + ":99999999999", "http://192.168.178.01/"
        }) invalid(() -> DeviceLink.manual(IP, bad));

        equal(HTTP + "/", DeviceLink.advertised(IP, false, 80, ""));
        equal(HTTPS + "/ui", DeviceLink.advertised(IP, true, 443, "/ui"));
        equal(HTTP + ":443/", DeviceLink.advertised(IP, false, 443, null));
        equal(HTTPS + ":8443/setup?x=1#id", DeviceLink.advertised(IP, true, 8443, "/setup?x=1#id"));
        for (String path : new String[] {tooLong, "ui", "//example.org", "/%2Fexample.org",
                "/foo%0a", "/bad path", "/\\example.org", "https://example.org", HTTP + "/ui"})
            equal(HTTPS + ":8443/", DeviceLink.advertised(IP, true, 8443, path));
        for (int port : new int[] {-1, 0, 65536})
            invalid(() -> DeviceLink.advertised(IP, false, port, null));
        for (String ip : new String[] {null, "router", "10.0.01.2", "::1", "127.0.0.1", "8.8.8.8"}) {
            invalid(() -> DeviceLink.manual(ip, "/ui"));
            invalid(() -> DeviceLink.advertised(ip, true, 443, "/"));
        }

        equal("", DeviceLink.clean(null, 9));
        equal("", DeviceLink.clean("abc", 0));
        equal("Küche 2", DeviceLink.clean(" \tKü\u0000ch\u202ee\n\u2028\u20662\u2069  ", 9));
        equal("A📻", DeviceLink.clean(" A📻Z ", 2));
        equal("A", DeviceLink.clean("A B", 2));
        equal("FRITZ!Box", DeviceLink.model("fritz.box"));
        equal("FRITZ!Box 7590 AX", DeviceLink.model("FRITZ-Box-7590-AX.local"));
        equal("FRITZ!Box 6660 Cable", DeviceLink.model("FRITZ!Box 6660 Cable"));
        equal("FRITZ!Box 5690 Pro", DeviceLink.model("FRITZ!Box 5690 Pro"));
        equal("FRITZ!Repeater", DeviceLink.model("fritz.repeater"));
        equal("FRITZ!Repeater 1200 AX", DeviceLink.model("FRITZ!Repeater 1200AX"));
        equal("FRITZ!Repeater 1750E", DeviceLink.model("FRITZ!WLAN Repeater 1750E"));
        equal("ESP32", DeviceLink.model("ESP32.local"));
        equal("ESP32-S3", DeviceLink.model("esp32-s3-DevKitC-1"));
        equal("ESP32-C3", DeviceLink.model("ESP32C3.fritz.box"));
        equal("ESP8266", DeviceLink.model("ESP8266-1212"));
        equal("CM DryVent", DeviceLink.model("CM-DryVent-01 ESP32"));
        equal("CM StepControl", DeviceLink.model("cmstepcontrol.local"));
        equal("CM Radio", DeviceLink.model("CM_Radio Büro"));
        for (String unknown : new String[] {null, "PC.fritz.box", "Laptop", "ESPHome", "ESP320",
                "Office", "ESP", "CM", "CM Radioaktiv", "fritz", "Repeater"})
            equal("", DeviceLink.model(unknown));
        System.out.println("DeviceLinkTest OK (" + checks + " Prüfungen)");
    }
}
