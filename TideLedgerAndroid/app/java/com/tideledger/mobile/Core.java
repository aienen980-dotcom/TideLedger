package com.tideledger.mobile;

final class Core {
    static final int DEPLOY=1, BAG=2, AIM=3, FIRE_DOWN=4, FIRE_UP=5, LOAD=6, SEARCH=7, MED=8,
            CROUCH=9, SPRINT=10, DIFFICULTY=11, PART=12, AMMO=13, SELECT_MED=14, MODE=15,
            MOVE_ITEM=16, QUICK=17, SHOP=18, CANCEL=19, WORN=20, SELECT_MAP=21, EQUIP=22, ABORT=23,
            RESET_SAVE=24, REPAIR=25, BUY_GEAR=26, SELL_GEAR=27, EQUIP_GEAR=28, ATTACH=29, DETACH=30,
            SAVE_PRESET=31, LOAD_PRESET=32, REPAIR_ARMOR=33, MARKET_SELL=34, AUTO_MED=35, JUMP=36, TAKE_ALL=37, DROP_ITEM=38,
            EQUIP_WEAPON=39, INSTALL_ATTACH=40, STRIP_ATTACH=41, INSURE_ALL=42, SWITCH_WEAPON=43, EQUIP_LOOT_GEAR=44, MERGE_STACKS=45, REPAIR_HELMET=46, AMMO_LOADOUT=47, QUICK_USE=48, QUICK_SET=49;
    static final int SIZE=Snapshot.SIZE, ITEM_BASE=Snapshot.ITEM_BASE, ITEM_STRIDE=Snapshot.ITEM_STRIDE,
            ITEM_MAX=Snapshot.ITEM_MAX, ITEM_COUNT=Snapshot.ITEM_COUNT;
    static final int MAP=Snapshot.MAP, WEAPON=Snapshot.WEAPON, ARMOR=Snapshot.ARMOR, PACK=Snapshot.PACK,
            PACK_COLS=Snapshot.PACK_COLS, PACK_ROWS=Snapshot.PACK_ROWS, CAPACITY=Snapshot.CAPACITY,
            HAS_AUTO=Snapshot.HAS_AUTO, CACHE_COLS=Snapshot.CACHE_COLS, CACHE_ROWS=Snapshot.CACHE_ROWS,
            DURATION=Snapshot.DURATION, GATE_BASE=Snapshot.GATE_BASE;
    static final int CACHE_BASE=Snapshot.CACHE_BASE, CACHE_STRIDE=Snapshot.CACHE_STRIDE, CACHE_LIMIT=Snapshot.CACHE_LIMIT;
    static final int FIELD_NEAR=Snapshot.FIELD_NEAR, FIELD_PROGRESS=Snapshot.FIELD_PROGRESS,
            FIELD_FLAGS=Snapshot.FIELD_FLAGS, FIELD_OPERATING=Snapshot.FIELD_OPERATING,
            FIELD_SITE_BASE=Snapshot.FIELD_SITE_BASE, FIELD_SITE_STRIDE=Snapshot.FIELD_SITE_STRIDE,
            FIELD_DOOR=Snapshot.FIELD_DOOR, FIELD_EXIT=Snapshot.FIELD_EXIT, SHELTERED=Snapshot.SHELTERED;
    static final int MAP_TOPOGRAPHY=Snapshot.MAP_TOPOGRAPHY, MAP_TOPO_COLS=Snapshot.MAP_TOPO_COLS,
            MAP_TOPO_ROWS=Snapshot.MAP_TOPO_ROWS;
    static final int HURT_TIMER=Snapshot.HURT_TIMER, HURT_ANGLE=Snapshot.HURT_ANGLE, KILLS=Snapshot.KILLS,
            SEARCHED=Snapshot.SEARCHED, ELAPSED=Snapshot.ELAPSED;
    static final int HIT_SERIAL=Snapshot.HIT_SERIAL, HIT_DAMAGE=Snapshot.HIT_DAMAGE, HIT_KILLED=Snapshot.HIT_KILLED;
    static final int TRACER_COUNT=Snapshot.TRACER_COUNT, TRACER_BASE=Snapshot.TRACER_BASE,
            TRACER_STRIDE=Snapshot.TRACER_STRIDE, TRACER_LIMIT=Snapshot.TRACER_LIMIT;
    static final int DEATH_KILLER=Snapshot.DEATH_KILLER, DEATH_DISTANCE=Snapshot.DEATH_DISTANCE,
            DEATH_DAMAGE=Snapshot.DEATH_DAMAGE, DEATH_PART=Snapshot.DEATH_PART,
            HURT_SERIAL=Snapshot.HURT_SERIAL, HURT_DAMAGE=Snapshot.HURT_DAMAGE,
            DAMAGE_TAKEN=Snapshot.DAMAGE_TAKEN, WEAPON_CONDITION=Snapshot.WEAPON_CONDITION,
            LAND_SHAKE=Snapshot.LAND_SHAKE;

