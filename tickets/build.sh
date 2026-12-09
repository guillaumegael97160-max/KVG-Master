#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
sdk="${ANDROID_HOME:?SDK Android requis}"
bt="$sdk/build-tools/35.0.0"
jar="$sdk/platforms/android-35/android.jar"
mkdir -p out/{classes,dex}
"$bt/aapt2" compile --dir res -o out/res.zip
"$bt/aapt2" link -I "$jar" --manifest AndroidManifest.xml -o out/base.apk out/res.zip
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$jar" -d out/classes src/fr/deoannou/coffres/tickets/TicketsActivity.java
jar cf out/classes.jar -C out/classes .
"$bt/d8" --min-api 24 --lib "$jar" --output out/dex out/classes.jar
(cd out/dex && zip -q -0 ../base.apk classes.dex)
"$bt/zipalign" -f -p 4 out/base.apk out/coffres-aligne.apk
cp "$bt/lib/apksigner.jar" out/
