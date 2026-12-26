package de.cm.ipscanner;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.function.Consumer;

/** Android-Dateidialoge. Ein Import ändert vor der Bestätigung keine App-Daten. */
final class BackupFiles {
    private static final int SAVE = 75, LOAD = 76;
    private final Activity host;
    private final Inventory inventory;
    private final Consumer<Profiles> onImport;
    private String pending;

    BackupFiles(Activity host, Inventory inventory, Consumer<Profiles> onImport) {
        this.host = host;
        this.inventory = inventory;
        this.onImport = onImport;
    }

    void pick(boolean restore) {
        if (restore) { launch(true); return; }
        new AlertDialog.Builder(host).setTitle("Sicherung erstellen")
                .setMessage("Alle Profile, Gerätedaten, Notizen und Einstellungen werden als unverschlüsselte JSON-Datei exportiert. Wähle einen privaten Speicherort.")
                .setNegativeButton("Abbrechen",null).setPositiveButton("Speicherort wählen",(d,w) -> launch(false)).show();
    }

    private void launch(boolean restore) {
        try {
            Intent intent = new Intent(restore ? Intent.ACTION_OPEN_DOCUMENT : Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType(restore ? "*/*" : "application/json");
            if (!restore) {
                pending = inventory.backup();
                intent.putExtra(Intent.EXTRA_TITLE,"CM-IP-Scanner-" + LocalDate.now() + ".json");
            }
            host.startActivityForResult(intent,restore ? LOAD : SAVE);
        } catch (IllegalArgumentException ex) { pending = null; report(ex.getMessage()); }
        catch (RuntimeException ex) { pending = null; report("Dateiauswahl nicht verfügbar."); }
    }

    boolean result(int request, int code, Intent data) {
        if (request != SAVE && request != LOAD) return false;
        String snapshot = pending;
        pending = null;
        if (code != Activity.RESULT_OK || data == null || data.getData() == null) return true;
        Uri uri = data.getData();
        if (!"content".equals(uri.getScheme())) { report("Ungültiges Dateiziel."); return true; }
        new Thread(() -> {
            try {
                if (request == SAVE) {
                    if (snapshot == null) throw new IOException();
                    try (OutputStream out = host.getContentResolver().openOutputStream(uri,"wt")) {
                        if (out == null) throw new IOException();
                        out.write(snapshot.getBytes(StandardCharsets.UTF_8));
                    }
                    report("Sicherung gespeichert.");
                } else {
                    Profiles parsed;
                    try (InputStream in = host.getContentResolver().openInputStream(uri)) {
                        if (in == null) throw new IOException();
                        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                        byte[] block = new byte[8192];
                        int size;
                        while ((size = in.read(block)) != -1) {
                            if (bytes.size() > Profiles.MAX_BYTES-size) throw new IOException();
                            bytes.write(block,0,size);
                        }
                        String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes.toByteArray())).toString();
                        parsed = Profiles.parse(json);
                    }
                    host.runOnUiThread(() -> confirm(parsed));
                }
            } catch (IOException | RuntimeException | StackOverflowError failed) {
                report(request == SAVE ? "Speichern fehlgeschlagen. Bitte erneut versuchen." :
                        "Ungültige, zu große oder nicht lesbare Sicherung. Deine Daten bleiben erhalten.");
            }
        },"profile-backup").start();
        return true;
    }

    private void confirm(Profiles parsed) {
        if (host.isFinishing() || host.isDestroyed()) return;
        new AlertDialog.Builder(host).setTitle("Sicherung übernehmen?")
                .setMessage("Die Datei enthält " + parsed.count() + " Profile und " + parsed.deviceCount()
                        + " Geräteeinträge. Sie ersetzt alle bisherigen Profile, Verläufe und App-Einstellungen. Nur eigene Sicherungen verwenden.")
                .setNegativeButton("Abbrechen",null)
                .setPositiveButton("Daten ersetzen",(d,w) -> onImport.accept(parsed)).show();
    }

    private void report(String text) {
        host.runOnUiThread(() -> Toast.makeText(host.getApplicationContext(),text,Toast.LENGTH_LONG).show());
    }
}
