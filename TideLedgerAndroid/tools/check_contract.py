#!/usr/bin/env python3
"""Check version mirrors and the fixed-size JNI snapshot contract."""
import re
from pathlib import Path
import sys
from xml.etree import ElementTree

root, version, code = Path(sys.argv[1]), sys.argv[2], sys.argv[3]
project = root / "TideLedgerAndroid"
java = project / "app/java/com/tideledger/mobile"


def require(condition, issue):
    if not condition:
        raise SystemExit(issue)


def integers(text):
    text = re.sub(r"//[^\n]*", "", text)
    return {name: int(value) for name, value in re.findall(r"\b(\w+)\s*=\s*(\d+)\b", text)}


require(f'VERSION="{version}"' in (java / "RaidHud.java").read_text(), "RaidHud.VERSION differs from build.sh")
namespace = "{http://schemas.android.com/apk/res/android}"
manifest = ElementTree.parse(project/"app/AndroidManifest.xml").getroot()
require(manifest.attrib.get(namespace+"versionName") == version, "Android versionName differs from build.sh")
require(manifest.attrib.get(namespace+"versionCode") == code, "Android versionCode differs from build.sh")
require(version in (root/"BUILD.md").read_text(), "BUILD.md version differs from build.sh")

native_text = (project/"native/raid.hpp").read_text().split("namespace snap", 1)[1].split("}", 1)[0]
native = integers(native_text)
mirror = {re.sub(r"(?<=[a-z])(?=[A-Z])", "_", n).upper(): v for n, v in native.items()}
mirror["CAPACITY"] = native["GunCapacity"]
snapshot = integers((java/"Snapshot.java").read_text())
for name, offset in snapshot.items():
    require(mirror.get(name) == offset, f"Snapshot.java {name}={offset}, C++ reports {mirror.get(name)}")
bridge = (java/"Core.java").read_text()
for name in snapshot:
    require(re.search(rf"\b{name}\s*=\s*Snapshot\.{name}\b", bridge), f"Core.java does not mirror Snapshot.{name}")
require(snapshot["SIZE"] == 8192, "Panic snapshot length must stay 8192")
# Data fields (>= 3800) must be unique; small indices are strides/limits that may share values.
from collections import defaultdict
slots = defaultdict(list)
for name, offset in native.items():
    if offset >= 3800 and not name.endswith("Stride") and not name.endswith("Limit") and not name.endswith("Max"):
        slots[offset].append(name)
for offset, names in sorted(slots.items()):
    require(len(names) == 1, f"snapshot index {offset} is shared by {names}")
print(f"PASS version {version} (V{code}) and {len(snapshot)} shared snapshot constants, SIZE 8192")
