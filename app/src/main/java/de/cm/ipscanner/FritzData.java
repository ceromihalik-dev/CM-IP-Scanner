package de.cm.ipscanner;

import de.cm.ipscanner.FritzClient.Host;
import org.json.JSONArray;
import org.json.JSONObject;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;
import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;

/**
 * Felder nach TR-064_Hosts, TR-064_LAN_Host_Config_Management und
 * Mesh-Topology_Schema_v8.7 von https://fritz.support/resources/
 */
final class FritzData {
    private static final String INVALID = "Unerwartete Antwort der FRITZ!Box.";
    private FritzData() {}

    static String listPath(String response, boolean mesh) throws IOException {
        String tag = mesh ? "NewX_AVM-DE_MeshListPath" : "NewX_AVM-DE_HostListPath";
        Xml reader = new Xml(tag);
        reader.parse(response);
        String expected = mesh ? "/meshlist.lua" : "/devicehostlist.lua";
        // Die Box kann eine URL-Sitzung ausstellen. Nie an ein anderes Ziel weiterreichen.
        if (reader.value == null || !reader.value.matches("\\Q" + expected + "\\E(?:\\?sid=[a-fA-F0-9]{16,64})?"))
            throw new IOException(INVALID);
        return reader.value;
    }

    static Map<String,Host> hosts(String text, Ipv4Plan plan, String gateway) throws IOException {
        Map<String,Host> hosts = new TreeMap<>(Ipv4Plan::compare);
        Xml reader = new Xml(null) {
            @Override void onItem(Map<String,String> entry) {
                String ip = entry.get("IPAddress");
                if (!plan.containsHost(ip) || plan.local.equals(ip) || gateway.equals(ip)
                        || yes(entry.get("X_AVM-DE_VPN"))) return;
                Host h = new Host(ip);
                h.active = yes(entry.get("Active"));
                Host earlier = hosts.get(ip);
                if (earlier != null && (earlier.active || !h.active)) return;
                h.name = label(entry.get("X_AVM-DE_FriendlyName"), entry.get("HostName"));
                h.mac = mac(entry.get("MACAddress"));
                h.model = label(entry.get("X_AVM-DE_Model"), "");
                h.deviceClass = label(entry.get("X_AVM-DE_DeviceClassUser"), entry.get("X_AVM-DE_DeviceClass"));
                if (!h.mac.isEmpty()) h.interfaces.add(h.mac);
                String addresses = entry.get("X_AVM-DE_MACAddressList");
                if (addresses != null) {
                    for (String part : addresses.split(",", 33)) {
                        String additional = mac(part.trim());
                        if (!additional.isEmpty()) {
                            h.manufacturer = "AVM";
                            if (!h.interfaces.contains(additional)) h.interfaces.add(additional);
                        }
                    }
                }
                if (h.active) {
                    h.connection = connection(entry.get("InterfaceType"));
                    try { h.mbps = rate(Integer.parseInt(entry.get("X_AVM-DE_Speed"))); }
                    catch (NumberFormatException ignored) {}
                    h.webUrl = baseUrl(ip, entry.get("X_AVM-DE_URL"));
                }
                hosts.put(ip, h);
            }
        };
        reader.parse(text);
        if (!"List".equals(reader.root)) throw new IOException(INVALID);
        return hosts;
    }

    private static String baseUrl(String ip, String web) {
        if (web == null || !web.matches("(?i)https?://.+")) return "";
        try {
            // Keine Login-Tokens, Sessions oder fremden Pfade aus den URL-Feldern übernehmen.
            URI uri = URI.create(DeviceLink.manual(ip, web));
            return uri.getScheme() + "://" + uri.getRawAuthority() + "/";
        } catch (IllegalArgumentException invalid) { return ""; }
    }

    static List<String> reservations(String text, Map<String,Host> hosts, Ipv4Plan plan) throws IOException {
        Xml reader = new Xml("NewReservedAddresses");
        reader.parse(text);
        Set<String> reported = new TreeSet<>(Ipv4Plan::compare);
        boolean complete = reader.value != null && !reader.value.isEmpty();
        if (complete) {
            for (String ip : reader.value.split("[,;\\s]+")) {
                if (plan.containsHost(ip)) reported.add(ip);
                else complete = false;
            }
        }
        // Weder „STATIC“ noch eine lange Leasedauer belegen eine DHCP-Reservierung.
        for (Host host : hosts.values()) {
            if (reported.contains(host.ip)) host.reserved = Boolean.TRUE;
            else if (complete && !reported.isEmpty()) host.reserved = Boolean.FALSE;
        }
        return new ArrayList<>(reported);
    }

    private static String label(String first, String fallback) {
        String s = DeviceLink.clean(first, 96);
        return s.isEmpty() || "unknown".equalsIgnoreCase(s) || "generic".equalsIgnoreCase(s)
                ? DeviceLink.clean(fallback, 96) : s;
    }

