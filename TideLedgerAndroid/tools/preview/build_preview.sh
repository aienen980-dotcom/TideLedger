#!/bin/bash
# Compiles the real HUD code against host stubs and records every page into out/*.json
set -euo pipefail
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
APP=$HERE/../../app/java/com/tideledger/mobile
OUT=$HERE/out
rm -rf "$OUT/classes"; mkdir -p "$OUT/classes" "$OUT"
SRC=$OUT/src; rm -rf "$SRC"; mkdir -p "$SRC/com/tideledger/mobile"
for f in RaidHud Settings ControlLayout ControlPreferences InventoryPlacement RenderOptions Snapshot Core UiTokens; do
    cp "$APP/$f.java" "$SRC/com/tideledger/mobile/"
done
# Core only loses its JNI block; the HUD never calls the natives on the host.
python3 - "$SRC/com/tideledger/mobile/Core.java" <<'PY'
import re, sys
p=sys.argv[1]; s=open(p,encoding='utf-8').read()
s=re.sub(r'\s*static \{ System\.loadLibrary\("tidecore"\); \}','',s)
s=re.sub(r'\s*static native [^;]+;','',s)
open(p,'w',encoding='utf-8').write(s)
PY
if ! javac -nowarn -encoding UTF-8 -d "$OUT/classes" $(find "$HERE/stubs" "$SRC" -name '*.java') "$HERE/PreviewMain.java" > "$OUT/javac.log" 2>&1; then
    grep -v "^Note:" "$OUT/javac.log" | head -25
    exit 1
fi
java -cp "$OUT/classes" com.tideledger.mobile.PreviewMain "$HERE/../../assets" | tail -3
ls "$OUT"/*.json | wc -l
