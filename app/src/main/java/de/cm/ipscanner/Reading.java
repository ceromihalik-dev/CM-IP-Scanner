package de.cm.ipscanner;

import java.util.Locale;

final class Reading {
    final String ip, name;
    final long micros;
    final boolean router;
    Reading(String ip, String name, long micros, boolean router) {
        this.ip = ip;
        this.name = name;
        this.micros = micros;
        this.router = router;
    }

    static String csv(Iterable<Reading> rows, String timestamp, String cidr) {
        StringBuilder csv = new StringBuilder("\ufeffIPv4;Hostname;Router;Antwortzeit (ms);Scanbeginn;Suchbereich\r\n");
        for (Reading r : rows) {
            // IP und CIDR sind intern validiert. Gerätenamen stammen aus dem strengen PTR-Parser.
            String safe = r.name.matches("[A-Za-z0-9][A-Za-z0-9.-]{0,252}") ? r.name : "";
            csv.append(r.ip).append(';').append(safe).append(';').append(r.router ? "Ja" : "Nein")
                    .append(';').append(r.micros < 0 ? "" : String.format(Locale.GERMANY, "%.3f", r.micros / 1000.0))
                    .append(';').append(timestamp).append(';').append(cidr).append("\r\n");
        }
        return csv.toString();
    }
}
