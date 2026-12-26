package de.cm.ipscanner;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** Ein vom Nutzer gestarteter Durchgang. Neue Ziele gibt ausschließlich der WLAN-Plan vor. */
final class ScanRun {
    interface Probe {
        long ping(String ip, int timeout) throws IOException;
        String lookup(String ip);
    }
    interface Sink {
        void checked(ScanRun run, String ip, long micros, String name);
        void failed(ScanRun run, String message);
    }
    private final List<String> peers;
    private final int timeout;
    private final boolean names;
    private final Probe probe;
    private final Sink sink;
    private final AtomicBoolean stopped = new AtomicBoolean();
    private final AtomicInteger next = new AtomicInteger();
    private final ExecutorService pool = Executors.newFixedThreadPool(12);
    private final AtomicBoolean started = new AtomicBoolean();

    ScanRun(Ipv4Plan plan, String router, int timeout, boolean names, Probe probe, Sink sink) {
        this.peers = new ArrayList<>(plan.peers);
        if (peers.remove(router)) peers.add(0, router);
        this.timeout = timeout;
        this.names = names;
        this.probe = probe;
        this.sink = sink;
    }

    void start() {
        if (!started.compareAndSet(false, true)) throw new IllegalStateException();
        try {
            for (int i = 0; i < Math.min(peers.size(), 12) && !stopped.get(); i++) {
                final int delay = i * 32;
                pool.submit(() -> work(delay));
            }
        } catch (java.util.concurrent.RejectedExecutionException racedStop) {
            if (!stopped.get()) throw racedStop;
        } finally {
            pool.shutdown();
        }
    }

    private void work(int delay) {
        try {
            Thread.sleep(delay);
            while (!stopped.get()) {
                int i = next.getAndIncrement();
                if (i >= peers.size()) return;
                String ip = peers.get(i);
                long t = System.nanoTime();
                long micros = probe.ping(ip, timeout);
                if (stopped.get()) return;
                String name = micros >= 0 && names ? probe.lookup(ip) : "";
                if (stopped.get()) return;
                sink.checked(this, ip, micros, name);
                // Auch bei vielen schnellen Antworten bleibt die Abfragerate begrenzt.
                long rest = 320 - (System.nanoTime() - t) / 1_000_000;
                if (rest > 0) Thread.sleep(rest);
            }
        } catch (InterruptedException stoppedByUser) {
            Thread.currentThread().interrupt();
        } catch (SecurityException denied) {
            fail("Android hat den lokalen Netzwerkzugriff verweigert.");
        } catch (IOException | RuntimeException error) {
            fail("Ping ist nicht möglich. Prüfe WLAN und Netzwerkberechtigung.");
        }
    }

    private void fail(String message) {
        if (stopped.compareAndSet(false, true)) {
            sink.failed(this, message);
            pool.shutdownNow();
        }
    }
    void cancel() {
        stopped.set(true);
        pool.shutdownNow();
    }
}
