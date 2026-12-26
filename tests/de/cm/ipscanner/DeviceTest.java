package de.cm.ipscanner;

import java.util.Arrays;
import java.util.Collections;

/** Künstliche Ping-Antworten und Dienstmeldungen zu einer lokalen IP. */
public final class DeviceTest {
    private static final String IP = "192.168.178.42";
    private static final String ROUTER = "192.168.178.1";
    private static final String HTTP = "http://" + IP;
    private static final String HTTPS = "https://" + IP;
    private static int checks;

    private static void equal(Object expected, Object actual) {
        if (!expected.equals(actual))
            throw new AssertionError("Erwartet „" + expected + "“, erhalten „" + actual + "“");
        checks++;
    }

    private static void invalid(Runnable change) {
        try {
            change.run();
            throw new AssertionError("Ungültige Eingabe akzeptiert");
        } catch (IllegalArgumentException expected) {
            checks++;
        }
    }

    private static void merge(boolean pingFirst) {
        Device d = new Device(IP, ROUTER);
        d.reply("ignorieren", -1);
        equal(false, d.detected());
        equal("", d.hostname());
        equal("", d.shortcut());
        if (pingFirst) {
            d.reply("werkstatt.fritz.box", 1234);
            equal(true, d.detected());
            equal("", d.shortcut());
            equal("", d.model());
        }
        d.discover(false, 8080, " Lüfter\nKeller ", " ESP32-S3 ", "/ui");
        if (!pingFirst) d.reply("werkstatt.fritz.box", 1234);
        d.reply("Timeout", -1);
        equal(true, d.detected());
        equal(false, d.saved());
        equal("werkstatt.fritz.box", d.hostname());
        equal("Lüfter Keller", d.serviceName());
        equal("ESP32-S3", d.model());
        equal(1234L, d.latency());
        equal(HTTP + ":8080/ui", d.shortcut());
        equal(false, d.meshCapable());
        equal(IP, d.reading().ip);
        equal(d.hostname(), d.reading().name);
        equal(d.latency(), d.reading().micros);
        equal(false, d.reading().router);
    }

    private static void withoutPing() {
        Device d = new Device(IP, IP);
        d.edit("Büro", true, "/intern", "");
        equal(false, d.detected());
        d.discover(true, 443, "Gerät", "", "/");
        d.discover(true, 443, "FRITZ!Box 7590 AX", "", "/");
        equal(true, d.detected());
        equal("FRITZ!Box 7590 AX", d.model());
        equal("", d.hostname());
        equal(-1L, d.latency());
        equal(true, d.reading().router);
        String rows = Reading.csv(Collections.singletonList(d.reading()), "12:00", "192.168.178.0/24");
        equal(IP + ";;Ja;;12:00;192.168.178.0/24\r\n", rows.substring(rows.indexOf('\n') + 1));
        d.reply("fritz.box", 0);
        equal(0L, d.latency());
        equal("FRITZ!Box 7590 AX", d.model());
    }

    private static void priorityAndLimits() {
        Device d = new Device(IP, ROUTER);
        d.discover(false, 80, "Panel", "", null);
        d.discover(false, 80, "Panel", "", "/");
        equal(HTTP + "/", d.shortcut());
        d.discover(true, 8443, "Panel", "", "/ui");
        equal(HTTPS + ":8443/ui", d.shortcut());
        equal(Arrays.asList(HTTPS + ":8443/ui", HTTP + "/"), d.advertised());
        d.advertised().clear();
        equal(2, d.advertised().size());
        d.edit("", false, "/eigen", "");
        d.discover(true, 443, "Panel", "", "/admin");
        equal(HTTP + "/eigen", d.shortcut());
        equal(true, d.allows(d.manual));
        d.edit("", false, "", "");
        equal(false, d.allows(HTTP + "/eigen"));
        equal(HTTPS + "/admin", d.shortcut());
        equal(false, d.saved());
        for (int i = 9; i >= 0; i--) d.discover(false, 80, "", "", "/ui" + i);
        equal(8, d.advertised().size());
        equal(HTTPS + "/admin", d.shortcut());
        equal(true, d.allows(HTTPS + ":8443/ui"));
        equal(false, d.allows(HTTP + "/ui9"));
        for (String url : d.advertised()) equal(true, d.allows(url));

        Device ports = new Device(IP, ROUTER);
        for (int bad : new int[]{-1, 0, 65536})
            invalid(() -> ports.discover(true, bad, "Falsch", "Falsch", "/"));
        equal(false, ports.detected());
        equal("", ports.model());
        ports.discover(true, 65535, null, null, "//example.org");
        ports.discover(false, 1, null, null, "/");
        equal(Arrays.asList(HTTPS + ":65535/", HTTP + ":1/"), ports.advertised());
    }

