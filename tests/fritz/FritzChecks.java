package de.cm.ipscanner;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.FileInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.SocketFactory;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

/** Testadapter. Netzaufrufe der Produktionsklasse erreichen ausschließlich den lokalen Testserver. */
final class WifiLan {
    final String gateway = "192.168.42.1";
    final Ipv4Plan plan = Ipv4Plan.create("192.168.42.2", 24);
    final WifiLan network = this;
    final InetSocketAddress loop;
    WifiLan(int port) throws IOException {
        loop = new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port);
    }
    SocketFactory getSocketFactory() {
        return new SocketFactory() {
            @Override public Socket createSocket() {
                return new Socket(Proxy.NO_PROXY) {
                    @Override public void connect(SocketAddress target, int timeout) throws IOException {
                        if (!new InetSocketAddress(gateway, 49443).equals(target)) throw new AssertionError();
                        super.connect(loop, timeout);
                    }
                };
            }
            @Override public Socket createSocket(String h, int p) { throw new AssertionError(); }
            @Override public Socket createSocket(InetAddress h, int p) { throw new AssertionError(); }
            @Override public Socket createSocket(String h, int p, InetAddress a, int b) { throw new AssertionError(); }
            @Override public Socket createSocket(InetAddress h, int p, InetAddress a, int b) { throw new AssertionError(); }
        };
    }
    URLConnection openConnection(URL url, Proxy proxy) throws IOException {
        if (!gateway.equals(url.getHost()) || url.getPort() != 49443 || !"https".equals(url.getProtocol())
                || proxy != Proxy.NO_PROXY) throw new AssertionError();
        return new URL("https", "127.0.0.1", loop.getPort(), url.getFile()).openConnection(proxy);
    }
}

public final class FritzChecks {
    private static int checked;
    private static final String A = "192.168.42.11", B = "192.168.42.12";
    private static final String HOSTS = """
        <List>
        <Item><IPAddress>192.168.42.11</IPAddress><Active>1</Active><HostName>Flur</HostName>
        <InterfaceType>Ethernet</InterfaceType><MACAddress>02:1a:2b:3c:4d:aa</MACAddress>
        <X_AVM-DE_Model>FRITZ!Repeater 1200 AX</X_AVM-DE_Model>
        <X_AVM-DE_Speed>1000</X_AVM-DE_Speed>
        <X_AVM-DE_MACAddressList>02:1A:2B:3C:4D:11</X_AVM-DE_MACAddressList>
        <X_AVM-DE_URL>http://192.168.42.11/?token=hide</X_AVM-DE_URL>
        <X_AVM-DE_URLParameters>token=hide</X_AVM-DE_URLParameters></Item>
        <Item><IPAddress>192.168.42.12</IPAddress><Active>1</Active>
        <X_AVM-DE_FriendlyName>Küche &amp; Flur</X_AVM-DE_FriendlyName>
        <X_AVM-DE_URL>http://192.168.42.41/</X_AVM-DE_URL>
        <MACAddress>02-1a-2b-3c-4d-12</MACAddress></Item>
        <Item><IPAddress>192.168.42.12</IPAddress><Active>0</Active></Item>
        <Item><IPAddress>192.168.42.13</IPAddress><Active>0</Active><InterfaceType>802.11</InterfaceType></Item>
        <Item><IPAddress>192.168.42.1</IPAddress><Active>1</Active></Item>
        <Item><IPAddress>192.168.42.2</IPAddress><Active>1</Active></Item>
        <Item><IPAddress>192.168.43.4</IPAddress><Active>1</Active></Item>
        <Item><IPAddress>192.168.42.5</IPAddress><X_AVM-DE_VPN>1</X_AVM-DE_VPN></Item>
        <Item><IPAddress>192.168.42.0</IPAddress></Item>
        </List>
        """;
    private static final String MESH = """
        {"nodes":[
        {"uid":"root","device_model":"FRITZ!Box 7590","mesh_role":"master","node_interfaces":[
         {"node_links":[{"node_1_uid":"root","node_2_uid":"bridge","type":"LAN","state":"CONNECTED"},
                        {"node_1_uid":"root","node_2_uid":"client","type":"WLAN","state":"DISCONNECTED"}]}]},
        {"uid":"bridge","device_name":"Flur","mesh_role":"slave","node_interfaces":[
         {"mac_address":"02:1A:2B:3C:4D:11","node_links":[
          {"node_1_uid":"client","node_2_uid":"bridge","type":"WLAN","state":"CONNECTED",
            "cur_data_rate_tx":80000,"cur_data_rate_rx":144000}]}]},
        {"uid":"client","device_mac_address":"02:1A:2B:3C:4D:12","device_manufacturer":"Beispiel",
         "device_class":"Printer","device_model":"Drucker K2","node_interfaces":[]}]}
        """;
    private static final String H = "/devicehostlist.lua?sid=0000000000000001";
    private static final String M = "/meshlist.lua?sid=0000000000000002";
    private static final String CONFIG = "<GetInfoResponse><NewReservedAddresses>192.168.42.12,192.168.42.90"
            + "</NewReservedAddresses></GetInfoResponse>";
    private static final String CHALLENGE = "Digest realm=\"Test, Zone\", nonce=\"ab1234\", algorithm=MD5";
    private static final String CONTROL = "/upnp/control/hosts";
    private static final String SECRET = "fiktiv für Test";
    private static final String USER = "Testkonto";

