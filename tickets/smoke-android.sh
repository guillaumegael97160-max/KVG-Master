#!/usr/bin/env bash
# Vérifier l'installation et le portail d'entrée sur un appareil vierge.
set -euo pipefail
app=fr.deoannou.coffres.tickets
bt="$ANDROID_HOME/build-tools/35.0.0"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
export KVG_TEST_PASSWORD
KVG_TEST_PASSWORD="$(openssl rand -hex 18)"
keytool -genkeypair -alias test -keyalg RSA -validity 1 -keystore "$work/test.p12" -storepass:env KVG_TEST_PASSWORD -dname CN=Test
"$bt/apksigner" sign --ks "$work/test.p12" --ks-pass env:KVG_TEST_PASSWORD --out "$work/test.apk" tickets/out/coffres-aligne.apk
adb install "$work/test.apk"
adb shell am start -W -n "$app/.TicketsActivity"
for attempt in $(seq 1 36); do
  adb shell uiautomator dump /sdcard/kvg-screen.xml >/dev/null 2>&1 || continue
  adb shell cat /sdcard/kvg-screen.xml >"$work/entry.xml"
  if grep -Fq 'Associer le téléphone' "$work/entry.xml"; then
    grep -Fq 'Contrôle des tickets' "$work/entry.xml"
    if grep -Fq 'Accéder au site maître' "$work/entry.xml"; then exit 1; fi
    echo 'Vérifié sur Android : ouverture du contrôle des tickets et association requise.'
    exit 0
  fi
  sleep 3
done
python3 - "$work/entry.xml" <<'PY'
import sys,xml.etree.ElementTree as ET
print([(x.get('text','') or x.get('content-desc',''))[:100] for x in ET.parse(sys.argv[1]).iter('node') if x.get('text') or x.get('content-desc')][:25])
PY
exit 1
