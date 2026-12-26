package de.cm.ipscanner;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

/** Optionaler Versionshinweis. Android bestimmt den genauen Ausführungszeitpunkt. */
public final class UpdateJob extends JobService {
    private static final int ID = 1101;
    private static final String CHANNEL = "versions";
    private static final String ANNOUNCED = "lastAnnouncedVersion";
    private final Handler main = new Handler(Looper.getMainLooper());
    // Zugriff nur vom Hauptthread. Verspätete Ergebnisse gestoppter Jobs werden verworfen.
    private Thread worker;

    public static boolean configure(Context context, boolean enabled) {
        try {
            JobScheduler scheduler = context.getSystemService(JobScheduler.class);
            NotificationManager notifications = context.getSystemService(NotificationManager.class);
            if (scheduler == null || notifications == null) return false;
            JobInfo previous = scheduler.getPendingJob(ID);
            if (!enabled) {
                if (previous != null) scheduler.cancel(ID);
                notifications.cancel(ID);
                return true;
            }
            notifications.createNotificationChannel(new NotificationChannel(
                    CHANNEL, "App-Updates", NotificationManager.IMPORTANCE_DEFAULT));
            if (!canNotify(context, notifications)) {
                if (previous != null) scheduler.cancel(ID);
                return false;
            }
            if (previous != null) return true;
            JobInfo job = new JobInfo.Builder(ID, new ComponentName(context, UpdateJob.class))
                    .setPeriodic(TimeUnit.HOURS.toMillis(6))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build();
            return scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private static boolean canNotify(Context context, NotificationManager notifications) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return false;
        if (notifications == null || !notifications.areNotificationsEnabled()) return false;
        NotificationChannel channel = notifications.getNotificationChannel(CHANNEL);
        return channel != null && channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    private boolean enabled(SharedPreferences preferences) {
        return preferences.getBoolean("autoUpdates", true)
                && preferences.getBoolean("notifyUpdates", false)
                && canNotify(this, getSystemService(NotificationManager.class));
    }

    @Override public boolean onStartJob(JobParameters params) {
        if (worker != null) return false;
        worker = new Thread(() -> {
            Thread current = Thread.currentThread();
            Updates update = check();
            main.post(() -> {
                if (worker != current) return;
                worker = null;
                try {
                    if (update != null) announce(update);
                } catch (RuntimeException unavailable) {
                    // Berechtigung oder Kanal können während der Abfrage entfallen.
                } finally {
                    jobFinished(params, false);
                }
            });
        }, "cm-version-check");
        worker.start();
        return true;
    }

    @SuppressWarnings("deprecation")
    private Updates check() {
        try {
            if (!enabled(getSharedPreferences("settings", MODE_PRIVATE))
                    || Thread.currentThread().isInterrupted()) return null;
            PackageInfo installed = getPackageManager().getPackageInfo(getPackageName(), 0);
            Updates latest = Updates.check();
            if (latest != null && latest.newerThan(installed.versionCode, installed.versionName)) {
                return latest;
            }
        } catch (IOException | PackageManager.NameNotFoundException | RuntimeException unavailable) {
            // Ein regulärer späterer Durchlauf genügt auch bei fehlender Internetverbindung.
        }
        return null;
    }

    private void announce(Updates update) {
        SharedPreferences preferences = getSharedPreferences("settings", MODE_PRIVATE);
        if (!enabled(preferences) || update.version.equals(preferences.getString(ANNOUNCED, ""))) return;
        Intent showUpdate = new Intent(this, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra("openUpdates", true);
        PendingIntent tap = PendingIntent.getActivity(this, ID, showUpdate,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notice = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("CM IP-Scanner " + update.version + " verfügbar")
                .setContentText("Tippe hier, um die Änderungen und das Update anzusehen.")
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build();
        getSystemService(NotificationManager.class).notify(ID, notice);
        preferences.edit().putString(ANNOUNCED, update.version).apply();
    }

    @Override public boolean onStopJob(JobParameters params) {
        if (worker != null) worker.interrupt();
        worker = null;
        return false;
    }

    @Override public void onDestroy() {
        if (worker != null) worker.interrupt();
        worker = null;
        super.onDestroy();
    }
}
