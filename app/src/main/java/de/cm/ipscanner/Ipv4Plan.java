package de.cm.ipscanner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** IPv4-Bereich eines WLAN-Anschlusses. Berechnet nur Adressen, ohne DNS oder Netzwerkzugriffe. */
public final class Ipv4Plan {
    public final String local;
    public final String cidr;
    public final String actualCidr;
    public final boolean limited;
    public final List<String> peers;

    private final long firstHost;
    private final long lastHost;

    public static Ipv4Plan create(String local, int prefix) {
        if (prefix < 0 || prefix > 32) {
            throw new IllegalArgumentException("Die IPv4-Präfixlänge muss zwischen 0 und 32 liegen.");
        }
        long address = parse(local);
        if ((address >>> 24) != 10 && (address >>> 20) != 0xAC1 && (address >>> 16) != 0xC0A8) {
            throw new IllegalArgumentException("Das WLAN hat keine private IPv4-Adresse (RFC 1918).");
        }
        return new Ipv4Plan(local, address, prefix);
    }

    private Ipv4Plan(String local, long address, int prefix) {
        this.local = local;
        long size = 1L << (32 - prefix);
        long network = address & ~(size - 1);
        long end = network + size - 1;
        actualCidr = format(network) + "/" + prefix;
        limited = prefix < 24;
        long block = address & ~255L;
        cidr = limited ? format(block) + "/24" : actualCidr;

        // Nur das echte Präfix bestimmt Netz- und Broadcastadresse. In einem /23
        // kann z. B. .0 ein Host sein. Bei /31 sind beide Adressen nutzbar.
        int reserved = prefix < 31 ? 1 : 0;
        firstHost = Math.max(network + reserved, block);
        lastHost = Math.min(end - reserved, block + 255);
        if (address < firstHost || address > lastHost) {
            throw new IllegalArgumentException("Die eigene IP ist eine Netz- oder Broadcastadresse.");
        }
        List<String> targets = new ArrayList<>((int) (lastHost - firstHost));
        for (long ip = firstHost; ip <= lastHost; ip++) {
            if (ip != address) targets.add(format(ip));
        }
        peers = Collections.unmodifiableList(targets);
    }

    /** Schließt die eigene Adresse ein. Ungültige Adressen und Hostnamen liegen außerhalb. */
    public boolean containsHost(String value) {
        try {
            long ip = parse(value);
            return ip >= firstHost && ip <= lastHost;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    public static int compare(String a, String b) {
        return Long.compare(parse(a), parse(b));
    }

    // Strikte Dezimalschreibweise, ohne gekürzte Formen, Oktalzahlen oder Namensauflösung.
    private static long parse(String value) {
        if (value != null && value.length() >= 7 && value.length() <= 15) {
            long ip = 0;
            int pos = 0;
            for (int octet = 0; octet < 4; octet++) {
                int start = pos;
                int number = 0;
                while (pos < value.length()) {
                    char c = value.charAt(pos);
                    if (c < '0' || c > '9') break;
                    number = number * 10 + c - '0';
                    if (number > 255) throw invalidAddress();
                    pos++;
                }
                if (pos == start || (pos - start > 1 && value.charAt(start) == '0')) {
                    throw invalidAddress();
                }
                ip = (ip << 8) | number;
                if (octet < 3 && (pos == value.length() || value.charAt(pos++) != '.')) {
                    throw invalidAddress();
                }
            }
            if (pos == value.length()) return ip;
        }
        throw invalidAddress();
    }

    private static IllegalArgumentException invalidAddress() {
        return new IllegalArgumentException("Ungültige IPv4-Adresse.");
    }

    private static String format(long ip) {
        return (ip >>> 24) + "." + ((ip >>> 16) & 255) + "." + ((ip >>> 8) & 255) + "." + (ip & 255);
    }
}
