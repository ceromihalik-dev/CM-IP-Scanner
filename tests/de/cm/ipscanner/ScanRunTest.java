package de.cm.ipscanner;

import java.io.IOException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/** Testet die Ablaufsteuerung mit simulierten Antworten, ohne Sockets oder Android. */
public final class ScanRunTest {
    private static final Ipv4Plan ONE = Ipv4Plan.create("192.168.3.1", 30);
    private static final String PEER = "192.168.3.2";
    private static int checks;

    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
        checks++;
    }

    private interface Reply {
        long respond(String ip) throws IOException;
    }

    private static class Fake implements ScanRun.Probe, ScanRun.Sink {
        final List<String> pings = new CopyOnWriteArrayList<>();
        final List<Integer> timeouts = new CopyOnWriteArrayList<>();
        final List<String> lookups = new CopyOnWriteArrayList<>();
        final List<String> results = new CopyOnWriteArrayList<>();
        final List<String> errors = new CopyOnWriteArrayList<>();
        final List<ScanRun> sources = new CopyOnWriteArrayList<>();
        final Reply reply;

        Fake(Reply reply) { this.reply = reply; }

        public long ping(String ip, int timeout) throws IOException {
            pings.add(ip);
            timeouts.add(timeout);
            return reply.respond(ip);
        }

        public String lookup(String ip) {
            lookups.add(ip);
            return "drucker.lan";
        }

        public void checked(ScanRun run, String ip, long micros, String name) {
            sources.add(run);
            results.add(ip + " " + micros + " [" + name + "]");
        }

        public void failed(ScanRun run, String message) {
            sources.add(run);
            errors.add(message);
        }
    }

    // Das Produkt hat keinen join-Aufruf. Im Test auf das Ende aller Worker warten,
    // damit auch verspätete Rückmeldungen nach einem Abbruch auffallen.
    private static void awaitEnd(ScanRun run) throws Exception {
        Field field = ScanRun.class.getDeclaredField("pool");
        field.setAccessible(true);
        ExecutorService workers = (ExecutorService) field.get(run);
        try {
            check(workers.awaitTermination(5, TimeUnit.SECONDS), "Worker liefen weiter");
        } finally {
            run.cancel();
        }
    }

    private static void mixedResults() throws Exception {
        Ipv4Plan plan = Ipv4Plan.create("10.2.3.4", 29);
        String online = "10.2.3.6";
        Fake fake = new Fake(ip -> online.equals(ip) ? 1357 : -1);
        ScanRun run = new ScanRun(plan, online, 780, true, fake, fake);
        run.start();
        awaitEnd(run);
        List<String> sorted = new ArrayList<>(fake.pings);
        Collections.sort(sorted, Ipv4Plan::compare);
        check(sorted.equals(plan.peers), "Jedes Ziel genau einmal abfragen");
        check(fake.timeouts.equals(Collections.nCopies(plan.peers.size(), 780)), "Zeitlimit weitergeben");
        check(fake.lookups.equals(Collections.singletonList(online)), "Nur antwortende Geräte auflösen");
        check(fake.sources.equals(Collections.nCopies(plan.peers.size(), run)), "Durchgang und Anzahl");
        for (String ip : plan.peers) {
            String result = online.equals(ip) ? " 1357 [drucker.lan]" : " -1 []";
            check(fake.results.contains(ip + result), "Rückmeldung für " + ip);
        }
        check(fake.errors.isEmpty(), "Zeitüberschreitungen sind keine Abbruchfehler");
        try {
            run.start();
            throw new AssertionError("Doppelstart akzeptiert");
        } catch (IllegalStateException expected) {
            checks++;
        }
    }

    private static void withoutNames() throws Exception {
        Fake fake = new Fake(ip -> 77);
        ScanRun run = new ScanRun(ONE, "10.1.1.1", 500, false, fake, fake);
        run.start();
        awaitEnd(run);
        check(fake.pings.equals(ONE.peers), "Externes Gateway nicht hinzufügen");
        check(fake.lookups.isEmpty(), "Namensauflösung ausgeschaltet");
        check(fake.results.equals(Collections.singletonList(PEER + " 77 []")), "Treffer ohne Namen");
        check(fake.errors.isEmpty(), "Unerwarteter Fehler");
    }

    private static void failure(boolean denied) throws Exception {
        Fake fake = new Fake(ip -> {
            if (denied) throw new SecurityException();
            throw new IOException("simulierter Fehler");
        });
        ScanRun run = new ScanRun(Ipv4Plan.create("10.0.0.1", 29), null, 800, true, fake, fake);
        run.start();
        awaitEnd(run);
        check(fake.sources.equals(Collections.singletonList(run)), "Genau eine Fehlerrückmeldung");
        check(fake.results.isEmpty() && fake.lookups.isEmpty(), "Keine Treffer bei Abbruchfehler");
        check(fake.errors.size() == 1 && fake.errors.get(0).contains(denied ? "verweigert" : "Ping"),
                "Verständlicher Fehlertext für " + (denied ? "Berechtigung" : "E/A"));
    }

    private static void cancelDuring(boolean duringLookup) throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Runnable block = () -> {
            entered.countDown();
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
        };
        Fake fake = new Fake(ip -> {
            if (!duringLookup) block.run();
            return 500;
        }) {
            @Override public String lookup(String ip) {
                if (duringLookup) block.run();
                return super.lookup(ip);
            }
        };
        ScanRun run = new ScanRun(ONE, PEER, 900, true, fake, fake);
        run.start();
        try {
            check(entered.await(5, TimeUnit.SECONDS), "Simulierte Abfrage nicht erreicht");
        } finally {
            run.cancel();
            release.countDown();
        }
        awaitEnd(run);
        check(fake.pings.equals(ONE.peers), "Abbruch im laufenden Durchgang");
        check(fake.lookups.size() == (duringLookup ? 1 : 0), "Keine Folgeabfrage nach Abbruch");
        check(fake.sources.isEmpty(), "Keine verspäteten Ergebnisse oder Fehler");
    }

    private static void inactive(boolean cancelBeforeStart) throws Exception {
        Fake fake = new Fake(ip -> 1);
        Ipv4Plan plan = cancelBeforeStart ? ONE : Ipv4Plan.create(ONE.local, 32);
        ScanRun run = new ScanRun(plan, PEER, 500, true, fake, fake);
        if (cancelBeforeStart) run.cancel();
        run.start();
        awaitEnd(run);
        check(fake.pings.isEmpty() && fake.lookups.isEmpty() && fake.sources.isEmpty(),
                "Keine Arbeit bei leerem oder zuvor abgebrochenem Durchgang");
    }

    public static void main(String[] args) throws Exception {
        mixedResults();
        withoutNames();
        failure(true);
        failure(false);
        cancelDuring(false);
        cancelDuring(true);
        inactive(true);
        inactive(false);
        System.out.println("ScanRunTest OK (" + checks + " Prüfungen)");
    }
}
