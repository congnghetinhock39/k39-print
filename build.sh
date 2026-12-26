#!/usr/bin/env bash
# Builds in-k39-zy909.apk without Gradle. Needs Android SDK (build-tools 35, platform 35) and a JDK.
set -e
cd "$(dirname "$0")"
SDK="$(cygpath -m "$LOCALAPPDATA")/Android/Sdk"
BT="$SDK/build-tools/35.0.0"
JAR="$SDK/platforms/android-35/android.jar"
rm -rf out && mkdir -p out/classes out/dex
"$BT/aapt2" compile --dir res -o out/res.zip
"$BT/aapt2" link -o out/base.apk -I "$JAR" --manifest AndroidManifest.xml --java out/gen out/res.zip
ZX=libs/core-3.5.3.jar
javac -encoding utf-8 --release 11 -classpath "$JAR;$ZX" -d out/classes src/vn/k39/inzy909/*.java out/gen/vn/k39/inzy909/R.java
"$BT/d8.bat" --min-api 28 --lib "$JAR" --output out/dex $(find out/classes -name '*.class') "$ZX"
(cd out/dex && jar uf ../base.apk classes.dex)
"$BT/zipalign" -f 4 out/base.apk out/aligned.apk
# Signing: set K39_KEYSTORE to your own keystore (kept outside this folder); apksigner asks for the password.
if [ -z "$K39_KEYSTORE" ]; then
  echo "OK: out/aligned.apk (unsigned). Set K39_KEYSTORE to sign."
  exit 0
fi
"$BT/apksigner.bat" sign --ks "$K39_KEYSTORE" --out in-k39-zy909.apk out/aligned.apk
echo OK
