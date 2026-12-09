package com.tideledger.mobile;

import android.content.Context;
import android.graphics.Canvas;
import java.io.File;
import java.io.PrintWriter;
import java.lang.reflect.Field;

/**
 * Host-side UI preview: feeds synthetic snapshot frames to the real RaidHud drawing code and
 * records every draw call, so the Python rasteriser can produce a PNG of each page.
 */
public class PreviewMain {
    static float[] frame;

    static void set(int index, float value) { frame[index] = value; }

    static void gear(int slot, int id, int kind, float wear) {
        int base = Core.GEAR_BASE + (int) frame[Core.GEAR_COUNT] * Core.GEAR_STRIDE;
        frame[base] = id; frame[base + 1] = kind; frame[base + 2] = wear; frame[base + 3] = 0;
        frame[Core.GEAR_COUNT] = frame[Core.GEAR_COUNT] + 1;
        if (slot == 0) frame[Core.EQUIPPED_WEAPON_ID] = id;
        else if (slot == 1) frame[Core.EQUIPPED_ARMOR_ID] = id;
        else if (slot == 2) frame[Core.EQUIPPED_PACK_ID] = id;
        else if (slot == 3) frame[Core.EQUIPPED_HELMET_ID] = id;
        else if (slot == 4) frame[Core.EQUIPPED_HEADSET_ID] = id;
        else if (slot == 9) frame[Core.EQUIPPED_WEAPON2ID] = id;
    }

    static void item(int id, int kind, int count, int grid, int x, int y, int w, int h) {
        int base = Core.ITEM_BASE + (int) frame[Core.ITEM_COUNT] * Core.ITEM_STRIDE;
        frame[base] = id; frame[base + 1] = kind; frame[base + 2] = count; frame[base + 3] = grid;
        frame[base + 4] = x; frame[base + 5] = y; frame[base + 6] = w; frame[base + 7] = h; frame[base + 8] = 0;
        frame[Core.ITEM_COUNT] = frame[Core.ITEM_COUNT] + 1;
    }

