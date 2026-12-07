#!/usr/bin/env bash
# OPTIONAL / UNTESTED helper: downloads the CDN libraries into app/src/main/assets/libs
# and rewrites assets/index.html to use them, so the app can start without internet.
# Run on a computer with internet access, from the project root:  bash scripts/fetch_offline_libs.sh
# Gemini features still need the internet. Fonts are not bundled (system fallback is used).
set -euo pipefail
ASSETS="app/src/main/assets"
LIBS="$ASSETS/libs"
mkdir -p "$LIBS"

curl -fL "https://cdn.tailwindcss.com/3.4.17"                                      -o "$LIBS/tailwind.js"
curl -fL "https://cdnjs.cloudflare.com/ajax/libs/pdf.js/3.11.174/pdf.min.js"        -o "$LIBS/pdf.min.js"
curl -fL "https://cdnjs.cloudflare.com/ajax/libs/pdf.js/3.11.174/pdf.worker.min.js" -o "$LIBS/pdf.worker.min.js"
curl -fL "https://unpkg.com/lucide@0.460.0/dist/umd/lucide.min.js"                  -o "$LIBS/lucide.min.js"

python3 - <<'PY'
p = "app/src/main/assets/index.html"
s = open(p, encoding="utf-8").read()
pairs = {
 'https://cdn.tailwindcss.com': 'libs/tailwind.js',
 'https://cdnjs.cloudflare.com/ajax/libs/pdf.js/3.11.174/pdf.min.js': 'libs/pdf.min.js',
 'https://cdnjs.cloudflare.com/ajax/libs/pdf.js/3.11.174/pdf.worker.min.js': 'libs/pdf.worker.min.js',
 'https://unpkg.com/lucide@0.460.0/dist/umd/lucide.min.js': 'libs/lucide.min.js',
}
for a, b in pairs.items():
    s = s.replace(a, b)
open(p, "w", encoding="utf-8").write(s)
print("index.html now uses local libs. Set REQUIRE_INTERNET_AT_LAUNCH = false in AppConfig.kt if desired.")
PY
