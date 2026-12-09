#!/usr/bin/env python3
"""Find overlapping text (subtitles/labels) in the recorded pages."""
import json, os, sys
here = os.path.dirname(os.path.abspath(__file__))
out = os.path.join(here, "out")
names = sys.argv[1:] or sorted(f[:-5] for f in os.listdir(out) if f.endswith(".json") and not f.endswith(".zones.json"))

def width(text, size):
    w = 0.0
    for ch in text:
        w += size * (1.0 if ord(ch) > 0x2E80 else 0.56)
    return w

def box(op):
    size = op["size"]
    w = width(op["text"], size)
    x, y = op["x"], op["y"]
    if op["align"] == "CENTER":
        x -= w / 2
    elif op["align"] == "RIGHT":
        x -= w
    return (x, y - size * 0.92, x + w, y + size * 0.24)

total = 0
for name in names:
    ops = [json.loads(l) for l in open(os.path.join(out, name + ".json"), encoding="utf-8") if l.strip()]
    texts = [o for o in ops if o["op"] == "text" and o["text"].strip()]
    boxes = [box(o) for o in texts]
    seen = set()
    issues = []
    for i in range(len(texts)):
        for j in range(i + 1, len(texts)):
            a, b = boxes[i], boxes[j]
            ox = min(a[2], b[2]) - max(a[0], b[0])
            oy = min(a[3], b[3]) - max(a[1], b[1])
            if ox <= 1 or oy <= 1:
                continue
            area = ox * oy
            small = min((a[2]-a[0])*(a[3]-a[1]), (b[2]-b[0])*(b[3]-b[1]))
            if small <= 0 or area / small < 0.30:
                continue
            key = (texts[i]["text"], texts[j]["text"])
            if key in seen:
                continue
            seen.add(key)
            issues.append((round(area/small, 2), texts[i]["text"], texts[j]["text"],
                           round(a[0]), round(a[1])))
    if issues:
        total += len(issues)
        print(f"== {name}: {len(issues)} text overlap(s)")
        for ratio, t1, t2, x, y in sorted(issues, reverse=True)[:14]:
            print(f"   {ratio:.2f}  '{t1}' x '{t2}'  near ({x},{y})")
print(f"checked {len(names)} page(s), {total} overlap(s)")
