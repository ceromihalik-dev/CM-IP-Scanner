# Prüfbericht für CM IP-Scanner 1.2.0

26. Dezember 2026 · Paket `de.cm.ipscanner` · Versionscode 3 · Android ab API 26 · Ziel-API 37

## Update aus Version 1.1.0

Der Test lief im isolierten Android-8.1-Emulator (API 27, x86). Die installierte 1.1.0 stimmte bytegenau mit dem bisherigen GitHub-Paket überein. Das Testprogramm stellte die neue Versionsdatei und die signierte 1.2.0 als simulierte HTTPS-Antworten bereit. Die Updateprüfung, der Download, die Prüfung der APK und die Übergabe an den Android-Installer liefen über die unveränderte installierte App.

| Test | Ergebnis |
| --- | --- |
| 19 Prüfungen der installierten 1.1.0 | Bestanden |
| Passender Eintrag in update.json sowie alternativ passendes stabiles Release | 1.2.0 erkannt und APK akzeptiert |
| Falsche Prüfsumme, fremdes Zertifikat, alte APK, falsche Buildnummer, fehlende Datei | Abgewiesen |
| Entwurf, Vorabversion, fremde Downloadadresse, ungültige Versionsdatei | Ignoriert |
| Download und Installationsfreigabe in der App, Bestätigung im Android-Installer | Bestehende Version ohne Deinstallation aktualisiert |
| Rücklesen der installierten APK und Bytevergleich | Identisch mit dem Veröffentlichungspaket |

<p>
<img src="docs/Updatehinweis.png" alt="Die installierte 1.1.0 erkennt 1.2.0 in der Testumgebung" width="240">
<img src="docs/Android-Installation.png" alt="Android fragt nach der Bestätigung für das Update" width="240">
</p>

## Geräte und Weboberflächen

Ein vollständiger Scan im virtuellen WLAN lief mit der neuen App durch. Er fand den virtuellen Router. Das Android-Systemprotokoll bestätigte den Start und das Ende der Suche nach `_http._tcp` und `_https._tcp` sowie die anschließende Freigabe des Multicast-Empfangs. Im virtuellen WLAN gab es keine weiteren Geräte mit angekündigten Webseiten.

Im Android-Emulator bestanden 44 Prüfungen der installierten 1.2.0 in drei getrennten App-Prozessen. Davon entfielen 30 auf das Anlegen und Bearbeiten von Geräten, zwölf auf den Neustart und das Löschen sowie zwei auf die abschließende Kontrolle. Die Tests bedienten den echten Android-WebView und die Java-Schnittstelle. Sie prüften Favoriten, Webfilter, eigene Namen, einen abweichenden Mesh-Pfad, ungültige Adressen und die Bestätigung vor dem Entfernen. Die App behielt die eigenen Angaben über den Neustart hinweg. Zwei eingespeiste Webdienstmeldungen und eine simulierte Ping-Antwort blieben flüchtig.

Die Java-Tests enthalten 108 Prüfungen für Webadressen, Anzeigenamen und Modellhinweise sowie 121 Prüfungen für Geräte, gespeicherte Angaben und die Zusammenführung von Antworten. Dazu gehören die Bindung an dieselbe private IP, ungültige Pfade, doppelte Dienste, mehrere URLs, Modellnamen aus getrennten Feldern und fehlende Ping-Antworten. Die bestehenden Tests für IPv4-Bereiche, Namensauflösung, Durchlaufsteuerung, CSV und Update-Regeln bestanden ebenfalls.

Mit simulierten Android-Rückrufen wurden die API-Stufen 26, 32, 33, 34 und 37 geprüft. Die Fälle umfassten IPv4- und IPv6-Adressen, Fremdnetze, eigene IP, HTTP und HTTPS, Dienstnamen und Zusatzdaten, Abbruch, Netzwechsel und das Freigeben des Multicast-Empfangs. Diese Prüfungen nutzen Testobjekte und ersetzen keinen Funk- oder Hardwaretest.

Die eingebettete Oberfläche lief in Chromium bei sechs Bildschirmgrößen einschließlich Querformat mit simulierter Android-Schnittstelle. Geprüft wurden Filter, Suchbegriffe, Favoriten, Detailansicht, Router-Link, manuelle Eingaben, Fehlermeldungen, Navigation, Hell- und Dunkelmodus, Updates und externe Aktionen. Die Oberfläche selbst stellte keine externe Anfrage.

## Paket und reproduzierbare Prüfungen

- `python3 build.py --test-only` führt die Java-Tests aus.
- `python3 tests/ui_test.py` prüft die Oberfläche mit Playwright und Chromium.
- `python3 tests/check_distribution.py` gleicht die APKs mit Versionsdatei, Prüfsummen, Android-Metadaten, Gradle, Berechtigungen, Changelog, eingebetteter Oberfläche und Signatur ab.

Die APK entstand mit `build.py` und wurde mit demselben Testzertifikat wie 1.0.0 und 1.1.0 signiert. Signaturschemata v2 und v3 sowie die Ausrichtung bestanden die Prüfung. Größe 70.246 Byte. SHA-256 `3b33c3f1e06610c570a0cf4785eba0470fde2563d783c208a4dc0431217f4be8`.

## Verifikation nach dem Upload

Der [Veröffentlichungsstand](https://github.com/ceromihalik-dev/CM-IP-Scanner/commit/d40d967c832d366b4fdf22ef0b53197cfe360dcf) enthielt alle 55 geprüften Dateien. Ein erneuter öffentlicher HTTPS-Abruf von [update.json](update.json) und der [APK](APK/CM-IP-Scanner-1.2.0.apk) ergab bytegenau dieselben Dateien. Auch der direkte Vergleich zwischen der im Android-Emulator installierten Datei und dem öffentlichen Download war erfolgreich.

Ein separater Test auf dem Build-Rechner führte die unveränderten Java-Methoden der App für Versionsprüfung, URL-Auswahl und Abruf gegen GitHub aus. Er nutzte die Zertifikate der Testumgebung und eine lokale JSON-Laufzeit. Der Test erkannte 1.2.0 als neuer gegenüber 1.1.0, verneinte ein weiteres Update gegenüber 1.2.0 und bestätigte die Prüfsumme des Downloads.

Beim Antippen der Mesh-Schaltfläche startete Android den externen Browser mit der IPv4-Adresse des virtuellen Routers und dem vorgesehenen Pfad `/?lp=netMesh`. Der virtuelle Router stellt keine FRITZ!OS-Oberfläche bereit.

## Testgrenzen

Es waren weder ein physisches Android-17-Smartphone noch eine echte FRITZ!Box, ein Repeater oder ein ESP-Modul angeschlossen. Der Mesh-Direktlink ist firmwareabhängig. Der Android-Emulator hatte keinen externen DNS-Zugriff. Die simulierten Netzwerkantworten und der Abruf von GitHub sind getrennte Tests. Der alternative Gradle-Bauweg und eine zeitversetzte Prüfung nach sechs Stunden waren nicht Teil dieses Durchlaufs.

[Prüfsummen](APK/SHA256SUMS.txt) · [Prüfbericht 1.1.0](docs/Pruefbericht-1.1.0.md) · [Prüfbericht 1.0.0](docs/Pruefbericht-1.0.0.md)
