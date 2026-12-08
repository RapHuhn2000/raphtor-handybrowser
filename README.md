# Raphtor Handybrowser

Eigener Browser fuer Android, von RapHuhn2000. Das Gegenstueck zum Windows-Browser
[Raphtor](https://github.com/RapHuhn2000/raphtor).

- Tabs mit Vorschau (Liste, Karten oder Raster), Adressleiste mit Google-Suche
- Startseite mit Kacheln (lange druecken zum Bearbeiten oder Loeschen)
- Dunkelmodus erzwungen
- Lesezeichen, Verlauf, Downloads-Fenster, Download-Waechter
- Werbeblocker per DNS (AdGuard), Phishing-Warnung
- Passwortmanager mit verschluesseltem Tresor (Format wie am PC, `vault.bin` importierbar), Fingerabdruck, Autofill
- Berechtigungen pro Seite, Profile
- Wischen vom linken/rechten Rand: zurueck/vor
- Updates ueber die Releases dieses Repos

## Installieren
1. Unter [Releases](https://github.com/RapHuhn2000/raphtor-handybrowser/releases/latest) die `.apk` herunterladen.
2. Antippen und "Installation aus unbekannten Quellen" erlauben, wenn Android danach fragt.

Updates: Die App prueft beim Start (hoechstens alle 12 Stunden) und unter
Menue -> Einstellungen -> "Nach Updates suchen", ob es eine neuere Release gibt.
Installiert wird erst nach deiner Bestaetigung durch Android.

## Selbst bauen
Benoetigt JDK 17 und das Android-SDK (Plattform 34, Build-Tools 34.0.0).
```
./gradlew assembleDebug
```
Die APK liegt danach in `app/build/outputs/apk/debug/`. Fuer Updates, die sich ueber eine
bestehende Installation legen lassen, muss immer mit demselben Schluessel signiert werden
(Pfad zu einer `signing.properties` mit `storeFile`, `storePassword`, `keyAlias`, `keyPassword`
in der Umgebungsvariable `RAPHTOR_SIGNING`).

## Neue Version veroeffentlichen
`versionCode` und `versionName` in `app/build.gradle` erhoehen, bauen, dann eine Release mit
dem Tag `v<versionName>` anlegen und die APK anhaengen.

## Lizenz
MIT, Copyright (c) 2026 RapHuhn2000. Siehe [LICENSE](LICENSE).
