#!/usr/bin/env python3
"""数据表校验：口径引用、格子、价格、ID 唯一。不依赖安卓。"""
import json, os, sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
DATA = os.path.join(ROOT, "data")
errors, checks = [], 0

def load(name):
    with open(os.path.join(DATA, name), encoding="utf-8") as f:
        return json.load(f)

def check(cond, msg):
    global checks
    checks += 1
    if not cond:
        errors.append(msg)

guns = load("guns.json")["guns"]
ammo = load("ammo.json")["ammo"]
armor = load("armor.json")["armor"]
loot = load("loot.json")["loot"]

all_ids = [g["id"] for g in guns] + [a["id"] for a in ammo] + [a["id"] for a in armor] + [l["id"] for l in loot]
check(len(all_ids) == len(set(all_ids)), "物品 ID 有重复: %s" % [i for i in all_ids if all_ids.count(i) > 1])

calibers = {a["caliber"] for a in ammo}
for g in guns:
    check(g["caliber"] in calibers, "枪 %s 的口径 %s 没有对应弹药" % (g["id"], g["caliber"]))

for it in guns + ammo + armor + loot:
    check(it.get("w", 0) > 0 and it.get("h", 0) > 0, "%s 格子非法" % it["id"])
    check(it.get("price", -1) >= 0, "%s 价格为负" % it["id"])

for a in ammo:
    check(0 <= a["pen"] <= 70, "弹药 %s 穿深越界" % a["id"])
for a in armor:
    check(1 <= a["class"] <= 6, "护甲 %s 等级越界" % a["id"])
for g in guns:
    check(30 <= g["rpm"] <= 1200, "枪 %s 射速越界" % g["id"])

check(len(guns) == 5, "枪应为 5 把，实为 %d" % len(guns))
check(len(armor) >= 3, "护甲至少 3 件")
check(len(loot) >= 15, "战利品至少 15 种")

print("检查项: %d" % checks)
if errors:
    print("失败 %d 项:" % len(errors))
    for e in errors:
        print(" -", e)
    sys.exit(1)
print("全部通过")
