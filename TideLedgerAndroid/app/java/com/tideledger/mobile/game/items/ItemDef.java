package com.tideledger.mobile.game.items;

import java.util.HashMap;
import java.util.Map;

/** 物品定义：从 data/*.json 加载后只读。 */
public final class ItemDef {
    public final String id;
    public final String name;
    public final String kind;      // gun / ammo / armor / loot
    public final int w, h;         // 占用格子
    public final int price;
    public final Map<String, String> props = new HashMap<>();

    public ItemDef(String id, String name, String kind, int w, int h, int price) {
        this.id = id;
        this.name = name;
        this.kind = kind;
        this.w = Math.max(1, w);
        this.h = Math.max(1, h);
        this.price = Math.max(0, price);
    }

    public int getInt(String key, int def) {
        String v = props.get(key);
        if (v == null) return def;
        try { return Integer.parseInt(v.trim()); } catch (NumberFormatException e) { return def; }
    }

    public String get(String key) { return props.get(key); }

    @Override public String toString() { return id + "(" + name + ")"; }
}
