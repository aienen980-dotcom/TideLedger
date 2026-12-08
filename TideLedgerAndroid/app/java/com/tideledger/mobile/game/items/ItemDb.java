package com.tideledger.mobile.game.items;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 物品库：一次性从四张表加载，之后只读。
 * 数据来源由调用方提供（Android 读 assets，测试读文件），本类不碰 IO。
 */
public final class ItemDb {
    private final Map<String, ItemDef> byId = new LinkedHashMap<>();
    private final List<String> guns = new ArrayList<>();
    private final List<String> ammo = new ArrayList<>();
    private final List<String> armor = new ArrayList<>();
    private final List<String> loot = new ArrayList<>();

    public static ItemDb load(String gunsJson, String ammoJson, String armorJson, String lootJson) {
        ItemDb db = new ItemDb();
        db.readSection(gunsJson, "guns", "gun", db.guns);
        db.readSection(ammoJson, "ammo", "ammo", db.ammo);
        db.readSection(armorJson, "armor", "armor", db.armor);
        db.readSection(lootJson, "loot", "loot", db.loot);
        db.validate();
        return db;
    }

    @SuppressWarnings("unchecked")
    private void readSection(String json, String key, String kind, List<String> order) {
        Object root = JsonLite.parse(json);
        if (!(root instanceof Map)) throw new IllegalArgumentException(key + " 表根节点不是对象");
        Object arr = ((Map<String, Object>) root).get(key);
        if (!(arr instanceof List)) throw new IllegalArgumentException(key + " 表缺少数组字段 " + key);
        for (Object o : (List<Object>) arr) {
            Map<String, Object> m = (Map<String, Object>) o;
            String id = str(m, "id");
            if (id == null) throw new IllegalArgumentException(key + " 表中有条目缺 id");
            if (byId.containsKey(id)) throw new IllegalArgumentException("物品 id 重复: " + id);
            ItemDef def = new ItemDef(id, str(m, "name"), kind,
                    num(m, "w", 1), num(m, "h", 1), num(m, "price", 0));
            def.props.put("caliber", String.valueOf(m.get("caliber")));
            def.props.put("pen", String.valueOf(num(m, "pen", 0)));
            def.props.put("dmg", String.valueOf(num(m, "dmg", 0)));
            def.props.put("rpm", String.valueOf(num(m, "rpm", 0)));
            def.props.put("recoil", String.valueOf(num(m, "recoil", 0)));
            def.props.put("class", String.valueOf(num(m, "class", 0)));
            def.props.put("durability", String.valueOf(num(m, "durability", 0)));
            byId.put(id, def);
            order.add(id);
        }
    }

    private void validate() {
        for (String gid : guns) {
            ItemDef g = byId.get(gid);
            String cal = g.get("caliber");
            boolean found = false;
            for (String aid : ammo) {
                if (byId.get(aid).get("caliber").equals(cal)) { found = true; break; }
            }
            if (!found) throw new IllegalArgumentException("枪 " + gid + " 的口径 " + cal + " 没有弹药");
        }
    }

    private static String str(Map<String, Object> m, String k) {
        Object v = m.get(k);
        return v == null ? null : String.valueOf(v);
    }

    private static int num(Map<String, Object> m, String k, int def) {
        Object v = m.get(k);
        if (v instanceof Number) return ((Number) v).intValue();
        if (v != null) {
            try { return Integer.parseInt(String.valueOf(v).trim()); } catch (NumberFormatException ignored) { }
        }
        return def;
    }

    public ItemDef get(String id) { return byId.get(id); }
    public boolean has(String id) { return byId.containsKey(id); }
    public Collection<ItemDef> all() { return Collections.unmodifiableCollection(byId.values()); }
    public List<String> guns() { return Collections.unmodifiableList(guns); }
    public List<String> ammo() { return Collections.unmodifiableList(ammo); }
    public List<String> armor() { return Collections.unmodifiableList(armor); }
    public List<String> loot() { return Collections.unmodifiableList(loot); }
    public int size() { return byId.size(); }
}
