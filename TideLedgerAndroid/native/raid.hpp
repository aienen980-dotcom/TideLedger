#pragma once

#include "TLRules.h"
#include "terrain.hpp"
#include <cstdio>
#include <limits>
#include <random>
#include <string>

namespace tide
{
struct Vec
{
    float x = 0, y = 0, z = 0;
    Vec operator+(Vec b) const { return {x + b.x, y + b.y, z + b.z}; }
    Vec operator-(Vec b) const { return {x - b.x, y - b.y, z - b.z}; }
    Vec operator*(float s) const { return {x * s, y * s, z * s}; }
    float Dot(Vec b) const { return x * b.x + y * b.y + z * b.z; }
    float Length() const { return std::sqrt(Dot(*this)); }
    Vec Unit() const
    {
        const auto l = Length();
        return l > .0001f ? *this * (1 / l) : Vec{};
    }
};

inline constexpr float Pi = 3.14159265f;
inline constexpr float Rad = Pi / 180;
inline constexpr Vec Spawn{-78.5f, -52.5f, 0};
inline constexpr std::array<Vec, 4> Gates{{{-79,50.2f,0},{78.4f,-42.4f,0},{19.4f,-12.4f,0},{74.3f,52,0}}};
inline constexpr std::array<const char*, 40> Materials{"Ground","Concrete","Teal","Oxide","Cargo","Hardware",
    "Weapon","Fabric","Medical","Stripe","Water","Signal","ColdSignal","YardMark","PumpMark","FreightMark",
    "Silt","Shale","SaltGrass","GuardTwill","SalvageCanvas","TreadSteel","Ballast","BayLabel","FirCanopy",
    "RailAsphalt","RailConcrete","RailSheet","RailVerge","RailBrick","RailFloor",
    "YardDrum","YardDolly","YardRack","YardBarrier","YardCrate","RailSign","RailFoliage","FirBark","FirTwig"};
inline constexpr std::array<const char*, 52> Meshes{"Cube","Carbine","Bolt","Magazine","Optic","Suppressor","Grip",
    "Sleeve","Medpack","Muzzle","Operator","Helmet","Arm","Leg","Container","Crate","Duffel","Pump",
    "Cabinet","Skid","YardSign","PumpSign","FreightSign","RailYardDressing","ShaleOutcrop","SaltGrass","Windbreak",
    "StationGuardKit","WreckSalvagerKit","BayShutter","PipeSpool","WorkLamp","BayBadge","SalvageHood",
    "YardDrum","YardDolly","YardRack","YardBarrier","YardCrate","RailSign","RailFence","RailFir","Tire","Workbench","YardAmmoStack",
    "SpruceYoung","SpruceMid","SpruceTall","ForestStump","ForestBoulder","MossyBoulder","FirTree01"};

inline Vec Direction(float yaw, float pitch = 0)
{
    return {std::cos(yaw) * std::cos(pitch), std::sin(yaw) * std::cos(pitch), std::sin(pitch)};
}
inline float FlatDistance(Vec a, Vec b) { return std::hypot(a.x - b.x, a.y - b.y); }

// Player save file. Version 2 adds the lobby loadout, attachments and weapon condition.
inline constexpr int LockerMax = 240;
inline constexpr int LockerCols = 16, LockerRows = 15;   // 240 cells; capacity is measured in cells

// Snapshot frame layout shared with Core.java. The item segment is sized so a full
// locker (LockerMax entries) plus every carried grid fits in one publish.
namespace snap
{
inline constexpr int Player = 0, BagMode = 1, X = 2, Y = 3, EyeZ = 4, Yaw = 5, Pitch = 6, Sight = 7;
inline constexpr int WeaponProgress = 8, Treat = 9, SearchProgress = 10;
inline constexpr int Rounds = 11, Spare = 12, Loaded = 13, Selected = 14, Capacity = 15;
inline constexpr int Jam = 16, Condition = 17, Automatic = 18, Stamina = 19;
inline constexpr int Chest = 20, Bleeding = 21, Fractured = 22, Concussion = 23, Hurt = 24;
inline constexpr int Mass = 25, TimeLeft = 26, Storm = 27, Dark = 28, ActiveGate = 29, Hold = 30;
inline constexpr int GateMask = 31, Seed = 32, Parts = 33, Difficulty = 34, NearLabel = 35;
inline constexpr int Med = 36, Cash = 37, Recovered = 38, Value = 39, Flash = 40, StepCycle = 41;
inline constexpr int Crouched = 42, Motion = 43, MedCount = 44, West = 45, Guards = 46;
inline constexpr int AudioSerial = 47, AudioId = 48, AudioGain = 49, Kick = 50;
inline constexpr int CacheCount = 51, EnemyCount = 52, Confirmed = 53, Running = 54;
inline constexpr int Radiation = 55, OpenLabel = 56, WornFlag = 57, ShotSerial = 58, Clock = 59;
inline constexpr int BodyBase = 60, AmmoBase = 70, ItemCount = 76;
inline constexpr int EnemyBase = 80, EnemyStride = 8;
inline constexpr int ItemBase = 400, ItemStride = 9, ItemMax = 384;
inline constexpr int Map = 3860, Weapon = 3861, Armor = 3862, Pack = 3863;
inline constexpr int PackCols = 3864, PackRows = 3865, GunCapacity = 3866, HasAuto = 3867;
inline constexpr int CacheCols = 3868, CacheRows = 3869, Duration = 3870, GateBase = 3871;
inline constexpr int HurtTimer = 3884, HurtAngle = 3885, Kills = 3886, Searched = 3887, Elapsed = 3888;
inline constexpr int HitSerial = 3889, HitDamage = 3890, HitKilled = 3891;
inline constexpr int DeathKiller = 3892, DeathDistance = 3893, DeathDamage = 3894, DeathPart = 3895;
inline constexpr int HurtSerial = 3896, HurtDamage = 3897, DamageTaken = 3898;
inline constexpr int WeaponCondition = 3899, LandShake = 3900;
// Loadout v4: equipped gear, presets, attachment stock, hazard point and map bounds.
inline constexpr int ArmorWear = 3901;
inline constexpr int EquippedWeaponId = 3902, EquippedArmorId = 3903, EquippedPackId = 3904;
inline constexpr int PresetWeaponId = 3905, PresetArmorId = 3906, PresetPackId = 3907;
inline constexpr int AttachCountBase = 3908;   // 4 slots: optic, suppressor, grip, extended
inline constexpr int HazardX = 3912, HazardY = 3913;
inline constexpr int GearCount = 3914, GearBase = 3915, GearStride = 4, GearMax = 24;
inline constexpr int MapMinX = 4020, MapMaxX = 4021, MapMinY = 4022, MapMaxY = 4023;
inline constexpr int ArmorCeiling = 4024;
inline constexpr int AdrenalineBuff = 4025, PainMaskBuff = 4026, IfakCount = 4027;
inline constexpr int EquippedHelmetId = 4012, PresetHelmetId = 4013, HelmetTier = 4014, HelmetWear = 4015;
inline constexpr int EquippedWeapon2Id = 4128, SecondaryKind = 4129, SecondaryRounds = 4130;
inline constexpr int QuickBase = 4048;                 // 4 quick-belt slots, -1 when empty
inline constexpr int NoiseCount = 4052, NoiseBase = 4053, NoiseStride = 3, NoiseMax = 8;
inline constexpr int EquippedHeadsetId = 4077;
inline constexpr int Reputation = 4078, HeadsetRange = 4079;
inline constexpr int RationBase = 4080;                  // 31 item kinds: bought this raid
inline constexpr int GearRationBase = 4112;              // 15 gear kinds: bought this raid
inline constexpr int SecondaryCapacity = 4131, SecondaryCondition = 4132, ActiveWeaponSlot = 4133;   // clear of the map bounds at 4020
inline constexpr int FieldNear = 4030, FieldProgress = 4031, FieldFlags = 4032, FieldOperating = 4033;
inline constexpr int FieldSiteBase = 4034, FieldSiteStride = 3, FieldDoor = 4040, FieldExit = 4044, Sheltered = 4047;
inline constexpr int MapTopography = 4160, MapTopoCols = 19, MapTopoRows = 13;
inline constexpr int CacheBase = 4608, CacheStride = 6, CacheLimit = 64;
inline constexpr int TracerCount = 7000, TracerBase = 7001, TracerStride = 7, TracerLimit = 16;
inline constexpr int Size = 8192;
}

struct Solid
{
    Vec at, size;
    float yaw, pitch;
    int material, mesh;
    bool collision;
    bool visible=true;
    bool footing=false;
};

// Owned equipment instance. Kind: 0-2 weapons, 3-5 armor, 6-8 backpacks.
struct Gear
{
    uint32_t Id = 0;
    int Kind = 0;         // 0-2 weapons, 3-8 armour tiers 1-6, 9-11 backpacks
    float Wear = 1.f;     // 1 = new, 0 = broken (backpacks ignore this)
    float Ceiling = 1.f;  // best condition reachable by repair (armour loses ceiling per repair)
    unsigned Parts = 0;   // attachment bits for weapons
    bool Insured = false; // paid insurance: may return after death
};

struct WalkSurface
{
    Vec start, direction;
    float length, width, rise;
    int steps = 0;
};

struct District
{
    std::array<Vec, 2> sites{};
    Vec shutter, exit;
    float heading = 0;
    std::array<Vec, 5> caches{};
    std::array<Vec, 2> patrol{};
};

struct SurfaceBatch
{
    int material;
    std::vector<float> vertices; // position, geometric normal and UV
};

struct Station
{
    std::vector<SurfaceBatch> dressing;
    std::vector<Solid> shapes;
    std::vector<Vec> nodes;
    std::vector<int> colliders;

