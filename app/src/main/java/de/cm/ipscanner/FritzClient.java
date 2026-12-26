package de.cm.ipscanner;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Nutzerinitiierter, lesender TR-064-Abruf am privaten WLAN-Gateway. Alle Methoden
 * außer cancel() laufen auf einem Hintergrundthread. Keine globalen TLS-Einstellungen.
 * https://fritz.support/resources/TR-064_First_Steps.pdf
 */
final class FritzClient {
    static final class Host {
        final String ip;
        String mac = "", name = "", model = "", manufacturer = "", deviceClass = "", webUrl = "";
        String connection = "", parent = "", parentIp = "";
        int mbps;
        boolean active;
        Boolean reserved;
        final List<String> interfaces = new ArrayList<>();
        Host(String ip) { this.ip = ip; }
    }

    static final class Result {
        final List<Host> hosts;
        final List<String> reservedIps;
        final String routerName, warning;

        Result(List<Host> hosts, List<String> reservedIps, String routerName, String warning) {
            this.hosts = Collections.unmodifiableList(new ArrayList<>(hosts));
            this.reservedIps = Collections.unmodifiableList(new ArrayList<>(reservedIps));
            this.routerName = routerName;
            this.warning = warning;
        }
    }

    private static final int PORT = 49443, TIMEOUT = 5000;
    private static final String UNREACHABLE =
            "FRITZ!Box nicht erreichbar. Prüfe WLAN und „Zugriff für Anwendungen zulassen“ (TR-064).";
    private static final String CHANGED =
            "Zertifikat abweichend oder ungültig. Prüfe den Fingerabdruck erneut.";
    private static final String AUTH =
            "Anmeldung fehlgeschlagen. Prüfe FRITZ!Box-Benutzer, Kennwort und Zugriffsrechte.";
    private static final String CANCELLED = "Routerabruf abgebrochen.";
    private static final String HOSTS = "urn:dslforum-org:service:Hosts:1";
    private static final String CONFIG = "urn:dslforum-org:service:LANHostConfigManagement:1";
    private static final String HOSTS_PATH = "/upnp/control/hosts";
    private static final String CONFIG_PATH = "/upnp/control/lanhostconfigmgm";
    private final WifiLan lan;
    private volatile Socket probe;
    private volatile HttpsURLConnection active;
    private volatile boolean cancelled;
    private long deadline;

    FritzClient(WifiLan lan) { this.lan = lan; }

    void cancel() {
        cancelled = true;
        Socket socket = probe;
        if (socket != null) try { socket.close(); } catch (IOException ignored) {}
        HttpsURLConnection c = active;
        if (c != null) c.disconnect();
    }

    private void begin() throws IOException {
        if (lan == null || lan.gateway.equals(lan.plan.local) || !lan.plan.containsHost(lan.gateway))
            throw new IOException("Kein erreichbarer Router im lokalen Suchbereich.");
        deadline = System.nanoTime() + 30_000_000_000L;
        check();
    }

    private void check() throws IOException {
        if (cancelled || Thread.currentThread().isInterrupted()) throw new IOException(CANCELLED);
        if (System.nanoTime() - deadline >= 0) throw new IOException(UNREACHABLE);
    }

    private static String pin(Certificate cert) throws GeneralSecurityException {
        String digest = FritzDigest.hex(MessageDigest.getInstance("SHA-256").digest(cert.getEncoded()));
        StringBuilder text = new StringBuilder(95);
        for (int i = 0; i < digest.length(); i += 2) {
            if (i > 0) text.append(':');
            text.append(digest, i, i + 2);
        }
        return text.toString().toUpperCase(Locale.ROOT);
    }

    /** Beim ersten Kontakt nur das Zertifikat erfassen und den Handshake ausdrücklich abbrechen. */
    private static final class PinTrust implements X509TrustManager {
        final String expected;
        String seen;

        PinTrust(String expected) { this.expected = expected; }

        @Override public void checkClientTrusted(X509Certificate[] chain, String authType)
                throws CertificateException { throw new CertificateException(); }

        @Override public void checkServerTrusted(X509Certificate[] chain, String authType)
                throws CertificateException {
            if (chain == null || chain.length == 0) throw new CertificateException();
            try {
                chain[0].checkValidity();
                seen = pin(chain[0]);
            } catch (GeneralSecurityException invalid) {
                throw new CertificateException();
            }
            if (expected == null || !expected.equals(seen)) throw new CertificateException();
        }

        @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }

