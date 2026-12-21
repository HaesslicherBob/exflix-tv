#!/bin/sh
# Legt eine gebaute APK für die eingebaute Aktualisierung bereit und unterschreibt sie.
# Aufruf: scripts/publish-update.sh <APK> <App-ID> <Zielordner> ["Hinweistext"]
#   App-ID: com.haesslicherbob.exflix (Hauptapp) oder com.haesslicherbob.exflix.test (Testapp)
#   Zielordner: APP_UPDATE_DIR des Servers (Standard: <Daten>/apk, im Container /data/apk)
# Version steht in app/build.gradle.kts; die App lädt nur, wenn versionCode höher ist als der installierte.
#
# Unterschrift: Der Server kann sich die Prüfsumme selbst ausdenken, deshalb unterschreibt der Herausgeber App-Kennung, Version, Größe
# und SHA-256 mit dem Signaturschlüssel der App (RSA, PKCS#12). Die App prüft das mit dem Zertifikat, mit dem sie installiert ist.
#   EXFLIX_SIGNATUR  Datei mit storeFile=, keyAlias=, password= (Standard: ~/exflix-signatur/signatur.properties; die .p12 liegt daneben)
# Die Testapp ist mit dem Debug-Schlüssel signiert: dessen PKCS#12-Kopie und eine eigene Eigenschaftsdatei dafür angeben.
set -eu
apk=$1; id=$2; dir=$3; notes=${4:-}
gradle=$(dirname "$0")/../app/build.gradle.kts
code=$(sed -n 's/^ *versionCode = \([0-9]*\).*/\1/p' "$gradle")
name=$(sed -n 's/^ *versionName = "\(.*\)".*/\1/p' "$gradle")
props=${EXFLIX_SIGNATUR:-$HOME/exflix-signatur/signatur.properties}
[ -f "$props" ] || { echo "Signaturdatei fehlt: $props" >&2; exit 1; }
store=$(dirname "$props")/$(sed -n 's/^storeFile=//p' "$props")
EXFLIX_PASS=$(sed -n 's/^password=//p' "$props"); export EXFLIX_PASS
size=$(wc -c < "$apk" | tr -d ' ')
sha=$(sha256sum "$apk" | cut -d' ' -f1)
work=$(mktemp -d); chmod 700 "$work"; trap 'rm -rf "$work"' EXIT
openssl pkcs12 -in "$store" -passin env:EXFLIX_PASS -nocerts -nodes -out "$work/key.pem" 2>/dev/null
printf 'exflix-update-v1\n%s\n%s\n%s\n%s\n' "$id" "$code" "$size" "$sha" > "$work/msg"
openssl dgst -sha256 -sign "$work/key.pem" -out "$work/sig" "$work/msg"
sig=$(base64 -w0 "$work/sig")
# Gegenprobe: gehört die Unterschrift zum Zertifikat der APK? Sonst würde die App sie ablehnen.
openssl pkcs12 -in "$store" -passin env:EXFLIX_PASS -nokeys -clcerts 2>/dev/null | openssl x509 -pubkey -noout > "$work/pub.pem"
openssl dgst -sha256 -verify "$work/pub.pem" -signature "$work/sig" "$work/msg" >/dev/null || { echo "Unterschrift passt nicht zum Schlüssel" >&2; exit 1; }
apksigner=$(ls -d "${ANDROID_HOME:-$HOME/exflix-werkzeuge/sdk}"/build-tools/*/apksigner 2>/dev/null | tail -1 || true)
if [ -n "$apksigner" ]; then
  want=$(openssl pkcs12 -in "$store" -passin env:EXFLIX_PASS -nokeys -clcerts 2>/dev/null | openssl x509 -outform der | sha256sum | cut -d' ' -f1)
  have=$("$apksigner" verify --print-certs "$apk" 2>/dev/null | sed -n 's/.*certificate SHA-256 digest: //p' | head -1)
  if [ -z "$have" ]; then echo "Hinweis: apksigner lieferte nichts (Java im PATH? siehe umgebung.sh), Zertifikat der APK nicht geprüft" >&2
  elif [ "$want" != "$have" ]; then echo "Die APK ist nicht mit diesem Schlüssel signiert (APK: $have)" >&2; exit 1; fi
else
  echo "Hinweis: apksigner nicht gefunden, Zertifikat der APK nicht geprüft" >&2
fi
mkdir -p "$dir"
cp "$apk" "$dir/$id.apk.neu"
printf '{"version_code": %s, "version_name": "%s", "notes": "%s", "signature": "%s"}\n' "$code" "$name" "$notes" "$sig" > "$dir/$id.json.neu"
mv "$dir/$id.apk.neu" "$dir/$id.apk"; mv "$dir/$id.json.neu" "$dir/$id.json"
echo "Bereitgelegt und unterschrieben: $id $name ($code)"
