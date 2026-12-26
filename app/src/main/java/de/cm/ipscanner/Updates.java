package de.cm.ipscanner;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.HttpsURLConnection;

/**
 * Liest ausschließlich das öffentliche Projekt. Keine Zugangsdaten, keine Geräte- oder Scandaten.
 * check und download gehören auf einen Hintergrundthread. Eine Installation erfolgt hier nie.
 */
public final class Updates {
    private static final String REPO = "ceromihalik-dev/CM-IP-Scanner";
    private static final String ROOT = "https://raw.githubusercontent.com/" + REPO + "/main/";
    private static final String LATEST = "https://api.github.com/repos/" + REPO + "/releases/latest";

    public final int code;
    public final String version, sha256, notes;
    public final boolean release;

    private Updates(int code, String version, String hash, Object changes) {
        this.code = code;
        this.version = version;
        this.release = code == 0;
        this.sha256 = hash.toLowerCase(Locale.ROOT);
        String notes = changes instanceof String ? ((String)changes).trim() : "";
        int end = Math.min(2000, notes.length());
        if (end > 0 && Character.isHighSurrogate(notes.charAt(end - 1))) end--;
        this.notes = notes.substring(0, end).replace('\u2028', '\n').replace('\u2029', '\n');
    }

    public boolean newerThan(int installedCode, String installedVersion) {
        return UpdatePolicy.newer(code, version, installedCode, installedVersion);
    }

    private static String apkName(String version) { return "CM-IP-Scanner-" + version + ".apk"; }

    private static String apkUrl(String version, boolean release) {
        String base = release ? "https://github.com/" + REPO + "/releases/download/v" + version + "/"
                : ROOT + "APK/";
        return base + apkName(version);
    }

    /** Die APK-Adresse ergibt sich aus der Versionsnummer, nie aus einem freien Feld des Manifests. */
    static Updates manifest(JSONObject info) {
        Object code = info.opt("versionCode");
        String version = info.optString("versionName", "");
        String hash = info.optString("sha256", "");
        if (!(code instanceof Integer) || (int)code < 1 || !UpdatePolicy.version(version)
                || !UpdatePolicy.hash(hash)) return null;
        return new Updates((int)code, version, hash, info.opt("notes"));
    }

