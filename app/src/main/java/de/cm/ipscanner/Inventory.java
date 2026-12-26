package de.cm.ipscanner;

import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Lokale Profile und Momentaufnahme. Alle Methoden laufen im UI-Thread. */
final class Inventory {
    private static final String STORE = "profiles14";
    private static final String[] FLAGS = {"dark","slow","names","web","logos","autoUpdates","notifyUpdates"};
    private final SharedPreferences prefs;
    private Profiles book;
    Profiles.Profile current;
    private WifiLan lan;
    private final Map<String,FritzClient.Host> hosts = new HashMap<>();
    private final Set<String> fresh = new HashSet<>();
    private FritzClient.Result mesh;
    private boolean readOnly;
    private long synced;
    String warning = "";

    Inventory(SharedPreferences prefs) {
        this.prefs = prefs;
        String old = prefs.getString(STORE, null);
        try {
            book = old == null ? new Profiles() : Profiles.parse(old);
        } catch (IllegalArgumentException corrupt) {
            readOnly = true;
            book = new Profiles();
            warning = "Profile konnten nicht gelesen werden. Bitte eine Sicherung einspielen. Der bisherige Speicher bleibt erhalten.";
        }
        if (old == null) migrate();
    }

    private void migrate() {
        List<String> converted = new ArrayList<>();
        for (Map.Entry<String,?> entry : prefs.getAll().entrySet()) {
            String[] parts = entry.getKey().split(":", -1);
            if (parts.length != 4 || !"device".equals(parts[0]) || !(entry.getValue() instanceof String)) continue;
            try {
                JSONObject o = new JSONObject((String)entry.getValue());
                Profiles.Profile p = book.current(parts[1], parts[2]);
                try {
                    p.edit(parts[3], o.optString("alias",""), o.optBoolean("favorite",false),
                            o.optString("manual",""), o.optString("customMesh",""), "", "", "");
                } catch (IllegalArgumentException unsafeLink) {
                    p.edit(parts[3], o.optString("alias",""), o.optBoolean("favorite",false),"","","","","");
                    warning = "Nicht mehr zulässige Webadressen wurden ausgelassen. Bitte prüfe die Geräteangaben.";
                }
                converted.add(entry.getKey());
            } catch (JSONException | IllegalArgumentException badEntry) {
                warning = "Einige alte Geräteangaben konnten nicht übernommen werden.";
            }
        }
        if (!converted.isEmpty()) {
            try {
                SharedPreferences.Editor change = prefs.edit().putString(STORE, book.encode());
                for (String key : converted) change.remove(key);
                change.apply();
            } catch (IllegalArgumentException tooLarge) { warning = tooLarge.getMessage(); }
        }
    }

    void connect(WifiLan wifi) {
        lan = wifi;
        current = null;
        resetReadings();
        if (lan == null) return;
        try {
            current = book.current(lan.plan.actualCidr, lan.gateway);
        } catch (IllegalArgumentException invalid) { warning = invalid.getMessage(); }
    }

    void resetReadings() {
        fresh.clear();
        mesh = null;
        hosts.clear();
        synced = 0;
    }

    void flush() {
        if (readOnly) return;
        try { prefs.edit().putString(STORE,book.encode()).apply(); }
        catch (IllegalArgumentException tooLarge) { warning = tooLarge.getMessage(); }
    }

    void change(String action, String name) {
        if (current == null || lan == null || readOnly) throw new IllegalArgumentException("Kein aktives Profil.");
        String network = lan.plan.actualCidr;
        switch (action) {
            case "select": current = book.select(network,lan.gateway,name); break;
            case "create": current = book.create(network,lan.gateway,name); break;
            case "rename": book.rename(current,name); break;
            case "delete": book.remove(current); current = book.current(network,lan.gateway); break;
            case "clear": current.clearHistory(); break;
            default: throw new IllegalArgumentException("Profilaktion unbekannt.");
        }
        resetReadings();
        flush();
    }

    String backup() {
        if (readOnly) throw new IllegalArgumentException(warning);
        try {
            for (String key : FLAGS) book.settings.put(key,prefs.getBoolean(key,
                    "web".equals(key) || "logos".equals(key) || "autoUpdates".equals(key)));
        } catch (JSONException invalid) { throw new IllegalArgumentException("Ungültige Einstellungen."); }
        return book.encode();
    }

    void restore(Profiles incoming) {
        String validated = incoming.encode();
        SharedPreferences.Editor edit = prefs.edit().putString(STORE,validated);
        for (String key : FLAGS)
            if (incoming.settings.has(key)) edit.putBoolean(key,incoming.settings.optBoolean(key));
        edit.apply();
        book = incoming;
        readOnly = false;
        warning = "";
        connect(lan);
    }

    void load(Map<String,Device> results) {
        results.clear();
        if (current == null) return;
        for (Profiles.Entry e : current.entries()) {
            if (!lan.plan.containsHost(e.ip) || e.ip.equals(lan.plan.local)) continue;
            Device d = new Device(e.ip, lan.gateway);
            d.edit(e.alias,e.favorite,e.manual,e.customMesh);
            results.put(d.ip,d);
        }
    }

    Profiles.Entry entry(String ip) { return current == null ? null : current.get(ip); }

    void store(Map<String,Device> results, Device d, String brand, String group, String note) {
        if (current == null || readOnly) throw new IllegalArgumentException("Das Profil ist nicht beschreibbar.");
        current.edit(d.ip,d.alias,d.favorite,d.manual,d.customMesh,brand,group,note);
        if (entry(d.ip) != null || d.detected() || hosts.containsKey(d.ip) || isRoot(d)) results.put(d.ip,d);
        else results.remove(d.ip);
        flush();
    }

