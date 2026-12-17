# Exflix für Android TV

Native App (Kotlin, Compose for TV, Media3) zur Oberfläche aus `../jellyfin-netflix`. Alle Regeln und Texte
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
