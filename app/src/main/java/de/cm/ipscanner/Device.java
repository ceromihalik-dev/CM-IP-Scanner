package de.cm.ipscanner;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;

/** Ein Eintrag für jede IP. Nur der Benutzeranteil wird dauerhaft gespeichert. */
final class Device {
    final String ip;
    final boolean router;
    private Reading ping;
    private String service = "", hardware = "";
    private final TreeSet<String> urls = new TreeSet<>(Comparator
            .comparing((String url) -> !url.startsWith("https://")).thenComparing(url -> url));
    String alias = "", manual = "", customMesh = "";
    boolean favorite;

    Device(String ip, String gateway) {
        this.ip = ip;
        this.router = ip.equals(gateway);
    }

    void reply(String name, long micros) {
        if (micros >= 0) ping = new Reading(ip, name, micros, router);
    }

    void discover(boolean secure, int port, String title, String model, String path) {
        String url = DeviceLink.advertised(ip, secure, port, path);
        urls.add(url);
        if (urls.size() > 8) urls.pollLast();
        String label = DeviceLink.clean(title, 80);
        if (service.isEmpty() || (DeviceLink.model(service).isEmpty() && !DeviceLink.model(label).isEmpty()))
            service = label;
        if (hardware.isEmpty()) hardware = DeviceLink.clean(model, 80);
    }

    boolean detected() { return ping != null || !urls.isEmpty(); }
    boolean saved() { return favorite || !alias.isEmpty() || !manual.isEmpty() || !customMesh.isEmpty(); }

    void edit(String name, boolean star, String site, String mesh) {
        String web = DeviceLink.manual(ip, site);
        String target = DeviceLink.manual(ip, mesh);
        alias = DeviceLink.clean(name, 60);
        manual = web;
        favorite = star;
        customMesh = target;
    }

    String hostname() { return ping == null ? "" : ping.name; }
    String serviceName() { return service; }
    long latency() { return ping == null ? -1 : ping.micros; }
    Reading reading() { return ping == null ? new Reading(ip, "", -1, router) : ping; }

    String model() {
        if (!hardware.isEmpty()) return hardware;
        String label = DeviceLink.model(service);
        return label.isEmpty() ? DeviceLink.model(hostname()) : label;
    }

    List<String> advertised() { return new ArrayList<>(urls); }

    String shortcut() {
        if (!manual.isEmpty()) return manual;
        return urls.isEmpty() ? "" : urls.first();
    }

    boolean meshCapable() {
        return router || !customMesh.isEmpty() ||
                DeviceLink.model(hardware).startsWith("FRITZ!Box") ||
                DeviceLink.model(service).startsWith("FRITZ!Box") ||
                DeviceLink.model(hostname()).startsWith("FRITZ!Box") ||
                DeviceLink.model(alias).startsWith("FRITZ!Box");
    }

    String mesh() {
        if (!meshCapable()) return "";
        if (!customMesh.isEmpty()) return customMesh;
        return DeviceLink.manual(ip, "/?lp=netMesh");
    }

    boolean allows(String url) {
        return url != null && !url.isEmpty() && (urls.contains(url) || url.equals(manual)
                || url.equals(mesh()) || url.equals("http://" + ip + "/") || url.equals("https://" + ip + "/"));
    }
}
