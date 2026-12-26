package de.cm.ipscanner;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ext.SdkExtensions;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Ein Suchlauf nach per DNS-SD angekündigten Webseiten. Öffnet selbst keine Webseite. */
final class WebDiscovery {
    interface Listener {
        void found(String ip, boolean https, int port, String serviceName, String model, String path);
        void warning(String message);
    }

    private static final String UNAVAILABLE = "Die Suche nach Weboberflächen ist nicht verfügbar.";
    private static final int MAX_PER_TYPE = 32;
    private final Context app;
    private final WifiLan lan;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<Browser> browsers = new HashSet<>();
    private final ArrayDeque<Resolution> pending = new ArrayDeque<>();
    private final Set<Resolution> active = new HashSet<>();
    private NsdManager nsd;
    private WifiManager.MulticastLock lock;
    private boolean started, stopped, warned;

    WebDiscovery(Context ctx, WifiLan lan, Listener listener) {
        app = ctx.getApplicationContext();
        this.lan = lan;
        this.listener = listener;
    }

    void start() {
        if (started || stopped) return;
        started = true;
        try {
            nsd = app.getSystemService(NsdManager.class);
            if (nsd == null) {
                warn(UNAVAILABLE);
                stop();
                return;
            }
            if (!checkNetwork()) return;
            // Ab T-Erweiterung 7 verwaltet Android den Multicast-Empfang im Vordergrund.
            if (Build.VERSION.SDK_INT < 33 || SdkExtensions.getExtensionVersion(33) < 7) {
                WifiManager wifi = app.getSystemService(WifiManager.class);
                if (wifi == null) {
                    warn(UNAVAILABLE);
                    stop();
                    return;
                }
                lock = wifi.createMulticastLock("CM-IP-Scanner:DNS-SD");
                lock.setReferenceCounted(false);
                lock.acquire();
            }
            new Browser(false).start();
            new Browser(true).start();
            if (browsers.isEmpty()) stop();
        } catch (RuntimeException unavailable) {
            warn(UNAVAILABLE);
            stop();
        }
    }

    void stop() {
        if (stopped) return;
        stopped = true;
        main.removeCallbacksAndMessages(null);
        for (Browser browser : browsers) {
            try { nsd.stopServiceDiscovery(browser); } catch (RuntimeException ignored) {}
        }
        browsers.clear();
        pending.clear();
        for (Resolution item : active) item.cancel();
        active.clear();
        if (lock != null) {
            try { if (lock.isHeld()) lock.release(); } catch (RuntimeException ignored) {}
            lock = null;
        }
    }

    private void warn(String message) {
        if (warned || stopped) return;
        warned = true;
        listener.warning(message);
    }

