package de.cm.ipscanner;

import java.util.Arrays;
import java.util.Collections;

/** Offline ausführbar, auch ohne JUnit und ohne Android SDK. */
public final class Ipv4PlanTest {
    private static int checks;

    private static void check(boolean value, String detail) {
        if (!value) throw new AssertionError(detail);
        checks++;
    }

    private static void reject(String ip, int prefix) {
        try {
            Ipv4Plan.create(ip, prefix);
            throw new AssertionError("Unerwartet akzeptiert: " + ip + "/" + prefix);
        } catch (IllegalArgumentException expected) {
            check(!expected.getMessage().isEmpty(), "Fehlermeldung fehlt");
        }
    }

    public static void main(String[] args) {
        Ipv4Plan home = Ipv4Plan.create("192.168.178.2", 24);
        check(home.local.equals("192.168.178.2"), "Eigene Adresse");
        check(!home.limited && home.actualCidr.equals(home.cidr)
                && home.cidr.equals("192.168.178.0/24"), "Standardnetz");
        check(home.peers.size() == 253 && home.peers.get(0).equals("192.168.178.1")
                && home.peers.get(252).equals("192.168.178.254"), "Zielbereich");
        check(!home.peers.contains(home.local) && home.containsHost(home.local), "Eigenes Gerät");
        check(!home.containsHost("192.168.178.0") && !home.containsHost("192.168.178.255"),
                "Netz- und Broadcastadresse");
        try {
            home.peers.add("192.168.178.2");
            throw new AssertionError("Ziele veränderbar");
        } catch (UnsupportedOperationException expected) {
            checks++;
        }
        Ipv4Plan small = Ipv4Plan.create("172.31.255.250", 29);
        check(small.cidr.equals("172.31.255.248/29"), "Präfix /29");
        check(small.peers.equals(Arrays.asList("172.31.255.249", "172.31.255.251",
                "172.31.255.252", "172.31.255.253", "172.31.255.254")), "Zielmenge /29");
        Ipv4Plan wide = Ipv4Plan.create("10.4.11.0", 23);
        check(wide.limited && wide.cidr.equals("10.4.11.0/24")
                && wide.actualCidr.equals("10.4.10.0/23"), "Gesamt- und Suchbereich");
        check(wide.containsHost(wide.local) && !wide.containsHost("10.4.10.254")
                && !wide.containsHost("10.4.11.255") && wide.peers.size() == 254, "Obere Hälfte /23");
        Ipv4Plan low = Ipv4Plan.create("10.4.10.255", 23);
        check(low.containsHost(low.local) && !low.containsHost("10.4.10.0")
                && !low.containsHost("10.4.11.0") && low.peers.size() == 254, "Untere Hälfte /23");
        Ipv4Plan broad = Ipv4Plan.create("172.16.42.1", 16);
        check(broad.peers.size() == 255 && broad.peers.contains("172.16.42.0")
                && broad.peers.contains("172.16.42.255"), "Echte Hosts mit .0 und .255");
        check(Ipv4Plan.create("10.0.0.0", 31).peers.equals(Collections.singletonList("10.0.0.1")),
                "Link /31 unten");
        check(Ipv4Plan.create("10.255.255.255", 31).peers.equals(Collections.singletonList("10.255.255.254")),
                "Link /31 oben");
        Ipv4Plan single = Ipv4Plan.create("192.168.1.255", 32);
        check(single.peers.isEmpty() && single.containsHost(single.local)
                && !single.containsHost("192.168.1.254"), "Einzelhost /32");
        check(Ipv4Plan.create("10.1.2.3", 0).actualCidr.equals("0.0.0.0/0"), "Präfix /0");
        check(Ipv4Plan.compare("192.168.1.9", "192.168.1.10") < 0, "Numerische Sortierung");
        check(Ipv4Plan.compare("192.168.1.1", "10.1.1.1") > 0, "Ohne Vorzeichen");
        check(Ipv4Plan.compare("10.0.0.1", "10.0.0.1") == 0, "Gleichheit");

        for (String invalid : new String[]{null, "", "localhost", "::1", "192.168.178", "192.168.178.",
                "192.168.178.1.", "192..178.1", "192.168.178.1/24", "192.168.178.-1",
                "192.168.178.+1", "192.168.178.01", "192.168.178.256", " 192.168.178.1",
                "192.168.178.1 ", "192.168.178.１", "10.0.99999999.0"}) {
            reject(invalid, 24);
            check(!home.containsHost(invalid), "Ungültiger Host " + invalid);
        }
        for (String external : new String[]{"0.0.0.0", "9.255.255.255", "11.0.0.1", "100.64.1.1",
                "127.0.0.1", "169.254.0.1", "172.15.255.255", "172.32.0.1", "192.167.255.255",
                "192.169.0.1", "224.1.2.3", "255.255.255.255"}) {
            reject(external, 32);
        }
        reject("10.0.0.1", -1);
        reject("10.0.0.1", 33);
        reject("10.0.0.0", 8);
        reject("10.255.255.255", 8);
        reject("192.168.0.128", 25);
        reject("192.168.0.127", 25);

        for (int prefix = 0; prefix <= 32; prefix++) {
            Ipv4Plan plan = Ipv4Plan.create("10.37.123.85", prefix);
            int size = 1 << (32 - Math.max(24, prefix));
            int first = 85 / size * size;
            int last = first + size - 1;
            // Die Testadresse liegt bei /23 im oberen und ab /22 im letzten
            // oder inneren Block. Die tatsächliche Netzgrenze unabhängig prüfen.
            long subnetSize = 1L << (32 - prefix);
            long blockStart = 0x0A257B00L;
            int idx = 0;
            for (int host = 0; host <= 255; host++) {
                String candidate = "10.37.123." + host;
                long position = (blockStart + host) % subnetSize;
                boolean reserved = prefix < 31 && (position == 0 || position == subnetSize - 1);
                boolean included = host >= first && host <= last && !reserved;
                check(included == plan.containsHost(candidate), "Bereich " + candidate + "/" + prefix);
                if (included && host != 85) {
                    check(plan.peers.get(idx++).equals(candidate), "Ziel " + candidate + "/" + prefix);
                }
            }
            check(plan.peers.size() == idx, "Anzahl /" + prefix);
        }
        System.out.println("Ipv4PlanTest OK (" + checks + " Prüfungen)");
    }
}