    void seen(Device d) {
        if (current == null || readOnly) return;
        Profiles.Entry before = entry(d.ip);
        boolean isNew = before == null || before.first == 0;
        try {
            current.seen(d.ip, System.currentTimeMillis(), d.hostname(), d.serviceName(), d.model(), "", "");
            if (isNew) fresh.add(d.ip);
        } catch (IllegalArgumentException ignored) { warning = "Einige Geräte konnten nicht im Verlauf gespeichert werden."; }
    }

    private boolean isRoot(Device d) { return d.router && mesh != null; }

    void merge(FritzClient.Result result, Map<String,Device> rows) {
        if (current == null || readOnly) {
            warning = "Profile nicht verfügbar. Bitte eine Sicherung einspielen.";
            return;
        }
        if (mesh != null) fresh.clear();
        synced = System.currentTimeMillis();
        mesh = result;
        hosts.clear();
        Map<String,Device> previous = new HashMap<>(rows);
        Device gateway = new Device(lan.gateway,lan.gateway);
        boolean first = entry(gateway.ip) == null || entry(gateway.ip).first == 0;
        try {
            current.seen(gateway.ip,synced,"","",result.routerName,"FRITZ!","");
            if (first) fresh.add(gateway.ip);
            for (FritzClient.Host host : result.hosts) {
                if (!lan.plan.containsHost(host.ip) || host.ip.equals(lan.plan.local) || host.ip.equals(lan.gateway)) continue;
                hosts.put(host.ip,host);
                if (!host.active) continue;
                Profiles.Entry old = entry(host.ip);
                Profiles.Entry e = current.seen(host.ip,synced,host.name,"",host.model,host.manufacturer,host.mac);
                if (e.first == synced) fresh.add(host.ip);
                else if (old == null || old.first != e.first) fresh.remove(host.ip);
            }
        } catch (IllegalArgumentException limit) { warning = "Die Routerliste konnte nur teilweise gespeichert werden."; }
        flush();
        load(rows);
        for (Device d : previous.values()) {
            if (!d.detected()) continue;
            Profiles.Entry e = entry(d.ip);
            if (e == null) d.edit("",false,"","");
            else d.edit(e.alias,e.favorite,e.manual,e.customMesh);
            rows.put(d.ip,d);
        }
        if (!rows.containsKey(gateway.ip)) rows.put(gateway.ip,gateway);
        for (String ip : hosts.keySet()) if (!rows.containsKey(ip)) rows.put(ip,new Device(ip,lan.gateway));
    }

    private String web(Device d) {
        FritzClient.Host h = hosts.get(d.ip);
        String url = h == null ? "" : h.webUrl;
        if (isRoot(d)) url = "http://" + d.ip + "/";
        if (url == null || url.isEmpty()) return "";
        try { return DeviceLink.manual(d.ip,url); }
        catch (IllegalArgumentException invalid) { return ""; }
    }

    boolean allows(Device d, String url) {
        return d.allows(url) || (url != null && !url.isEmpty() && url.equals(web(d)));
    }

    void addSummary(JSONObject data) throws JSONException {
        data.put("logos",prefs.getBoolean("logos",true)).put("profileWarning",warning);
        if (current != null) data.put("profile",current.name)
                .put("profiles",new JSONArray(book.names(lan.plan.actualCidr,lan.gateway)));
        if (mesh != null) data.put("meshData",new JSONObject().put("router",mesh.routerName)
                .put("warning",mesh.warning).put("reserved",new JSONArray(mesh.reservedIps))
                .put("time",synced));
    }

    private static String first(String... values) {
        for (String s : values) if (s != null && !s.isEmpty()) return s;
        return "";
    }

    JSONObject row(Device d) throws JSONException {
        Profiles.Entry e = entry(d.ip);
        FritzClient.Host h = hosts.get(d.ip);
        boolean root = isRoot(d);
        boolean active = root || (h != null && h.active);
        String routerWeb = web(d);
        JSONObject row = new JSONObject()
                .put("ip",d.ip).put("router",d.router).put("us",d.latency())
                .put("alias",d.alias).put("favorite",d.favorite).put("manual",d.manual).put("customMesh",d.customMesh)
                .put("name",first(d.hostname(),h==null?"":h.name,e==null?"":e.host))
                .put("service",first(d.serviceName(),e==null?"":e.service))
                .put("model",first(root?mesh.routerName:"",h==null?"":h.model,d.model(),e==null?"":e.model))
                .put("manufacturer",first(root?"FRITZ!":"",h==null?"":h.manufacturer,e==null?"":e.manufacturer))
                .put("detected",d.detected()||active).put("scanHit",d.detected()).put("fresh",fresh.contains(d.ip))
                .put("urls",new JSONArray(d.advertised())).put("routerWeb",routerWeb)
                .put("shortcut",first(d.shortcut(),routerWeb)).put("mesh",d.mesh())
                .put("fromRouter",h!=null||root);
        if (e != null) row.put("first",e.first).put("last",e.last).put("brand",e.brand)
                .put("group",e.group).put("note",e.note).put("saved",e.saved()).put("mac",e.mac);
        if (h != null) row.put("active",h.active).put("connection",h.connection)
                .put("parent",h.parent).put("parentIp",h.parentIp).put("mbps",h.mbps)
                .put("reserved",h.reserved).put("deviceClass",h.deviceClass).put("mac",first(h.mac,row.optString("mac","")));
        return row;
    }
}
