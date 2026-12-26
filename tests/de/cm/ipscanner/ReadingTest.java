package de.cm.ipscanner;

import java.util.Arrays;

public final class ReadingTest {
    public static void main(String[] args) {
        String start = "2026-12-26T14:30:55+01:00";
        String tail = ";" + start + ";192.168.3.0/24\r\n";
        String data = Reading.csv(Arrays.asList(
            new Reading("192.168.3.1", "fritz.box", 711, true),
            new Reading("192.168.3.2", "", 1012, false),
            new Reading("192.168.3.3", "=1+2", 15000, false),
            new Reading("192.168.3.4", "A;B\r\nC", 21234, false)), start,"192.168.3.0/24");
        String expected = "\ufeffIPv4;Hostname;Router;Antwortzeit (ms);Scanbeginn;Suchbereich\r\n"
            + "192.168.3.1;fritz.box;Ja;0,711" + tail
            + "192.168.3.2;;Nein;1,012" + tail
            + "192.168.3.3;;Nein;15,000" + tail
            + "192.168.3.4;;Nein;21,234" + tail;
        if (!expected.equals(data)) throw new AssertionError(data);
        System.out.println("ReadingTest OK (CSV inkl. Dezimalkomma und Sonderzeichen)");
    }
}