    private static String mac(String value) {
        if (value == null || !value.matches("(?i)(?:[a-f0-9]{2}[:-]){5}[a-f0-9]{2}")) return "";
        String result = value.replace('-', ':').toUpperCase(Locale.ROOT);
        return result.equals("00:00:00:00:00:00") || (Character.digit(result.charAt(1),16) & 1) != 0 ? "" : result;
    }

    private static String connection(String value) {
        if ("Ethernet".equalsIgnoreCase(value) || "LAN".equalsIgnoreCase(value)) return "LAN";
        if ("802.11".equals(value) || "WLAN".equalsIgnoreCase(value)) return "WLAN";
        if ("HomePlug".equalsIgnoreCase(value) || "PLC".equalsIgnoreCase(value)) return "Powerline";
        return "DECT".equalsIgnoreCase(value) ? "DECT" : "";
    }

    private static boolean yes(String s) { return "1".equals(s) || "true".equalsIgnoreCase(s); }
    private static int rate(int mbps) { return mbps > 0 && mbps <= 1_000_000 ? mbps : 0; }

    /** Nur flache Listeneinträge oder ein einzelnes Antwortfeld. Keine DTD, keine externen Entitäten. */
    private static class Xml extends DefaultHandler {
        final String target;
        String root, value;
        private int depth, elements;
        private final StringBuilder content = new StringBuilder();
        private Map<String,String> item;

        Xml(String target) { this.target = target; }

        void parse(String text) throws IOException {
            if (text == null || text.contains("<!DOCTYPE") || text.contains("<!ENTITY"))
                throw new IOException(INVALID);
            try {
                SAXParserFactory factory = SAXParserFactory.newInstance();
                factory.setNamespaceAware(true);
                factory.setValidating(false);
                // StringReader verhindert einen Wechsel der Zeichenkodierung über die XML-Deklaration.
                if (text.startsWith("\ufeff")) text = text.substring(1);
                factory.newSAXParser().parse(new InputSource(new StringReader(text)), this);
            } catch (SAXException | ParserConfigurationException | RuntimeException bad) {
                throw new IOException(INVALID);
            }
        }

        @Override public InputSource resolveEntity(String publicId, String systemId) throws SAXException {
            throw new SAXException();
        }

        @Override public void startElement(String uri, String name, String raw, Attributes attributes)
                throws SAXException {
            if (++depth > 32 || ++elements > 100_000) throw new SAXException();
            if (depth == 1) root = name;
            if (depth == 2 && "Item".equals(name)) item = new HashMap<>();
            content.setLength(0);
        }

        @Override public void characters(char[] ch, int start, int len) throws SAXException {
            if (content.length() + len > 16_384) throw new SAXException();
            content.append(ch, start, len);
        }

        @Override public void endElement(String uri, String name, String raw) throws SAXException {
            if (name.equals(target)) {
                if (value != null) throw new SAXException();
                value = content.toString().trim();
            }
            if (item != null && depth == 3 && !name.equals("X_AVM-DE_URLParameters"))
                item.put(name, content.toString().trim());
            if (item != null && depth == 2) { onItem(item); item = null; }
            content.setLength(0);
            depth--;
        }

        void onItem(Map<String,String> row) {}
    }

    private static String str(JSONObject obj, String key) {
        Object field = obj.opt(key);
        return field instanceof String ? DeviceLink.clean((String)field, 100) : "";
    }

    private static final class Node {
        final String uid, name, model, manufacturer, deviceClass;
        final Set<String> macs = new HashSet<>(), ips = new HashSet<>();
        final Map<Node,JSONObject> neighbors = new LinkedHashMap<>();
        Host host;
        int distance = -1;

        Node(JSONObject obj) {
            uid = str(obj, "uid");
            model = str(obj, "device_model");
            name = label(str(obj, "device_friendly_name"), str(obj, "device_name"));
            manufacturer = str(obj, "device_manufacturer");
            deviceClass = label(str(obj, "device_class_user"), str(obj, "device_class"));
            addMac(str(obj, "device_mac_address"));
            JSONArray addresses = obj.optJSONArray("ip_addresses");
            for (int i = 0; addresses != null && i < addresses.length(); i++) {
                JSONObject address = addresses.optJSONObject(i);
                if (address != null && "V4".equals(str(address, "version")))
                    ips.add(str(address, "value").split("/", 2)[0]);
            }
        }

        void addMac(String value) {
            String address = mac(value);
            if (!address.isEmpty()) macs.add(address);
        }

        String display() {
            if (!name.isEmpty()) return name;
            if (host != null && !host.name.isEmpty()) return host.name;
            return model;
        }

