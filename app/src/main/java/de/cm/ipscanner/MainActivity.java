package de.cm.ipscanner;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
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
    private Inventory inventory;
    private RouterAccess router;
    private int routerPermission = -1;
    private String routerStatus = "";
    private BackupFiles files;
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
        inventory = new Inventory(prefs);
        files = new BackupFiles(this, inventory, this::restored);
        router = new RouterAccess(this, new RouterAccess.Listener() {
            @Override public boolean current(WifiLan expected) {
                try { return visible && hasAccess() && expected.sameAs(WifiLan.current(cm)); }
                catch (RuntimeException lost) { return false; }
            }
            @Override public void result(FritzClient.Result result) {
                inventory.merge(result,results);
                routerStatus = "";
                render();
            }
            @Override public void status(String note) {
                routerStatus = note;
                render();
            }
        });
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
        try {
            String screen = asset("screen.html").replace("/* EMBED_BRANDS */",asset("brands.js"));
            web.loadDataWithBaseURL("https://appassets.androidplatform.net/",
                    screen, "text/html", "UTF-8", null);
        } catch (IOException e) {
            toast("Oberfläche konnte nicht geladen werden.");
            finish();
        }
    }

    @SuppressWarnings("deprecation")
    private String asset(String file) throws IOException {
        try (InputStream input = getAssets().open(file)) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = input.read(chunk)) != -1) buffer.write(chunk, 0, n);
            return buffer.toString("UTF-8");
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
        if (router.busy()) {
            router.cancel();
            routerStatus = "Abruf beim Verlassen der App beendet.";
        }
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
            router.cancel();
            routerStatus = "";
            inventory.flush();
            networkEpoch++;
            lan = next;
            inventory.connect(lan);
            inventory.load(results);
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

    private void resetView() {
        router.cancel();
        routerStatus = "";
        networkEpoch++;
        inventory.load(results);
        phase = "idle";
        message = startTime = "";
        done = 0;
        scanTime = null;
        render();
    }

    private void restored(Profiles incoming) {
        if (run != null || router.busy()) { toast("Bitte erst den laufenden Abruf beenden."); return; }
        try {
            inventory.restore(incoming);
            setPalette(prefs.getBoolean("dark",false));
            boolean auto = prefs.getBoolean("autoUpdates",true);
            updates.auto(auto);
            updates.setAlerts(auto && prefs.getBoolean("notifyUpdates",false));
            resetView();
            toast("Sicherung übernommen.");
        } catch (IllegalArgumentException ex) { toast("Sicherung konnte nicht übernommen werden."); }
    }

    private void profileAction(int epoch, String action, String name) {
        updateNetwork();
        if (run != null || router.busy() || epoch != networkEpoch || lan == null) return;
        try {
            inventory.change(action,name);
            resetView();
            if ("clear".equals(action)) toast("Verlauf geleert.");
        } catch (IllegalArgumentException error) { toast(error.getMessage()); }
    }

    private void changeProfile(int epoch, String action, String name) {
        boolean clear = "clear".equals(action);
        if (!clear && !"delete".equals(action)) { profileAction(epoch,action,name); return; }
        if (inventory.current == null || epoch != networkEpoch) return;
        new AlertDialog.Builder(this).setTitle(clear?"Verlauf leeren?":"Profil löschen?")
                .setMessage(clear ? "Der Verlauf von „"+inventory.current.name+"“ wird gelöscht. Deine Geräteangaben bleiben erhalten." :
                    "„"+inventory.current.name+"“ mit Verlauf, Favoriten, Webadressen und Notizen dauerhaft entfernen?")
                .setPositiveButton(clear?"Leeren":"Löschen",(d,w) -> profileAction(epoch,action,name))
                .setNegativeButton("Abbrechen",null).show();
    }

    private void readRouter(int epoch) {
        if (!visible || requesting || run != null || router.busy()) return;
        updateNetwork();
        if (epoch != networkEpoch || lan == null || !validPeer(lan.gateway) || inventory.current == null) {
            toast("Kein Router im aktuellen Suchbereich.");
            return;
        }
        if (!hasAccess()) {
            requesting = true;
            routerPermission = epoch;
            requestPermissions(new String[]{LOCAL}, ACCESS);
            return;
        }
        router.start(lan);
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
        if (!visible || requesting || run != null || router.busy()) return;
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
        int target = routerPermission;
        routerPermission = -1;
        if (!hasAccess()) {
            permissionIssue = true;
            message = "Erlaube den Zugriff auf Geräte in der Nähe, um das WLAN zu prüfen.";
            render();
        } else if (target >= 0) {
            readRouter(target);
        } else if (visible) {
            WifiLan before = lan;
            updateNetwork();
            if (lan != null && lan.sameAs(before) && run == null) launchScan();
        }
    }

    private void launchScan() {
        if (!visible || lan == null || run != null || !hasAccess() || lan.plan.peers.isEmpty()) return;
        inventory.resetReadings();
        routerStatus = "";
        inventory.load(results);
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
                        inventory.seen(entry);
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
        inventory.flush();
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
                inventory.seen(item);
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

    private void render() {
        redrawPending = false;
        ui.removeCallbacks(renderTask);
        if (!visible || !ready || web == null) return;
        try {
            JSONObject data = new JSONObject();
            inventory.addSummary(data);
            data.put("routerBusy",router.busy()).put("routerStatus",routerStatus);
            data.put("epoch", networkEpoch).put("web", webEnabled());
            data.put("state", phase).put("time", startTime).put("count", done)
                    .put("offline", offline).put("note", message).put("denied", permissionIssue)
                    .put("slow", slow()).put("names", names()).put("localDns", lan != null && lan.localDns)
                    .put("total", lan == null ? 0 : lan.plan.peers.size());
            if (lan != null) {
                data.put("ip", lan.plan.local).put("cidr", lan.plan.cidr)
                        .put("network", lan.plan.actualCidr).put("limited", lan.plan.limited)
                        .put("router", lan.gateway);
                if (validPeer(lan.gateway)) data.put("gatewayDetails", inventory.row(device(lan.gateway)));
            }
            JSONArray list = new JSONArray();
            for (Device d : results.values()) list.put(inventory.row(d));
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
        @JavascriptInterface public void logos(boolean on) {
            act(() -> { prefs.edit().putBoolean("logos",on).apply(); render(); });
        }
        @JavascriptInterface public void profile(int epoch, String action, String name) {
            act(() -> changeProfile(epoch,action,name));
        }
        @JavascriptInterface public void backup(boolean restore) {
            act(() -> {
                if (run == null && !router.busy()) files.pick(restore);
            });
        }
        @JavascriptInterface public void routerSync(int epoch) {
            act(() -> {
                if (router.busy()) {
                    router.cancel();
                    routerStatus = "Abruf abgebrochen.";
                    render();
                } else readRouter(epoch);
            });
        }
        @JavascriptInterface public void favorite(int epoch, String ip, boolean value) {
            act(() -> {
                if (!stillHere(epoch, ip) || !results.containsKey(ip)) return;
                Device entry = results.get(ip);
                Profiles.Entry old = inventory.entry(ip);
                boolean previous = entry.favorite;
                entry.favorite = value;
                try {
                    inventory.store(results,entry,old==null?"":old.brand,old==null?"":old.group,old==null?"":old.note);
                } catch (IllegalArgumentException invalid) { entry.favorite = previous; toast(invalid.getMessage()); }
                render();
            });
        }
        @JavascriptInterface public void saveDevice(int epoch, String ip, String alias, boolean star,
                                                     String link, String mesh, boolean create,
                                                     String brand, String group, String note) {
            act(() -> {
                String error = "";
                try {
                    if (!stillHere(epoch, ip))
                        throw new IllegalArgumentException("Wähle eine andere Geräte-IP im angezeigten Suchbereich.");
                    Profiles.Entry old = inventory.entry(ip);
                    if (create && old != null && old.saved())
                        throw new IllegalArgumentException("Bereits gespeichert. Bearbeite das Gerät in der Liste.");
                    Device form = new Device(ip,lan.gateway);
                    form.edit(alias,star,link,mesh);
                    if (create && !form.saved() && brand.isEmpty() && group.trim().isEmpty() && note.trim().isEmpty())
                        throw new IllegalArgumentException("Gib einen Namen oder eine Webadresse ein oder setze einen Stern.");
                    Device entry = device(ip);
                    inventory.store(results,form,brand,group,note);
                    entry.edit(form.alias,form.favorite,form.manual,form.customMesh);
                    if (entry.detected() || results.containsKey(ip)) results.put(ip,entry);
                    render();
                } catch (IllegalArgumentException invalid) { error = invalid.getMessage(); }
                web.evaluateJavascript("window.savedDevice(" + JSONObject.quote(error) + ")", null);
            });
        }
        @JavascriptInterface public void openDevice(int epoch, String ip, String url) {
            act(() -> {
                if (!stillHere(epoch, ip) || !inventory.allows(device(ip),url)) {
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
        if (files.result(requestCode,resultCode,data)) return;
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
