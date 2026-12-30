#!/usr/bin/env bash
# build.sh out.apk   builds the walk's eye with the Android SDK alone, signed with a key made for the occasion.
set -euo pipefail
out=$(realpath -m "$1"); cd "$(dirname "$0")"; sdk=${ANDROID_HOME:-$ANDROID_SDK_ROOT}; bt=$(ls -d "$sdk"/build-tools/* | sort -V | tail -1); jar=$(ls -d "$sdk"/platforms/android-3[4-9]*/android.jar | sort -V | tail -1); t=$(mktemp -d)
javac -nowarn -source 17 -target 17 -classpath "$jar" -d "$t/c" Eye.java 2>&1 | grep -v -i warning || true
"$bt/d8" --min-api 29 --lib "$jar" --output "$t" "$t"/c/walk/eye/*.class
"$bt/aapt2" link -o "$t/a.apk" -I "$jar" --manifest AndroidManifest.xml; (cd "$t" && zip -q a.apk classes.dex); "$bt/zipalign" -f 4 "$t/a.apk" "$t/b.apk"
keytool -genkeypair -keystore "$t/k" -storepass android -keypass android -alias eye -keyalg RSA -keysize 2048 -validity 30 -dname CN=eye > /dev/null 2>&1
mkdir -p "$(dirname "$out")"; "$bt/apksigner" sign --ks "$t/k" --ks-pass pass:android --out "$out" "$t/b.apk"; rm -rf "$t" "$out.idsig"
