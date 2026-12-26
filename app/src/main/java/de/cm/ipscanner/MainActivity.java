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
import java.util.Map;
import java.util.TreeMap;

public final class MainActivity extends Activity implements ScanRun.Sink {
    private static final String LOCAL = "android.permission.ACCESS_LOCAL_NETWORK";
    private static final int ACCESS = 71, EXPORT = 72;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String,Reading> results = new TreeMap<>(Ipv4Plan::compare);
    private WebView web;
    private SharedPreferences prefs;
    private ConnectivityManager cm;
    private WifiLan lan;
    private String phase = "idle", message = "", offline = "", startTime = "", pendingCsv;
    private int done;
    private boolean ready, visible, requesting, watchingDefault, watchingWifi, permissionIssue;
    private ScanRun run;
    private OffsetDateTime scanTime;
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
        FrameLayout root = new FrameLayout(this);
        int color = Color.rgb(10,17,27);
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
        if (visible) updateNetwork();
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
            if (interrupted) run.cancel();
            run = null;
            lan = next;
            results.clear();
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
        results.clear();
        done = 0;
        message = "";
        permissionIssue = false;
        phase = "running";
        scanTime = OffsetDateTime.now().withNano(0);
        startTime = scanTime.format(DateTimeFormatter.ofPattern("HH:mm"));
        run = new ScanRun(lan.plan, lan.gateway, slow() ? 1500 : 680,
                names() && lan.localDns, new WifiProbe(lan), this);
        render();
        run.start();
    }

    private void stop(String state, String note) {
        if (run != null) run.cancel();
        run = null;
        phase = state;
        message = note;
        ui.removeCallbacks(renderTask);
        render();
    }

    @Override public void checked(ScanRun source, String ip, long micros, String name) {
        ui.post(() -> {
            if (!visible || source != run) return;
            if (micros >= 0) results.put(ip, new Reading(ip, name, micros, ip.equals(lan.gateway)));
            done++;
            if (done == lan.plan.peers.size()) stop("done", "");
            else if (!redrawPending) {
                redrawPending = true;
                ui.postDelayed(renderTask, 120);
            }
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
    private void render() {
        redrawPending = false;
        ui.removeCallbacks(renderTask);
        if (!visible || !ready || web == null) return;
        try {
            JSONObject data = new JSONObject();
            data.put("state", phase).put("time", startTime).put("count", done)
                    .put("offline", offline).put("note", message).put("denied", permissionIssue)
                    .put("slow", slow()).put("names", names()).put("localDns", lan != null && lan.localDns)
                    .put("total", lan == null ? 0 : lan.plan.peers.size());
            if (lan != null) {
                data.put("ip", lan.plan.local).put("cidr", lan.plan.cidr)
                        .put("network", lan.plan.actualCidr).put("limited", lan.plan.limited)
                        .put("router", lan.gateway);
            }
            JSONArray list = new JSONArray();
            for (Reading r : results.values()) list.put(new JSONObject().put("ip", r.ip)
                    .put("name", r.name).put("us", r.micros).put("router", r.router));
            data.put("rows", list);
            web.evaluateJavascript("window.showLan && window.showLan(" + data + ")", null);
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
        @JavascriptInterface public void start() { act(MainActivity.this::begin); }
        @JavascriptInterface public void stopScan() {
            act(() -> { if (run != null) stop("stopped", ""); });
        }
        @JavascriptInterface public void wifi() { act(() -> settings(Settings.ACTION_WIFI_SETTINGS)); }
        @JavascriptInterface public void permission() { act(() -> settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)); }
        @JavascriptInterface public void options(boolean slow, boolean names) {
            act(() -> {
                if (run == null) prefs.edit().putBoolean("slow", slow).putBoolean("names", names).apply();
                render();
            });
        }
        @JavascriptInterface public void copy(String ip) {
            act(() -> {
                if (lan == null || ip == null || ip.isEmpty() || (!ip.equals(lan.plan.local)
                        && !ip.equals(lan.gateway) && !results.containsKey(ip))) return;
                getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("IPv4", ip));
                if (Build.VERSION.SDK_INT < 33) toast("IP kopiert");
            });
        }
        @JavascriptInterface public void exportCsv() { act(MainActivity.this::export); }
    }

    private void export() {
        if (lan == null || run != null || results.isEmpty() || pendingCsv != null) return;
        pendingCsv = Reading.csv(results.values(), scanTime.toString(), lan.plan.cidr);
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
