#!/bin/sh
# Legt eine gebaute APK für die eingebaute Aktualisierung bereit.
# Aufruf: scripts/publish-update.sh <APK> <App-ID> <Zielordner> ["Hinweistext"]
#   App-ID: com.haesslicherbob.exflix (Hauptapp) oder com.haesslicherbob.exflix.test (Testapp)
#   Zielordner: APP_UPDATE_DIR des Servers (Standard: <Daten>/apk, im Container /data/apk)
# Version steht in app/build.gradle.kts; die App lädt nur, wenn versionCode höher ist als der installierte.
set -eu
apk=$1; id=$2; dir=$3; notes=${4:-}
gradle=$(dirname "$0")/../app/build.gradle.kts
code=$(sed -n 's/^ *versionCode = \([0-9]*\).*/\1/p' "$gradle")
name=$(sed -n 's/^ *versionName = "\(.*\)".*/\1/p' "$gradle")
mkdir -p "$dir"
cp "$apk" "$dir/$id.apk.neu"
printf '{"version_code": %s, "version_name": "%s", "notes": "%s"}\n' "$code" "$name" "$notes" > "$dir/$id.json.neu"
mv "$dir/$id.apk.neu" "$dir/$id.apk"; mv "$dir/$id.json.neu" "$dir/$id.json"
echo "Bereitgelegt: $id $name ($code)"
