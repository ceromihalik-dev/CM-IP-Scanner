# Prüfbericht für CM IP-Scanner 1.4.0

26. Dezember 2026 · Paket `de.cm.ipscanner` · Versionscode 5 · Mindest-API 26 · Ziel-API 37

Dieses Paket enthält auch die für 1.3 vorgesehenen Funktionen. Der Test begann mit der unveränderten 1.2.0 vom bisherigen GitHub-Stand.

## Update auf Android

In einem isolierten Android-8.1-Emulator (API 27, x86) wurden vor dem Test eigene Angaben mit der bisherigen App gespeichert. Der Test verwendete die echte signierte 1.4.0 und die zugehörige Versionsdatei. Da der Emulator keine externe DNS-Auflösung hat, stellte ein separates Testpaket diese Dateien als simulierte HTTPS-Antworten bereit. Die Updateprüfung der 1.2.0 blieb unverändert.

Alle 19 Prüfungen bestanden. Sie umfassten eine gültige Versionsdatei, die alternative Veröffentlichung als stabiles Release, das Verwerfen von Vorabversionen, eine falsche Prüfsumme, ein fremdes Zertifikat, einen unpassenden Versionscode, alte APKs und ungültige Adressen.

<p>
<img src="docs/Update-1.4.0.png" alt="1.2.0 bietet die neue Version im Android-Emulator an" width="240">
<img src="docs/Geprueft-1.4.0.png" alt="Die App hat das Update auf 1.4.0 geprüft" width="240">
</p>

### Installation und Datenübernahme

Die in 1.2.0 angezeigte APK wurde über **Update herunterladen** und **Update installieren** an Android übergeben. Nach der Freigabe und Bestätigung meldete der Paketmanager 1.4.0 mit Versionscode 5. Die aus dem Emulator zurückgelesene APK entsprach bytegenau dem Veröffentlichungspaket. Vor diesem Test reagierte die Systemoberfläche des langsam emulierten Android zeitweise nicht. Nach „Warten“ lief der Dialog weiter.

Auf der installierten 1.4.0 bestanden 69 Prüfungen über drei App-Prozesse. Die Prüfungen nutzten die JavaScript-Schnittstelle des echten Android-WebViews und die Profildatenbank. Geprüft wurden die Übernahme eines Favoriten mit eigenem Namen, Web- und Mesh-Adresse aus 1.2.0, Herstelleranzeige und Schalter, Gruppen, Notizen, Profilwechsel, Bearbeiten und Löschen, die Zusammenführung eingespeister Routerdaten, Zeitstempel und das Verhalten nach einem Neustart. Der Import einer fehlerhaften Sicherung ließ die vorhandenen Daten unverändert.

Der Test der Sicherung verwendete die Daten im Speicher. Die Auswahl eines Speicherortes bei einem externen Dokumentenanbieter war kein Teil der automatisierten Prüfungen. Die zusätzlichen temporären Testpakete wurden entfernt.

## Funktionsprüfungen

| Bereich | Ergebnis |
| --- | --- |
| Herstelleranzeige | 362 Prüfungen bestanden. 35 Zuordnungen, 16 externe Logo-Vektoren, CM-Monogramm und eigene Symbole. Keine Internetanfragen. |
| Profile und Datensicherung | 177 Prüfungen bestanden. Profilwechsel, MAC- und IP-Wechsel, konkurrierende Geräte, Löschen, Neustart, Größenbeschränkungen, ungültige Adressen und beschädigte Sicherungen. |
| FRITZ!Box-Anbindung | 48 Prüfungen bestanden. Lokaler HTTPS-Testserver mit kurzlebigem Zertifikat und simulierten Routerantworten. |
| Oberfläche | Sechs Displaygrößen einschließlich Querformat in Chromium. Filter, Navigation, Details, Logo-Schalter, Gruppen, Notizen, Profilverwaltung, Mesh-Baum, fehlende und widersprüchliche Zuordnungen sowie Updatezustände geprüft. |
| Bestehende Funktionen | Java-Tests für IPv4-Bereiche, DNS-Namen, Scanablauf, CSV, Webadressen, Gerätemodell und Updates bestanden. |
| APK | Version, Prüfsummen, Android-Metadaten, Gradle, Berechtigungen, Changelog, eingebettete Oberfläche, Herstellerdaten und Zertifikat stimmten überein. |

