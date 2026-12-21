# Exflix für Android TV

Native App (Kotlin, Compose for TV, Media3) zur Oberfläche aus dem Repo `exflix-server`. Alle Regeln und Texte
kommen vom Server, Vertrag: `API.md` und `SCREENS.md` dort. Braucht Server 0.4.2 oder neuer.

## Bauen

    source ~/exflix-werkzeuge/umgebung.sh
    ./gradlew testDebugUnitTest assembleRelease

Ergebnis: `app/build/outputs/apk/release/app-release.apk`. Signiert wird mit dem Schlüssel aus `~/exflix-signatur`
(nicht im Git, bitte sichern). Fehlt er, ist die Datei unsigniert und lässt sich nicht installieren.

## Aufbau

- `App.kt`: Serveradresse, Profil, Stapel der Bildschirme samt Rollstand und Fokus
- `Caps.kt`: was das Gerät selbst abspielen kann
- `data/`: API-Zugriff und Modelle
- `ui/`: Bausteine (`Ui.kt`), Seitenmenü, Bildschirme, Player
- `scripts/icons.py`: Symbole aus der Weboberfläche übernehmen

Kann das Gerät eine Datei nicht lesen, fordert der Player sie einmal über den Server neu verpackt oder umgewandelt an.

## Aktualisierung in der App

Beim Start fragt die App den Server (`GET /api/v1/app/update?app=<App-ID>`). Ist die dort hinterlegte `version_code`
höher als die installierte, erscheint ein Hinweis; „Jetzt installieren“ lädt die APK (Größe und SHA-256 werden geprüft)
und öffnet den Installationsdialog von Android. Beim ersten Mal fragt Android, ob Exflix „unbekannte Apps installieren“
darf. Manuell: Profil-Bildschirm → „Nach Update suchen“. Die neue APK muss mit demselben Schlüssel signiert sein.

Bereitstellen (nach `assembleRelease`, `versionCode` in `app/build.gradle.kts` erhöhen):

    scripts/publish-update.sh app/build/outputs/apk/release/app-release.apk com.haesslicherbob.exflix <Server-Datenordner>/apk "Was ist neu"

## Sicherheit

- **Geräte-Zugang:** Beim ersten Start zeigt die App einen Code. Ein Administrator gibt ihn im Medienlotsen unter „Geräte“ frei, danach holt die App ihren Schlüssel und sendet ihn an jede Anfrage an den eigenen Server (nie an andere Adressen, auch nicht für Bilder oder Video). Entfernt der Administrator das Gerät, zeigt die App wieder einen Code. Der Schlüssel liegt in den privaten Einstellungen der App (nicht verschlüsselt; wer das Gerät rootet, kann ihn lesen).
- **Adresse:** `http` nur für Adressen im Heimnetz (10/8, 172.16/12, 192.168/16, Link-Local, Loopback, Namen ohne Punkt, `.local`, `.lan`), sonst `https`. Weiterleitungen werden nicht gefolgt, Adressen, die der Server auf einen anderen Rechner legt, werden nicht geladen. Im Heimnetz sind Schlüssel und PIN ohne HTTPS-Proxy für Mitlesende sichtbar.
- **Update:** `scripts/publish-update.sh` unterschreibt App-Kennung, Version, Größe und SHA-256 mit dem Signaturschlüssel der App. Die App prüft die Unterschrift mit dem Zertifikat, mit dem sie installiert ist, und vergleicht das Zertifikat der geladenen APK (ab Android 9). Ohne gültige Unterschrift wird nichts installiert. Die Testvariante (Debug-Schlüssel) braucht dafür `EXFLIX_SIGNATUR` mit ihrem Schlüssel.
- Profile mit PIN sperrt der Server; beim Wechsel zu einem anderen Profil sperrt die App das verlassene wieder.