    static void base(int phase) {
        frame = new float[Core.SIZE];
        set(Core.MAP, 0);
        set(0, phase);
        set(1, 0);
        set(2, -12f); set(3, -30f); set(4, 1.6f); set(5, 0.6f); set(6, -0.05f);
        set(7, 0); set(8, 0); set(9, 0); set(10, 0);
        set(11, 20); set(12, 57); set(13, 0); set(14, 0); set(15, 20);
        set(16, 0); set(17, 0.86f); set(18, 1); set(19, 0.82f);
        set(20, 0.92f); set(21, 0); set(22, 0); set(23, 0); set(24, 0);
        set(25, 9.4f); set(26, 512); set(27, 0.2f); set(28, 0.25f); set(29, 0); set(30, 0);
        set(31, 0b00101); set(32, 12345); set(33, 9); set(34, 1); set(35, 0);
        set(36, 3); set(37, 50000); set(38, 6); set(39, 1840); set(40, 0); set(41, 2.2f);
        set(42, 0); set(43, 0.4f); set(44, 3);
        set(45, 0); set(46, 7); set(47, 3); set(48, 9); set(49, 0.85f); set(50, 0);
        set(51, 20); set(52, 5); set(53, 0); set(54, 0); set(55, 0); set(56, 0); set(57, 0);
        set(58, 0); set(59, 40);
        for (int i = 0; i < 7; ++i) set(60 + i, i == 0 ? 1f : i == 1 ? 0.92f : 1f);
        set(70, 3); set(71, 1); set(72, 1); set(73, 1); set(74, 1); set(Core.IFAK_COUNT, 2);
        set(Core.MAP, 0); set(Core.WEAPON, 0); set(Core.ARMOR, 2); set(Core.PACK, 0);
        set(Core.PACK_COLS, 6); set(Core.PACK_ROWS, 5); set(Core.CAPACITY, 20); set(Core.HAS_AUTO, 1);
        set(Core.CACHE_COLS, 6); set(Core.CACHE_ROWS, 5); set(Core.DURATION, 720);
        for (int i = 0; i < 4; ++i) { set(Core.GATE_BASE + i * 3, -60 + i * 40); set(Core.GATE_BASE + i * 3 + 1, -40 + i * 25); set(Core.GATE_BASE + i * 3 + 2, 0); }
        set(Core.HURT_TIMER, 0); set(Core.HURT_ANGLE, 0); set(Core.KILLS, 2); set(Core.SEARCHED, 4); set(Core.ELAPSED, 215);
        set(Core.HIT_SERIAL, 0); set(Core.HIT_DAMAGE, 0); set(Core.HIT_KILLED, 0);
        set(Core.DEATH_KILLER, 0); set(Core.DEATH_DISTANCE, 0); set(Core.DEATH_DAMAGE, 0); set(Core.DEATH_PART, 1);
        set(Core.HURT_SERIAL, 0); set(Core.HURT_DAMAGE, 0); set(Core.DAMAGE_TAKEN, 0);
        set(Core.WEAPON_CONDITION, 0.86f); set(Core.LAND_SHAKE, 0);
        set(Core.ARMOR_WEAR, 0.81f); set(Core.ARMOR_CEILING, 0.95f);
        set(Core.ATTACH_COUNT_BASE, 0); set(Core.ATTACH_COUNT_BASE + 1, 1); set(Core.ATTACH_COUNT_BASE + 2, 0); set(Core.ATTACH_COUNT_BASE + 3, 0);
        set(Core.HAZARD_X, 40); set(Core.HAZARD_Y, -60);
        set(Core.MAP_MIN_X, -85.9f); set(Core.MAP_MAX_X, 85.9f); set(Core.MAP_MIN_Y, -96.2f); set(Core.MAP_MAX_Y, 64.8f);
        set(Core.ADRENALINE_BUFF, 0); set(Core.PAIN_MASK_BUFF, 0);
        set(Core.EQUIPPED_HELMET_ID, 0); set(Core.PRESET_HELMET_ID, 0); set(Core.HELMET_TIER, 0); set(Core.HELMET_WEAR, 0);
        set(Core.EQUIPPED_WEAPON2ID, 0); set(Core.SECONDARY_KIND, 0); set(Core.SECONDARY_ROUNDS, 0);
        set(Core.SECONDARY_CAPACITY, 0); set(Core.SECONDARY_CONDITION, 0); set(Core.ACTIVE_WEAPON_SLOT, 0);
        for (int i = 0; i < 4; ++i) set(Core.QUICK_BASE + i, i < 3 ? 3 + i : Core.IFAK_KIND);
        set(Core.NOISE_COUNT, 0); set(Core.EQUIPPED_HEADSET_ID, 0); set(Core.REPUTATION, 3); set(Core.HEADSET_RANGE, 14);
        set(Core.FIELD_NEAR, 0); set(Core.FIELD_PROGRESS, 0); set(Core.FIELD_FLAGS, 0); set(Core.FIELD_OPERATING, -1);
        set(Core.SHELTERED, 0);
        set(Core.FIELD_SITE_BASE, 30); set(Core.FIELD_SITE_BASE + 1, -20);
        set(Core.FIELD_SITE_BASE + 3, -30); set(Core.FIELD_SITE_BASE + 4, 22);
        set(Core.FIELD_EXIT, 44); set(Core.FIELD_EXIT + 1, 30);
        // lobby loadout
        frame[Core.GEAR_COUNT] = 0;
        gear(0, 1, 0, 0.86f); gear(1, 2, 5, 0.81f); gear(2, 3, 9, 1f); gear(9, 4, 1, 0.62f); gear(5, 5, 13, 0.9f);
        set(Core.PRESET_WEAPON_ID, 1); set(Core.PRESET_ARMOR_ID, 2); set(Core.PRESET_PACK_ID, 3);
        set(Core.EQUIPPED_WEAPON2ID, 4); set(Core.SECONDARY_KIND, 1); set(Core.SECONDARY_ROUNDS, 0); set(Core.SECONDARY_CAPACITY, 25); set(Core.SECONDARY_CONDITION, 0.62f);
        set(Core.EQUIPPED_HELMET_ID, 5); set(Core.HELMET_TIER, 4); set(Core.HELMET_WEAR, 0.9f);
    }

    static void enemies(int count) {
        set(52, count);
        for (int i = 0; i < count; ++i) {
            int o = 80 + i * 8;
            set(o, -6 + i * 9); set(o + 1, -22 + i * 11); set(o + 2, 0); set(o + 3, i * 1.1f);
            set(o + 4, i % 2); set(o + 5, 0); set(o + 6, i * 0.7f); set(o + 7, i == 1 ? 3 : 0);
        }
    }

    static void noise(int count) {
        set(Core.NOISE_COUNT, count);
        for (int i = 0; i < count; ++i) {
            int o = Core.NOISE_BASE + i * Core.NOISE_STRIDE;
            set(o, -0.9f + i * 0.7f); set(o + 1, 12 + i * 8); set(o + 2, i % 2);
        }
    }