    static final int ACTIVE_GATE=Snapshot.ACTIVE_GATE, HOLD=Snapshot.HOLD;
    static final int ARMOR_WEAR=Snapshot.ARMOR_WEAR, EQUIPPED_WEAPON_ID=Snapshot.EQUIPPED_WEAPON_ID,
            EQUIPPED_ARMOR_ID=Snapshot.EQUIPPED_ARMOR_ID, EQUIPPED_PACK_ID=Snapshot.EQUIPPED_PACK_ID,
            EQUIPPED_HELMET_ID=Snapshot.EQUIPPED_HELMET_ID, PRESET_HELMET_ID=Snapshot.PRESET_HELMET_ID,
            HELMET_TIER=Snapshot.HELMET_TIER, HELMET_WEAR=Snapshot.HELMET_WEAR,
            QUICK_BASE=Snapshot.QUICK_BASE, NOISE_COUNT=Snapshot.NOISE_COUNT, NOISE_BASE=Snapshot.NOISE_BASE,
            NOISE_STRIDE=Snapshot.NOISE_STRIDE, NOISE_MAX=Snapshot.NOISE_MAX,
            EQUIPPED_HEADSET_ID=Snapshot.EQUIPPED_HEADSET_ID,
            REPUTATION=Snapshot.REPUTATION, HEADSET_RANGE=Snapshot.HEADSET_RANGE,
            RATION_BASE=Snapshot.RATION_BASE, GEAR_RATION_BASE=Snapshot.GEAR_RATION_BASE,
            EQUIPPED_WEAPON2ID=Snapshot.EQUIPPED_WEAPON2ID, SECONDARY_KIND=Snapshot.SECONDARY_KIND,
            SECONDARY_ROUNDS=Snapshot.SECONDARY_ROUNDS, SECONDARY_CAPACITY=Snapshot.SECONDARY_CAPACITY,
            SECONDARY_CONDITION=Snapshot.SECONDARY_CONDITION, ACTIVE_WEAPON_SLOT=Snapshot.ACTIVE_WEAPON_SLOT,
            PRESET_WEAPON_ID=Snapshot.PRESET_WEAPON_ID, PRESET_ARMOR_ID=Snapshot.PRESET_ARMOR_ID,
            PRESET_PACK_ID=Snapshot.PRESET_PACK_ID, ATTACH_COUNT_BASE=Snapshot.ATTACH_COUNT_BASE,
            HAZARD_X=Snapshot.HAZARD_X, HAZARD_Y=Snapshot.HAZARD_Y,
            GEAR_COUNT=Snapshot.GEAR_COUNT, GEAR_BASE=Snapshot.GEAR_BASE, GEAR_STRIDE=Snapshot.GEAR_STRIDE,
            GEAR_MAX=Snapshot.GEAR_MAX, MAP_MIN_X=Snapshot.MAP_MIN_X, MAP_MAX_X=Snapshot.MAP_MAX_X,
            MAP_MIN_Y=Snapshot.MAP_MIN_Y, MAP_MAX_Y=Snapshot.MAP_MAX_Y,
            ARMOR_CEILING=Snapshot.ARMOR_CEILING,
            ADRENALINE_BUFF=Snapshot.ADRENALINE_BUFF, PAIN_MASK_BUFF=Snapshot.PAIN_MASK_BUFF,
            IFAK_KIND=22, IFAK_COUNT=Snapshot.IFAK_COUNT;
    // Owned equipment catalogue (kind 0-2 weapons, 3-5 armor, 6-8 backpacks).
    static final String[] GEAR_NAMES={"漂流者 / 9","白沫 / 4","岬角 / 6","轻型背心 T1","巡逻护甲 T2","标准护甲 T3",
            "强化护甲 T4","重型护甲 T5","特种护甲 T6","巡逻背包","紧凑背包","货运背包",
            "战术头盔 T2","重型头盔 T4","拾音耳机"};
    static final int[] GEAR_PRICES={750,640,980,320,620,1100,1600,2200,3000,180,260,420,260,520,240};
    static final int[] MED_KINDS={3,4,5,6,7,22};
    static final int[] GEAR_MIN_LEVEL={1,2,3,1,1,2,3,4,5,1,1,2,2,3,2};
    static final int[] SHOP_MIN_LEVEL={1,1,1,1,1,1,2,2,2,1,1,1,1,1,1,1,1,2,1,2,2,3,1,1,1,1,1,1,1,1,1,3};
    static final int[] SHOP_RATION={240,240,240,10,5,5,3,3,5,1,1,1,1,1,1,2,2,1,2,2,2,2,5,1,1,1,1,1,1,1,1,1};
    static final String[] GEAR_SLOTS={"主武器","护甲","背包"};
    static final int LOCKER_MAX=240, LOCKER_COLS=16, LOCKER_ROWS=15, LOCKER_CELLS=240;
    // Item size / mass / price / category mirrors of tl::Specs (kind order must match TLRules.h).
    static final int[] ITEM_W={1,1,1,1,1,1,2,1,1,2,1,2,2,1,4,1,1,2,1,1,1,1,1,4,4,4,2,2,2,2,2,1};
    static final int[] ITEM_H={1,1,1,1,2,1,2,1,1,1,1,1,2,1,2,1,2,2,1,2,1,1,1,2,2,2,2,2,2,2,2,1};
    static final float[] ITEM_MASS={.024f,.025f,.025f,.08f,.22f,.06f,.83f,.10f,.04f,2.6f,.42f,.29f,4.1f,
            .16f,4.0f,.11f,.34f,3.4f,.33f,.52f,.12f,.32f,.22f,4.0f,3.1f,4.6f,4.2f,1.8f,1.6f,1.5f,2.2f,.30f};
    static final int[] ITEM_PRICE={5,10,8,29,46,70,190,120,115,265,89,390,480,148,750,95,140,320,180,260,90,140,160,750,640,980,220,180,240,260,520,240};
    // 0 ammo, 1 medical, 2 material/valuable, 3 attachment, 4 weapon
    static final int[] ITEM_CATEGORY={0,0,0,1,1,1,1,1,2,2,2,2,2,2,4,2,1,2,3,3,3,3,1,4,4,4,4,4,4,4,4,3};
    static final String[] CAT_NAMES={"全部","弹药","医疗","材料","配件","武器"};
    static final String[] ATTACH_NAMES={"光学瞄具","消音器","战术握把","扩容弹匣"};
    static final int[] ATTACH_KINDS={18,19,20,21};
    static final int[] ATTACH_PRICES={180,260,90,140};
    // Purchase catalogue for the lobby market (kind index, quantity, total price in CR).
    static final int[][] SHOP_ITEMS={{3,1,29},{4,1,46},{5,1,70},{6,1,190},{7,1,120},
            {22,1,160},{0,30,150},{1,30,300},{2,30,240}};