        void apply(String gateway, Node root) {
            if (host == null || this == root) return;
            host.name = label(host.name, name);
            host.model = label(model, host.model);
            host.manufacturer = label(manufacturer, host.manufacturer);
            host.deviceClass = label(deviceClass, host.deviceClass);
            if (!host.active || distance <= 0) return;
            // Die Topologie darf Schleifen enthalten. Nur eine eindeutige Vorgängerstation zuordnen.
            Node parent = null;
            for (Node candidate : neighbors.keySet()) {
                if (candidate.distance != distance - 1) continue;
                if (parent != null) return;
                parent = candidate;
            }
            if (parent == null) return;
            host.parentIp = parent == root ? gateway : parent.host == null ? "" : parent.host.ip;
            host.parent = label(parent.display(), parent == root ? "FRITZ!Box" : host.parentIp);
            JSONObject link = neighbors.get(parent);
            String linkType = connection(str(link, "type"));
            if (!linkType.isEmpty()) host.connection = linkType;
            if (host.mbps == 0) {
                long kbps = Math.max(link.optLong("cur_data_rate_tx", 0), link.optLong("cur_data_rate_rx", 0));
                if (kbps > 0 && kbps <= 1_000_000_000L) host.mbps = rate((int)Math.round(kbps / 1000.0));
            }
        }
    }

    static String mesh(String text, Map<String,Host> hosts, String gateway) throws IOException {
        // Auch ältere Android-JSON-Parser sollen bei tief verschachtelten Antworten abbrechen können.
        int depth = 0;
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted && ch == '\\') { i++; continue; }
            if (ch == '"') quoted = !quoted;
            if (quoted) continue;
            if (ch == '\'' || ch == '/' || ch == '#' || ch == ';') throw new IOException(INVALID);
            if (ch == '[' || ch == '{') { if (++depth > 32) throw new IOException(INVALID); }
            if (ch == ']' || ch == '}') { if (--depth < 0) throw new IOException(INVALID); }
        }
        if (depth != 0 || quoted) throw new IOException(INVALID);
        JSONArray nodes;
        try { nodes = new JSONObject(text).getJSONArray("nodes"); }
        catch (Exception bad) { throw new IOException(INVALID); }
        if (nodes.length() == 0 || nodes.length() > 2048) throw new IOException(INVALID);
        Map<String,Node> byId = new LinkedHashMap<>(), byMac = new HashMap<>();
        Set<String> ambiguous = new HashSet<>(), blocked = new HashSet<>();
        Node root = null;
        List<JSONObject> links = new ArrayList<>();
        for (int i = 0; i < nodes.length(); i++) {
            JSONObject obj = nodes.optJSONObject(i);
            if (obj == null) continue;
            Node node = new Node(obj);
            if (node.uid.isEmpty() || byId.put(node.uid, node) != null) throw new IOException(INVALID);
            if ("master".equals(str(obj, "mesh_role"))) root = node;
            JSONArray ports = obj.optJSONArray("node_interfaces");
            for (int k = 0; ports != null && k < ports.length(); k++) {
                JSONObject port = ports.optJSONObject(k);
                if (port == null) continue;
                if ("BLOCKED".equals(str(port, "blocking_state"))) blocked.add(str(port, "uid"));
                node.addMac(str(port, "mac_address"));
                JSONArray edges = port.optJSONArray("node_links");
                for (int j = 0; edges != null && j < edges.length(); j++) {
                    JSONObject edge = edges.optJSONObject(j);
                    if (edge != null && "CONNECTED".equals(str(edge, "state"))) links.add(edge);
                }
            }
            for (String address : node.macs) if (byMac.put(address, node) != null) ambiguous.add(address);
        }
        if (root == null) {
            for (Node node : byId.values()) if (node.ips.contains(gateway)) { root = node; break; }
        }
        if (root == null) throw new IOException(INVALID);
        for (Host h : hosts.values()) {
            Node dest = null;
            for (String address : h.interfaces) {
                if (!ambiguous.contains(address)) dest = byMac.get(address);
                if (dest != null) break;
            }
            if (dest == null && h.mac.isEmpty()) {
                for (Node node : byId.values()) if (node.ips.contains(h.ip)) { dest = node; break; }
            }
            if (dest != null && (dest.host == null || !dest.host.active)) dest.host = h;
        }
        for (JSONObject link : links) {
            if (blocked.contains(str(link, "node_interface_1_uid"))
                    || blocked.contains(str(link, "node_interface_2_uid"))) continue;
            Node a = byId.get(str(link, "node_1_uid")), b = byId.get(str(link, "node_2_uid"));
            if (a == null || b == null || a == b) continue;
            a.neighbors.putIfAbsent(b, link);
            b.neighbors.putIfAbsent(a, link);
        }
        ArrayDeque<Node> pending = new ArrayDeque<>();
        root.distance = 0;
        pending.add(root);
        while (!pending.isEmpty()) {
            Node node = pending.remove();
            for (Node next : node.neighbors.keySet()) {
                if (next.distance >= 0) continue;
                next.distance = node.distance + 1;
                pending.add(next);
            }
        }
        for (Node node : byId.values()) node.apply(gateway, root);
        return label(root.model, label(root.name, "FRITZ!Box"));
    }
}
