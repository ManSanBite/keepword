#!/usr/bin/env bash
# The keyboard's promise, checked on the built APK: it cannot use the internet.
# (tools/check-network-usage.sh reads our source files; a library can add permissions they don't show.)
set -euo pipefail
cd "$(dirname "$0")/.."
apk=${1:-$(ls keyboard/app/build/outputs/apk/debug/*.apk | head -1)}
aapt2=$(ls -d "$ANDROID_HOME"/build-tools/*/ | sort -V | tail -1)aapt2
permissions=$("$aapt2" dump permissions "$apk")
echo "$permissions"
if grep -q "android.permission.INTERNET" <<<"$permissions"; then
  echo "The keyboard APK asks for INTERNET. It must not."
  exit 1
fi
echo "APK size: $(du -h "$apk" | cut -f1). No INTERNET permission."