Die Prüfung der Router-Anbindung nutzte einen Testserver auf dem Build-Rechner. Geprüft wurden Zertifikatsvorschau ohne HTTP-Anfrage, abweichender Fingerabdruck, Digest-Anmeldung mit und ohne QOP, abgelehnte Anmeldung, fehlende Rechte auf optionale Angaben, abgelehnte Weiterleitungen, Gerätelisten, Mesh-Daten und Reservierungen. Die simulierten Netzwerkdaten entsprechen keinem realen Haushalt.

## Nachvollziehbare Prüfungen

Vorausgesetzt werden Python 3, JDK 17 oder 21 und für die APK-Prüfung das Android-SDK mit Build-Tools 37.0.0. Die Oberflächentests verwenden Playwright mit Chromium. Für die zusätzlichen Java-Tests wird eine lokale Kopie von `org.json` als Testbibliothek benötigt.

```text
python3 build.py --test-only
python3 tests/brands_test.py
python3 tests/ui_test.py
python3 tests/profiles/run.py /pfad/zu/json.jar
python3 tests/fritz/run.py /pfad/zu/json.jar
python3 tests/check_distribution.py
```

Der Direktbau erfolgte mit `build.py` und dem bisherigen Testzertifikat. Die APK ist 123.556 Byte groß. SHA-256 `940e068813567f3b99ca3f9cc7502a268eedb4500d10ca482d5df511e7656ff0`.

## Verifikation nach dem Upload

Der [veröffentlichte Stand](https://github.com/ceromihalik-dev/CM-IP-Scanner/commit/98d60675a43e66e4a5bc405adb59a8f047f0cfc5) enthielt alle 76 geprüften Dateien. Ein öffentlicher HTTPS-Abruf von [update.json](update.json) und der [APK](APK/CM-IP-Scanner-1.4.0.apk) ergab bytegenau dieselben Dateien. Auch der direkte Vergleich mit der auf Android installierten APK war erfolgreich.

Ein separater Test auf dem Build-Rechner führte die seit 1.2.0 unveränderten Java-Methoden der App für Versionsprüfung, URL-Auswahl und Abruf gegen GitHub aus. Er nutzte die Zertifikate der Testumgebung und eine lokale JSON-Bibliothek. Der Test erkannte 1.4.0 als Update für 1.2.0, verneinte ein weiteres Update für 1.4.0 und bestätigte die Prüfsumme des Downloads.

Die installierte App durchsuchte im isolierten WLAN des Android-Emulators den Bereich `192.168.232.0/24`. Beim ersten Scan erschien der virtuelle Router `192.168.232.1` als „Neu“. Mangels Herstellerangaben zeigte die App das neutrale Routersymbol. Der zweite Scan fand denselben Router ohne die Markierung „Neu“. In der Liste stand weiterhin genau ein Eintrag.

<p>
<img src="docs/Erster-Scan-1.4.0.png" alt="Erster Scan im Android-Emulator mit der Markierung Neu" width="240">
<img src="docs/Zweiter-Scan-1.4.0.png" alt="Zweiter Scan mit dem wiedererkannten Router" width="240">
</p>

## Grenzen

Es stand keine echte FRITZ!Box mit Repeatern zur Verfügung. Die Verfügbarkeit von Mesh-Daten, Linkraten und IP-Reservierungen hängt vom Router und der Firmware ab. Die Herstellererkennung verwendet Hinweise und ist keine sichere Identifizierung. Ein physisches Smartphone mit Android 17, der alternative Gradle-Bauweg und die zeitversetzte Prüfung nach sechs Stunden waren nicht Teil des Tests.

[Prüfsummen](APK/SHA256SUMS.txt) · [Prüfbericht 1.2.0](docs/Pruefbericht-1.2.0.md) · [Herstellerkennzeichen](docs/LOGOS.md)