    private static void personalData() {
        Device d = new Device(IP, ROUTER);
        d.edit("", true, "", "");
        equal(true, d.saved());
        d.edit("Keller", false, "", "");
        equal(true, d.saved());
        d.edit("", false, IP + ":8080", "");
        equal(true, d.saved());
        equal(false, d.detected());
        d.edit("  Büro\n  Nord  ", true, "/seite", HTTPS + ":9443/#mesh");
        invalid(() -> d.edit("Neu", false, "/neu", "https://" + ROUTER));
        invalid(() -> d.edit("Neu", false, "http://" + ROUTER, "/neu"));
        equal("Büro Nord", d.alias);
        equal(true, d.favorite);
        equal(HTTP + "/seite", d.manual);
        equal(HTTPS + ":9443/#mesh", d.customMesh);
        equal(false, d.detected());
        d.edit(" ", false, "", "");
        equal(false, d.saved());
        equal("", d.shortcut());
        equal("", d.mesh());
        String title = String.join("", Collections.nCopies(81, "📻"));
        d.edit(title, false, "", "");
        d.discover(false, 80, title, title, "/");
        equal(60, d.alias.codePointCount(0, d.alias.length()));
        equal(80, d.serviceName().codePointCount(0, d.serviceName().length()));
        equal(80, d.model().codePointCount(0, d.model().length()));
    }

    private static void independentNames() {
        // Getrennte Datenquellen dürfen zusammen keinen neuen Modellnamen ergeben.
        Device service = new Device(IP, ROUTER);
        service.discover(false, 80, "Fritz", "", "/");
        service.reply("box", 123);
        equal("", service.model());
        equal(false, service.meshCapable());
        Device alias = new Device(IP, ROUTER);
        alias.reply("fritz", 80);
        alias.edit("Box", false, "", "");
        equal("", alias.model());
        equal("", alias.mesh());
        Device hardware = new Device(IP, ROUTER);
        hardware.discover(true, 443, "Box", "Fritz", "/");
        equal("Fritz", hardware.model());
        equal(false, hardware.meshCapable());
        Device sensor = new Device(IP, ROUTER);
        sensor.discover(false, 80, "ESP", "", "/");
        sensor.reply("32.local", 300);
        equal("", sensor.model());
    }

    private static void meshAndAccess() {
        Device gateway = new Device(IP, IP);
        equal(true, gateway.meshCapable());
        equal(HTTP + "/?lp=netMesh", gateway.mesh());
        equal(true, gateway.allows(gateway.mesh()));
        equal(false, gateway.detected());
        Device d = new Device(IP, ROUTER);
        d.reply("notebook.fritz.box", 780);
        equal("", d.model());
        equal("", d.mesh());
        equal(true, d.allows(HTTP + "/"));
        equal(true, d.allows(HTTPS + "/"));
        for (String bad : new String[]{null, "", gateway.mesh(), HTTP + "/admin",
                "https://" + ROUTER + "/", "http://fritz.box/", HTTP + "@example.org/"})
            equal(false, d.allows(bad));
        d.discover(true, 443, "FRITZ!Repeater 1200AX", "", "/");
        equal("FRITZ!Repeater 1200 AX", d.model());
        equal(false, d.meshCapable());
        d.edit("", false, "", "/mesh?view=local");
        equal(true, d.saved());
        equal(true, d.meshCapable());
        equal(HTTP + "/mesh?view=local", d.mesh());
        equal(true, d.allows(d.mesh()));
        equal(HTTPS + "/", d.shortcut());
        d.edit("", false, "", HTTPS + ":8443/#mesh");
        equal(HTTPS + ":8443/#mesh", d.mesh());
        equal(false, d.allows(HTTP + "/mesh?view=local"));
        Device box = new Device(IP, ROUTER);
        box.reply("FRITZ-Box-7590-AX.local", 987);
        equal("FRITZ!Box 7590 AX", box.model());
        equal(gateway.mesh(), box.mesh());
        box.edit("", false, "", "/custom");
        equal(HTTP + "/custom", box.mesh());
        equal(false, box.allows(gateway.mesh()));
    }

    public static void main(String[] args) {
        merge(true);
        merge(false);
        withoutPing();
        priorityAndLimits();
        personalData();
        independentNames();
        meshAndAccess();
        System.out.println("DeviceTest OK (" + checks + " Prüfungen)");
    }
}