    static void caches(int count) {
        set(51, count);
        for (int i = 0; i < count; ++i) {
            int o = Core.CACHE_BASE + i * Core.CACHE_STRIDE;
            set(o, -20 + i * 7); set(o + 1, -18 + i * 6); set(o + 2, 0); set(o + 3, 4); set(o + 4, i % 3); set(o + 5, i == 2 ? 1 : 0);
        }
    }

    static void stashItems() {
        item(101, 14, 1, 4, 0, 0, 4, 2);      // rifle
        item(102, 23, 1, 4, 4, 0, 4, 2);      // loot rifle
        item(103, 26, 1, 4, 8, 0, 2, 2);      // loot armour
        item(104, 3, 12, 4, 10, 0, 1, 1);     // bandage stack
        item(105, 0, 120, 4, 11, 0, 1, 1);    // FMJ
        item(106, 22, 2, 4, 12, 0, 1, 1);     // IFAK
        item(107, 12, 1, 4, 13, 0, 2, 2);     // capacitor
        item(108, 30, 1, 4, 0, 2, 2, 2);      // heavy helmet
        item(109, 18, 1, 4, 2, 2, 1, 1);      // optic
        item(110, 9, 1, 4, 3, 2, 2, 1);       // relay
        item(111, 17, 1, 4, 5, 2, 2, 2);      // toolbox
        item(112, 6, 1, 4, 7, 2, 2, 2);       // trauma kit
        item(113, 31, 1, 4, 9, 2, 1, 1);      // headset
    }

    static void bagItems() {
        item(201, 0, 57, 0, 0, 0, 1, 1);      // rig FMJ
        item(202, 3, 3, 0, 1, 0, 1, 1);       // rig bandage
        item(203, 5, 1, 0, 2, 0, 1, 1);       // rig painkiller
        item(204, 4, 1, 0, 0, 1, 1, 2);       // rig splint
        item(205, 22, 2, 1, 0, 0, 1, 1);      // pack IFAK
        item(206, 10, 2, 1, 1, 0, 1, 1);      // pack fuse
        item(207, 12, 1, 1, 2, 0, 2, 2);      // pack capacitor
        item(208, 18, 1, 1, 4, 0, 1, 1);      // pack optic
        item(209, 9, 1, 1, 0, 1, 2, 1);       // pack relay
        item(210, 16, 1, 1, 2, 2, 1, 2);      // pack alcohol
        item(211, 23, 1, 3, 0, 0, 4, 2);      // crate: loot rifle
        item(212, 26, 1, 3, 4, 0, 2, 2);      // crate: loot armour
        item(213, 29, 1, 3, 0, 2, 2, 2);      // crate: light helmet
        item(214, 6, 1, 3, 2, 2, 2, 2);       // crate: trauma kit
    }

    static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    static void render(RaidHud hud, String name, String notice) throws Exception {
        hud.publish(frame, notice);
        setField(hud, "entered", Boolean.TRUE);
        File out = new File("out/" + name + ".json");
        try (PrintWriter writer = new PrintWriter(out)) {
            Canvas canvas = new Canvas(writer);
            hud.onDraw(canvas);
        }
        try (PrintWriter dump = new PrintWriter("out/" + name + ".frame.txt")) {
            for (int i = 0; i < frame.length; ++i) if (frame[i] != 0f) dump.println(i + " " + frame[i]);
        }
        // Hit zones: used by lint.py to check touch targets and overlaps.
        Field zonesField = hud.getClass().getDeclaredField("zones");
        zonesField.setAccessible(true);
        java.util.List<?> zones = (java.util.List<?>) zonesField.get(hud);
        Field areaField = zones.get(0).getClass().getDeclaredField("area");
        areaField.setAccessible(true);
        Field cmdField = zones.get(0).getClass().getDeclaredField("cmd");
        cmdField.setAccessible(true);
        try (PrintWriter writer = new PrintWriter("out/" + name + ".zones.json")) {
            writer.println("[");
            for (int i = 0; i < zones.size(); ++i) {
                Object zone = zones.get(i);
                android.graphics.RectF area = (android.graphics.RectF) areaField.get(zone);
                writer.printf("%s{\"l\":%.1f,\"t\":%.1f,\"r\":%.1f,\"b\":%.1f,\"cmd\":%d}%n",
                        i > 0 ? "," : "", area.left, area.top, area.right, area.bottom, cmdField.getInt(zone));
            }
            writer.println("]");
        }
        System.out.println("wrote " + out);
    }

