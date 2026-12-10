#!/usr/bin/env bash
# Builds the GAME UPDATES apk with the Android SDK build-tools (no gradle needed).
set -euo pipefail
BT=${BT:-/tmp/android/bt/android-13}
AJ=${AJ:-/tmp/android/plat/android-12/android.jar}
VER=${VER:-1.0.0}
VCODE=${VCODE:-1}
cd "$(dirname "$0")"
rm -rf build && mkdir -p build/gen build/obj build/dex

"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/base.apk -I "$AJ" --manifest AndroidManifest.xml -R build/res.zip \
  -A assets --java build/gen --min-sdk-version 21 --target-sdk-version 32 \
  --version-code "$VCODE" --version-name "$VER" --auto-add-overlay

javac -encoding UTF-8 -source 8 -target 8 -nowarn -bootclasspath "$AJ" -d build/obj $(find src build/gen -name '*.java')
"$BT/d8" --lib "$AJ" --min-api 21 --output build/dex $(find build/obj -name '*.class')

cp build/base.apk build/unaligned.apk
(cd build/dex && zip -q -X ../unaligned.apk classes.dex)
"$BT/zipalign" -f -p 4 build/unaligned.apk build/aligned.apk
"$BT/apksigner" sign --ks keystore.jks --ks-pass pass:gameupdates --key-pass pass:gameupdates \
  --out "build/GAME-UPDATES-$VER.apk" build/aligned.apk
echo "built: $(ls -l build/GAME-UPDATES-$VER.apk)"
