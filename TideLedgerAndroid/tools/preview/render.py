#!/usr/bin/env python3
"""Rasterise the recorded draw calls into PNGs (host preview for the Canvas HUD)."""
import json, os, sys, math
from PIL import Image, ImageDraw, ImageFont

FONT = "/usr/share/fonts/truetype/wqy/wqy-microhei.ttc"
W, H = 2560, 1170
_cache = {}

def font(size, bold):
    key = (round(size, 1), bold)
    if key not in _cache:
        _cache[key] = ImageFont.truetype(FONT, max(6, int(round(size))), index=0)
    return _cache[key]

def argb(c):
    c = c & 0xFFFFFFFF          # Java int colours arrive negative
    return ((c >> 16) & 255, (c >> 8) & 255, c & 255, (c >> 24) & 255)   # RGBA for PIL

def blend_patch(img, box, draw_fn, alpha):
    l, t, r, b = [int(round(v)) for v in box]
    l = max(0, l); t = max(0, t); r = min(img.width, r); b = min(img.height, b)
    if r <= l or b <= t:
        return
    if r - l < 1 or b - t < 1:
        return
    if alpha >= 254:
        draw_fn(ImageDraw.Draw(img), 0, 0)
        return
    patch = Image.new("RGBA", (r - l, b - t), (0, 0, 0, 0))
    draw_fn(ImageDraw.Draw(patch), -l, -t)
    img.alpha_composite(patch, (l, t))

def lerp_color(c0, c1, t):
    return tuple(int(round(c0[i] + (c1[i] - c0[i]) * t)) for i in range(4))

def gradient(img, box, sh, sx, sy, tx, ty, clip):
    l, t, r, b = box
    colors = [argb(int(c)) for c in sh["colors"]]
    pos = sh.get("pos") or []
    if not pos:
        pos = [i / max(1, len(colors) - 1) for i in range(len(colors))]
    steps = 64
    patch = Image.new("RGBA", (max(1, int(r - l)), max(1, int(b - t))), (0, 0, 0, 0))
    d = ImageDraw.Draw(patch)
    if sh["kind"] == "linear":
        x0 = sh["x0"] * sx + tx - l; y0 = sh["y0"] * sy + ty - t
        x1 = sh["x1"] * sx + tx - l; y1 = sh["y1"] * sy + ty - t
        horizontal = abs(x1 - x0) >= abs(y1 - y0)
        for i in range(steps):
            f0, f1 = i / steps, (i + 1) / steps
            mid = (f0 + f1) / 2
            col = colors[-1]
            for k in range(len(colors) - 1):
                if pos[k] <= mid <= pos[k + 1]:
                    span = max(1e-6, pos[k + 1] - pos[k])
                    col = lerp_color(colors[k], colors[k + 1], (mid - pos[k]) / span)
                    break
            if horizontal:
                xa = int(x0 + (x1 - x0) * f0); xb = int(x0 + (x1 - x0) * f1)
                d.rectangle([xa, 0, xb, patch.height], fill=col)
            else:
                ya = int(y0 + (y1 - y0) * f0); yb = int(y0 + (y1 - y0) * f1)
                d.rectangle([0, ya, patch.width, yb], fill=col)
    else:
        cx = sh["cx"] * sx + tx - l; cy = sh["cy"] * sy + ty - t; rad = max(1.0, sh["rad"] * sx)
        for i in range(steps, 0, -1):
            f = i / steps
            col = colors[-1]
            for k in range(len(colors) - 1):
                if pos[k] <= f <= pos[k + 1]:
                    span = max(1e-6, pos[k + 1] - pos[k])
                    col = lerp_color(colors[k], colors[k + 1], (f - pos[k]) / span)
                    break
            rr = rad * f
            d.ellipse([cx - rr, cy - rr, cx + rr, cy + rr], fill=col)
    img.alpha_composite(patch, (int(l), int(t)))