    int map;
    float minX, maxX, minY, maxY;
    Terrain terrain;
    District district;
    std::array<float, snap::MapTopoCols * snap::MapTopoRows> topography{};
    explicit Station(int mapId = 0);
    float Trace(Vec start, Vec end, int& hit) const;
    bool Walkable(Vec at, float radius, float height) const;
    float Floor(Vec position) const;
    void OpenShutter(bool open);

private:
    void BuildDistrict();
    void BuildRailStreet();
    void BuildNorthwood();
    void IndexColliders();
    int CellX(float x) const;
    int CellY(float y) const;
    std::vector<WalkSurface> surfaces;
    int shutterShape = -1;
    int colliderCols = 0, colliderRows = 0;
    size_t indexedColliders = 0;
    std::vector<std::vector<int>> colliderCells;
};

enum Action
{
    Deploy = 1, Bag, Aim, FireDown, FireUp, Load, Search, Medical, Crouch, Sprint,
    SetDifficulty, Part, Ammo, SelectMed, FireMode, MoveItem, QuickItem, Shop, CancelInput, Worn,
    SelectMap, Equip, Abort, ResetSave, Repair,
    BuyGear, SellGear, EquipGear, Attach, Detach, SavePreset, LoadPreset, RepairArmor, SellMarket, AutoMed,
    Jump, TakeAll, DropItem, EquipWeapon, InstallAttachment, StripAttachment, InsureAll,
    SwitchWeapon, EquipLootGear, MergeStacks, RepairHelmet, AmmoLoadout,
    QuickUse, QuickSet
};

struct Cache
{
    Vec at;
    int label;
    tl::Grid content{6, 5};
    bool searched = false;
    bool bag = false;
    bool powered = false;
};
struct Enemy
{
    Vec at, origin, memory, goal;
    tl::Vitals health;
    int armorTier = 1;
    float armorWear = 1.f;
    float yaw = 0, alert = 0, timer = 0, cadence = 0, gait = 0;
    bool guard = false;
    bool objective = false;
    bool counted = false;
};

struct Round
{
    Vec at, speed;
    tl::AmmoRule ammo;
    float energy, age = 0;
    bool player;
    int owner = 0;   // 0 = player, n = enemies[n-1]
};

class Game
{
public:
    explicit Game(std::string state = "");
    void Command(int action, int a, int b, int c);
    void Frame(float dt, float forward, float side, float turn, float look);
    void Snapshot(float* frame, int size) const;

