package de.cm.ipscanner;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Steuert ausschließlich die vom Nutzer sichtbare Update-Seite. */
final class UpdateController {
    static final int NOTICE = 203;
    private static final long INTERVAL = 15 * 60_000L;
    private static final String AUTO = "autoUpdates", NOTIFY = "notifyUpdates";
    private final Activity host;
    private final SharedPreferences prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Runnable redraw;
    private final String installed;
    private final int code;
    private Updates available;
    private File verified;
    private long checked, attempted;
    private String state = "idle", message = "", warning = "";
    private boolean closed, foreground, openPage, pendingAuth;

    @SuppressWarnings("deprecation")
    UpdateController(Activity host, SharedPreferences prefs, Runnable redraw) {
        this.host = host;
        this.prefs = prefs;
        this.redraw = redraw;
        try {
            PackageInfo app = host.getPackageManager().getPackageInfo(host.getPackageName(), 0);
            installed = app.versionName;
            code = app.versionCode;
        } catch (PackageManager.NameNotFoundException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private boolean auto() { return prefs.getBoolean(AUTO,true); }
    private boolean alerts() { return prefs.getBoolean(NOTIFY,false); }

    void onIntent(Intent intent) {
        if (intent != null && intent.getBooleanExtra("openUpdates",false)) {
            openPage = true;
            intent.removeExtra("openUpdates");
            if (foreground) {
                if (auto()) check();
                redraw.run();
            }
        }
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            ui.removeCallbacks(this);
            if (!foreground || closed || !auto()) return;
            if (System.currentTimeMillis() - attempted >= INTERVAL && verified == null) check();
            ui.postDelayed(this, INTERVAL);
        }
    };
    void resume() {
        foreground = true;
        if (alerts() && !UpdateJob.configure(host,true)) setAlerts(false);
        if (verified != null && !verified.isFile()) {
            verified = null;
            state = "available";
            message = "Die Datei wurde entfernt. Bitte erneut laden.";
        }
        if (pendingAuth) {
            pendingAuth = false;
            message = host.getPackageManager().canRequestPackageInstalls()
                    ? "Freigabe erteilt. Tippe auf „Update installieren“."
                    : "Die Installation ist noch nicht freigegeben.";
        }
        if (openPage && auto()) check();
        tick.run();
        redraw.run();
    }
    void pause() {
        foreground = false;
        ui.removeCallbacks(tick);
    }
    void close() {
        closed = true;
        pause();
        io.shutdownNow();
    }

    void auto(boolean enabled) {
        prefs.edit().putBoolean(AUTO,enabled).apply();
        if (!enabled) setAlerts(false);
        tick.run();
        redraw.run();
    }
    void requestAlerts(boolean enabled) {
        if (!enabled || !auto()) { setAlerts(false); return; }
        if (Build.VERSION.SDK_INT >= 33 && host.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            host.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},NOTICE);
            return;
        }
        setAlerts(true);
    }
    void setAlerts(boolean enabled) {
        boolean desired = enabled && auto();
        prefs.edit().putBoolean(NOTIFY,desired).apply();
        boolean ok = UpdateJob.configure(host,desired);
        if (desired && !ok) prefs.edit().putBoolean(NOTIFY,false).apply();
        warning = desired && !ok ? "Benachrichtigungen sind gesperrt oder Android konnte die Prüfung nicht planen." : "";
        redraw.run();
    }
    private boolean busy() { return "checking".equals(state) || "downloading".equals(state); }

    void check() {
        if (closed || busy()) return;
        attempted = System.currentTimeMillis();
        state = "checking";
        message = "";
        redraw.run();
        io.execute(() -> {
            try {
                Updates result = Updates.check();
                ui.post(() -> {
                    if (closed) return;
                    checked = System.currentTimeMillis();
                    if (result.newerThan(code,installed)) {
                        if (available == null || !available.sha256.equals(result.sha256)) verified = null;
                        available = result;
                        state = verified == null ? "available" : "ready";
                    } else {
                        available = null;
                        verified = null;
                        state = "current";
                    }
                    redraw.run();
                });
            } catch (IOException | RuntimeException error) {
                failure("GitHub ist nicht erreichbar oder liefert keine gültigen Versionsdaten. Bitte später erneut prüfen.");
            }
        });
    }
    private void failure(String text) {
        ui.post(() -> {
            if (closed) return;
            message = text;
            state = verified != null ? "ready" : available != null ? "available" : "error";
            redraw.run();
        });
    }
    void download() {
        if (closed || busy() || available == null || verified != null) return;
        Updates version = available;
        state = "downloading";
        message = "";
        redraw.run();
        io.execute(() -> {
            try {
                File file = version.download(host.getApplicationContext());
                ui.post(() -> {
                    if (closed) return;
                    verified = file;
                    state = "ready";
                    redraw.run();
                });
            } catch (IOException | RuntimeException error) {
                failure(error instanceof IOException && error.getMessage()!=null ?
                        error.getMessage() : "Download fehlgeschlagen.");
            }
        });
    }

    void install() {
        if (!foreground || closed || !"ready".equals(state) || available == null || verified == null) return;
        if (!verified.isFile()) {
            state = "available";
            verified = null;
            message = "Die Datei fehlt. Bitte erneut laden.";
            redraw.run();
            return;
        }
        try {
            if (!host.getPackageManager().canRequestPackageInstalls()) {
                pendingAuth = true;
                host.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + host.getPackageName())));
                return;
            }
            // Nur auf ausdrücklichen Tastendruck. Die letzte Entscheidung trifft der Android-Dialog.
            Intent intent = new Intent(Intent.ACTION_VIEW).setDataAndType(ApkProvider.URI, ApkProvider.MIME)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            host.startActivity(intent);
            message = "Android übernimmt die Installation. Bei Abbruch kannst du es erneut versuchen.";
        } catch (RuntimeException denied) {
            pendingAuth = false;
            message = "Der Android-Installer konnte nicht geöffnet werden. Prüfe die Installationsfreigabe.";
        }
        redraw.run();
    }

    JSONObject data() throws JSONException {
        JSONObject info = new JSONObject().put("installed",installed).put("state",state)
                .put("automatic",auto()).put("notify",alerts()).put("warning",warning)
                .put("message",message).put("open",openPage)
                .put("checked",checked == 0 ? "" : new SimpleDateFormat("dd.MM. · HH:mm",Locale.GERMANY).format(new Date(checked)));
        if (available != null) info.put("version",available.version).put("notes",available.notes);
        if (verified != null) info.put("canInstall",host.getPackageManager().canRequestPackageInstalls());
        openPage = false;
        return info;
    }
}
