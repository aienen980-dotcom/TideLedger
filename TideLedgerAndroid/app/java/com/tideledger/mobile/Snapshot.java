package com.tideledger.mobile;

/**
 * Layout of the per-frame float snapshot published by the C++ simulation.
 * Keep in sync with tide::snap in TideLedgerAndroid/native/raid.hpp.
 * This class deliberately has no native dependency so host unit tests can read the layout.
 */
final class Snapshot {
    static final int SIZE = 8192;
    // Item segment: ItemMax entries of 9 floats, enough for a full locker plus carried grids.
    static final int ITEM_BASE = 400, ITEM_STRIDE = 9, ITEM_MAX = 384, ITEM_COUNT = 76;
    // Lobby loadout and extended counters live after the item segment.
    static final int ACTIVE_GATE=29, HOLD=30;
    static final int MAP = 3860, WEAPON = 3861, ARMOR = 3862, PACK = 3863;
    static final int PACK_COLS = 3864, PACK_ROWS = 3865, CAPACITY = 3866, HAS_AUTO = 3867;
    static final int CACHE_COLS = 3868, CACHE_ROWS = 3869, DURATION = 3870, GATE_BASE = 3871;
    static final int HURT_TIMER = 3884, HURT_ANGLE = 3885, KILLS = 3886, SEARCHED = 3887, ELAPSED = 3888;
    static final int HIT_SERIAL = 3889, HIT_DAMAGE = 3890, HIT_KILLED = 3891;
    static final int DEATH_KILLER = 3892, DEATH_DISTANCE = 3893, DEATH_DAMAGE = 3894, DEATH_PART = 3895;
    static final int HURT_SERIAL = 3896, HURT_DAMAGE = 3897, DAMAGE_TAKEN = 3898;
    static final int WEAPON_CONDITION = 3899, LAND_SHAKE = 3900;
    // Loadout v4: equipped gear, presets, attachment stock, hazard point, map bounds.
    static final int ARMOR_WEAR = 3901;
    static final int EQUIPPED_WEAPON_ID = 3902, EQUIPPED_ARMOR_ID = 3903, EQUIPPED_PACK_ID = 3904;
    static final int PRESET_WEAPON_ID = 3905, PRESET_ARMOR_ID = 3906, PRESET_PACK_ID = 3907;
    static final int ATTACH_COUNT_BASE = 3908;   // 4 slots: optic, suppressor, grip, extended
    static final int HAZARD_X = 3912, HAZARD_Y = 3913;
    static final int GEAR_COUNT = 3914, GEAR_BASE = 3915, GEAR_STRIDE = 4, GEAR_MAX = 24;
    static final int MAP_MIN_X = 4020, MAP_MAX_X = 4021, MAP_MIN_Y = 4022, MAP_MAX_Y = 4023;
    static final int ARMOR_CEILING = 4024;
    static final int ADRENALINE_BUFF = 4025, PAIN_MASK_BUFF = 4026, IFAK_COUNT = 4027;
    static final int EQUIPPED_HELMET_ID = 4012, PRESET_HELMET_ID = 4013;
    static final int HELMET_TIER = 4014, HELMET_WEAR = 4015;
    static final int EQUIPPED_WEAPON2ID = 4128, SECONDARY_KIND = 4129, SECONDARY_ROUNDS = 4130;
    static final int QUICK_BASE = 4048;
    static final int NOISE_COUNT = 4052, NOISE_BASE = 4053, NOISE_STRIDE = 3, NOISE_MAX = 8;
    static final int EQUIPPED_HEADSET_ID = 4077;
    static final int REPUTATION = 4078, HEADSET_RANGE = 4079;
    static final int RATION_BASE = 4080, GEAR_RATION_BASE = 4112;
    static final int SECONDARY_CAPACITY = 4131, SECONDARY_CONDITION = 4132, ACTIVE_WEAPON_SLOT = 4133;
    static final int FIELD_NEAR=4030, FIELD_PROGRESS=4031, FIELD_FLAGS=4032, FIELD_OPERATING=4033;
    static final int FIELD_SITE_BASE=4034, FIELD_SITE_STRIDE=3, FIELD_DOOR=4040, FIELD_EXIT=4044, SHELTERED=4047;
    static final int MAP_TOPOGRAPHY=4160, MAP_TOPO_COLS=19, MAP_TOPO_ROWS=13;
    static final int CACHE_BASE=4608, CACHE_STRIDE=6, CACHE_LIMIT=64;
    static final int TRACER_COUNT = 7000, TRACER_BASE = 7001, TRACER_STRIDE = 7, TRACER_LIMIT = 16;

    private Snapshot() {}

    static float gateSeconds(int index){
        switch(index){
            case 2: return 6f;
            case 3: return 10f;
            case 4: return 7f;
            default: return 8f;
        }
    }

    static int gateOffset(int index){return index==4?FIELD_EXIT:GATE_BASE+index*3;}
}