def render(path, out_png, assets):
    img = Image.new("RGBA", (W, H), (0, 0, 0, 255))
    ops = [json.loads(line) for line in open(path, encoding="utf-8") if line.strip()]
    for op in ops:
        sx, sy, tx, ty = op["sx"], op["sy"], op["tx"], op["ty"]
        X = lambda v: v * sx + tx
        Y = lambda v: v * sy + ty
        clip = (op["cl"], op["ct"], op["cr"], op["cb"])
        col = argb(op.get("color", 0xFF000000))
        kind = op["op"]
        if kind in ("rect", "rrect"):
            box = (X(op["l"]), Y(op["t"]), X(op["r"]), Y(op["b"]))
            if box[2] <= clip[0] or box[0] >= clip[2] or box[3] <= clip[1] or box[1] >= clip[3]:
                continue
            if op.get("shader"):
                if box[2] > box[0] and box[3] > box[1]:
                    gradient(img, box, op["shader"], sx, sy, tx, ty, clip)
                continue
            radius = op.get("rx", 0) * sx
            stroke = op.get("stroke", False)
            sw = max(1, int(round(op.get("sw", 1) * sx)))
            def draw(d, ox, oy):
                b = [box[0] + ox, box[1] + oy, box[2] + ox, box[3] + oy]
                if kind == "rrect" and radius > 0:
                    d.rounded_rectangle(b, radius=radius, fill=None if stroke else col, outline=col if stroke else None, width=sw)
                else:
                    d.rectangle(b, fill=None if stroke else col, outline=col if stroke else None, width=sw)
            blend_patch(img, box, draw, col[3])
        elif kind == "circle":
            cx, cy, rad = X(op["cx"]), Y(op["cy"]), op["rad"] * sx
            box = (cx - rad - 2, cy - rad - 2, cx + rad + 2, cy + rad + 2)
            stroke = op.get("stroke", False)
            sw = max(1, int(round(op.get("sw", 1) * sx)))
            def draw(d, ox, oy):
                d.ellipse([cx - rad + ox, cy - rad + oy, cx + rad + ox, cy + rad + oy],
                          fill=None if stroke else col, outline=col if stroke else None, width=sw)
            blend_patch(img, box, draw, col[3])
        elif kind == "line":
            x1, y1, x2, y2 = X(op["x1"]), Y(op["y1"]), X(op["x2"]), Y(op["y2"])
            sw = max(1, int(round(op.get("sw", 1) * sx)))
            box = (min(x1, x2) - sw, min(y1, y2) - sw, max(x1, x2) + sw, max(y1, y2) + sw)
            def draw(d, ox, oy):
                d.line([x1 + ox, y1 + oy, x2 + ox, y2 + oy], fill=col, width=sw)
            blend_patch(img, box, draw, col[3])
        elif kind == "arc":
            box = (X(op["l"]), Y(op["t"]), X(op["r"]), Y(op["b"]))
            stroke = op.get("stroke", False)
            sw = max(1, int(round(op.get("sw", 1) * sx)))
            def draw(d, ox, oy):
                b = [box[0] + ox, box[1] + oy, box[2] + ox, box[3] + oy]
                if op.get("center"):
                    d.pieslice(b, op["start"], op["start"] + op["sweep"], fill=col)
                else:
                    d.arc(b, op["start"], op["start"] + op["sweep"], fill=col, width=sw)
            blend_patch(img, box, draw, col[3])
        elif kind == "text":
            size = op["size"] * sy
            f = font(size, op.get("bold", False))
            anchor = {"LEFT": "ls", "CENTER": "ms", "RIGHT": "rs"}[op["align"]]
            x, y = X(op["x"]), Y(op["y"])
            width = f.getlength(op["text"])
            left = x if anchor == "ls" else (x - width / 2 if anchor == "ms" else x - width)
            box = (left - 4, y - size * 1.1, left + width + 4, y + size * 0.5)
            def draw(d, ox, oy):
                d.text((x + ox, y + oy), op["text"], font=f, fill=col, anchor=anchor)
            blend_patch(img, box, draw, col[3])
        elif kind == "bitmap":
            src = op["src"]
            candidates = [src, os.path.join(assets, src), os.path.join(assets, "icons", os.path.basename(src)),
                          os.path.join(assets, os.path.basename(src))]
            path = next((p for p in candidates if os.path.exists(p)), None)
            if path is None:
                continue
            icon = Image.open(path).convert("RGBA")
            box = (X(op["l"]), Y(op["t"]), X(op["r"]), Y(op["b"]))
            w, h = max(1, int(box[2] - box[0])), max(1, int(box[3] - box[1]))
            icon = icon.resize((w, h))
            img.alpha_composite(icon, (int(box[0]), int(box[1])))
    img.convert("RGB").save(out_png, quality=90)

if __name__ == "__main__":
    here = os.path.dirname(os.path.abspath(__file__))
    assets = os.path.join(here, "..", "assets")
    outdir = os.path.join(here, "out", "png")
    os.makedirs(outdir, exist_ok=True)
    names = sys.argv[1:] or sorted(f[:-5] for f in os.listdir(os.path.join(here, "out"))
                             if f.endswith(".json") and not f.endswith(".zones.json"))
    for name in names:
        render(os.path.join(here, "out", name + ".json"), os.path.join(outdir, name + ".png"), assets)
        print("png", name)
