#!/bin/sh
# Builds the release APKs of both apps (unsigned), then signs copies with our release key.
# The signing key never enters this repository. Point OLEDHUD_SIGNING at a properties file kept elsewhere:
#   storeFile=/path/to/oled-hud-release.jks
#   storePassword=...
#   keyAlias=oledhud
#   keyPassword=...
# Usage: OLEDHUD_SIGNING=/path/to/oled-hud-release.properties scripts/release.sh
# Output: dist/oled-hud-<versionName>.apk, dist/oled-hud-link-<versionName>.apk and their .sha256 (dist/ is git-ignored).
set -eu
cd "$(dirname "$0")/.."

: "${OLEDHUD_SIGNING:?set OLEDHUD_SIGNING to the signing properties file}"
prop() { sed -n "s/^$1=//p" "$OLEDHUD_SIGNING"; }
STORE=$(prop storeFile); ALIAS=$(prop keyAlias)
OLEDHUD_STORE_PASS=$(prop storePassword); OLEDHUD_KEY_PASS=$(prop keyPassword)
export OLEDHUD_STORE_PASS OLEDHUD_KEY_PASS

SDK=${ANDROID_HOME:-$(sed -n 's/^sdk.dir=//p' local.properties)}
BT=$(ls -d "$SDK"/build-tools/*/ | sort -V | tail -1)

if [ -n "$(git status --porcelain)" ]; then echo "Working tree is not clean; commit first." >&2; exit 1; fi

./gradlew --quiet clean testDebugUnitTest assembleRelease
VERSION=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
[ "$VERSION" = "$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' link/build.gradle.kts)" ] || { echo "app and link versions differ" >&2; exit 1; }
mkdir -p dist

release() { # module, file name
UNSIGNED=$1/build/outputs/apk/release/$1-release-unsigned.apk
OUT=dist/$2-$VERSION.apk
"$BT/zipalign" -c -P 16 4 "$UNSIGNED"
# --alignment-preserved: keep Gradle's zip layout byte for byte. Without it apksigner adds alignment padding to
# entry headers, and F-Droid (which copies our signature onto its own unsigned build) can no longer verify the APK.
"$BT/apksigner" sign --alignment-preserved true \
  --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
  --ks "$STORE" --ks-key-alias "$ALIAS" \
  --ks-pass env:OLEDHUD_STORE_PASS --key-pass env:OLEDHUD_KEY_PASS --out "$OUT" "$UNSIGNED"
rm -f "$OUT.idsig"
# The signed APK must be the unsigned one plus only the APK Signing Block (what F-Droid's signature copy expects).
python3 - "$UNSIGNED" "$OUT" <<'PY'
import struct, sys
u, s = (open(f, "rb").read() for f in sys.argv[1:3])
eocd = u.rfind(b"PK\x05\x06")
cd_start = struct.unpack("<I", u[eocd + 16:eocd + 20])[0]
if s[:cd_start] != u[:cd_start]:
    sys.exit("Signed APK changed the zip entries; F-Droid could not reproduce it.")
print("Zip entries byte-identical to the unsigned build.")
PY
"$BT/apksigner" verify --print-certs "$OUT" | grep -E "certificate (DN|SHA-256 digest)"
(cd dist && shasum -a 256 "$2-$VERSION.apk" > "$2-$VERSION.apk.sha256" && cat "$2-$VERSION.apk.sha256")
}

release app oled-hud
release link oled-hud-link
echo "Ready: dist/ (tag v$VERSION, upload to the GitHub release)"