    // Vor Android 13 kann NSD weder an ein WLAN gebunden noch die Herkunft geprüft werden.
    @SuppressWarnings("deprecation")
    private boolean checkNetwork() {
        if (Build.VERSION.SDK_INT >= 33) return true;
        try {
            ConnectivityManager cm = app.getSystemService(ConnectivityManager.class);
            boolean single = lan.sameAs(WifiLan.current(cm));
            for (Network network : cm.getAllNetworks()) {
                if (network.equals(lan.network)) continue;
                NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                        || caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                        || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                        || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) single = false;
            }
            if (single) return true;
        } catch (RuntimeException unavailable) {
            // Bei einem Netzwechsel kann Android bereits die Verbindungsdaten entfernt haben.
        }
        warn("Websuche gestoppt. Das WLAN ist nicht eindeutig.");
        stop();
        return false;
    }

    private boolean belongsToLan(NsdServiceInfo service) {
        return Build.VERSION.SDK_INT < 33 || lan.network.equals(service.getNetwork());
    }

    private final class Browser implements NsdManager.DiscoveryListener {
        final boolean https;
        final Set<String> seen = new HashSet<>();

        Browser(boolean https) { this.https = https; }

        void start() {
            if (stopped) return;
            String type = https ? "_https._tcp" : "_http._tcp";
            try {
                if (Build.VERSION.SDK_INT >= 33) {
                    nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, lan.network, Runnable::run, this);
                } else {
                    nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, this);
                }
                browsers.add(this);
            } catch (RuntimeException unavailable) {
                warn("Android konnte die Suche nach " + (https ? "HTTPS" : "HTTP") + " nicht starten.");
            }
        }

        @Override public void onStartDiscoveryFailed(String type, int error) {
            main.post(() -> {
                if (!browsers.remove(this)) return;
                warn(browsers.isEmpty() ? UNAVAILABLE : "Die Suche nach Weboberflächen ist eingeschränkt.");
                if (browsers.isEmpty()) stop();
            });
        }

        @Override public void onServiceFound(NsdServiceInfo service) {
            main.post(() -> {
                if (!browsers.contains(this) || !belongsToLan(service)) return;
                String name = service.getServiceName();
                if (name == null || name.isEmpty() || seen.size() >= MAX_PER_TYPE
                        || !seen.add(name.toLowerCase(Locale.ROOT))) return;
                pending.add(new Resolution(service, https));
                next();
            });
        }

        @Override public void onDiscoveryStarted(String type) {}
        @Override public void onDiscoveryStopped(String type) {}
        @Override public void onStopDiscoveryFailed(String type, int error) {}
        @Override public void onServiceLost(NsdServiceInfo service) {}
    }

    @SuppressWarnings("deprecation")
    private void next() {
        // Ältere NSD-Implementierungen lassen nur eine Auflösung gleichzeitig zu.
        int limit = Build.VERSION.SDK_INT >= 34 ? 6 : 1;
        while (!stopped && !pending.isEmpty() && active.size() < limit && checkNetwork()) {
            Resolution item = pending.remove();
            active.add(item);
            try {
                if (Build.VERSION.SDK_INT >= 34) item.watch();
                else nsd.resolveService(item.service, item);
            } catch (RuntimeException unavailable) {
                active.remove(item);
                warn("Android konnte einzelne Webdienste nicht auflösen.");
            }
        }
    }

    private final class Resolution implements NsdManager.ResolveListener, Runnable {
        final NsdServiceInfo service;
        final boolean https;
        Runnable unregister;

        Resolution(NsdServiceInfo service, boolean https) {
            this.service = service;
            this.https = https;
        }

        @android.annotation.TargetApi(34)
        void watch() {
            NsdManager.ServiceInfoCallback callback = new NsdManager.ServiceInfoCallback() {
                @Override public void onServiceUpdated(NsdServiceInfo result) {
                    // Nach IPv6 kann die IPv4-Adresse in einem späteren Update eintreffen.
                    if (publish(result)) run();
                }
                @Override public void onServiceLost() { run(); }
                @Override public void onServiceInfoCallbackRegistrationFailed(int error) {
                    unregister = null;
                    if (active.contains(Resolution.this)) warn("Webdienste nur teilweise verfügbar.");
                    run();
                }
                @Override public void onServiceInfoCallbackUnregistered() {}
            };
            nsd.registerServiceInfoCallback(service, main::post, callback);
            unregister = () -> nsd.unregisterServiceInfoCallback(callback);
            main.postDelayed(this, 2000);
        }

        @Override public void onServiceResolved(NsdServiceInfo result) {
            main.post(() -> { publish(result); run(); });
        }

        @Override public void onResolveFailed(NsdServiceInfo service, int error) {
            main.post(this);
        }

        @SuppressWarnings("deprecation")
        boolean publish(NsdServiceInfo result) {
            if (!active.contains(this) || !belongsToLan(result) || !checkNetwork()) return false;
            int port = result.getPort();
            if (port < 1 || port > 65535) return false;
            List<InetAddress> addresses = Build.VERSION.SDK_INT >= 34
                    ? result.getHostAddresses() : Collections.singletonList(result.getHost());
            Map<String, byte[]> txt = result.getAttributes();
            String model = attribute(txt, "model", "ty", "board", "chip");
            String path = attribute(txt, "path");
            boolean found = false;
            for (InetAddress address : addresses) {
                if (stopped || !(address instanceof Inet4Address)) continue;
                String ip = address.getHostAddress();
                if (lan.plan.local.equals(ip) || !lan.plan.containsHost(ip)) continue;
                listener.found(ip, https, port, service.getServiceName(), model, path.isEmpty() ? "/" : path);
                found = true;
            }
            return found;
        }

        void cancel() {
            main.removeCallbacks(this);
            if (unregister != null) {
                try { unregister.run(); } catch (RuntimeException ignored) {}
                unregister = null;
            }
        }

        @Override public void run() {
            if (!active.remove(this)) return;
            cancel();
            next();
        }
    }

    private static String attribute(Map<String, byte[]> txt, String... keys) {
        for (String key : keys) {
            for (Map.Entry<String, byte[]> entry : txt.entrySet()) {
                byte[] value = entry.getValue();
                if (!key.equalsIgnoreCase(entry.getKey()) || value == null) continue;
                String text = new String(value, StandardCharsets.UTF_8).trim();
                if (!text.isEmpty()) return text;
            }
        }
        return "";
    }
}
