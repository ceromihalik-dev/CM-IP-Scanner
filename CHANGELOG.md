# Changelog

## 1.2.0 · 26.12.2026

**Android-Build 3** · [APK herunterladen](https://raw.githubusercontent.com/ceromihalik-dev/CM-IP-Scanner/main/APK/CM-IP-Scanner-1.2.0.apk)

- Der Scan findet zusätzlich HTTP- und HTTPS-Dienste, die Geräte im WLAN über DNS-SD melden. Das funktioniert auch bei ausbleibender Ping-Antwort.
- Die Detailansicht zeigt die gemeldeten Webadressen, Namen und Modellhinweise, zum Beispiel für FRITZ!Box, FRITZ!Repeater, ESP32 und ESP8266.
- Die Weltkugel öffnet die bevorzugte Weboberfläche im Browser. Unter **Router & Mesh** lässt sich der Mesh-Link der FRITZ!Box anpassen.
- Über den Stern merkst du dir Geräte. Auch eigene Namen und Webadressen bleiben lokal gespeichert. Das Plus fügt eine IP manuell hinzu.
- **Web** und **Favoriten** lassen sich mit der Textsuche kombinieren. Gespeicherte Einträge ohne aktuelle Antwort bleiben als solche erkennbar.
- Die CSV enthält nur aktuelle Treffer. Fehlt bei einem Webdienst die Ping-Antwort, bleibt die Antwortzeit leer.

Für das Update von 1.1.0 genügt **Updates → Jetzt prüfen**. Android fragt vor der Installation nach.

## 1.1.0 · 26.12.2026

**Android-Build 2** · [APK herunterladen](https://github.com/ceromihalik-dev/CM-IP-Scanner/raw/refs/heads/main/APK/CM-IP-Scanner-1.1.0.apk)

- Neues App-Symbol und neue Oberfläche in Hell und Dunkel. Die App merkt sich die Auswahl.
- Die vier Ansichten Scanner, Updates, Einstellungen und Info lassen sich über die untere Leiste öffnen.
- Unter Info stehen Ersteller, GitHub-Profil, Projektseite und der freiwillige PayPal-Spendenlink.
- Die App prüft beim Öffnen auf neue Versionen. Eine manuelle Prüfung ist jederzeit möglich. Wer möchte, aktiviert zusätzliche Benachrichtigungen im Hintergrund.
- Vor der Installation werden SHA-256, Paketname, Versionsangaben, Systemkompatibilität und Signatur geprüft. Download und Installation erfordern jeweils einen Tastendruck.
- Ein Changelog ist direkt in der App verfügbar.

Version 1.0.0 hat keine Updatefunktion. Installiere 1.1.0 einmalig über die vorhandene App.

## 1.0.0 · 26.12.2026

**Android-Build 1**

- Erster WLAN-Scan für private IPv4-Netze mit Live-Fortschritt und Abbruch.
- Anzeige von Smartphone-IP und Router, Ping-Antwortzeiten und optionalen DNS-Namen.
- Geräte suchen, IP-Adressen kopieren und Ergebnisse als CSV exportieren.
