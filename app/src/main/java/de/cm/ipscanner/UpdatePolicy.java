package de.cm.ipscanner;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.URI;
import java.security.MessageDigest;
import java.util.regex.Pattern;

/** Gemeinsame Grenzen für beide Update-Quellen. Ohne Android-Abhängigkeiten testbar. */
final class UpdatePolicy {
    private static final String COMPONENT = "(?:0|[1-9][0-9]{0,8})";
    private static final Pattern VERSION = Pattern.compile(COMPONENT + "\\." + COMPONENT + "\\." + COMPONENT);
    private static final Pattern HASH = Pattern.compile("[a-fA-F0-9]{64}");
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    static final int MAX_APK = 32 * 1024 * 1024;
    static final int MAX_JSON = 256 * 1024;

    private UpdatePolicy() {}

    static boolean version(String value) { return value != null && VERSION.matcher(value).matches(); }
    static boolean hash(String value) { return value != null && HASH.matcher(value).matches(); }

    static boolean later(String candidate, String installed) {
        if (!version(candidate) || !version(installed)) return false;
        String[] a = candidate.split("\\.");
        String[] b = installed.split("\\.");
        for (int i = 0; i < 3; i++) {
            int diff = Integer.compare(Integer.parseInt(a[i]), Integer.parseInt(b[i]));
            if (diff != 0) return diff > 0;
        }
        return false;
    }

    /** Bei GitHub-Releases ist die interne Build-Nummer erst im geprüften APK verfügbar. */
    static boolean newer(int code, String candidate, int installedCode, String installed) {
        return installedCode > 0 && (code == 0 || code > installedCode) && later(candidate, installed);
    }

    static boolean matches(String expectedPackage, String actualPackage, int code, String expectedVersion,
                           long actualCode, String actualVersion, long installedCode, String installedVersion) {
        return expectedPackage != null && expectedPackage.equals(actualPackage)
                && expectedVersion != null && expectedVersion.equals(actualVersion)
                && later(actualVersion, installedVersion)
                && installedCode > 0 && actualCode > installedCode && actualCode <= Integer.MAX_VALUE
                && (code == 0 || code == actualCode);
    }

    // Keine Präfix- oder Suffixvergleiche mit fremden Domains. HTTPS gilt für jeden Sprung.
    static boolean trusted(URI uri) {
        if (uri == null || !"https".equals(uri.getScheme()) || uri.getRawUserInfo() != null
                || uri.getRawFragment() != null || (uri.getPort() != -1 && uri.getPort() != 443))
            return false;
        String host = uri.getHost();
        return "raw.githubusercontent.com".equals(host) || "api.github.com".equals(host)
                || "github.com".equals(host) || "release-assets.githubusercontent.com".equals(host)
                || "objects.githubusercontent.com".equals(host)
                || "github-releases.githubusercontent.com".equals(host);
    }

    static void copy(InputStream input, OutputStream output, int limit, long deadline) throws IOException {
        byte[] chunk = new byte[16384];
        int n, count = 0;
        while ((n = input.read(chunk)) != -1) {
            if (Thread.currentThread().isInterrupted() || System.nanoTime() - deadline >= 0)
                throw new InterruptedIOException();
            if (n > limit - count) throw new IOException();
            output.write(chunk, 0, n);
            count += n;
        }
        if (count == 0) throw new IOException();
    }

    static String hex(MessageDigest digest) {
        StringBuilder text = new StringBuilder(64);
        for (byte b : digest.digest()) text.append(HEX[(b >>> 4) & 15]).append(HEX[b & 15]);
        return text.toString();
    }
}
