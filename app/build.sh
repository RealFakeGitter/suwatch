#!/bin/bash
# Build a signed APK from this plain-Java project, without Gradle.
#
#   ANDROID_JAR=/path/to/android.jar KEYSTORE=/path/to/key.jks ./build.sh
#
# Needs: javac, d8, aapt2, apksigner, keytool, python3 (Android build-tools on PATH).
# Output: build/app.apk
#
# Without a keystore the APK is signed with a throwaway debug key, which is fine
# for trying it out locally but NOT for updates: an update must be signed with the
# same key as the installed app.
set -euo pipefail
P=$(cd "$(dirname "$0")" && pwd)
OUT=$P/build

: "${ANDROID_JAR:=$HOME/android-sdk/android-36/android.jar}"
[ -f "$ANDROID_JAR" ] || { echo "Set ANDROID_JAR to the SDK's android.jar" >&2; exit 1; }
for t in javac d8 aapt2 apksigner keytool python3; do
  command -v "$t" >/dev/null || { echo "$t missing (Android build-tools + JDK needed)" >&2; exit 1; }
done

prop() { sed -n "s/^$1=//p" "$P/app.properties" | head -1; }
VCODE=$(prop versionCode); VCODE=${VCODE:-1}
VNAME=$(prop versionName); VNAME=${VNAME:-1.0}
MINSDK=$(prop minSdk); MINSDK=${MINSDK:-26}

rm -rf "$OUT"; mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "1/5 Resources"
aapt2 compile --dir "$P/res" -o "$OUT/res.zip"
aapt2 link -I "$ANDROID_JAR" --manifest "$P/AndroidManifest.xml" \
  --min-sdk-version "$MINSDK" --target-sdk-version 36 \
  --version-code "$VCODE" --version-name "$VNAME" \
  --java "$OUT/gen" -o "$OUT/base.apk" "$OUT/res.zip"

echo "2/5 Java"
javac --release 8 -classpath "$ANDROID_JAR" -encoding UTF-8 -nowarn \
  -d "$OUT/classes" $(find "$P/java" "$OUT/gen" -name '*.java')

echo "3/5 Dex"
d8 --release --min-api "$MINSDK" --lib "$ANDROID_JAR" --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')

echo "4/5 Package"
python3 - "$OUT/base.apk" "$OUT/dex/classes.dex" "$OUT/aligned.apk" <<'PY'
import sys, zipfile
src, dex, dst = sys.argv[1:]
with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, "w") as zout:
    entries = [(i, zin.read(i.filename)) for i in zin.infolist()]
    info = zipfile.ZipInfo("classes.dex")
    entries.append((info, open(dex, "rb").read()))
    for i, data in entries:
        out = zipfile.ZipInfo(i.filename, date_time=i.date_time)
        out.compress_type = i.compress_type
        out.external_attr = i.external_attr
        if out.compress_type == zipfile.ZIP_STORED:  # align stored data (resources.arsc)
            start = zout.fp.tell() + 30 + len(out.filename.encode())
            out.extra = b"\0" * ((-start) % 4)
        zout.writestr(out, data)
PY

echo "5/5 Sign"
if [ -n "${KEYSTORE:-}" ] && [ -f "$KEYSTORE" ]; then
  apksigner sign --ks "$KEYSTORE" --ks-pass "file:${KEYPASS_FILE:?set KEYPASS_FILE}" \
    --out "$OUT/app.apk" "$OUT/aligned.apk"
else
  echo "  no KEYSTORE: signing with a throwaway debug key"
  keytool -genkeypair -keystore "$OUT/debug.jks" -alias apps -keyalg RSA -keysize 2048 \
    -validity 1000 -storepass debugkey -keypass debugkey -dname "CN=SU Watch debug" >/dev/null 2>&1
  apksigner sign --ks "$OUT/debug.jks" --ks-key-alias apps --ks-pass pass:debugkey \
    --out "$OUT/app.apk" "$OUT/aligned.apk"
fi
apksigner verify "$OUT/app.apk"
echo "Built $OUT/app.apk"