    // Reference data mirrored from native WeaponSpec / ArmorSpec / PackSpec for the lobby UI.
    static final int[] WEAPON_CAPACITY={20,25,12}, WEAPON_EXTENDED={28,34,18}, WEAPON_RPM={492,706,204};
    static final float[] WEAPON_DAMAGE={1f,.77f,1.28f}, WEAPON_RECOIL={1f,.64f,1.37f},
            WEAPON_SPREAD={1f,1.28f,.61f}, WEAPON_RELOAD={2.35f,1.88f,2.67f}, WEAPON_MASS={3.12f,2.25f,4.35f};
    static final boolean[] WEAPON_AUTO={true,true,false};
    // Armour tiers 1-6 (Tarkov / Arena Breakout style): tier, max durability, mass.
    static final int[] ARMOR_TIER={1,2,3,4,5,6}, ARMOR_DURABILITY={35,55,75,95,120,150};
    static final float[] ARMOR_MASS={.45f,.85f,1.55f,2.10f,2.80f,3.60f};
    static final int[][] PACK_DIM={{6,5},{5,4},{8,6}};
    static final float[] PACK_MASS={.83f,.41f,1.72f};
    static final String[] BODY_PARTS={"头部","胸部","腹部","左臂","右臂","左腿","右腿"};
    static final String[] LABELS={"全被甲弹 FMJ","穿甲弹 AP","空尖弹 HP","绷带","夹板","止痛药","手术包","肾上腺素",
            "潮闸钥匙","控制继电器","陶瓷保险丝","检修日志","储能电容","信号胶卷","漂流者卡宾枪",
            "信号电池","医用酒精","工具箱","光学瞄具","消音器","战术握把","扩容弹匣","急救包",
            "DRIFT/9 整枪","KITE/5 整枪","BREAKER 整枪","战利品护甲","战利品背包","战利品头盔","战术头盔 T2","重型头盔 T4","拾音耳机"};
    static final String[] CACHES={"医疗箱","机件箱","货场物资","维护柜","集装箱备件","信号箱","泵房备件","维修箱",
            "休息室","高架锁箱","锁控箱","零件抽屉","警戒岗","货运清单","辐射物资","东坡储藏",
            "南岸物资","码头备件","冷藏柜","岸线信箱",
            "拾荒者装备","守卫装备","遗失装备","掉落物资","外线补给","巡检档案","岔路储藏","撤离补给","封存仓"};
    static final String[] MAP_NAMES={"潮闸检修站","铁路编组场","北岸蓄水区","北境林场"};
    static final String[] MAP_DETAILS={"南岸堤坡、泵房高架与外线封存仓","编组股道、东北高台与检修支线","沉淀池、蓄水堤与西侧观测坡","林场样板区、溪谷与西岭瞭望塔"};
    static final String[] MAP_TIMES={"13:00","12:30","12:40","09:30"};
    static final String[] FIELD_SITES={"供电箱","勘测信标"};
    static final String[] WEAPONS={"漂流者 / 9","白沫 / 4","岬角 / 6"};
    static final String[] WEAPON_DETAILS={"后坐与威力均衡，可切换射击模式","轻巧，射速快，远距离威力较低","单发，散布小，单发威力较高"};
    static final String[] ARMORS={"轻型背心 T1","巡逻护甲 T2","标准护甲 T3","强化护甲 T4","重型护甲 T5","特种护甲 T6"};
    static final String[] ARMOR_DETAILS={"T1 防护 · 耐久 35 · 0.45 kg","T2 防护 · 耐久 55 · 0.85 kg","T3 防护 · 耐久 75 · 1.55 kg",
            "T4 防护 · 耐久 95 · 2.10 kg","T5 防护 · 耐久 120 · 2.80 kg","T6 防护 · 耐久 150 · 3.60 kg"};
    static final String[] PACKS={"巡逻背包","紧凑背包","货运背包"};
    static final String[] PACK_DETAILS={"6 × 5 格  ·  0.83 kg","5 × 4 格  ·  0.41 kg","8 × 6 格  ·  1.72 kg"};
    private static final String[][] GATES={{"西堤","东坡","泵房应急门","货运门","南岸检修撤离"},
            {"西信号塔","调车坡道","检修库侧门","铁路货门","支线检修撤离"},
            {"堤坝哨口","泄洪通道","阀门机房","北岸出口","西堤检修撤离"},
            {"林场北道","瞭望塔道","溪谷东径","石阵撤离","林场撤离"}};
    private static final String[][] SUPPLIES={CACHES,
            {"救护箱","工具箱","路签袋","黄漆箱","道岔检修箱","电工箱","钥匙柜","巡车日志",
             "信号电容","轨旁货箱","调车钥匙","维修台","库外备件","车厢私人物品","岗亭胶卷","调度记录",
             "东侧货箱","支线备件","信号灯箱","车场工具"},
            {"巡检药箱","西岸备件","过滤器箱","值班钥匙","巡堤记录","备用药盒","中堤接线箱","水位日志",
             "密封医疗箱","管线维护箱","调压电容","值班室钥匙","阀门工具箱","机房记录","泄洪备件","北岸物资",
             "西池物资","沉淀池备件","泵站药箱","检修水槽"},
            {"林场药箱","伐木工具箱","护林记录","信号灯箱","哨塔备件","溪谷物资","木屋储物箱","林场钥匙",
             "瞭望记录","倒木旁备件","界桩药箱","巡林工具箱","老树根锁箱","溪谷信箱","塔下补给","林道物资",
             "防火锹柜","防风帆布箱","护林日志","瞭望塔物资"}};
    static String gate(float[] f,int id){return GATES[(int)f[MAP]][id];}
    static int gateOffset(int id){return Snapshot.gateOffset(id);}
    static String cache(float[] f,int id){return id<SUPPLIES[(int)f[MAP]].length?SUPPLIES[(int)f[MAP]][id]:CACHES[id];}
    static { System.loadLibrary("tidecore"); }
    // Native handle convention: RaidDriver owns the pointer, serializes every call
    // on its handler thread, and zeroes its field immediately after destroy(); the
    // JNI entry points additionally reject a null handle instead of dereferencing it.
    static native long create(String path);
    static native void destroy(long ptr);
    static native void command(long ptr,int action,int a,int b,int c);
    static native void advance(long ptr,float dt,float forward,float side,float yaw,float pitch,float[] result);
    static native float[] layout(long ptr);
    static native float[] terrain(long ptr);
    static native float[] dressing(long ptr);
    static native String notice(long ptr);
    private Core() {}
}