    private static void ok(boolean done) {
        checked++;
        if (!done) throw new AssertionError("Prüfung " + checked);
    }

    private interface Checked { void run() throws Exception; }
    private static void reject(Checked invalid) throws Exception {
        try {
            invalid.run();
            throw new AssertionError("Ungültige Eingabe akzeptiert");
        } catch (IOException expected) {
            ok(!expected.getMessage().contains(SECRET) && !expected.getMessage().contains("sid="));
        }
    }

    private static String list(boolean mesh, String path) {
        String tag = "NewX_AVM-DE_" + (mesh ? "Mesh" : "Host") + "ListPath";
        return "<s:Envelope xmlns:s='urn:test'><s:Body><" + tag + ">" + path + "</" + tag + "></s:Body></s:Envelope>";
    }

    private static void data() throws Exception {
        WifiLan lan = new WifiLan(0);
        Map<String,FritzClient.Host> hosts = FritzData.hosts(HOSTS, lan.plan, lan.gateway);
        ok(hosts.size() == 3);
        FritzClient.Host first = hosts.get(A), second = hosts.get(B);
        ok(first.active && first.mbps == 1000 && first.connection.equals("LAN"));
        ok(first.webUrl.equals("http://" + A + "/") && !first.webUrl.contains("token"));
        ok(second.active && second.mac.equals("02:1A:2B:3C:4D:12") && second.webUrl.isEmpty());
        ok(second.name.equals("Küche & Flur"));
        ok(!hosts.get("192.168.42.13").active && hosts.get("192.168.42.13").connection.isEmpty());
        ok(FritzData.mesh(MESH, hosts, lan.gateway).equals("FRITZ!Box 7590"));
        ok(first.parentIp.equals(lan.gateway) && second.parentIp.equals(A) && second.parent.equals("Flur"));
        ok(second.connection.equals("WLAN") && second.mbps == 144);
        ok(second.model.equals("Drucker K2") && second.manufacturer.equals("Beispiel") && second.deviceClass.equals("Printer"));
        ok(FritzData.reservations("<GetInfoResponse/>", hosts, lan.plan).isEmpty() && first.reserved == null);
        ok(FritzData.reservations(CONFIG, hosts, lan.plan).equals(Arrays.asList(B, "192.168.42.90")));
        ok(Boolean.FALSE.equals(first.reserved) && Boolean.TRUE.equals(second.reserved));
        ok(FritzData.listPath(list(false,H), false).equals(H));
        ok(FritzData.listPath(list(true,M), true).equals(M));
        for (String invalid : new String[]{M, "https://falsch.invalid/" + H, "/" + H, "/../" + H,
                "/devicehostlist.lua?sid=123", H + "&amp;action=unexpected"}) {
            reject(() -> FritzData.listPath(list(false,invalid), false));
        }
        reject(() -> FritzData.hosts("<!DOCTYPE x><List/>",lan.plan,lan.gateway));
        reject(() -> FritzData.hosts("<html/>",lan.plan,lan.gateway));
        reject(() -> FritzData.hosts("<x>".repeat(34) + "</x>".repeat(34),lan.plan,lan.gateway));
        reject(() -> FritzData.mesh("{\"nodes\":[{}]}",hosts,lan.gateway));
        reject(() -> FritzData.mesh("[".repeat(65) + "]".repeat(65),hosts,lan.gateway));
        reject(() -> FritzDigest.response("Basic abc", USER, SECRET, "POST", CONTROL));
        reject(() -> FritzDigest.response(CHALLENGE, "test\n", SECRET, "POST", CONTROL));
        reject(() -> FritzDigest.response(CHALLENGE + ", qop=\"auth-int\"", USER, SECRET, "POST", CONTROL));
        String digest = FritzDigest.response(CHALLENGE + ", qop=\"auth,auth-int\"", USER, SECRET, "POST", CONTROL);
        ok(digest.contains("nc=00000001") && digest.contains("qop=auth") && !digest.contains(SECRET));
    }

