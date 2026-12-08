# Raphtor fuer Android - Plan

Stand: Planung. Desktop-Quellcode bleibt unveraendert (H:\Eigene Games\MeinBrowser).

## Technik (Empfehlung: nativ, Kotlin + Android System WebView)
- Jeder Tab = eine eigene WebView. Dadurch volle Kontrolle: Anfragen abfangen (Werbeblocker),
  Adressen pruefen (Phishing), Downloads, Berechtigungen pro Seite, Dunkelmodus erzwingen.
- Capacitor/Cordova ist fuer einen Browser ungeeignet (eine einzige WebView, keine fremden Seiten als Tabs).
- GeckoView (Firefox-Motor) waere spaeter moeglich (echte Erweiterungen wie uBlock), ist aber gross (~70 MB+)
  und aufwendiger. Erst nach dem Prototyp entscheiden.
- iOS: braucht einen Mac + Apple-Konto, spaeter.

## Wiederverwendbar
| Desktop | Handy |
|---|---|
| start/start.html (Kacheln, Uhr, Suche) | fast 1:1 als lokale Assets; app.call-Bruecke -> JavascriptInterface |
| phish.js (reine Funktion) | 1:1 als JS oder nach Kotlin portieren |
| vault.js Format (scrypt N=2^17 r=8 p=1, AES-256-GCM, AAD "raphtor-vault-v1", JSON salt/iv/tag/ct/hint) | gleiches Format in Kotlin -> vault.bin vom PC oeffnen moeglich |
| blocker.js Logik (DNS-Abfrage, 0.0.0.0/NXDOMAIN = gesperrt, 5 min Cache) | neu in Kotlin (UDP-DNS oder DoH), gleiche Anbieter |
| preload-page.js (Popup-Schutz, Cookie-Banner, Autofill) | als per evaluateJavascript/DocumentStartScript eingeschleustes Skript, angepasst |
| store.js (JSON) | SharedPreferences/JSON-Dateien |

## Neu zu bauen
Tab-Leiste/Tab-Uebersicht (Handy-Stil), Adressleiste, Menue, Downloads (DownloadManager), Berechtigungen,
Dunkelmodus (WebSettingsCompat.setAlgorithmicDarkeningAllowed + FORCE_DARK), Biometrie fuer den Tresor.

## Schritte
1. Prototyp: Tabs, Adressleiste (Google), Startseite mit Kacheln, erzwungener Dunkelmodus  <- erster Meilenstein
2. Lesezeichen, Verlauf, Downloads
3. Werbeblocker + Phishing-Schutz
4. Passwortmanager (Tresor-Format wie PC) + Autofill
5. Berechtigungen, Profile, Feinschliff, Signierung

## Benoetigte Werkzeuge auf dem PC
- Android Studio (enthaelt JDK 17, Gradle, Emulator): ca. 1,5 GB, mit SDK ca. 5-8 GB
  Alternative: nur JDK 17 + Android-Kommandozeilen-SDK (kleiner, ca. 2-3 GB, kein Emulator noetig)
- Handy: Entwickleroptionen + USB-Debugging an (oder APK per Datei aufs Handy kopieren)
- Aktuell vorhanden: nur Java 8 (zu alt), kein Android SDK, Node 26.

## Stand Prototyp 0.1.0
- Gebaut mit Werkzeugen unter H:\Eigene Games\Werkzeuge\android (JDK 17, Android-SDK, Gradle 8.7).
- Bauen: JAVA_HOME/ANDROID_HOME setzen, dann `gradle assembleDebug` im Projektordner.
- APK: out\Raphtor-0.1.0.apk (Debug-signiert, Installation per Datei oder `adb install`).
- Enthalten: Tabs, Adressleiste mit Google-Suche, Startseite mit Kacheln, erzwungener Dunkelmodus, Downloads, Sitzung merken.

## Stand 0.5.0
- Dazu gekommen: Berechtigungen pro Seite (Kamera, Mikrofon, Standort; Entscheidung wird gemerkt, im Menue zuruecksetzbar), Profile
  (getrennte WebView-Daten, Lesezeichen, Verlauf, Tresor, Berechtigungen; Wechsel startet die App neu), Passwortmanager, Werbeblocker, Phishing-Schutz.
- Offen: Biometrie fuer den Tresor, Profil loeschen, fester Signaturschluessel, Download-Waechter, Dateiauswahl in Webseiten (Upload), Drucken.
