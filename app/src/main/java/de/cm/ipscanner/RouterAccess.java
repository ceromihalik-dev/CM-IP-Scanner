package de.cm.ipscanner;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.IOException;

/** Explizite Verbindung pro Abruf. Die Zugangsdaten gelangen weder in die Webseite noch in die Profile. */
final class RouterAccess {
    interface Listener {
        boolean current(WifiLan lan);
        void result(FritzClient.Result result);
        void status(String message);
    }
    private final Activity host;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Listener listener;
    private FritzClient running;
    private AlertDialog dialog;
    private WifiLan network;
    private final Runnable timeout = this::expired;
    private void expired() {
        cancel();
        listener.status("Die FRITZ!Box hat nicht rechtzeitig geantwortet.");
    }

    RouterAccess(Activity host, Listener listener) {
        this.host = host;
        this.listener = listener;
    }

    boolean busy() { return running != null; }

    void cancel() {
        ui.removeCallbacks(timeout);
        FritzClient previous = running;
        running = null;
        if (previous != null) previous.cancel();
        if (dialog != null) { dialog.dismiss(); dialog = null; }
    }

    void start(WifiLan lan) {
        cancel();
        network = lan;
        running = new FritzClient(lan);
        request(null,null,null);
    }

    private void request(String fingerprint, String username, String password) {
        final FritzClient client = running;
        boolean initial = fingerprint == null;
        listener.status(initial ? "Zertifikat der FRITZ!Box abrufen …" : "Geräteliste und Mesh werden gelesen …");
        ui.postDelayed(timeout,initial ? 18000 : 60000);
        new Thread(() -> {
            try {
                if (initial) {
                    String hash = client.fingerprint();
                    ui.post(() -> {
                        if (!valid(client)) return;
                        ui.removeCallbacks(timeout);
                        credentials(hash);
                    });
                } else {
                    FritzClient.Result result = client.read(fingerprint,username,password);
                    ui.post(() -> {
                        if (!valid(client)) return;
                        cancel();
                        listener.result(result);
                    });
                }
            } catch (IOException | RuntimeException error) {
                String description = error instanceof IOException ? error.getMessage() : "";
                ui.post(() -> {
                    if (running != client) return;
                    cancel();
                    listener.status(description == null || description.isEmpty() ?
                            "FRITZ!Box nicht erreichbar. Prüfe den lokalen App-Zugriff über TR-064." : description);
                });
            }
        }, "fritz-read").start();
    }

    private boolean valid(FritzClient client) {
        if (running != client) return false;
        if (listener.current(network)) return true;
        cancel();
        listener.status("Das WLAN hat sich geändert. Verbindung beendet.");
        return false;
    }

    private void credentials(String sha) {
        if (sha == null || sha.length() < 64) {
            cancel();
            listener.status("Kein gültiges Routerzertifikat verfügbar.");
            return;
        }
        int pad = Math.round(host.getResources().getDisplayMetrics().density * 20);
        LinearLayout form = new LinearLayout(host);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(pad,pad/2,pad,pad/2);
        ScrollView scroll = new ScrollView(host);
        scroll.addView(form);
        TextView info = new TextView(host);
        info.setText("Vergleiche den SHA-256-Fingerabdruck mit dem bekannten Zertifikat deiner FRITZ!Box (" +
                network.gateway + "). Bei Abweichung oder Unsicherheit abbrechen.");
        form.addView(info);
        TextView print = new TextView(host);
        print.setText(sha.replace(':',' '));
        print.setTextIsSelectable(true);
        print.setTypeface(android.graphics.Typeface.MONOSPACE);
        print.setPadding(0,pad/2,0,pad/2);
        form.addView(print);
        CheckBox verified = new CheckBox(host);
        verified.setText("Fingerabdruck stimmt überein");
        form.addView(verified);
        EditText login = new EditText(host), secret = new EditText(host);
        login.setHint("FRITZ!Box-Benutzer");
        secret.setHint("Kennwort");
        login.setSingleLine(true);
        secret.setSingleLine(true);
        login.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        secret.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        login.setSaveEnabled(false);
        secret.setSaveEnabled(false);
        login.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        secret.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        form.addView(login);
        form.addView(secret);
        TextView hint = new TextView(host);
        hint.setText("Nur lesender Zugriff im WLAN. Die App speichert die Zugangsdaten nicht.");
        form.addView(hint);
        dialog = new AlertDialog.Builder(host).setTitle("FRITZ!Box verbinden").setView(scroll)
                .setPositiveButton("Einlesen",null)
                .setNegativeButton("Abbrechen",(d,w) -> abandon())
                .setOnCancelListener(d -> abandon()).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(d -> { secret.getText().clear(); login.getText().clear(); });
        dialog.show();
        login.setEnabled(false);
        secret.setEnabled(false);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        verified.setOnCheckedChangeListener((btn,ok) -> {
            login.setEnabled(ok);
            secret.setEnabled(ok);
            if (dialog != null) dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(ok);
        });
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (running == null || !verified.isChecked() || !valid(running)) return;
            String user = login.getText().toString().trim();
            if (user.isEmpty()) { login.setError("Benutzer fehlt"); return; }
            if (secret.length()==0) { secret.setError("Kennwort fehlt"); return; }
            String pass = secret.getText().toString();
            dialog.dismiss();
            dialog = null;
            request(sha,user,pass);
        });
    }

    private void abandon() {
        cancel();
        listener.status("Abruf abgebrochen.");
    }
}
