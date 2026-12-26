package de.cm.ipscanner;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

/** Testet die Update-Grenzen lokal. Netzwerk und Android-Gerät sind nicht erforderlich. */
public final class UpdatePolicyTest {
    private static int checks;
    private static void must(boolean ok, String detail) {
        checks++;
        if (!ok) throw new AssertionError(detail);
    }

    private static boolean accepted(int count, int limit, int seconds) {
        try {
            byte[] data = new byte[count];
            ByteArrayOutputStream target = new ByteArrayOutputStream();
            UpdatePolicy.copy(new ByteArrayInputStream(data), target, limit,
                    System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds));
            return Arrays.equals(data, target.toByteArray());
        } catch (IOException expected) {
            return false;
        }
    }

    private static boolean matches(String pkg, int code, String version) {
        return UpdatePolicy.matches("de.cm.ipscanner", pkg, 3, "1.2.0", code, version, 2, "1.1.0");
    }

    public static void main(String[] args) throws Exception {
        for (String invalid : new String[]{null, "", "1", "1.0", "1.1.0-beta", "α.1.0", "v1.1.0",
                "1.01.1", "1.-1.1", "1.2.3/../", "1.0.1111111111", "0.0.0\n", " 2.0.0"}) {
            must(!UpdatePolicy.version(invalid), "Ungültige Version " + invalid);
        }
        must(UpdatePolicy.later("1.10.0", "1.9.9"), "Zweistellige Version");
        must(UpdatePolicy.later("2.0.0", "1.9.99"), "Hauptversion");
        must(!UpdatePolicy.later("1.10.0", "1.10.0"), "Unverändert");
        must(!UpdatePolicy.later("1.9.0", "1.10.0"), "Frühere Version");
        must(UpdatePolicy.newer(3, "1.2.0", 2, "1.1.0"), "Neues Manifest");
        must(!UpdatePolicy.newer(1, "1.2.0", 2, "1.1.0"), "Kleinere Build-Nummer");
        must(!UpdatePolicy.newer(2, "1.2.0", 2, "1.1.0"), "Identische Build-Nummer");
        must(!UpdatePolicy.newer(3, "1.1.0", 2, "1.1.0"), "Gleiche Fassung mit anderer Build-Nummer");
        must(UpdatePolicy.newer(0, "1.1.1", 2, "1.1.0"), "Release ohne vorab bekannte Build-Nummer");
        String app = "de.cm.ipscanner";
        must(matches(app, 3, "1.2.0"), "Metadaten");
        must(!matches(app, 4, "1.2.0"), "Falsche Build-Nummer");
        must(!matches(app, 3, "1.2.1"), "Falsche Version");
        must(!matches("de.cm.other", 3, "1.2.0"), "Anderes Paket");
        must(!UpdatePolicy.matches(app, app, 0, "1.2.0", 2, "1.2.0", 2, "1.1.0"),
                "Build-Nummer im Release muss steigen");
        must(UpdatePolicy.matches(app, app, 0, "1.2.0", 6, "1.2.0", 2, "1.1.0"),
                "Release mit höherer Build-Nummer");
        for (String invalid : new String[]{"http://github.com/x", "https://github.com:444/x",
                "https://github.com.example.com/x", "https://evil.example/?host=github.com",
                "https://github.com@evil.example/x", "https://me@github.com/x", "https://github.com/#x",
                "//raw.githubusercontent.com/x", "file:///x", "https://127.0.0.1/x", "https://192.168.0.1/x"})
            must(!UpdatePolicy.trusted(URI.create(invalid)), invalid);
        for (String allow : new String[]{"https://api.github.com/repos/a/b/releases/latest",
                "https://raw.githubusercontent.com/a/b/main/update.json", "https://github.com/a/b/releases/download/v1.0.0/a.apk",
                "https://release-assets.githubusercontent.com/github-production-release-asset/x?token=beispiel"})
            must(UpdatePolicy.trusted(URI.create(allow)), allow);
        must(accepted(16385, 16385, 5), "Datei an der Größenobergrenze");
        must(!accepted(16385, 16384, 5), "Datei zu groß");
        must(!accepted(0, 1000, 5), "Leere Datei");
        must(!accepted(10, 100, -1), "Zeitlimit");
        Thread.currentThread().interrupt();
        must(!accepted(10, 100, 5), "Abbruch");
        Thread.interrupted();
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        try (DigestOutputStream out = new DigestOutputStream(new ByteArrayOutputStream(), sha)) {
            UpdatePolicy.copy(new ByteArrayInputStream("abc".getBytes(StandardCharsets.UTF_8)), out,
                    3, System.nanoTime() + TimeUnit.SECONDS.toNanos(5));
        }
        String hex = UpdatePolicy.hex(sha);
        must("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad".equals(hex), "SHA-256");
        must(UpdatePolicy.hash(hex) && !UpdatePolicy.hash(hex.substring(1))
                && !UpdatePolicy.hash(hex + "0") && !UpdatePolicy.hash("x" + hex.substring(1)), "Hexadezimalformat");
        System.out.println("UpdatePolicyTest OK (" + checks + " Prüfungen)");
    }
}