    static Updates stable(JSONObject info) {
        String tag = info.optString("tag_name", "");
        if (!Boolean.FALSE.equals(info.opt("draft")) || !Boolean.FALSE.equals(info.opt("prerelease"))
                || !tag.startsWith("v") || !UpdatePolicy.version(tag.substring(1))) return null;
        String version = tag.substring(1);
        JSONArray assets = info.optJSONArray("assets");
        if (assets == null) return null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject file = assets.optJSONObject(i);
            if (file == null || !apkName(version).equals(file.optString("name"))
                    || !"uploaded".equals(file.optString("state"))
                    || !apkUrl(version, true).equals(file.optString("browser_download_url"))) continue;
            String value = file.optString("digest", "");
            if (value.startsWith("sha256:") && UpdatePolicy.hash(value.substring(7)))
                return new Updates(0, version, value.substring(7), info.opt("body"));
        }
        return null;
    }

    private static Updates read(String endpoint, boolean isRelease) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            fetch(endpoint, out, UpdatePolicy.MAX_JSON, 10);
            JSONObject json = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
            return isRelease ? stable(json) : manifest(json);
        } catch (IOException | JSONException | RuntimeException | StackOverflowError invalidOrOffline) {
            return null;
        }
    }

    public static Updates check() throws IOException {
        Updates current = read(ROOT + "update.json", false);
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
        Updates release = read(LATEST, true);
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
        if (release != null && (current == null || UpdatePolicy.later(release.version, current.version)))
            return release;
        if (current != null) return current;
        throw new IOException("Keine gültigen Update-Daten von GitHub erhalten. Bitte später erneut prüfen.");
    }

    private static void fetch(String address, OutputStream output, int limit, int seconds) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        URI uri = URI.create(address);
        for (int hop = 0; hop <= 3; hop++) {
            if (!UpdatePolicy.trusted(uri)) throw new IOException();
            long remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
            if (Thread.currentThread().isInterrupted() || remaining <= 0) throw new InterruptedIOException();
            HttpsURLConnection http = (HttpsURLConnection) uri.toURL().openConnection();
            try {
                http.setInstanceFollowRedirects(false);
                http.setConnectTimeout((int)Math.min(5000, remaining));
                http.setReadTimeout((int)Math.min(7000, remaining));
                http.setUseCaches(false);
                http.setRequestProperty("User-Agent", "CM-IP-Scanner");
                http.setRequestProperty("Accept-Encoding", "identity");
                if ("api.github.com".equals(uri.getHost()))
                    http.setRequestProperty("Accept", "application/vnd.github+json");
                int status = http.getResponseCode();
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    String target = http.getHeaderField("Location");
                    if (target == null || target.length() > 8192) throw new IOException();
                    uri = uri.resolve(target);
                    continue;
                }
                if (status != 200 || http.getContentLengthLong() > limit) throw new IOException();
                try (InputStream input = http.getInputStream()) {
                    UpdatePolicy.copy(input, output, limit, deadline);
                }
                return;
            } finally { http.disconnect(); }
        }
        throw new IOException();
    }

    @SuppressWarnings("deprecation")
    private static Signature signer(PackageInfo info) {
        Signature[] sig;
        if (Build.VERSION.SDK_INT >= 28) {
            sig = info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners();
        } else {
            sig = info.signatures;
        }
        return sig != null && sig.length == 1 ? sig[0] : null;
    }

    @SuppressWarnings("deprecation")
    private static long build(PackageInfo pkg) {
        return Build.VERSION.SDK_INT >= 28 ? pkg.getLongVersionCode() : pkg.versionCode;
    }

    @SuppressWarnings("deprecation")
    private void verify(Context context, File apk) throws IOException, PackageManager.NameNotFoundException {
        PackageManager pm = context.getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES
                : PackageManager.GET_SIGNATURES;
        PackageInfo installed = pm.getPackageInfo(context.getPackageName(), flags);
        PackageInfo candidate = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
        if (candidate == null || !UpdatePolicy.matches(installed.packageName, candidate.packageName,
                code, version, build(candidate), candidate.versionName, build(installed), installed.versionName))
            throw new Rejected("Paketname oder Version der APK passt nicht. Update verworfen.");
        if (candidate.applicationInfo == null || candidate.applicationInfo.minSdkVersion > Build.VERSION.SDK_INT)
            throw new Rejected("Dieses Update ist mit deiner Android-Version nicht kompatibel.");
        Signature expected = signer(installed);
        if (expected == null || !expected.equals(signer(candidate)))
            throw new Rejected("Die Signatur passt nicht zur installierten App. Update verworfen.");
    }

    private static final class Rejected extends IOException {
        Rejected(String message) { super(message); }
    }

    public File download(Context context) throws IOException {
        synchronized (Updates.class) {
            File tmp = null;
            try {
                File dir = new File(context.getCacheDir(), "updates");
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException();
                tmp = File.createTempFile("update-", ".apk", dir);
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                try (DigestOutputStream out = new DigestOutputStream(new FileOutputStream(tmp), digest)) {
                    fetch(apkUrl(version, release), out, UpdatePolicy.MAX_APK, 60);
                }
                if (!sha256.equals(UpdatePolicy.hex(digest)))
                    throw new Rejected("Die SHA-256-Prüfsumme stimmt nicht. Update verworfen.");
                verify(context, tmp);
                File result = new File(dir, "verified.apk");
                if (Thread.currentThread().isInterrupted() || !tmp.renameTo(result)) throw new IOException();
                return result;
            } catch (Rejected unsafe) {
                throw unsafe;
            } catch (IOException | RuntimeException | NoSuchAlgorithmException
                     | PackageManager.NameNotFoundException failure) {
                throw new IOException("Die APK konnte nicht geladen oder geprüft werden.");
            } finally {
                if (tmp != null && tmp.exists()) tmp.delete();
            }
        }
    }
}
