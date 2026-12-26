package de.cm.ipscanner;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import static de.cm.ipscanner.ProfileJson.invalid;

/** Lokale Profile und Sicherungen. Eine Instanz wird nur auf einem Thread verändert. */
final class Profiles {
    static final int MAX_BYTES = 4 * 1024 * 1024;
    static final int MAX_DEVICES = 4096;
    private static final int MAX_PROFILES = 64;
    private static final long LAST_DATE = 253402300799999L; // 31.12.9999 UTC
    private static final String FORMAT = "CM-IP-Scanner";
    private static final int VERSION = 1;
    private static final List<String> FLAGS = Arrays.asList(
            "dark", "web", "slow", "names", "logos", "autoUpdates", "notifyUpdates");
    private static final Pattern BRAND = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,39}");
    private static final Pattern MAC = Pattern.compile("[0-9A-F][02468ACE](?::[0-9A-F]{2}){5}");
    private static final Pattern SECRET = Pattern.compile(
            "(?i)(?:^|[?&#;])(?:pass(?:word|wort|wd)?|pwd|kennwort|sid|session[_-]?id|"
            + "auth|(?:access[_-]?)?token|api[_-]?key)=[^&#;]+");

    final JSONObject settings = new JSONObject();
    private final List<Profile> profiles = new ArrayList<>();
    private int records, bytes;

    int count() { return profiles.size(); }
    int deviceCount() { return records; }

    Profile current(String cidr, String gateway) {
        for (Profile p : profiles) if (p.active && p.matches(cidr, gateway)) return p;
        return create(cidr, gateway, "Standard");
    }

    List<String> names(String cidr, String gateway) {
        List<String> result = new ArrayList<>();
        for (Profile p : profiles) if (p.matches(cidr, gateway)) result.add(p.name);
        return result;
    }

    Profile select(String cidr, String gateway, String name) {
        Profile next = find(cidr, gateway, name);
        if (next == null) throw new IllegalArgumentException("Dieses Netzwerkprofil ist nicht vorhanden.");
        for (Profile p : profiles) if (p.matches(cidr, gateway)) p.active = p == next;
        return next;
    }

    Profile create(String cidr, String gateway, String name) {
        Profile p = insert(cidr, gateway, name);
        return select(cidr, gateway, p.name);
    }

    void rename(Profile p, String name) {
        require(p);
        p.name = label(p, name);
    }

    void remove(Profile p) {
        require(p);
        for (Entry entry : p.devices.values()) account(entry, null, null);
        for (Entry entry : p.parked.values()) account(entry, null, null);
        profiles.remove(p);
        if (p.active) {
            for (Profile other : profiles) {
                if (other.matches(p.cidr, p.gateway)) {
                    other.active = true;
                    break;
                }
            }
        }
        p.active = false;
    }

    private void require(Profile p) {
        if (!profiles.contains(p)) throw new IllegalArgumentException("Dieses Netzwerkprofil wurde entfernt.");
    }

    private Profile find(String cidr, String gateway, String name) {
        for (Profile p : profiles)
            if (p.matches(cidr, gateway) && p.name.equalsIgnoreCase(name)) return p;
        return null;
    }

    private String label(Profile p, String raw) {
        String name = DeviceLink.clean(raw, 41);
        if (name.isEmpty() || name.codePointCount(0, name.length()) > 40)
            throw new IllegalArgumentException("Verwende einen Profilnamen mit 1 bis 40 Zeichen.");
        Profile existing = find(p.cidr, p.gateway, name);
        if (existing != null && existing != p)
            throw new IllegalArgumentException("Dieser Profilname ist für das Netz schon vergeben.");
        return name;
    }

    private Profile insert(String cidr, String gateway, String name) {
        if (profiles.size() >= MAX_PROFILES)
            throw new IllegalArgumentException("Es sind höchstens 64 Netzwerkprofile möglich.");
        Profile p = new Profile(this, cidr, gateway);
        p.name = label(p, name);
        profiles.add(p);
        return p;
    }

    // Reserve für Metadaten, Profilnamen und Trennzeichen. Eine volle Datenbank
    // lässt weiterhin das Entfernen und Verkleinern einzelner Datensätze zu.
    private void account(Entry old, Entry discarded, Entry next) {
        int count = records + (next == null ? 0 : 1) - (old == null ? 0 : 1) - (discarded == null ? 0 : 1);
        int size = bytes + weight(next) - weight(old) - weight(discarded);
        if (count > MAX_DEVICES || size > MAX_BYTES - 65536)
            throw new IllegalArgumentException("Der Profilspeicher ist voll. Bitte alte Verläufe löschen.");
        records = count;
        bytes = size;
    }

    private static int weight(Entry e) {
        return e == null ? 0 : e.weight;
    }

    static final class Profile {
        final String cidr, gateway;
        String name;
        private final Profiles owner;
        private final long start, end;
        private boolean active;
        private final Map<String,Entry> devices = new LinkedHashMap<>();
        // Bekanntes Gerät mit inzwischen neu vergebener IP. Es wird nur anhand
        // derselben MAC wieder zugeordnet, nie allein anhand der früheren IP.
        private final Map<String,Entry> parked = new LinkedHashMap<>();

        private Profile(Profiles owner, String cidr, String gateway) {
            this.owner = owner;
            this.cidr = cidr;
            this.gateway = gateway;
            if (cidr == null || gateway == null || !cidr.matches("[0-9.]{7,15}/(?:[0-9]|[12][0-9]|3[0-2])"))
                throw invalid();
            if (!gateway.isEmpty()) number(gateway);
            int slash = cidr.indexOf('/');
            int prefix = Integer.parseInt(cidr.substring(slash + 1));
            long network = number(cidr.substring(0, slash));
            long mask = (1L << (32 - prefix)) - 1;
            if ((network & mask) != 0) throw invalid();
            // Der Verlauf umfasst das gesamte echte Präfix, auch wenn der
            // WLAN-Scan selbst auf den aktuellen /24-Ausschnitt begrenzt ist.
            int reserved = prefix < 31 ? 1 : 0;
            start = network + reserved;
            end = network + mask - reserved;
            if (!overlaps(0x0A000000L, 0x0AFFFFFFL) && !overlaps(0xAC100000L, 0xAC1FFFFFL)
                    && !overlaps(0xC0A80000L, 0xC0A8FFFFL)) throw invalid();
        }

        private boolean overlaps(long low, long high) { return high >= start && low <= end; }

        private static long number(String ip) {
            Ipv4Plan.compare(ip, ip); // strikte IPv4-Schreibweise, kein DNS
            long n = 0;
            for (String part : ip.split("\\.")) n = (n << 8) | Integer.parseInt(part);
            return n;
        }

        private void check(String ip) {
            owner.require(this);
            Ipv4Plan.create(ip, 32);
            long n = number(ip);
            if (n < start || n > end) throw new IllegalArgumentException("Die IP liegt außerhalb des Profils.");
        }

        private boolean matches(String network, String router) {
            return cidr.equals(network) && gateway.equals(router);
        }

        List<Entry> entries() { return new ArrayList<>(devices.values()); }
        Entry get(String ip) { return devices.get(ip); }

        Entry edit(String ip, String alias, boolean favorite, String manual, String customMesh,
                   String brand, String group, String note) {
            check(ip);
            Entry old = get(ip);
            Entry next = new Entry(ip, alias, favorite, manual, customMesh, brand, group, note,
                    old == null ? 0 : old.first, old == null ? 0 : old.last, old == null ? "" : old.host,
                    old == null ? "" : old.service, old == null ? "" : old.model,
                    old == null ? "" : old.manufacturer, old == null ? "" : old.mac);
            if (!next.saved() && next.first == 0) {
                remove(ip);
                return null;
            }
            owner.account(old, null, next);
            devices.put(ip, next);
            return next;
        }

        private Entry byMac(String mac) {
            if (mac.isEmpty()) return null;
            Entry hidden = parked.get(mac);
            if (hidden != null) return hidden;
            for (Entry d : devices.values()) if (d.mac.equals(mac)) return d;
            return null;
        }

        Entry seen(String ip, long timeMillis, String host, String service, String model,
                   String manufacturer, String mac) {
            check(ip);
            if (timeMillis < 1 || timeMillis > LAST_DATE) throw invalid();
            String address = normalizeMac(mac);
            Entry occupant = get(ip);
            Entry old = byMac(address);
            if (old == null && (address.isEmpty() || occupant == null || occupant.mac.isEmpty()))
                old = occupant;
            boolean displaced = occupant != null && old != occupant;
            boolean storeOld = displaced && !occupant.mac.isEmpty();
            // Persönliche Daten folgen einer bekannten MAC. An einer rein per IP
            // gespeicherten Adresse können sie eine noch unbenannte MAC ergänzen.
            Entry user = old;
            if (displaced && !storeOld && !old.saved() && occupant.saved()) user = occupant;
            Entry next = new Entry(ip, user == null ? "" : user.alias, user != null && user.favorite,
                    user == null ? "" : move(user.manual, user.ip, ip),
                    user == null ? "" : move(user.customMesh, user.ip, ip),
                    user == null ? "" : user.brand, user == null ? "" : user.group, user == null ? "" : user.note,
                    old == null || old.first == 0 ? timeMillis : Math.min(old.first, timeMillis),
                    old == null ? timeMillis : Math.max(old.last, timeMillis),
                    hint(host, 253, old == null ? "" : old.host),
                    hint(service, 80, old == null ? "" : old.service),
                    hint(model, 80, old == null ? "" : old.model),
                    hint(manufacturer, 80, old == null ? "" : old.manufacturer),
                    address.isEmpty() && old != null ? old.mac : address);

            owner.account(old, displaced && !storeOld ? occupant : null, next);
            if (old != null) {
                if (devices.get(old.ip) == old) devices.remove(old.ip);
                parked.remove(old.mac);
            }
            if (storeOld) parked.put(occupant.mac, occupant);
            devices.put(ip, next);
            return next;
        }

        void remove(String ip) {
            check(ip);
            owner.account(devices.remove(ip), null, null);
        }

        void clearHistory() {
            owner.require(this);
            for (Entry e : parked.values()) owner.account(e, null, null);
            parked.clear();
            for (Entry e : entries()) {
                remove(e.ip);
                if (e.saved()) edit(e.ip, e.alias, e.favorite, e.manual, e.customMesh, e.brand, e.group, e.note);
            }
        }

        private static String hint(String value, int limit, String previous) {
            String clean = DeviceLink.clean(value, limit);
            return clean.isEmpty() ? previous : clean;
        }

        private static String move(String url, String from, String to) {
            if (url.isEmpty() || from.equals(to)) return url;
            int pos = url.indexOf("://") + 3;
            return url.substring(0, pos) + to + url.substring(pos + from.length());
        }

        private JSONObject json() throws JSONException {
            JSONArray entries = new JSONArray();
            for (Entry e : devices.values()) entries.put(e.json(false));
            for (Entry e : parked.values()) entries.put(e.json(true));
            return new JSONObject().put("cidr", cidr).put("gateway", gateway).put("name", name)
                    .put("active", active).put("devices", entries);
        }
    }

    private static String normalizeMac(String raw) {
        if (raw == null) return "";
        String mac = raw.toUpperCase(Locale.ROOT).replace('-', ':');
        return MAC.matcher(mac).matches() && !mac.equals("00:00:00:00:00:00") ? mac : "";
    }

    private static String localUrl(String ip, String raw) {
        String url = DeviceLink.manual(ip, raw);
        if (!url.isEmpty()) {
            URI uri = URI.create(url);
            if (SECRET.matcher(uri.getQuery() == null ? "" : uri.getQuery()).find()
                    || SECRET.matcher(uri.getFragment() == null ? "" : uri.getFragment()).find())
                throw new IllegalArgumentException("Verwende eine Adresse ohne Kennwort oder Sitzungsschlüssel.");
        }
        return url;
    }

    static final class Entry {
        final String ip, alias, manual, customMesh, brand, group, note, host, service, model, manufacturer, mac;
        final boolean favorite;
        final long first, last;
        private final int weight;

        private Entry(String ip, String alias, boolean favorite, String manual, String mesh,
                      String brand, String group, String note, long first, long last, String host,
                      String service, String model, String manufacturer, String mac) {
            this.ip = ip;
            this.alias = DeviceLink.clean(alias, 60);
            this.favorite = favorite;
            this.manual = localUrl(ip, manual);
            this.customMesh = localUrl(ip, mesh);
            this.brand = brand == null ? "" : brand;
            if (!this.brand.isEmpty() && !BRAND.matcher(this.brand).matches())
                throw new IllegalArgumentException("Ungültige Herstellerkennung.");
            this.group = DeviceLink.clean(group, 40);
            this.note = DeviceLink.clean(note, 500);
            this.first = first;
            this.last = last;
            this.host = host;
            this.service = service;
            this.model = model;
            this.manufacturer = manufacturer;
            this.mac = mac;
            weight = json(false).toString().getBytes(StandardCharsets.UTF_8).length + 1;
        }

        boolean saved() {
            return favorite || !alias.isEmpty() || !manual.isEmpty() || !customMesh.isEmpty()
                    || !brand.isEmpty() || !group.isEmpty() || !note.isEmpty();
        }

        private JSONObject json(boolean hidden) {
            try {
                return new JSONObject().put("ip", ip).put("alias", alias).put("favorite", favorite)
                        .put("manual", manual).put("customMesh", customMesh).put("brand", brand)
                        .put("group", group).put("note", note).put("first", first).put("last", last)
                        .put("host", host).put("service", service).put("model", model)
                        .put("manufacturer", manufacturer).put("mac", mac).put("parked", hidden);
            } catch (JSONException impossible) { throw new IllegalStateException(impossible); }
        }
    }

    private static void flags(JSONObject from, JSONObject to) {
        try {
            Iterator<String> keys = from.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (!FLAGS.contains(key)) throw invalid();
                to.put(key, bool(from, key));
            }
        } catch (JSONException invalidJson) { throw invalid(); }
    }

    String encode() {
        try {
            JSONObject options = new JSONObject();
            flags(settings, options);
            JSONArray list = new JSONArray();
            for (Profile p : profiles) list.put(p.json());
            String result = new JSONObject().put("format", FORMAT).put("version", VERSION)
                    .put("settings", options).put("profiles", list).toString();
            if (result.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES)
                throw new IllegalArgumentException("Die Sicherungsdatei darf höchstens 4 MiB groß sein.");
            return result;
        } catch (JSONException invalidJson) { throw invalid(); }
    }

    /** Erzeugt eine neue Instanz. Ein fehlerhafter Import berührt die alten Daten nie. */
    static Profiles parse(String source) {
        JSONObject root = ProfileJson.read(source);
        if (root.length() != 4 || !FORMAT.equals(root.opt("format")) || number(root, "version") != VERSION)
            throw invalid();
        Profiles loaded = new Profiles();
        flags(object(root.opt("settings")), loaded.settings);
        JSONArray list = array(root.opt("profiles"));
        if (list.length() > MAX_PROFILES) throw invalid();
        for (int i = 0; i < list.length(); ++i) {
            JSONObject row = object(list.opt(i));
            if (row.length() != 5) throw invalid();
            String name = string(row, "name");
            Profile p = loaded.insert(string(row, "cidr"), string(row, "gateway"), name);
            if (!p.name.equals(name)) throw invalid();
            p.active = bool(row, "active");
            JSONArray entries = array(row.opt("devices"));
            for (int j = 0; j < entries.length(); ++j) loaded.restore(p, object(entries.opt(j)));
        }
        for (Profile p : loaded.profiles) {
            int active = 0;
            for (Profile other : loaded.profiles)
                if (other.matches(p.cidr, p.gateway) && other.active) ++active;
            if (active != 1) throw invalid();
        }
        return loaded;
    }

    private void restore(Profile p, JSONObject row) {
        if (row.length() != 16) throw invalid();
        String ip = string(row, "ip");
        p.check(ip);
        long first = number(row, "first"), last = number(row, "last");
        if (first < 0 || last < first || last > LAST_DATE || (first == 0 && last != 0)) throw invalid();
        boolean hidden = bool(row, "parked");
        String mac = string(row, "mac");
        if (!mac.equals(normalizeMac(mac)) || (hidden && mac.isEmpty()) || p.byMac(mac) != null)
            throw invalid();
        Entry e = new Entry(ip, string(row, "alias"), bool(row, "favorite"),
                string(row, "manual"), string(row, "customMesh"), string(row, "brand"),
                string(row, "group"), string(row, "note"), first, last,
                DeviceLink.clean(string(row, "host"), 253), DeviceLink.clean(string(row, "service"), 80),
                DeviceLink.clean(string(row, "model"), 80), DeviceLink.clean(string(row, "manufacturer"), 80), mac);
        if (first == 0 && (!e.saved() || !mac.isEmpty() || !e.host.isEmpty() || !e.service.isEmpty()
                || !e.model.isEmpty() || !e.manufacturer.isEmpty())) throw invalid();
        // Kein stilles Abschneiden, Bereinigen oder Umdeuten importierter Werte.
        JSONObject normalized = e.json(hidden);
        Iterator<String> keys = normalized.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (!normalized.opt(key).equals(row.opt(key))) throw invalid();
        }
        if (!hidden && p.get(ip) != null) throw invalid();
        account(null, null, e);
        if (hidden) p.parked.put(mac, e);
        else p.devices.put(ip, e);
    }

    private static JSONObject object(Object value) {
        if (!(value instanceof JSONObject)) throw invalid();
        return (JSONObject)value;
    }
    private static JSONArray array(Object value) {
        if (!(value instanceof JSONArray)) throw invalid();
        return (JSONArray)value;
    }
    private static String string(JSONObject row, String name) {
        Object value = row.opt(name);
        if (!(value instanceof String)) throw invalid();
        return (String)value;
    }
    private static long number(JSONObject row, String name) {
        Object value = row.opt(name);
        if (!(value instanceof Long)) throw invalid();
        return (long)value;
    }
    private static boolean bool(JSONObject row, String name) {
        Object value = row.opt(name);
        if (!(value instanceof Boolean)) throw invalid();
        return (boolean)value;
    }
}