        SSLSocketFactory factory() throws GeneralSecurityException {
            SSLContext tls = SSLContext.getInstance("TLS");
            tls.init(null, new TrustManager[]{this}, null);
            return tls.getSocketFactory();
        }
    }

    String fingerprint() throws IOException {
        begin();
        PinTrust preview = new PinTrust(null);
        try (Socket raw = lan.network.getSocketFactory().createSocket()) {
            probe = raw;
            check();
            raw.connect(new InetSocketAddress(lan.gateway, PORT), TIMEOUT);
            raw.setSoTimeout(TIMEOUT);
            try (SSLSocket ssl = (SSLSocket)preview.factory().createSocket(raw, lan.gateway, PORT, true)) {
                ssl.setSoTimeout(TIMEOUT);
                ssl.startHandshake();
            }
        } catch (GeneralSecurityException | IOException | RuntimeException unavailable) {
            check();
            if (preview.seen != null) return preview.seen;
        } finally {
            probe = null;
        }
        throw new IOException(UNREACHABLE);
    }

    Result read(String fingerprint, String username, String password) throws IOException {
        begin();
        if (fingerprint == null || !fingerprint.matches("(?:[0-9A-F]{2}:){31}[0-9A-F]{2}"))
            throw new IOException(CHANGED);
        if (username == null || password == null || username.trim().isEmpty() || password.isEmpty()
                || username.length() > 128 || password.length() > 256 || username.indexOf(':') >= 0)
            throw new IOException("Gib den FRITZ!Box-Benutzer und das Kennwort ein.");
        // Zugangsdaten sind ausschließlich lokale Parameter dieses Abrufs.
        Request request = new Request(fingerprint, username, password);
        String warning = "";
        String hostPath = request.listPath(false);
        Map<String,Host> rows = FritzData.hosts(request.get(hostPath, 2_000_000), lan.plan, lan.gateway);
        String routerName = "FRITZ!Box";
        try {
            String meshPath = request.listPath(true);
            routerName = FritzData.mesh(request.get(meshPath, 4_000_000), rows, lan.gateway);
        } catch (IOException unsupported) {
            check();
            if (CHANGED.equals(unsupported.getMessage())) throw unsupported;
            warning = "Mesh-Daten nicht verfügbar. ";
        }
        List<String> reservations = Collections.emptyList();
        try {
            String reply = request.soap(CONFIG_PATH, CONFIG, "GetInfo");
            reservations = FritzData.reservations(reply, rows, lan.plan);
        } catch (IOException unsupported) {
            check();
            if (CHANGED.equals(unsupported.getMessage())) throw unsupported;
        }
        if (reservations.isEmpty()) warning += "Der Router hat keine auswertbare Reservierungsliste geliefert.";
        check();
        return new Result(new ArrayList<>(rows.values()), reservations, routerName, warning.trim());
    }

    private final class Request {
        final String fingerprint, user, password;
        final PinTrust trust;
        final SSLSocketFactory factory;

        Request(String fingerprint, String user, String password) throws IOException {
            this.fingerprint = fingerprint;
            this.user = user;
            this.password = password;
            trust = new PinTrust(fingerprint);
            try { factory = trust.factory(); }
            catch (GeneralSecurityException unavailable) { throw new IOException(CHANGED); }
        }

        String listPath(boolean mesh) throws IOException {
            String kind = mesh ? "Mesh" : "Host";
            String reply = soap(HOSTS_PATH, HOSTS, "X_AVM-DE_Get" + kind + "ListPath");
            return FritzData.listPath(reply, mesh);
        }

        String get(String path, int max) throws IOException {
            return exchange(path, "", null, max);
        }

        String soap(String path, String service, String action) throws IOException {
            String xml = "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                    + "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\""
                    + " s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">"
                    + "<s:Body><u:" + action + " xmlns:u=\"" + service + "\"/></s:Body></s:Envelope>";
            return exchange(path, "\"" + service + "#" + action + "\"",
                    xml.getBytes(StandardCharsets.UTF_8), 128_000);
        }

        String exchange(String path, String action, byte[] payload, int max) throws IOException {
            String method = payload == null ? "GET" : "POST";
            String auth = null;
            // Pro Anfrage maximal ein Digest-Antwortversuch. Keine Weiterleitungen, kein Basic.
            for (int round = 0; round < 2; round++) {
                check();
                HttpsURLConnection c = null;
                int status;
                String challenge;
                try {
                    URL target = new URL("https", lan.gateway, PORT, path);
                    c = (HttpsURLConnection)lan.network.openConnection(target, Proxy.NO_PROXY);
                    active = c;
                    check();
                    c.setSSLSocketFactory(factory);
                    c.setHostnameVerifier((host, session) -> {
                        if (!lan.gateway.equals(host)) return false;
                        try { return fingerprint.equals(pin(session.getPeerCertificates()[0])); }
                        catch (GeneralSecurityException | IOException | RuntimeException invalid) { return false; }
                    });
                    c.setInstanceFollowRedirects(false);
                    c.setUseCaches(false);
                    c.setConnectTimeout(TIMEOUT);
                    c.setReadTimeout(TIMEOUT);
                    c.setRequestMethod(method);
                    c.setRequestProperty("Accept-Encoding", "identity");
                    c.setRequestProperty("Cache-Control", "no-store");
                    if (auth != null) c.setRequestProperty("Authorization", auth);
                    if (payload != null) {
                        c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
                        c.setRequestProperty("SOAPAction", action);
                        c.setDoOutput(true);
                        try (OutputStream out = c.getOutputStream()) { out.write(payload); }
                    }
                    status = c.getResponseCode();
                    if (status == 200) {
                        if (c.getContentLengthLong() > max) throw new IOException();
                        try (InputStream input = c.getInputStream()) {
                            ByteArrayOutputStream data = new ByteArrayOutputStream();
                            byte[] buf = new byte[8192];
                            int n;
                            while ((n = input.read(buf)) != -1) {
                                check();
                                if (n > max - data.size()) throw new IOException();
                                data.write(buf, 0, n);
                            }
                            return data.toString("UTF-8");
                        }
                    }
                    challenge = c.getHeaderField("WWW-Authenticate");
                } catch (IOException | RuntimeException failed) {
                    check();
                    if (trust.seen != null && !fingerprint.equals(trust.seen)) throw new IOException(CHANGED);
                    throw new IOException(UNREACHABLE);
                } finally {
                    active = null;
                    if (c != null) c.disconnect();
                }
                if (status == 401 && round == 0) {
                    auth = FritzDigest.response(challenge, user, password, method, path);
                } else if (status == 401 || status == 403) {
                    throw new IOException(AUTH);
                } else if (status == 503) {
                    throw new IOException("Die FRITZ!Box ist ausgelastet. Bitte später erneut versuchen.");
                } else {
                    throw new IOException("TR-064-Abruf nicht möglich. Prüfe Benutzerrechte und FRITZ!OS.");
                }
            }
            throw new IOException(AUTH);
        }
    }
}