    Station station;
    tl::Kit carry;
    tl::Raid raid;
    tl::Weapon weapon;
    tl::Vitals health;
    std::vector<Cache> caches;
    std::vector<Enemy> enemies;
    std::vector<Round> bullets;
    std::vector<tl::Item> locker;
    std::vector<Gear> gear;                       // owned equipment instances
    int equippedWeapon = 0, equippedArmor = 0, equippedPack = 0;
    int presetWeapon = 0, presetArmor = 0, presetPack = 0, presetHelmet = 0;
    int equippedHelmet = 0, helmetTier = 0;
    int equippedHeadset = 0;
    int quickMed[4] = {-1, -1, -1, -1};
    int reputation = 0;
    int bought[32] = {0};        // shop item kinds bought this raid
    int gearBought[15] = {0};    // gear kinds bought this raid
    mutable bool stashManual = false;
    mutable tl::Grid lockerSlots{LockerCols, LockerRows};
    mutable tl::Grid lockerLayoutCache{LockerCols, LockerRows};
    mutable std::vector<tl::Item> lockerLayoutSource;
    void RefreshStashSlots() const;
    int HearingRange() const;
    int ReputationLevel() const;
    void RefreshQuickBelt();
    static constexpr float kHunt = 2.0f;   // alert at or above this hunts; below it only investigates
    int equippedWeapon2 = 0, activeWeaponSlot = 0;
    int weaponRounds[2] = {-1, -1};
    int weaponLoaned[2] = {0, 0};
    tl::Kind weaponLoaded[2] = {tl::Kind::Fmj, tl::Kind::Fmj};
    float weaponCond[2] = {1.f, 1.f};
    int ammoChoice = 0;   // 0 FMJ / 1 AP / 2 HP, picked before deploy
    float helmetWear = 0.f;
    float armorWear = 1.f;                        // live durability of the equipped armor
    tl::Attachments parts;
    Vec position = Spawn;
    int phase = 0, bag = 0, difficulty = 1, recovered = 0, value = 0, cash = 150, seed = 0;
    int weaponChoice = 0, armorChoice = 1, packChoice = 0;
    int openCache = -1, searchCache = -1;
    float yaw = .09f, pitch = 0, sight = 0, stamina = 1, kick = 0, clock = 0;
    bool crouch = false, running = false, worn = false;
    std::string notice;
    bool raidActive = false;
    bool fallDamageApplied = false;
    bool jumpQueued = false;
    tl::Kind treatKind = tl::Kind::Bandage;
    mutable bool failNextSave = false;   // test hook: simulate a failed save once
    void Start(int seedOverride = 0);
    void Finish(int result);

private:
    void Step(float dt, float forward, float side);
    void TryFire();
    void EnemyStep(Enemy& enemy, float dt, int owner);
    void UpdateRounds(float dt);
    void Say(const char* text);
    void Play(int index, float gain = 1);
    bool Save(const std::vector<tl::Item>& items, int credits, bool includeReserved = true) const;
public:
    void AddNoise(Vec point, float radius);
    // Armour tier vs ammo penetration: returns the damage that gets through and the durability loss.
    struct ArmorHit { float Damage = 0; float DurabilityLoss = 0; bool Penetrated = true; bool Ricochet = false; };
    ArmorHit ResolveArmor(float amount, float penetration, int tier, float wear);
    int ActiveWeaponId() const { return activeWeaponSlot == 1 ? equippedWeapon2 : equippedWeapon; }
    Gear* FindGear(int id);
    const Gear* FindGear(int id) const;
    void GrantStarterGear(bool full = true);
    void SyncLoadoutFromGear();
    void SyncGearWearFromRaid();
    void DestroyEquippedGear();
    void DestroyGear(int id);
    bool Deployable() const;
    bool HasGearKind(int kind) const;
    bool StashHas(tl::Kind kind, int count = 1) const;
    bool ConsumeStash(tl::Kind kind, int count = 1);
    int StashCount(tl::Kind kind) const;
    void BankInto(std::vector<tl::Item>& next, const tl::Item& item, int& soldItems, int& soldValue) const;
    void BankPouch();
    void Loot(Cache& box, tl::Kind kind, int count = 1, bool loaned = false);
    int Nearby() const;
    int NearbyFieldSite() const;
    void OperateFieldSite(int site);
    Vec GatePosition(int gate) const;
    tl::Grid* Container(int group);
    float GearMass() const;
    float Movement() const;
    float Random(float a = 0, float b = 1) { return std::uniform_real_distribution<float>(a, b)(rng); }
    Vec Eye() const { return position + Vec{0, 0, crouch ? 1.08f : 1.61f}; }
    std::minstd_rand rng;
    uint32_t nextId = 0;
    bool aimed = false, trigger = false, sprintEnabled = false, reinforcements = false, dryNotified = false;
    float accumulator = 0, recoilVelocity = 0, lateralKick = 0, motion = 0, stepCycle = 0;
    float rhythm = 0, dry = 0, searching = 0, treating = 0, medTime = 0, burn = 0;
    int fieldOperating = -1;
    int fieldFlags = 0;
    float fieldProgress = 0;
    float flash = 0, hurt = 0, confirmed = 0, noticeTime = 0, waveAt = 0;
    float pulseAt = 0, lastSoundGain = 0;
    float hurtTimer = 0, hurtAngle = 0;
    int kills = 0, searched = 0;
    int hitSerial = 0;
    float lastHitDamage = 0;
    bool lastHitKilled = false;
    int hurtSerial = 0;
    float lastHurtDamage = 0, damageTaken = 0;
    float weaponCondition = .86f;
    Vec moveVelocity;
    float verticalVelocity = 0, landShake = 0;
    int deathKiller = 0, deathPart = 1;
    float deathDistance = 0, deathDamage = 0;
    int audioId = 0, audioSerial = 0, shotSerial = 0;
    tl::Kind med = tl::Kind::Bandage;
    std::string savePath;
};
}
