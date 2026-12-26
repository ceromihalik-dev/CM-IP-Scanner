package de.cm.ipscanner;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Map;
import java.util.TreeMap;

public final class MainActivity extends Activity implements ScanRun.Sink {
    private static final String LOCAL = "android.permission.ACCESS_LOCAL_NETWORK";
    private static final int ACCESS = 71, EXPORT = 72;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private WebDiscovery discovery;
    private boolean waitForServices;
    private int networkEpoch;
    private final Map<String,Device> results = new TreeMap<>(Ipv4Plan::compare);
    private WebView web;
    private FrameLayout root;
    private UpdateController updates;
    private boolean dark;
    private SharedPreferences prefs;
    private ConnectivityManager cm;
    private WifiLan lan;
    private String phase = "idle", message = "", offline = "", startTime = "", pendingCsv;
    private int done;
    private boolean ready, visible, requesting, watchingDefault, watchingWifi, permissionIssue;
    private ScanRun run;
    private OffsetDateTime scanTime;
    private final Runnable serviceDeadline = () -> {
        waitForServices = false;
        if (run != null && done == lan.plan.peers.size()) stop("done", message);
    };
    private final Runnable renderTask = this::render;
    private final Runnable networkTask = this::updateNetwork;

    private final class Observer extends ConnectivityManager.NetworkCallback {
        private void refresh() {
            ui.removeCallbacks(networkTask);
            ui.post(networkTask);
        }
        @Override public void onAvailable(Network n) { refresh(); }
        @Override public void onLost(Network n) { refresh(); }
        @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities c) { refresh(); }
        @Override public void onLinkPropertiesChanged(Network n, LinkProperties lp) { refresh(); }
    }
    private final Observer defaultChanges = new Observer(), wifiChanges = new Observer();

    @SuppressLint({"SetJavaScriptEnabled","AddJavascriptInterface"})
    @SuppressWarnings("deprecation")
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = getSharedPreferences("settings", MODE_PRIVATE);
        cm = getSystemService(ConnectivityManager.class);
        updates = new UpdateController(this, prefs, this::render);
        updates.onIntent(getIntent());
        root = new FrameLayout(this);
        dark = prefs.getBoolean("dark",false);
        int color = dark ? Color.rgb(16,16,30) : Color.rgb(246,247,252);
        root.setBackgroundColor(color);
        web = new WebView(this);
        web.setBackgroundColor(color);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setVerticalScrollBarEnabled(false);
        root.addView(web, new FrameLayout.LayoutParams(-1,-1));
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets edges = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(edges.left, edges.top, edges.right, edges.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        setContentView(root);
        setPalette(dark);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goBack);
        }
        // Nur eine gebündelte Seite. Kein Dateizugriff, kein Netz, keine Navigation aus dem WebView.
        WebSettings settings = web.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setBlockNetworkLoads(true);
        settings.setJavaScriptEnabled(true);
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setGeolocationEnabled(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r) { return true; }
            @Override public boolean shouldOverrideUrlLoading(WebView w, String url) { return true; }
            @Override public WebResourceResponse shouldInterceptRequest(WebView w, WebResourceRequest r) {
                return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
            }
            @Override public void onPageFinished(WebView w, String url) {
                ready = true;
                render();
            }
        });
        web.addJavascriptInterface(new Controls(), "Scanner");
        try (InputStream input = getAssets().open("screen.html")) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = input.read(chunk)) != -1) buffer.write(chunk, 0, n);
            web.loadDataWithBaseURL("https://appassets.androidplatform.net/",
                    buffer.toString("UTF-8"), "text/html", "UTF-8", null);
        } catch (IOException e) {
            toast("Oberfläche konnte nicht geladen werden.");
            finish();
        }
    }

    @SuppressWarnings("deprecation")
    private void setPalette(boolean night) {
        dark = night;
        int color = night ? Color.rgb(16,16,30) : Color.rgb(246,247,252);
        root.setBackgroundColor(color);
        web.setBackgroundColor(color);
        getWindow().setStatusBarColor(color);
        getWindow().setNavigationBarColor(night ? Color.rgb(25,25,44) : Color.WHITE);
        if (Build.VERSION.SDK_INT >= 30) {
            android.view.WindowInsetsController controller = getWindow().getInsetsController();
            int flags = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if (controller != null) controller.setSystemBarsAppearance(night ? 0 : flags, flags);
        } else {
            getWindow().getDecorView().setSystemUiVisibility(night ? 0 :
                    View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        updates.onIntent(intent);
    }
    @Override protected void onStart() {
        super.onStart();
        visible = true;
        try {
            cm.registerDefaultNetworkCallback(defaultChanges);
            watchingDefault = true;
            cm.registerNetworkCallback(new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), wifiChanges);
            watchingWifi = true;
        } catch (RuntimeException unavailable) {
            // Auch ohne Callback bei jedem Start und jedem Scan neu einlesen.
        }
        updateNetwork();
    }
    @Override protected void onResume() {
        super.onResume();
        if (visible) {
            updateNetwork();
            updates.resume();
        }
    }
    @Override protected void onPause() {
        updates.pause();
        super.onPause();
    }
    @Override protected void onStop() {
        visible = false;
        if (watchingDefault) cm.unregisterNetworkCallback(defaultChanges);
        if (watchingWifi) cm.unregisterNetworkCallback(wifiChanges);
        watchingDefault = watchingWifi = false;
        if (run != null) stop("stopped", "Beim Verlassen der App gestoppt.");
        ui.removeCallbacks(networkTask);
        super.onStop();
    }
    @Override protected void onDestroy() {
        ready = false;
        updates.close();
        ui.removeCallbacksAndMessages(null);
        web.removeJavascriptInterface("Scanner");
        ((FrameLayout)web.getParent()).removeView(web);
        web.destroy();
        web = null;
        super.onDestroy();
    }
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() { goBack(); }
    private void goBack() {
        if (!ready) { finish(); return; }
        web.evaluateJavascript("window.closeLayer && window.closeLayer()", answer -> {
            if (!"true".equals(answer) && visible) {
                if (run != null) stop("stopped", "");
                else finish();
            }
        });
    }

    private boolean hasAccess() {
        return Build.VERSION.SDK_INT < 37 || checkSelfPermission(LOCAL) == PackageManager.PERMISSION_GRANTED;
    }

    private void updateNetwork() {
        if (!visible) return;
        WifiLan next = null;
        offline = "";
        try {
            next = WifiLan.current(cm);
        } catch (IllegalStateException unavailable) {
            offline = unavailable.getMessage();
        } catch (RuntimeException denied) {
            offline = "Die WLAN-Verbindung konnte nicht gelesen werden.";
        }
        if (lan == null ? next != null : !lan.sameAs(next)) {
            boolean interrupted = run != null;
            cancelTasks();
            networkEpoch++;
            lan = next;
            reloadDevices();
            done = 0;
            phase = "idle";
            startTime = "";
            message = interrupted ? "WLAN gewechselt. Bitte neu starten." : "";
        }
        if (permissionIssue && hasAccess()) {
            permissionIssue = false;
            message = "";
        }
        if (run != null && !hasAccess()) {
            permissionIssue = true;
            stop("error", "Lokaler Netzwerkzugriff fehlt.");
        }
        render();
    }

    private boolean webEnabled() { return prefs.getBoolean("web", true); }

    private String recordKey(String ip) {
        return "device:" + lan.plan.actualCidr + ":" + lan.gateway + ":" + ip;
    }

    private void reloadDevices() {
        results.clear();
        if (lan == null) return;
        for (String ip : lan.plan.peers) {
            String key = recordKey(ip);
            String value = prefs.getString(key, null);
            if (value == null) continue;
            try {
                JSONObject saved = new JSONObject(value);
                Device device = new Device(ip, lan.gateway);
                device.edit(saved.optString("alias"), saved.optBoolean("favorite"),
                        saved.optString("manual"), saved.optString("customMesh"));
                if (device.saved()) results.put(ip, device);
            } catch (JSONException | IllegalArgumentException ignored) {
                // Keine ungültigen oder einer anderen Adresse zugeordneten Daten übernehmen.
            }
        }
    }

    private static JSONObject personal(Device device) throws JSONException {
        return new JSONObject().put("alias", device.alias).put("favorite", device.favorite)
                .put("manual", device.manual).put("customMesh", device.customMesh);
    }

    private void persist(Device device) throws JSONException {
        String key = recordKey(device.ip);
        if (device.saved()) prefs.edit().putString(key, personal(device).toString()).apply();
        else prefs.edit().remove(key).apply();
        if (device.detected() || device.saved()) results.put(device.ip, device);
        else results.remove(device.ip);
        render();
    }

    private boolean validPeer(String ip) {
        return lan != null && lan.plan.containsHost(ip) && !lan.plan.local.equals(ip);
    }

    private boolean stillHere(int epoch, String ip) {
        updateNetwork();
        return networkEpoch == epoch && validPeer(ip);
    }

    private Device device(String ip) {
        Device item = results.get(ip);
        return item == null ? new Device(ip, lan.gateway) : item;
    }

    private boolean slow() { return prefs.getBoolean("slow", false); }
    private boolean names() { return prefs.getBoolean("names", false); }

    private void begin() {
        if (!visible || requesting || run != null) return;
        WifiLan previous = lan;
        updateNetwork();
        if (lan == null || !lan.sameAs(previous) || lan.plan.peers.isEmpty()) return;
        if (!hasAccess()) {
            requesting = true;
            requestPermissions(new String[]{LOCAL}, ACCESS);
            return;
        }
        launchScan();
    }
    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (code == UpdateController.NOTICE) {
            boolean allowed = grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED;
            updates.setAlerts(allowed);
            if (!allowed) toast("Benachrichtigungen bleiben aus.");
            return;
        }
        if (code != ACCESS) return;
        requesting = false;
        if (!hasAccess()) {
            permissionIssue = true;
            message = "Erlaube den Zugriff auf Geräte in der Nähe, um das WLAN zu prüfen.";
            render();
        } else if (visible) {
            WifiLan before = lan;
            updateNetwork();
            if (lan != null && lan.sameAs(before) && run == null) launchScan();
        }
    }

    private void launchScan() {
        if (!visible || lan == null || run != null || !hasAccess() || lan.plan.peers.isEmpty()) return;
        reloadDevices();
        done = 0;
        message = "";
        permissionIssue = false;
        phase = "running";
        scanTime = OffsetDateTime.now().withNano(0);
        startTime = scanTime.format(DateTimeFormatter.ofPattern("HH:mm"));
        run = new ScanRun(lan.plan, lan.gateway, slow() ? 1500 : 680,
                names() && lan.localDns, new WifiProbe(lan), this);
        if (webEnabled()) {
            ScanRun source = run;
            discovery = new WebDiscovery(this, lan, new WebDiscovery.Listener() {
                @Override public void found(String ip, boolean https, int port, String title, String model, String path) {
                    if (!visible || source != run || !validPeer(ip)) return;
                    try {
                        Device entry = device(ip);
                        entry.discover(https, port, title, model, path);
                        results.put(ip, entry);
                        scheduleRender();
                    } catch (IllegalArgumentException ignored) {}
                }
                @Override public void warning(String warning) {
                    if (source != run) return;
                    message = warning;
                    scheduleRender();
                }
            });
            waitForServices = true;
            ui.postDelayed(serviceDeadline, 6500);
            discovery.start();
        }
        render();
        run.start();
    }

    private void cancelTasks() {
        if (run != null) run.cancel();
        run = null;
        waitForServices = false;
        ui.removeCallbacks(serviceDeadline);
        if (discovery != null) discovery.stop();
        discovery = null;
    }

    private void stop(String state, String note) {
        cancelTasks();
        phase = state;
        message = note;
        ui.removeCallbacks(renderTask);
        render();
    }

    @Override public void checked(ScanRun source, String ip, long micros, String name) {
        ui.post(() -> {
            if (!visible || source != run) return;
            if (micros >= 0) {
                Device item = device(ip);
                item.reply(name, micros);
                results.put(ip, item);
            }
            done++;
            if (done == lan.plan.peers.size() && !waitForServices) stop("done", message);
            else scheduleRender();
        });
    }
    @Override public void failed(ScanRun source, String error) {
        ui.post(() -> {
            if (source != run) return;
            permissionIssue = !hasAccess();
            stop("error", error);
        });
    }

    private boolean redrawPending;

    private void scheduleRender() {
        if (!redrawPending) {
            redrawPending = true;
            ui.postDelayed(renderTask, 120);
        }
    }

    private JSONObject row(Device d) throws JSONException {
        return personal(d).put("ip", d.ip).put("router", d.router).put("us", d.latency())
                .put("name", d.hostname()).put("service", d.serviceName()).put("model", d.model())
                .put("detected", d.detected()).put("urls", new JSONArray(d.advertised()))
                .put("shortcut", d.shortcut()).put("mesh", d.mesh());
    }

    private void render() {
        redrawPending = false;
        ui.removeCallbacks(renderTask);
        if (!visible || !ready || web == null) return;
        try {
            JSONObject data = new JSONObject();
            data.put("epoch", networkEpoch).put("web", webEnabled());
            data.put("state", phase).put("time", startTime).put("count", done)
                    .put("offline", offline).put("note", message).put("denied", permissionIssue)
                    .put("slow", slow()).put("names", names()).put("localDns", lan != null && lan.localDns)
                    .put("total", lan == null ? 0 : lan.plan.peers.size());
            if (lan != null) {
                data.put("ip", lan.plan.local).put("cidr", lan.plan.cidr)
                        .put("network", lan.plan.actualCidr).put("limited", lan.plan.limited)
                        .put("router", lan.gateway);
                if (validPeer(lan.gateway)) data.put("gatewayDetails", row(device(lan.gateway)));
            }
            JSONArray list = new JSONArray();
            for (Device d : results.values()) list.put(row(d));
            data.put("rows", list).put("dark", dark).put("update",updates.data());
            String safe = data.toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
            web.evaluateJavascript("window.showLan && window.showLan(" + safe + ")", null);
        } catch (JSONException never) { toast("Anzeigefehler"); }
    }

    private void settings(String action) {
        try {
            Intent intent = new Intent(action);
            if (Settings.ACTION_APPLICATION_DETAILS_SETTINGS.equals(action))
                intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (RuntimeException error) { toast("Einstellungen konnten nicht geöffnet werden."); }
    }

    public final class Controls {
        private void act(Runnable task) { ui.post(() -> { if (visible && ready) task.run(); }); }
        @JavascriptInterface public void theme(boolean night) {
            act(() -> {
                prefs.edit().putBoolean("dark", night).apply();
                setPalette(night);
                render();
            });
        }
        @JavascriptInterface public void external(String key) {
            act(() -> {
                String url;
                if ("github".equals(key)) url = "https://github.com/ceromihalik-dev/CM-IP-Scanner";
                else if ("author".equals(key)) url = "https://github.com/ceromihalik-dev";
                else if ("donate".equals(key)) url = "https://www.paypal.com/donate/?hosted_button_id=Y39Q96VMSJWG2";
                else return;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE));
                } catch (RuntimeException unavailable) { toast("Kein Browser verfügbar."); }
            });
        }
        @JavascriptInterface public void checkUpdates() { act(updates::check); }
        @JavascriptInterface public void downloadUpdate() { act(updates::download); }
        @JavascriptInterface public void installUpdate() { act(() -> { if (run == null) updates.install(); }); }
        @JavascriptInterface public void autoUpdates(boolean enabled) { act(() -> updates.auto(enabled)); }
        @JavascriptInterface public void notifyUpdates(boolean enabled) { act(() -> updates.requestAlerts(enabled)); }
        @JavascriptInterface public void start() { act(MainActivity.this::begin); }
        @JavascriptInterface public void stopScan() {
            act(() -> { if (run != null) stop("stopped", ""); });
        }
        @JavascriptInterface public void wifi() { act(() -> settings(Settings.ACTION_WIFI_SETTINGS)); }
        @JavascriptInterface public void permission() { act(() -> settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)); }
        @JavascriptInterface public void favorite(int epoch, String ip, boolean value) {
            act(() -> {
                if (!stillHere(epoch, ip) || !results.containsKey(ip)) return;
                Device entry = results.get(ip);
                entry.favorite = value;
                try { persist(entry); }
                catch (JSONException invalid) { toast("Speichern fehlgeschlagen."); }
            });
        }
        @JavascriptInterface public void saveDevice(int epoch, String ip, String alias, boolean star,
                                                     String link, String mesh, boolean create) {
            act(() -> {
                String error = "";
                try {
                    if (!stillHere(epoch, ip))
                        throw new IllegalArgumentException("Wähle eine andere Geräte-IP im angezeigten Suchbereich.");
                    Device entry = device(ip);
                    if (create && entry.saved())
                        throw new IllegalArgumentException("Bereits gespeichert. Bearbeite das Gerät in der Liste.");
                    if (create && !star && DeviceLink.clean(alias, 60).isEmpty() && link.trim().isEmpty())
                        throw new IllegalArgumentException("Gib einen Namen oder eine Webadresse ein oder setze einen Stern.");
                    entry.edit(alias, star, link, mesh);
                    persist(entry);
                } catch (IllegalArgumentException invalid) { error = invalid.getMessage(); }
                catch (JSONException invalid) { error = "Speichern fehlgeschlagen."; }
                web.evaluateJavascript("window.savedDevice(" + JSONObject.quote(error) + ")", null);
            });
        }
        @JavascriptInterface public void openDevice(int epoch, String ip, String url) {
            act(() -> {
                if (!stillHere(epoch, ip) || !device(ip).allows(url)) {
                    toast("Gerät oder WLAN hat sich geändert. Bitte neu prüfen.");
                    return;
                }
                try {
                    String target = DeviceLink.manual(ip, url);
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(target)).addCategory(Intent.CATEGORY_BROWSABLE));
                } catch (RuntimeException unavailable) { toast("Link konnte nicht geöffnet werden."); }
            });
        }
        @JavascriptInterface public void options(boolean slow, boolean names, boolean webSearch) {
            act(() -> {
                if (run == null) prefs.edit().putBoolean("slow", slow).putBoolean("names", names).putBoolean("web", webSearch).apply();
                render();
            });
        }
        @JavascriptInterface public void copy(String ip) {
            act(() -> {
                if (lan == null || ip == null || ip.isEmpty() || (!ip.equals(lan.plan.local)
                        && !ip.equals(lan.gateway) && !(validPeer(ip) && results.containsKey(ip)))) return;
                getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("IPv4", ip));
                if (Build.VERSION.SDK_INT < 33) toast("IP kopiert");
            });
        }
        @JavascriptInterface public void exportCsv() { act(MainActivity.this::export); }
    }

    private void export() {
        if (lan == null || run != null || results.isEmpty() || pendingCsv != null) return;
        ArrayList<Reading> rows = new ArrayList<>();
        for (Device d : results.values()) if (d.detected()) rows.add(d.reading());
        if (scanTime == null || rows.isEmpty()) return;
        pendingCsv = Reading.csv(rows, scanTime.toString(), lan.plan.cidr);
        String filename = "CM-IP-Scanner-" + scanTime.format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".csv";
        try {
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("text/csv")
                    .putExtra(Intent.EXTRA_TITLE, filename), EXPORT);
        } catch (RuntimeException noPicker) {
            pendingCsv = null;
            toast("Keine App zum Speichern gefunden.");
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != EXPORT) return;
        String csv = pendingCsv;
        pendingCsv = null;
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        if (csv == null) { toast("Bitte Export erneut starten."); return; }
        Uri destination = data.getData();
        new Thread(() -> {
            try {
                try (OutputStream out = getContentResolver().openOutputStream(destination, "wt")) {
                    if (out == null) throw new IOException();
                    out.write(csv.getBytes(StandardCharsets.UTF_8));
                }
                ui.post(() -> toast("CSV gespeichert"));
            } catch (IOException | RuntimeException error) {
                ui.post(() -> toast("Datei konnte nicht gespeichert werden."));
            }
        }, "csv-export").start();
    }

    private void toast(String text) {
        Toast.makeText(getApplicationContext(), text, Toast.LENGTH_SHORT).show();
    }
}
