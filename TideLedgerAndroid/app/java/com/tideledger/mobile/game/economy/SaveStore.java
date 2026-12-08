package com.tideledger.mobile.game.economy;

import com.tideledger.mobile.game.inventory.Grid;
import com.tideledger.mobile.game.items.ItemDb;
import com.tideledger.mobile.game.items.ItemDef;
import com.tideledger.mobile.game.items.JsonLite;

import java.util.ArrayList;
import java.util.List;

/**
 * 存档的读写。序列化是纯字符串，IO 由调用方注入，方便无头测试。
 * 格式：schema 1，行式 JSON（手写，不依赖 org.json）。
 */
public final class SaveStore {
    public static final int SCHEMA = 1;

    public interface Io {
        String read(String name) throws Exception;
        void writeAtomic(String name, String content) throws Exception;
    }

    public static String encode(Stash stash) {
        StringBuilder b = new StringBuilder();
        b.append("{\"schema\":").append(SCHEMA);
        b.append(",\"money\":").append(stash.money);
        b.append(",\"raids\":").append(stash.raids);
        b.append(",\"extracts\":").append(stash.extracts);
        b.append(",\"deaths\":").append(stash.deaths);
        b.append(",\"items\":[");
        boolean first = true;
        for (Grid.Placement p : stash.grid.placements()) {
            if (!first) b.append(',');
            first = false;
            b.append("{\"id\":\"").append(esc(p.id)).append("\",\"x\":").append(p.x)
                    .append(",\"y\":").append(p.y).append(",\"rot\":").append(p.rot).append('}');
        }
        b.append("]}");
        return b.toString();
    }

    /** 从存档恢复；未知物品 id 或放不下的条目被跳过并记入 warnings。 */
    public static Stash decode(String json, ItemDb db, List<String> warnings) {
        Stash stash = new Stash();
        if (json == null || json.trim().isEmpty()) return stash;
        Object root = JsonLite.parse(json);
        if (!(root instanceof java.util.Map)) throw new IllegalArgumentException("存档根节点不是对象");
        java.util.Map<?, ?> m = (java.util.Map<?, ?>) root;
        int schema = intOf(m.get("schema"), 0);
        if (schema != SCHEMA) warnings.add("存档版本 " + schema + " 与当前 " + SCHEMA + " 不符");
        stash.money = intOf(m.get("money"), 0);
        stash.raids = intOf(m.get("raids"), 0);
        stash.extracts = intOf(m.get("extracts"), 0);
        stash.deaths = intOf(m.get("deaths"), 0);
        Object items = m.get("items");
        if (items instanceof List) {
            for (Object o : (List<?>) items) {
                java.util.Map<?, ?> it = (java.util.Map<?, ?>) o;
                String id = String.valueOf(it.get("id"));
                ItemDef def = db.get(id);
                if (def == null) { warnings.add("未知物品 " + id + "，已跳过"); continue; }
                int x = intOf(it.get("x"), 0), y = intOf(it.get("y"), 0);
                boolean rot = Boolean.TRUE.equals(it.get("rot"));
                if (!stash.grid.place(def, x, y, rot)) { warnings.add("物品 " + id + " 放不下，已跳过"); }
            }
        }
        return stash;
    }

    /** 保存到 io 指定的存档名，先写临时文件再改名（原子）。 */
    public static void save(Io io, String name, Stash stash) throws Exception {
        io.writeAtomic(name, encode(stash));
    }

    public static Stash load(Io io, String name, ItemDb db, List<String> warnings) throws Exception {
        return decode(io.read(name), db, warnings);
    }

    private static int intOf(Object o, int def) {
        if (o instanceof Number) return ((Number) o).intValue();
        if (o instanceof String) { try { return Integer.parseInt((String) o); } catch (NumberFormatException ignored) { } }
        return def;
    }

    private static String esc(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        return b.toString();
    }
}
