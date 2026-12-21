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
