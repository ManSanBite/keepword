#!/usr/bin/env bash
# Privacy rule from the coding plan: only wordhelper-client may use the network.
# Fails if any other Android module imports network APIs or asks for INTERNET.
# Test code (src/test, src/androidTest) is not shipped, so it is not checked.
set -euo pipefail
cd "$(dirname "$0")/.."

pattern='^import (java\.net\.|javax\.net\.|okhttp3\.|io\.ktor\.|retrofit2\.|com\.google\.firebase\.|android\.net\.http\.|org\.chromium\.net\.)'
modules=(app learning words keyboard/app)
failed=0

for m in "${modules[@]}"; do
  [ -d "$m/src" ] || continue
  if hits=$(grep -rnE "$pattern" "$m/src" --include='*.kt' --include='*.java' --exclude-dir=test --exclude-dir=androidTest); then
    echo "Network code found in module '$m' (only wordhelper-client may use the network):"
    echo "$hits"
    failed=1
  fi
  if grep -rq 'android.permission.INTERNET' "$m/src" --include='AndroidManifest.xml'; then
    echo "Module '$m' declares the INTERNET permission; only wordhelper-client may."
    failed=1
  fi
done

[ "$failed" -eq 0 ] && echo "Network rule OK: only wordhelper-client uses the network."
exit "$failed"
