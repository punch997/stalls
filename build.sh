#!/usr/bin/env bash
# Build and sign stalls.apk. Needs: bash, a JDK (17 or newer) and the Android SDK with platform 34 or newer and build-tools.
#   ANDROID_HOME=/path/to/Android/Sdk ./build.sh          (./build.sh debug allows inspecting the page from a computer)
# The first build makes your own signing key in key/. Keep it private and keep it safe: updates must be signed with the same key.
set -euo pipefail; cd "$(dirname "${BASH_SOURCE[0]}")"
D=; O=stalls.apk; [ "${1:-}" = debug ] && { D=--debug-mode; O=stalls-debug.apk; }
S=${ANDROID_HOME:-$HOME/Android/Sdk}
B=${BUILD_TOOLS:-$(ls -d "$S"/build-tools/* 2>/dev/null | sort -V | tail -1 || true)}; [ -n "$B" ] && PATH="$B:$PATH"
J=${ANDROID_JAR:-$(ls "$S"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 || true)}
R8=${R8_JAR:-$B/lib/d8.jar}
[ -f "$J" ] && [ -f "$R8" ] || { echo "Android SDK not found: set ANDROID_HOME, and install platform 34 or newer and build-tools"; exit 1; }
if [ -z "${KEY:-}" ] && [ ! -f key/key.p12 ]; then
  mkdir -p key; chmod 700 key; (umask 077; od -An -tx1 -N16 /dev/urandom | tr -d ' \n' > key/pass)
  keytool -genkeypair -keystore key/key.p12 -storetype PKCS12 -storepass:file key/pass -alias app -keyalg RSA -keysize 4096 -validity 20000 -dname "CN=Stalls"
fi
W=$(mktemp -d -p .); W=$(realpath "$W"); trap 'rm -rf "$W"' EXIT; mkdir "$W/c" "$W/d"
javac -Xlint:-options --release 11 -cp "$J:lib/ort.jar" -d "$W/c" $(find src -name '*.java')
java -cp "$R8" com.android.tools.r8.D8 --min-api 33 --lib "$J" --output "$W/d" $(find "$W/c" -name '*.class') lib/ort.jar
aapt package -f $D -M AndroidManifest.xml -S res -A assets -I "$J" -F "$W/u.apk"
(cd "$W/d" && aapt add "$W/u.apk" classes.dex >/dev/null)
aapt add "$W/u.apk" lib/arm64-v8a/*.so >/dev/null
zipalign -f 4 "$W/u.apk" "$W/a.apk"
apksigner sign --ks "${KEY:-key/key.p12}" --ks-pass "file:${KEY_PASS:-key/pass}" --v4-signing-enabled false --out $O "$W/a.apk"
apksigner verify $O && echo "built $O"
