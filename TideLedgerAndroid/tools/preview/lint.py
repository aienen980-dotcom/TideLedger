#!/usr/bin/env python3
"""Static UI checks on the recorded pages: touch targets and overlapping hit zones."""
import json, os, sys
here = os.path.dirname(os.path.abspath(__file__))
out = os.path.join(here, "out")
names = sys.argv[1:] or sorted(f[:-11] for f in os.listdir(out) if f.endswith(".zones.json"))
UNITS = 1.625          # virtual unit -> device px at 2560x1170
MIN = 44
bad = 0
for name in names:
    zones = json.load(open(os.path.join(out, name + ".zones.json")))
    problems = []
    for i, z in enumerate(zones):
        w, h = z["r"] - z["l"], z["b"] - z["t"]
        if min(w, h) < MIN - 0.5:
            problems.append(f"small target {w:.0f}x{h:.0f} at ({z['l']:.0f},{z['t']:.0f}) cmd={z['cmd']}")
    for i in range(len(zones)):
        for j in range(i + 1, len(zones)):
            a, b = zones[i], zones[j]
            ox = min(a["r"], b["r"]) - max(a["l"], b["l"])
            oy = min(a["b"], b["b"]) - max(a["t"], b["t"])
            if ox > 2 and oy > 2:
                problems.append(f"overlap cmd={a['cmd']} x cmd={b['cmd']} ({ox:.0f}x{oy:.0f})")
    if problems:
        bad += 1
        print(f"== {name}: {len(problems)} issue(s)")
        for p in problems[:12]:
            print("   " + p)
print(f"checked {len(names)} page(s), {bad} with issues")