    public static void main(String[] args) throws Exception {
        new File("out").mkdirs();
        String assets = args.length > 0 ? args[0] : "../assets";
        Context context = new Context(assets);
        Settings settings = new Settings(context);
        TideRenderer renderer = new TideRenderer();
        RaidHud hud = new RaidHud(context, renderer, new RaidHud.GraphicsListener() {
            public void changed(int fps, int quality) {}
            public void settingsChanged() {}
            public void screenshot() {}
        }, settings);
        hud.setSound(new RaidSound());
        hud.setGyroscopeAvailable(true);

        base(0); set(Core.MAP, 0); render(hud, "lobby_home", "");
        base(0); setField(hud, "lobbyTab", 1); render(hud, "lobby_character", "");
        base(0); setField(hud, "lobbyTab", 2); render(hud, "lobby_equipment", "");
        base(0); setField(hud, "lobbyTab", 3); render(hud, "lobby_market", "");
        base(0); setField(hud, "lobbyTab", 5); render(hud, "lobby_maps", "");
        setField(hud, "lobbyTab", 0);

        base(0); set(1, 3); stashItems(); render(hud, "warehouse", "");

        base(1); enemies(5); caches(20); noise(3); set(Core.HEADSET_RANGE, 34); set(Core.EQUIPPED_HEADSET_ID, 6);
        render(hud, "raid_hud", "");
        base(1); enemies(5); caches(20); set(1, 1); bagItems();
        System.out.println("DEBUG_FRAME gate0=" + frame[Core.GATE_BASE] + " bounds=" + frame[Core.MAP_MIN_X] + "," + frame[Core.MAP_MAX_X] + "," + frame[Core.MAP_MIN_Y] + "," + frame[Core.MAP_MAX_Y] + " exit=" + frame[Snapshot.FIELD_EXIT] + " site=" + frame[Snapshot.FIELD_SITE_BASE] + "," + frame[Snapshot.FIELD_SITE_BASE+3]);
        render(hud, "raid_bag", "");
        base(1); enemies(5); caches(20); set(1, 2); set(56, 3); bagItems(); render(hud, "raid_loot", "");
        base(1); enemies(5); caches(20); set(1, 1); bagItems(); setField(hud, "containerFocus", 1); render(hud, "raid_bag_focus", "");
        setField(hud, "containerFocus", -1);

        // Busy raid: notice toast + radiation + extraction hold + interaction + hurt + damage numbers + treating.
        base(1); enemies(5); caches(20); noise(3); set(Core.HEADSET_RANGE, 34); set(Core.EQUIPPED_HEADSET_ID, 6);
        set(55, 42); set(Core.HAZARD_X, 10); set(Core.HAZARD_Y, -20);
        set(Core.ACTIVE_GATE, 1); set(Core.HOLD, 3.4f); set(Core.FIELD_NEAR, 1); set(Core.FIELD_PROGRESS, .45f); set(Core.FIELD_OPERATING, 0);
        set(Core.HURT_TIMER, 1.2f); set(Core.HURT_ANGLE, 1.1f); set(Core.HURT_DAMAGE, 23); set(Core.HURT_SERIAL, 4);
        set(Core.HIT_SERIAL, 9); set(Core.HIT_DAMAGE, 31); set(Core.HIT_KILLED, 1);
        set(9, .4f); set(21, .7f); set(22, 1); set(23, .6f); set(24, .5f); set(19, .3f);
        render(hud, "raid_hud_busy", "撤离保存失败，请留在区域重试");
        base(1); enemies(5); caches(20); set(1, 2); set(56, 3); bagItems();
        set(Core.ACTIVE_GATE, 1); set(Core.HOLD, 3.4f); set(Core.FIELD_NEAR, 1); set(Core.FIELD_PROGRESS, .45f); set(Core.FIELD_OPERATING, 0);
        render(hud, "raid_loot_busy", "已拾取 3 件物资");

        base(2); render(hud, "result_extract", "");
        base(3); render(hud, "result_death", "");

        base(1); enemies(5); caches(20); setField(hud, "optionsPage", 1); render(hud, "options_controls", "");
        setField(hud, "optionsPage", 3); render(hud, "options_graphics", "");
        setField(hud, "optionsPage", 5); render(hud, "options_advanced", "");
        setField(hud, "optionsPage", 6); render(hud, "options_interface", "");
        setField(hud, "optionsPage", 0);
        base(1); setField(hud, "helpOpen", Boolean.TRUE); render(hud, "help", "");
        setField(hud, "helpOpen", Boolean.FALSE);
    }
}