    private static String md5(String value) {
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("MD5")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException unavailable) { throw new AssertionError(unavailable); }
    }
    private static void transport() throws Exception {
        char[] pass = System.getenv("FRITZ_QA_PW").toCharArray();
        KeyStore store = KeyStore.getInstance("PKCS12");
        try (FileInputStream file = new FileInputStream("fixture.p12")) { store.load(file, pass); }
        KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(store, pass);
        SSLContext ssl = SSLContext.getInstance("TLS");
        ssl.init(keys.getKeyManagers(), null, null);
        HttpsServer server = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(ssl));
        WifiLan lan = new WifiLan(server.getAddress().getPort());
        AtomicInteger requests = new AtomicInteger(), mode = new AtomicInteger();
        String ha1 = md5(USER + ":Test, Zone:" + SECRET);
        String expected = md5(ha1 + ":ab1234:" + md5("POST:" + CONTROL));
        server.createContext("/", x -> {
            try {
                requests.incrementAndGet();
                String path = x.getRequestURI().toASCIIString();
                String auth = x.getRequestHeaders().getFirst("Authorization");
                String action = x.getRequestHeaders().getFirst("SOAPAction");
                String xml = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                String body;
                if (mode.get() == 1) {
                    x.getResponseHeaders().set("Location", "/redirect");
                    x.sendResponseHeaders(302, -1);
                    return;
                }
                if (CONTROL.equals(path)) {
                    String required = expected;
                    if (mode.get() == 3 && auth != null) {
                        Matcher cnonce = Pattern.compile("cnonce=\"([a-f0-9]{32})\"").matcher(auth);
                        if (!cnonce.find() || !auth.contains("nc=00000001") || !auth.contains("qop=auth"))
                            throw new AssertionError();
                        required = md5(ha1 + ":ab1234:00000001:" + cnonce.group(1) + ":auth:" + md5("POST:" + CONTROL));
                    }
                    if (auth == null || !auth.contains("response=\"" + required + "\"")) {
                        x.getResponseHeaders().set("WWW-Authenticate", CHALLENGE + (mode.get() == 3 ? ",qop=\"auth\"" : ""));
                        x.sendResponseHeaders(401, -1);
                        return;
                    }
                    if (!"POST".equals(x.getRequestMethod()) || auth.contains(SECRET) || xml.contains(SECRET))
                        throw new AssertionError();
                    boolean mesh = action.contains("GetMeshListPath");
                    if (!action.contains(mesh ? "GetMeshListPath" : "GetHostListPath"))
                        throw new AssertionError();
                    body = list(mesh, mesh ? M : H);
                } else if (H.equals(path)) body = HOSTS;
                else if (M.equals(path)) body = mode.get() == 2 ? "{}" : MESH;
                else if ("/upnp/control/lanhostconfigmgm".equals(path) && action.contains("#GetInfo")) {
                    if (mode.get() == 4) {
                        x.sendResponseHeaders(403, -1);
                        return;
                    }
                    body = CONFIG;
                }
                else throw new AssertionError("Unzulässige Anfrage");
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                x.sendResponseHeaders(200, bytes.length);
                x.getResponseBody().write(bytes);
            } finally { x.close(); }
        });
        server.start();
        try {
            FritzClient client = new FritzClient(lan);
            String pin = client.fingerprint();
            String known = java.util.HexFormat.ofDelimiter(":").withUpperCase().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(store.getCertificate("localhost").getEncoded()));
            ok(known.equals(pin));
            ok(requests.get() == 0);
            reject(() -> client.read("", USER, SECRET));
            reject(() -> client.read(pin, USER, ""));
            String changed = (pin.startsWith("A") ? "B" : "A") + pin.substring(1);
            reject(() -> client.read(changed, USER, SECRET));
            ok(requests.get() == 0);
            FritzClient.Result result = client.read(pin, USER, SECRET);
            ok(requests.get() == 7 && result.hosts.size() == 3 && result.warning.isEmpty());
            ok(result.routerName.equals("FRITZ!Box 7590") && result.reservedIps.contains(B));
            int before = requests.get();
            reject(() -> client.read(pin, USER, "unpassend"));
            ok(requests.get() == before + 2);
            mode.set(1);
            before = requests.get();
            reject(() -> client.read(pin, USER, SECRET));
            ok(requests.get() == before + 1);
            mode.set(2);
            result = client.read(pin, USER, SECRET);
            ok(result.hosts.size() == 3 && result.warning.contains("Mesh"));
            mode.set(3);
            result = client.read(pin, USER, SECRET);
            ok(result.hosts.size() == 3 && result.warning.isEmpty());
            mode.set(4);
            result = client.read(pin, USER, SECRET);
            ok(result.hosts.size() == 3 && result.warning.contains("Reservierung"));
            ok(result.reservedIps.isEmpty() && result.hosts.get(0).reserved == null);
            client.cancel();
            reject(client::fingerprint);
            reject(() -> client.read(pin, USER, SECRET));
        } finally { server.stop(0); }
    }

    public static void main(String[] args) throws Exception {
        data();
        transport();
        System.out.println("FRITZ! OK (" + checked + " Prüfungen, lokaler HTTPS-Testserver)");
    }
}
