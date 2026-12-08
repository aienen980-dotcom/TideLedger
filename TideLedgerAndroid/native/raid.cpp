#include "raid.hpp"

#include <chrono>
#include <cstdlib>
#include <cstring>
#include <fstream>

namespace tide
{
namespace
{
float Smooth(float current, float target, float speed, float dt)
{
    return target + (current - target) * std::exp(-speed * dt);
}
Vec Local(Vec v, float yaw)
{
    return {v.x * std::cos(yaw) + v.y * std::sin(yaw), v.y * std::cos(yaw) - v.x * std::sin(yaw), v.z};
}
Vec Local(Vec v, const Solid& solid)
{
    const Vec p = Local(v, solid.yaw);
    const float c = std::cos(solid.pitch), s = std::sin(solid.pitch);
    return {p.x*c+p.z*s,p.y,p.z*c-p.x*s};
}
float Raybox(Vec origin, Vec delta, Vec half)
{
    const float from[]{origin.x, origin.y, origin.z};
    const float dir[]{delta.x, delta.y, delta.z};
    const float span[]{half.x, half.y, half.z};
    float near = 0, far = 1;
    for (int i = 0; i < 3; ++i)
    {
        if (std::abs(dir[i]) < .00001f)
        {
            if (std::abs(from[i]) > span[i]) return 2;
            continue;
        }
        const float t0 = (-span[i] - from[i]) / dir[i], t1 = (span[i] - from[i]) / dir[i];
        near = std::max(near, std::min(t0, t1));
        far = std::min(far, std::max(t0, t1));
        if (near > far) return 2;
    }
    return near;
}
int Index(const auto& labels, const char* name, int fallback)
{
    for (int i = 0; i < static_cast<int>(labels.size()); ++i)
        if (!std::strcmp(name, labels[i])) return i;
    return fallback;
}
struct CacheData { Vec at; tl::Kind supply; };
struct MapProfile
{
    Vec spawn;
    float yaw, duration;
    float bounds[4];   // minX, maxX, minY, maxY
    std::array<Vec,4> gates;
    Vec hazard;
    std::array<Vec,2> reinforcement;
    std::array<Vec,7> enemies;
    std::array<const char*,2> opening;
    std::array<CacheData,20> supply;
};
#include "maps.inc"

struct WeaponSpec
{
    int magazine, extended;
    bool automatic;
    float interval, reload, recoil, spread, velocity, damage, mass;
};
constexpr WeaponSpec Weapons[] = {
    {20,28,true, .122f,2.35f,1,1,1,1,3.12f},
    {25,34,true, .085f,1.88f,.64f,1.28f,.82f,.77f,2.25f},
    {12,18,false,.294f,2.67f,1.37f,.61f,1.14f,1.28f,4.35f}
};
struct ArmorSpec { float durability, tier, mass; };
constexpr ArmorSpec Armors[] = {{35.f,1,.45f},{55.f,2,.85f},{75.f,3,1.55f},
    {95.f,4,2.10f},{120.f,5,2.80f},{150.f,6,3.60f}};
struct PackSpec { int width, height; float mass; };
constexpr PackSpec Packs[] = {{6,5,.83f},{5,4,.41f},{8,6,1.72f}};
// Kind 0-8: weapons 0-2, armor 3-5, backpacks 6-8.
constexpr int GearPrices[] = {750,640,980, 320,620,1100,1600,2200,3000, 180,260,420, 260,520, 240};
// Trader reputation gates (level 1..5) and per-raid ration limits.
constexpr int GearMinLevel[] = {1,2,3, 1,1,2,3,4,5, 1,1,2, 2,3, 2};
constexpr int ShopMinLevel[] = {1,1,1, 1,1,1,2,2,2, 1,1,1, 1,1,1, 1,1,2, 1,2,2,3, 1, 1,1,1,1,1,1,1, 3, 3};
constexpr int ShopRation[] = {240,240,240, 10,5,5,3,3,5, 1,1,1, 1,1,1, 2,2,1, 2,2,2,2, 5, 1,1,1,1,1,1,1, 1, 1};
constexpr tl::Kind AttachmentKinds[] = {tl::Kind::Optic, tl::Kind::Suppressor, tl::Kind::Grip, tl::Kind::ExtendedMag};
constexpr tl::Kind WeaponLootKinds[] = {tl::Kind::LootRifle0, tl::Kind::LootRifle1, tl::Kind::LootRifle2};
constexpr std::array<float,2> FieldDurations{2.15f,3.35f};
int WeaponKindFromLoot(tl::Kind kind)
{
    if (kind == tl::Kind::Rifle) return 0;          // legacy generic rifle
    for (int i = 0; i < 3; ++i) if (kind == WeaponLootKinds[i]) return i;
    return -1;
}
}

Station::Station(int mapId)
    : map(std::clamp(mapId,0,3)), minX(Maps[map].bounds[0]), maxX(Maps[map].bounds[1]),
      minY(Maps[map].bounds[2]), maxY(Maps[map].bounds[3]), terrain(map,minX,maxX,minY,maxY)
{
    auto Box = [&](Vec at, Vec size, const char* material, float yaw = 0, bool solid = true, float pitch = 0)
    {
        if (!std::strcmp(material,"Ground") && at.z < 0 && size.x > 1900 && size.y > 1500) return;
        shapes.push_back({at * .01f, size * .01f, yaw * Rad, pitch * Rad, Index(Materials, material, 1), 0, solid});
    };
    auto Prop = [&](Vec at, const char* mesh, const char* material, float yaw = 0, float scale = 1.f)
    {
        shapes.push_back({at * .01f, {scale,scale,scale}, yaw * Rad, 0, Index(Materials, material, 5),
            Index(Meshes, mesh, 0), false});
    };
    auto Tube = [&](Vec at, Vec size, const char* coating, float yaw)
    {
        shapes.push_back({at*.01f,size*.01f,yaw*Rad,0,Index(Materials,coating,5),Index(Meshes,"PipeSpool",0),false});
    };
    auto Cover = [&](Vec at, Vec size, const char* coating)
    {
        Box(at, size, coating);
        shapes.back().visible=false;
    };
    using V = Vec;
    struct FColor { FColor(int, int, int) {} };
    auto Label = [&](Vec at, const char* text, float rotation, FColor = FColor(0, 0, 0))
    {
        if (std::strstr(text, "PUMP HALL") || std::strstr(text, "MAINTENANCE"))
            Prop(at, "PumpSign", "Hardware", rotation);
        if (std::strstr(text, "FREIGHT"))
            Prop(at, "FreightSign", "Hardware", rotation);
    };
    auto GatePosition = [&](int i) { return Maps[map].gates[i] * 100.f; };
    auto GateName = [](int) { return ""; };
    auto& Nodes = nodes;
#define TXT(s) s
    if (map == 0)
    {
#include "station.inc"
    }
#undef TXT
    else if (map == 3)
    {
        // Northwood: gates, sample block dressing and landmarks. No legacy walls.
#include "northwood.inc"
    }
    else
    {
        Box(V(-7040,6550,104),V(3500,100,214),"Concrete");
        Box(V(-850,6550,104),V(6480,100,214),"Concrete");
        Box(V(5840,6550,104),V(5920,100,214),"Concrete");
        Box(V(-5460,-6570,160),V(6680,100,326),"Concrete");
        Box(V(4320,-6570,160),V(8960,100,326),"Concrete");
        if (map == 2)
        {
            Box(V(-8700,-4300,140),V(100,6000,285),"Concrete");
            Box(V(-8700,4300,140),V(100,6000,285),"Concrete");
        }
        else Box(V(-8700,0,140),V(100,13200,285),"Concrete");
        if (map == 1)
        {
            Box(V(8700,-4300,140),V(100,6000,285),"Concrete");
            Box(V(8700,4300,140),V(100,6000,285),"Concrete");
        }
        else Box(V(8700,0,140),V(100,13200,285),"Concrete");
        if (map == 1)
        {
#include "rail.inc"
        }
        else
        {
#include "basin.inc"
        }
        for (int g=0; g<4; ++g)
        {
            const Vec at=GatePosition(g);
            for (const int side : {-1,1})
            {
                Box(at+V(0,side*232,132),V(43,43,264),"Hardware",0,false);
                Box(at+V(0,side*232,24),V(83,79,48),"Concrete",0,false);
            }
            Box(at+V(0,0,285),V(39,503,35),"Hardware",0,false);
            Box(at+V(0,0,2),V(28,420,3),"Stripe",0,false);
        }
    }
    for (auto& node : nodes)
    {
        node = node * .01f;
        node.z += terrain.Height(node.x,node.y);
    }
    if (map == 3) BuildNorthwood();
    else
    {
        BuildDistrict();
        BuildRailStreet();
    }
    for (int i=0; i<static_cast<int>(shapes.size()); ++i)
        if (shapes[i].collision) colliders.push_back(i);
    IndexColliders();
    for (int y=0; y<snap::MapTopoRows; ++y)
        for (int x=0; x<snap::MapTopoCols; ++x)
            topography[y*snap::MapTopoCols+x] = terrain.Height(
                minX+(maxX-minX)*x/(snap::MapTopoCols-1.f),
                maxY-(maxY-minY)*y/(snap::MapTopoRows-1.f));
}

float Station::Trace(Vec start, Vec end, int& hit) const
{
    float best = 1.001f;
    const Vec delta = end - start;
    hit = -1;
    auto test = [&](int i)
    {
        const auto& box = shapes[i];
        if (!box.collision) return;
        const float time = Raybox(Local(start - box.at, box), Local(delta, box), box.size * .5f);
        if (time >= best) return;
        best = time;
        hit = i;
    };
    if (colliders.size() == indexedColliders)
    {
        for (int y=CellY(std::min(start.y,end.y)); y<=CellY(std::max(start.y,end.y)); ++y)
            for (int x=CellX(std::min(start.x,end.x)); x<=CellX(std::max(start.x,end.x)); ++x)
                for (int i : colliderCells[y*colliderCols+x]) test(i);
    }
    else for (int i : colliders) test(i);
    const float ground = terrain.Trace(start,end,best);
    if (ground < best) { hit = -2; return ground; }
    return best;
}

bool Station::Walkable(Vec at, float radius, float height) const
{
    if (at.x < minX || at.x > maxX || at.y < minY || at.y > maxY) return false;
    if (at.z < terrain.Height(at.x,at.y)-.09f) return false;
    auto blocked = [&](int i)
    {
        const auto& box=shapes[i];
        if (!box.collision) return false;
        const Vec rel = Local(at - box.at, box.yaw);
        const float c = std::cos(box.pitch);
        if (std::abs(rel.x) >= (box.size.x*c+box.size.z*std::abs(std::sin(box.pitch)))*.5f + radius ||
            std::abs(rel.y) >= box.size.y*.5f + radius)
            return false;
        const float z = box.at.z + rel.x * std::tan(box.pitch);
        const float thickness = box.size.z * .5f / std::max(.25f,c);
        return z + thickness > at.z+(box.footing ? .33f : .15f) && z - thickness < at.z+height;
    };
    const auto& candidates = colliders.size() == indexedColliders ?
        colliderCells[CellY(at.y)*colliderCols+CellX(at.x)] : colliders;
    return std::none_of(candidates.begin(),candidates.end(),blocked);
}

float Station::Floor(Vec p) const
{
    float floor = terrain.Height(p.x,p.y);
    if (map == 0)
    {
        if (p.y >= 9.0f && p.y <= 12.3f && p.x >= -18.1f && p.x <= -.41f)
            floor = std::max(floor,std::clamp((p.x + 18.1f) * .171f + .085f, 0.f, 2.92f));
        if (p.z > 2.28f && p.x >= -1.42f && p.x < 28.55f && p.y >= 9.0f && p.y <= 12.85f)
            floor = std::max(floor,2.92f);
        if (p.x > -18.95f && p.x < 28.50f && p.y > -18.0f && p.y < 15.8f)
            floor = std::max(floor,.10f);
    }
    else if (map == 2 && p.y > 2.61f && p.y < 11.70f && std::abs(p.x) < 87)
        floor = std::max(floor,0.f);
    for (const WalkSurface& surface : surfaces)
    {
        const Vec offset = p - surface.start;
        const float along = offset.Dot(surface.direction);
        const float width = offset.y*surface.direction.x - offset.x*surface.direction.y;
        if (along < -.025f || along > surface.length+.025f || std::abs(width) > surface.width*.5f) continue;
        float progress = std::clamp(along/surface.length,0.f,1.f);
        if (surface.steps)
            progress = std::min(surface.steps-1,static_cast<int>(progress*surface.steps)) / static_cast<float>(surface.steps);
        const float top = surface.start.z+progress*surface.rise;
        if (p.z >= top-.33f) floor = std::max(floor,top);
    }
    return floor;
}

namespace
{
tl::Grid LockerLayout(const std::vector<tl::Item>& items)
{
    tl::Grid grid(LockerCols, LockerRows);
    std::vector<tl::Item> sorted = items;
    std::sort(sorted.begin(), sorted.end(), [](const tl::Item& a, const tl::Item& b)
    {
        if (a.Type != b.Type) return a.Type < b.Type;
        if (a.Count != b.Count) return a.Count > b.Count;
        return a.Id < b.Id;
    });
    for (const auto& item : sorted) grid.AutoPlace(item);
    return grid;
}
bool LockerFits(const std::vector<tl::Item>& items, const tl::Item& extra)
{
    tl::Grid grid = LockerLayout(items);
    return grid.AutoPlace(extra);
}
// Tolerant save-header field read: consumes exactly one token and parses it as
// an integer. A damaged or missing token leaves the field at its current value
// and flags the header instead of aborting the whole load, so the gear and
// locker sections that follow stay aligned and can still be salvaged.
void ReadSaveInt(std::ifstream& file, int& field, bool& damaged)
{
    std::string token;
    if (!(file >> token)) { damaged = true; return; }
    try
    {
        size_t used = 0;
        const int value = std::stoi(token, &used);
        if (used != token.size()) { damaged = true; return; }
        field = value;
    }
    catch (...) { damaged = true; }
}
}

Game::Game(std::string state) : rng(1961), savePath(std::move(state))
{
    std::ifstream file(savePath);
    std::string tag;
    if (!(file >> tag))
    {
        cash = 50000;
        GrantStarterGear();
        return;
    }
    bool interrupted = false;
    int manualFlag = 0;
    bool headerDamaged = false;
    const bool v7 = tag == "TL7";
    const bool v6 = tag == "TL6";
    const bool v5 = tag == "TL5" || v6 || v7;
    const bool v4 = tag == "TL4";
    if (v6 || v5 || v4 || tag == "TL3")
    {
        cash = 50000;   // new-player fallback; a readable header overwrites it below
        int gearCount = 0;
        if (v7)
        {
            int interruptedValue = 0;
            ReadSaveInt(file, cash, headerDamaged);
            ReadSaveInt(file, equippedWeapon, headerDamaged);
            ReadSaveInt(file, equippedArmor, headerDamaged);
            ReadSaveInt(file, equippedPack, headerDamaged);
            ReadSaveInt(file, equippedHelmet, headerDamaged);
            ReadSaveInt(file, equippedWeapon2, headerDamaged);
            ReadSaveInt(file, equippedHeadset, headerDamaged);
            ReadSaveInt(file, reputation, headerDamaged);
            ReadSaveInt(file, presetWeapon, headerDamaged);
            ReadSaveInt(file, presetArmor, headerDamaged);
            ReadSaveInt(file, presetPack, headerDamaged);
            ReadSaveInt(file, presetHelmet, headerDamaged);
            ReadSaveInt(file, interruptedValue, headerDamaged);
            interrupted = interruptedValue != 0;
            ReadSaveInt(file, manualFlag, headerDamaged);
            ReadSaveInt(file, gearCount, headerDamaged);
        }
        else if (v6)
        {
            int interruptedValue = 0;
            ReadSaveInt(file, cash, headerDamaged);
            ReadSaveInt(file, equippedWeapon, headerDamaged);
            ReadSaveInt(file, equippedArmor, headerDamaged);
            ReadSaveInt(file, equippedPack, headerDamaged);
            ReadSaveInt(file, equippedHelmet, headerDamaged);
            ReadSaveInt(file, equippedWeapon2, headerDamaged);
            ReadSaveInt(file, presetWeapon, headerDamaged);
            ReadSaveInt(file, presetArmor, headerDamaged);
            ReadSaveInt(file, presetPack, headerDamaged);
            ReadSaveInt(file, presetHelmet, headerDamaged);
            ReadSaveInt(file, interruptedValue, headerDamaged);
            interrupted = interruptedValue != 0;
            ReadSaveInt(file, gearCount, headerDamaged);
        }
        else if (v5)
        {
            int interruptedValue = 0;
            ReadSaveInt(file, cash, headerDamaged);
            ReadSaveInt(file, equippedWeapon, headerDamaged);
            ReadSaveInt(file, equippedArmor, headerDamaged);
            ReadSaveInt(file, equippedPack, headerDamaged);
            ReadSaveInt(file, equippedHelmet, headerDamaged);
            ReadSaveInt(file, presetWeapon, headerDamaged);
            ReadSaveInt(file, presetArmor, headerDamaged);
            ReadSaveInt(file, presetPack, headerDamaged);
            ReadSaveInt(file, presetHelmet, headerDamaged);
            ReadSaveInt(file, interruptedValue, headerDamaged);
            interrupted = interruptedValue != 0;
            ReadSaveInt(file, gearCount, headerDamaged);
        }
        else
        {
            int interruptedValue = 0;
            ReadSaveInt(file, cash, headerDamaged);
            ReadSaveInt(file, equippedWeapon, headerDamaged);
            ReadSaveInt(file, equippedArmor, headerDamaged);
            ReadSaveInt(file, equippedPack, headerDamaged);
            ReadSaveInt(file, presetWeapon, headerDamaged);
            ReadSaveInt(file, presetArmor, headerDamaged);
            ReadSaveInt(file, presetPack, headerDamaged);
            ReadSaveInt(file, interruptedValue, headerDamaged);
            interrupted = interruptedValue != 0;
            ReadSaveInt(file, gearCount, headerDamaged);
        }
        gearCount = std::clamp(gearCount, 0, 256);
        for (int i = 0; i < gearCount; ++i)
        {
            Gear piece{};
            if (!(file >> piece.Id >> piece.Kind >> piece.Wear >> piece.Parts)) break;
            if (v5)
            {
                int insured = 0;
                if (!(file >> piece.Ceiling >> insured)) piece.Ceiling = 1.f;
                piece.Insured = insured != 0;
            }
            else if (v4)
            {
                if (!(file >> piece.Ceiling)) piece.Ceiling = 1.f;
            }
            else
            {
                // 0.12 gear kinds: armour 3/4/5 -> tiers 1/3/5 (kinds 3/5/7), packs 6/7/8 -> 9/10/11.
                static const int remap[9] = {0, 1, 2, 3, 5, 7, 9, 10, 11};
                piece.Kind = remap[std::clamp(piece.Kind, 0, 8)];
                piece.Ceiling = 1.f;
            }
            piece.Kind = std::clamp(piece.Kind, 0, 14);
            piece.Wear = std::clamp(piece.Wear, 0.f, piece.Ceiling);
            piece.Ceiling = std::clamp(piece.Ceiling, .5f, 1.f);
            nextId = std::max(nextId, piece.Id);
            gear.push_back(piece);
        }
    }
    else if (tag == "TL2")
    {
        // Version 2 stored a free loadout; migrate it into owned gear so old saves keep working.
        int weapon = 0, armor = 1, pack = 0, bits = 0;
        float condition = .86f;
        if (file >> cash >> weapon >> armor >> pack >> bits >> condition)
        {
            weapon = std::clamp(weapon, 0, 2);
            armor = std::clamp(armor, 0, 2);
            pack = std::clamp(pack, 0, 2);
            bits &= 15;
            gear.push_back({++nextId, weapon, std::clamp(condition, 0.f, 1.f), 1.f, static_cast<unsigned>(bits)});
            gear.push_back({++nextId, 3 + armor * 2, 1.f, 1.f, 0u});
            gear.push_back({++nextId, 9 + pack, 1.f, 1.f, 0u});
            equippedWeapon = gear[0].Id;
            equippedArmor = gear[1].Id;
            equippedPack = gear[2].Id;
            presetWeapon = equippedWeapon;
            presetArmor = equippedArmor;
            presetPack = equippedPack;
            presetHelmet = equippedHelmet;
        }
        else
        {
            cash = 50000;
            GrantStarterGear();
        }
    }
    else
    {
        try { cash = std::stoi(tag); }
        catch (...)
        {
            // Unreadable header: keep the only copy before a later Save replaces it.
            if (!savePath.empty()) std::rename(savePath.c_str(), (savePath + ".bad").c_str());
            cash = 50000;
            GrantStarterGear();
            return;
        }
        GrantStarterGear();
    }
    cash = std::clamp(cash, 0, 10000000);
    if (v7 || v5 || v4 || tag == "TL3")
    {
        int itemCount = 0, type = 0, count = 0;
        uint32_t id = 0;
        if (file >> itemCount)
        {
            std::vector<tl::Placement> placed;
            for (int i = 0; i < itemCount && static_cast<int>(locker.size()) < LockerMax; ++i)
            {
                if (!(file >> id >> type >> count)) break;
                int px = -1, py = -1, prot = 0;
                if (v7 && manualFlag && !(file >> px >> py >> prot)) break;
                if (type < 0 || type >= static_cast<int>(tl::Kind::Count) || count <= 0 || count > 1000) continue;
                nextId = std::max(nextId, id);
                const tl::Item item{id ? id : ++nextId, static_cast<tl::Kind>(type), count};
                if (!LockerFits(locker, item)) continue;
                locker.push_back(item);
                if (px >= 0) placed.push_back({item, px, py, prot != 0});
            }
            bool allPlaced = !placed.empty() && placed.size() == locker.size();
            if (v7 && manualFlag && allPlaced)
            {
                tl::Grid manual(LockerCols, LockerRows);
                bool ok = true;
                for (const auto& entry : placed)
                    if (!manual.Insert(entry.Value, entry.X, entry.Y, entry.Rotated)) { ok = false; break; }
                if (ok) { lockerSlots = manual; stashManual = true; }
            }
        }
        SyncLoadoutFromGear();
        carry.Pack = tl::Grid(Packs[packChoice].width, Packs[packChoice].height);
        int reservedCount = 0;
        // A raid that never reached a result means its carried kit is gone; only the stash returns.
        if (file >> reservedCount && !interrupted)
        {
            for (int i = 0; i < reservedCount; ++i)
            {
                if (!(file >> id >> type >> count)) break;
                if (type < 0 || type >= static_cast<int>(tl::Kind::Count) || count <= 0 || count > 1000) continue;
                nextId = std::max(nextId, id);
                const tl::Item item{id ? id : ++nextId, static_cast<tl::Kind>(type), count};
                if (!carry.Pack.AutoPlace(item) && !carry.Rig.AutoPlace(item)) carry.Pouch.AutoPlace(item);
            }
        }
    }
    else
    {
        int type = 0, count = 0;
        while (file >> type >> count && static_cast<int>(locker.size()) < LockerMax)
            if (type >= 0 && type < static_cast<int>(tl::Kind::Count) && count > 0 && count <= 1000)
            {
                const tl::Item item{++nextId, static_cast<tl::Kind>(type), count};
                if (LockerFits(locker, item)) locker.push_back(item);
            }
        SyncLoadoutFromGear();
        carry.Pack = tl::Grid(Packs[packChoice].width, Packs[packChoice].height);
    }
    if (gear.empty()) GrantStarterGear();
    else if (!HasGearKind(equippedWeapon)) GrantStarterGear(false);
    if (interrupted) notice = "上次战局中断，随身物资已丢失";
    if (headerDamaged && !savePath.empty())
        std::rename(savePath.c_str(), (savePath + ".bad").c_str());
}

bool Game::Save(const std::vector<tl::Item>& items, int credits, bool includeReserved) const
{
    if (failNextSave) { failNextSave = false; return false; }
    if (savePath.empty()) return true;
    const auto temp = savePath + ".next";
    std::ofstream file(temp);
    if (!file) return false;
    file << "TL7\n" << credits << '\n' << equippedWeapon << ' ' << equippedArmor << ' ' << equippedPack << ' '
         << equippedHelmet << ' ' << equippedWeapon2 << ' ' << equippedHeadset << ' ' << reputation << ' '
         << presetWeapon << ' ' << presetArmor << ' ' << presetPack << ' ' << presetHelmet << ' '
         << (raidActive ? 1 : 0) << ' ' << (stashManual ? 1 : 0) << '\n';
    file << gear.size() << '\n';
    for (const auto& piece : gear)
        file << piece.Id << ' ' << piece.Kind << ' ' << piece.Wear << ' ' << piece.Parts << ' '
             << piece.Ceiling << ' ' << (piece.Insured ? 1 : 0) << '\n';
    file << items.size() << '\n';
    if (stashManual)
    {
        RefreshStashSlots();
    }
    if (stashManual)
    {
        // Persist the player's own arrangement; anything without a slot is written as "auto".
        for (const auto& item : items)
        {
            int px = -1, py = -1, prot = 0;
            if (const auto* entry = lockerSlots.Find(item.Id)) { px = entry->X; py = entry->Y; prot = entry->Rotated ? 1 : 0; }
            file << item.Id << ' ' << static_cast<int>(item.Type) << ' ' << item.Count << ' '
                 << px << ' ' << py << ' ' << prot << '\n';
        }
    }
    else
        for (const auto& item : items) file << item.Id << ' ' << static_cast<int>(item.Type) << ' ' << item.Count << '\n';
    int reserved = 0;
    if (includeReserved)
        for (const auto* grid : {&carry.Rig, &carry.Pack, &carry.Pouch}) reserved += static_cast<int>(grid->Items().size());
    file << reserved << '\n';
    if (includeReserved)
        for (const auto* grid : {&carry.Rig, &carry.Pack, &carry.Pouch})
            for (const auto& entry : grid->Items())
                file << entry.Value.Id << ' ' << static_cast<int>(entry.Value.Type) << ' ' << entry.Value.Count << '\n';
    file.close();
    return file.good() && std::rename(temp.c_str(), savePath.c_str()) == 0;
}

void Game::RefreshStashSlots() const
{
    if (!stashManual) return;
    // Keep the manual arrangement in sync with the stash: drop vanished ids, add new ones.
    for (const auto& entry : lockerSlots.Items())
        if (std::find_if(locker.begin(), locker.end(), [&](const tl::Item& item) { return item.Id == entry.Value.Id; })
            == locker.end())
        {
            lockerSlots.Remove(entry.Value.Id);
            break;
        }
    for (const auto& item : locker)
        if (!lockerSlots.Find(item.Id) && !lockerSlots.AutoPlace(item))
        {
            stashManual = false;      // cannot keep the custom layout; fall back to auto packing
            return;
        }
}

void Game::RefreshQuickBelt()
{
    // Looted medicine has to become usable at once: fill empty slots and drop spent ones.
    bool used[6] = {false, false, false, false, false, false};
    const tl::Kind order[6] = {tl::Kind::Bandage, tl::Kind::Splint, tl::Kind::Painkiller,
        tl::Kind::Surgery, tl::Kind::Adrenaline, tl::Kind::Ifak};
    for (int slot = 0; slot < 4; ++slot)
    {
        const int kind = quickMed[slot];
        if (kind < 0 || carry.Count(static_cast<tl::Kind>(kind)) <= 0) quickMed[slot] = -1;
        else for (int i = 0; i < 6; ++i) if (static_cast<int>(order[i]) == kind) used[i] = true;
    }
    for (int i = 0; i < 6; ++i)
    {
        if (used[i] || carry.Count(order[i]) <= 0) continue;
        for (int slot = 0; slot < 4; ++slot)
            if (quickMed[slot] < 0) { quickMed[slot] = static_cast<int>(order[i]); used[i] = true; break; }
    }
}

int Game::ReputationLevel() const
{
    return std::clamp(1 + reputation / 2, 1, 5);
}

int Game::HearingRange() const
{
    // Bare ears hear very little; the pickup headset widens the noise radar.
    const Gear* piece = FindGear(equippedHeadset);
    if (!piece || piece->Kind != 14) return 14.f;
    return 34.f;
}

Gear* Game::FindGear(int id)
{
    if (id == 0) return nullptr;
    for (auto& piece : gear)
        if (piece.Id == static_cast<uint32_t>(id)) return &piece;
    return nullptr;
}

const Gear* Game::FindGear(int id) const
{
    if (id == 0) return nullptr;
    for (const auto& piece : gear)
        if (piece.Id == static_cast<uint32_t>(id)) return &piece;
    return nullptr;
}

bool Game::HasGearKind(int kind) const
{
    for (const auto& piece : gear)
        if (piece.Kind == kind) return true;
    return false;
}

void Game::GrantStarterGear(bool full)
{
    if (full && gear.empty())
    {
        gear.push_back({++nextId, 0, 1.f, 1.f, 0u});
        gear.push_back({++nextId, 5, 1.f, 1.f, 0u});
        gear.push_back({++nextId, 9, 1.f, 1.f, 0u});
        equippedWeapon = gear[0].Id;
        equippedArmor = gear[1].Id;
        equippedPack = gear[2].Id;
        presetWeapon = equippedWeapon;
        presetArmor = equippedArmor;
        presetPack = equippedPack;
        return;
    }
    // Never leave the player without a weapon: hand out a worn emergency rifle (cannot be sold for profit).
    if (!HasGearKind(0) && !HasGearKind(1) && !HasGearKind(2))
    {
        gear.push_back({++nextId, 0, .5f, 1.f, 0u});
        equippedWeapon = gear.back().Id;
        notice = "配发应急步枪";
        noticeTime = 4.5f;
    }
}

bool Game::Deployable() const
{
    const Gear* weapon = FindGear(equippedWeapon);
    return weapon && weapon->Kind >= 0 && weapon->Kind < 3;
}

void Game::SyncLoadoutFromGear()
{
    if (const Gear* weapon = FindGear(ActiveWeaponId()); weapon && weapon->Kind >= 0 && weapon->Kind < 3)
    {
        weaponChoice = weapon->Kind;
        weaponCondition = std::clamp(weapon->Wear, 0.f, 1.f);
        parts = {};
        parts.Optic = (weapon->Parts & 1) != 0;
        parts.Suppressor = (weapon->Parts & 2) != 0;
        parts.Grip = (weapon->Parts & 4) != 0;
        parts.Extended = (weapon->Parts & 8) != 0;
        parts.StandardCapacity = Weapons[weaponChoice].magazine;
        parts.ExtendedCapacity = Weapons[weaponChoice].extended;
    }
    if (const Gear* armor = FindGear(equippedArmor); armor && armor->Kind >= 3 && armor->Kind <= 8)
    {
        armorChoice = armor->Kind - 3;
        armorWear = std::clamp(armor->Wear, 0.f, 1.f);
    }
    else
    {
        armorChoice = 0;
        armorWear = 0.f;
    }
    if (const Gear* helmet = FindGear(equippedHelmet); helmet && helmet->Kind >= 12 && helmet->Kind <= 13)
    {
        helmetTier = helmet->Kind == 12 ? 2 : 4;        // light helmet T2, heavy helmet T4
        helmetWear = std::clamp(helmet->Wear, 0.f, helmet->Ceiling);
    }
    else
    {
        helmetTier = 0;
        helmetWear = 0.f;
    }
    if (const Gear* pack = FindGear(equippedPack); pack && pack->Kind >= 9 && pack->Kind <= 11)
        packChoice = pack->Kind - 9;
    else
        packChoice = 1;   // no backpack owned: fall back to the compact grid without a gear instance
}

void Game::SyncGearWearFromRaid()
{
    if (activeWeaponSlot == 0)
    {
        if (Gear* piece = FindGear(equippedWeapon))
            if (piece->Kind >= 0 && piece->Kind < 3) piece->Wear = std::clamp(weapon.Condition, 0.f, 1.f);
        if (Gear* piece = FindGear(equippedWeapon2))
            if (piece->Kind >= 0 && piece->Kind < 3) piece->Wear = std::clamp(weaponCond[1], 0.f, 1.f);
    }
    else
    {
        if (Gear* piece = FindGear(equippedWeapon2))
            if (piece->Kind >= 0 && piece->Kind < 3) piece->Wear = std::clamp(weapon.Condition, 0.f, 1.f);
        if (Gear* piece = FindGear(equippedWeapon))
            if (piece->Kind >= 0 && piece->Kind < 3) piece->Wear = std::clamp(weaponCond[0], 0.f, 1.f);
    }
    if (Gear* piece = FindGear(equippedArmor))
        if (piece->Kind >= 3 && piece->Kind <= 8)
        {
            piece->Wear = std::clamp(armorWear, 0.f, piece->Ceiling);
            armorWear = piece->Wear;
        }
    weaponCondition = std::clamp(weapon.Condition, 0.f, 1.f);
}

void Game::DestroyGear(int id)
{
    if (id == 0) return;
    gear.erase(std::remove_if(gear.begin(), gear.end(),
        [id](const Gear& piece) { return piece.Id == static_cast<uint32_t>(id); }), gear.end());
}

void Game::DestroyEquippedGear()
{
    DestroyGear(equippedWeapon);
    DestroyGear(equippedWeapon2);
    DestroyGear(equippedArmor);
    DestroyGear(equippedPack);
    DestroyGear(equippedHelmet);
    equippedWeapon = equippedWeapon2 = equippedArmor = equippedPack = equippedHelmet = 0;
    presetWeapon = presetArmor = presetPack = presetHelmet = 0;
}

int Game::StashCount(tl::Kind kind) const
{
    int total = carry.Count(kind);
    for (const auto& item : locker)
        if (item.Type == kind) total += item.Count;
    return total;
}

bool Game::StashHas(tl::Kind kind, int count) const { return StashCount(kind) >= count; }

bool Game::ConsumeStash(tl::Kind kind, int count)
{
    if (StashCount(kind) < count) return false;
    if (carry.Count(kind) >= count) { carry.Consume(kind, count); return true; }
    int remaining = count - carry.Consume(kind, count);
    for (auto it = locker.begin(); it != locker.end() && remaining > 0;)
    {
        if (it->Type != kind) { ++it; continue; }
        const int take = std::min(remaining, it->Count);
        it->Count -= take;
        remaining -= take;
        if (it->Count <= 0) it = locker.erase(it); else ++it;
    }
    return remaining == 0;
}

void Game::BankInto(std::vector<tl::Item>& next, const tl::Item& item, int& soldItems, int& soldValue) const
{
    auto found = std::find_if(next.begin(), next.end(), [&](const tl::Item& entry)
        { return entry.Type == item.Type && entry.Count + item.Count < 1000; });
    if (found != next.end()) found->Count += item.Count;
    else if (LockerFits(next, item)) next.push_back(item);
    else
    {
        soldItems += item.Count;
        soldValue += tl::Spec(item.Type).Price * item.Count * 7 / 10;
    }
}

Game::ArmorHit Game::ResolveArmor(float amount, float penetration, int tier, float wear)
{
    ArmorHit out;
    tier = std::clamp(tier, 1, 6);
    wear = std::clamp(wear, 0.f, 1.f);
    if (wear <= 0.f) { out.Damage = amount; out.Penetrated = true; return out; }
    const float threshold = tier * 10.f;
    const bool guaranteed = penetration >= threshold + 8.f;
    const bool blocked = penetration < threshold - 8.f;
    bool penetrated = guaranteed;
    if (!guaranteed && !blocked)
        penetrated = Random() < (penetration - (threshold - 8.f)) / 16.f;
    const float durabilityFactor = .35f + .65f * wear;
    if (penetrated)
    {
        const float reduction = std::clamp((threshold - penetration) / 40.f, 0.f, .40f) * durabilityFactor;
        out.Damage = amount * (1.f - reduction);
        out.DurabilityLoss = amount * .55f;
    }
    else
    {
        // A blocked round can glance off the plate: no damage at all, and less wear.
        const float glance = std::min(.35f, .08f + .05f * (tier - 1));
        if (Random() < glance)
        {
            out.Damage = 0.f;
            out.DurabilityLoss = amount * .35f;
            out.Ricochet = true;
        }
        else
        {
            out.Damage = amount * .15f;
            out.DurabilityLoss = amount * .85f;
        }
    }
    out.Penetrated = penetrated;
    return out;
}

void Game::BankPouch()
{
    std::vector<tl::Item> next = locker;
    int soldItems = 0, soldValue = 0;
    for (const auto& entry : carry.Pouch.Items())
        if (!entry.Value.Loaned) BankInto(next, entry.Value, soldItems, soldValue);
    const int credits = cash + soldValue;
    carry.Pouch = tl::Grid(2, 2);
    if (!Save(next, credits)) { Say("安全箱保存失败"); return; }
    locker = std::move(next);
    cash = credits;
}

void Game::Say(const char* text) { notice = text; noticeTime = 2.9f; }
void Game::Play(int id, float gain) { audioId = id; lastSoundGain = gain; ++audioSerial; }

void Game::Loot(Cache& box, tl::Kind kind, int count, bool loaned)
{
    box.content.AutoPlace({++nextId, kind, count, loaned});
}

void Game::Start(int seedOverride)
{
    if (!HasGearKind(equippedWeapon)) GrantStarterGear(false);
    SyncLoadoutFromGear();
    if (!Deployable()) { Say("请先到市场购买武器"); return; }
    if (carry.Pack.Width() != Packs[packChoice].width || carry.Pack.Height() != Packs[packChoice].height)
    {
        // Pack changed or was lost: rebuild the grid, keeping the reserved items that still fit.
        tl::Grid replacement(Packs[packChoice].width, Packs[packChoice].height);
        for (const auto& entry : carry.Pack.Items())
            if (!replacement.Insert(entry.Value, entry.X, entry.Y, entry.Rotated) && !replacement.AutoPlace(entry.Value))
                Say("背包容量不足，部分预留物资未带入");
        carry.Pack = std::move(replacement);
    }
    const auto& profile = Maps[station.map];
    // Host regressions pin the raid seed so AI timing and loot rolls are repeatable.
    const char* testSeed = std::getenv("TIDELEDGER_TEST_SEED");
    seed = seedOverride ? seedOverride
        : testSeed ? std::atoi(testSeed)
        : static_cast<int>(std::chrono::steady_clock::now().time_since_epoch().count() % 890000 + 100000);
    rng.seed(static_cast<uint32_t>(seed));
    health = {};
    auto equipped = std::vector<tl::Item>{};
    for (const auto& item : locker)
    {
        int reserved = 0;
        if (const auto* place = carry.Pack.Find(item.Id)) reserved = place->Value.Count;
        else if (const auto* place = carry.Rig.Find(item.Id)) reserved = place->Value.Count;
        else if (const auto* place = carry.Pouch.Find(item.Id)) reserved = place->Value.Count;
        if (reserved <= 0) equipped.push_back(item);
        else if (reserved < item.Count)
        {
            // The player later bought more of the same stack: keep the surplus in the stash.
            tl::Item surplus = item;
            surplus.Id = ++nextId;
            surplus.Count = item.Count - reserved;
            equipped.push_back(surplus);
        }
    }
    raidActive = true;
    if (equipped.size() != locker.size() && !Save(equipped, cash)) { raidActive = false; Say("无法保存仓库"); return; }
    locker = std::move(equipped);
    const bool hasKit = !carry.Rig.Items().empty() || !carry.Pack.Items().empty() || !carry.Pouch.Items().empty();
    if (!hasKit)
    {
        carry.Rig.AutoPlace({++nextId, static_cast<tl::Kind>(ammoChoice), 57, true});
        for (int i = 3; i <= 7; ++i)
        {
            const tl::Item item{++nextId, static_cast<tl::Kind>(i), i == 3 ? 3 : 1, true};
            if (!carry.Rig.AutoPlace(item)) carry.Stow(item);
        }
    }
    else if (carry.Count(tl::Kind::Fmj) + carry.Count(tl::Kind::Ap) + carry.Count(tl::Kind::Hp) == 0)
        carry.Rig.AutoPlace({++nextId, static_cast<tl::Kind>(ammoChoice), 57, true});
    raid = {};
    raid.Limit = profile.duration;
    raid.WestOpen = Random() < .5f;
    weapon = {};
    weapon.Parts = parts;
    {
        const tl::Kind wanted = static_cast<tl::Kind>(ammoChoice);
        const bool hasKitAmmo = carry.Count(tl::Kind::Fmj) + carry.Count(tl::Kind::Ap) + carry.Count(tl::Kind::Hp) > 0;
        tl::Kind loaded = wanted;
        if (hasKitAmmo && carry.Count(wanted) == 0)
        {
            for (const tl::Kind owned : {tl::Kind::Fmj, tl::Kind::Ap, tl::Kind::Hp})
                if (carry.Count(owned) > 0) { loaded = owned; break; }
            Say("未携带所选弹种，改装现有弹药");
        }
        weapon.Loaded = loaded;
        weapon.Selected = loaded;
    }
    weapon.Rounds = weapon.LoanedRounds = parts.Capacity();
    weapon.Condition = weaponCondition;
    weapon.Automatic = Weapons[weaponChoice].automatic;
    for (int& b : bought) b = 0;
    for (int& b : gearBought) b = 0;
    {
        int slot = 0;
        for (const tl::Kind candidate : {tl::Kind::Bandage, tl::Kind::Splint, tl::Kind::Painkiller,
                 tl::Kind::Surgery, tl::Kind::Adrenaline, tl::Kind::Ifak})
            if (slot < 4 && carry.Count(candidate) > 0) quickMed[slot++] = static_cast<int>(candidate);
    }
    activeWeaponSlot = 0;
    weaponRounds[0] = weapon.Rounds;
    weaponLoaded[0] = weapon.Loaded;
    weaponCond[0] = weapon.Condition;
    weaponRounds[1] = -1;
    weaponCond[1] = 1.f;
    weaponLoaned[0] = weapon.LoanedRounds;
    weaponLoaned[1] = 0;
    weaponLoaded[0] = weapon.Loaded;
    weaponLoaded[1] = weapon.Loaded;
    if (const Gear* second = FindGear(equippedWeapon2); second && second->Kind >= 0 && second->Kind < 3)
    {
        const int cap = (second->Parts & 8) ? Weapons[second->Kind].extended : Weapons[second->Kind].magazine;
        weaponRounds[1] = cap;
        weaponLoaned[1] = cap;          // the free magazine, same rule as the primary
        weaponCond[1] = std::clamp(second->Wear, 0.f, 1.f);
    }
    position = profile.spawn;
    position.z = station.Floor(position);
    yaw = profile.yaw;
    pitch = 0;
    phase = 1;
    bag = 0;
    openCache = searchCache = -1;
    fieldOperating = -1;
    fieldFlags = 0;
    fieldProgress = 0;
    station.OpenShutter(false);
    stamina = 1;
    treating = medTime = searching = clock = kick = recoilVelocity = lateralKick = sight = 0;
    flash = hurt = confirmed = burn = waveAt = 0;
    trigger = crouch = sprintEnabled = aimed = reinforcements = dryNotified = false;
    moveVelocity = {};
    verticalVelocity = landShake = 0;
    kills = searched = 0;
    hurtTimer = hurtAngle = 0;
    hitSerial = 0; lastHitDamage = 0; lastHitKilled = false;
    hurtSerial = 0; lastHurtDamage = 0; damageTaken = 0;
    deathKiller = 0; deathPart = 1; deathDistance = deathDamage = 0;
    caches.clear();
    enemies.clear();
    bullets.clear();

    int label = 0;
    for (const auto& def : profile.supply)
    {
        Cache box;
        box.at = def.at * .01f;
        box.at.z += station.Floor(box.at);
        box.label = label++;
        Loot(box, def.supply, def.supply <= tl::Kind::Hp ? 18 : 1);
        int roll = static_cast<int>(Random(3.f, 14.f));
        if (Random() < .24f) roll = 15 + static_cast<int>(Random(0.f, 2.99f));
        Loot(box, static_cast<tl::Kind>(roll));
        if (Random() < .64f) Loot(box, static_cast<tl::Kind>(static_cast<int>(Random(0.f, 3.f))), 16 + (label % 8));
        if (Random() < .18f) Loot(box, tl::Kind::Ifak);
        if (Random() < .16f)
            Loot(box, Random() < .5f ? tl::Kind::LootArmor
                 : (Random() < .5f ? tl::Kind::LootHelmetLight : tl::Kind::LootHelmetHeavy));
        caches.push_back(std::move(box));
    }
    constexpr tl::Kind bonus[] = {tl::Kind::Bandage,tl::Kind::Logbook,tl::Kind::SignalCell,
        tl::Kind::ToolCrate,tl::Kind::Relay};
    for (size_t i=0; i<station.district.caches.size(); ++i)
    {
        Cache box;
        box.at = station.district.caches[i];
        box.label = 24 + static_cast<int>(i);
        box.powered = i == station.district.caches.size()-1;
        Loot(box,bonus[i],1);
        Loot(box,box.powered ? tl::Kind::Ifak : tl::Kind::Fmj,box.powered ? 1 : 20);
        if (box.powered) Loot(box,tl::Kind::Capacitor,1);
        caches.push_back(std::move(box));
    }

    for (int i = 0; i < 5 + difficulty; ++i)
    {
        Enemy agent{};
        agent.at = profile.enemies[i];
        agent.at.z = station.Floor(agent.at);
        agent.origin = agent.goal = agent.at;
        agent.guard = i == 3 || i == 4 || i == 6;
        agent.objective = i == 3 || i == 4;
        agent.yaw = Random(-Pi, Pi);
        agent.armorTier = agent.guard ? 3 : 1;
        agent.armorWear = agent.guard ? 1.f : .85f;
        enemies.push_back(agent);
    }
    for (Vec at : station.district.patrol)
    {
        Enemy scout{};
        scout.at = scout.origin = scout.goal = at;
        scout.yaw = Random(-Pi,Pi);
        scout.armorTier = 2;
        enemies.push_back(scout);
    }
    Say(profile.opening[raid.WestOpen ? 0 : 1]);
}

void Game::Finish(int result)
{
    if (phase != 1) return;
    fieldOperating = -1;
    fieldProgress = 0;
    weaponCondition = weapon.Condition;
    recovered = value = 0;
    std::vector<tl::Item> next = locker;
    int soldItems = 0, soldValue = 0;
    if (result == 2)
    {
        for (const auto* grid : {&carry.Rig, &carry.Pack, &carry.Pouch})
            for (const auto& entry : grid->Items())
                if (!entry.Value.Loaned)
                {
                    BankInto(next, entry.Value, soldItems, soldValue);
                    recovered += entry.Value.Count;
                    value += tl::Spec(entry.Value.Type).Price * entry.Value.Count;
                }
        if (weapon.Rounds > weapon.LoanedRounds)
        {
            const tl::Item packet{++nextId, weapon.Loaded, weapon.Rounds - weapon.LoanedRounds};
            BankInto(next, packet, soldItems, soldValue);
        }
        if (const Gear* second = FindGear(equippedWeapon2); second && activeWeaponSlot != 1)
        {
            const int paid = std::max(0, weaponRounds[1] - weaponLoaned[1]);
            if (paid > 0) BankInto(next, {++nextId, weaponLoaded[1], paid}, soldItems, soldValue);
        }
    }
    else
    {
        // The safe container and the keychain keep their contents on every failed raid.
        for (const auto& entry : carry.Pouch.Items())
            if (!entry.Value.Loaned) BankInto(next, entry.Value, soldItems, soldValue);
        for (const auto* grid : {&carry.Rig, &carry.Pack, &carry.Pouch})
            for (const auto& entry : grid->Items())
                if (entry.Value.Type == tl::Kind::Key && !entry.Value.Loaned)
                    BankInto(next, entry.Value, soldItems, soldValue);
    }
    if (result == 3)
    {
        Cache drop;
        drop.at = position + Vec{0,0,.20f};
        drop.label = 22;
        drop.bag = drop.searched = true;
        drop.content = tl::Grid(12, 9);
        for (const auto* grid : {&carry.Rig, &carry.Pack, &carry.Pouch})
            for (const auto& entry : grid->Items()) drop.content.AutoPlace(entry.Value);
        Loot(drop, WeaponLootKinds[std::clamp(weaponChoice, 0, 2)]);
        for (int slot = 0; slot < 4; ++slot)
            if ((parts.Optic && slot == 0) || (parts.Suppressor && slot == 1) ||
                (parts.Grip && slot == 2) || (parts.Extended && slot == 3))
                Loot(drop, AttachmentKinds[slot]);
        if (weapon.Rounds > 0) Loot(drop, weapon.Loaded, weapon.Rounds);
        if (const Gear* second = FindGear(equippedWeapon2); second && second->Kind >= 0 && second->Kind < 3)
        {
            Loot(drop, WeaponLootKinds[std::clamp(second->Kind, 0, 2)]);
            for (int slot = 0; slot < 4; ++slot)
                if (second->Parts & (1u << slot)) Loot(drop, AttachmentKinds[slot]);
            const int rounds = activeWeaponSlot == 1 ? weapon.Rounds : std::max(0, weaponRounds[1]);
            if (rounds > 0) Loot(drop, weaponLoaded[activeWeaponSlot == 1 ? 1 : 1], rounds);
        }
        caches.push_back(std::move(drop));
    }
    const auto gearBackup = gear;
    const float conditionBackup = weaponCondition, armorBackup = armorWear;
    SyncGearWearFromRaid();
    // Only a death destroys the carried loadout; timeouts and abandons keep it.
    if (result == 3)
    {
        // Paid insurance: 65% chance each insured item comes back (worn, uninsured).
        int returned = 0;
        for (const int id : {equippedWeapon, equippedWeapon2, equippedArmor, equippedPack, equippedHelmet})
        {
            const Gear* piece = FindGear(id);
            if (!piece || !piece->Insured) continue;
            if (Random() >= .65f) continue;
            Gear back = *piece;
            back.Id = ++nextId;
            back.Insured = false;
            back.Wear = std::clamp(back.Wear * .6f, .05f, back.Ceiling);
            gear.push_back(back);
            ++returned;
        }
        if (returned) { char text[96]; std::snprintf(text, sizeof(text), "保险回保 %d 件装备", returned); Say(text); }
        DestroyEquippedGear();
    }
    const int credits = cash + soldValue;
    // Persist before clearing anything: a failed extraction must keep the carried loot for a retry.
    if (!Save(next, credits, false))
    {
        if (result == 2)
        {
            gear = gearBackup;
            weaponCondition = conditionBackup;
            armorWear = armorBackup;
            raid.Hold = 0;
            Say("撤离保存失败，请留在区域重试");
            return;
        }
    }
    locker = std::move(next);
    cash = credits;
    carry = {};
    carry.Pack = tl::Grid(Packs[packChoice].width, Packs[packChoice].height);
    trigger = aimed = sprintEnabled = false;
    bag = 0;
    raidActive = false;
    phase = result;
    if (result == 2)
    {
        ++reputation;   // every successful extraction builds trader standing
        Play(11, .86f);
        if (soldItems)
        {
            char text[96];
            std::snprintf(text, sizeof(text), "仓库已满，%d 件物资按 70%% 折算 %d CR", soldItems, soldValue);
            Say(text);
        }
    }
}

int Game::Nearby() const
{
    int best = -1;
    float threshold = .58f;
    for (int i = 0; i < static_cast<int>(caches.size()); ++i)
    {
        const auto at = caches[i].at + Vec{0,0,.10f};
        const auto off = at - Eye();
        if (off.Length() > 3.1f) continue;
        const float aim = off.Unit().Dot(Direction(yaw, pitch));
        int hit = -1;
        if (aim > threshold && station.Trace(Eye(), at, hit) > .998f)
        {
            best = i;
            threshold = aim;
        }
    }
    return best;
}

int Game::NearbyFieldSite() const
{
    const Vec view = Direction(yaw,pitch), eye = Eye();
    float best = .57f;
    int result = -1;
    for (int i=0; i<static_cast<int>(station.district.sites.size()); ++i)
    {
        const Vec device = station.district.sites[i] + Vec{0,0,.88f};
        const Vec delta = device-eye;
        const float aim = delta.Unit().Dot(view);
        int hit = -1;
        if (delta.Length() <= 2.75f && aim > best && station.Trace(eye,device,hit) > .998f)
        {
            best = aim;
            result = i;
        }
    }
    return result;
}

void Game::OperateFieldSite(int site)
{
    if (fieldOperating >= 0) return;
    if (fieldFlags & (1 << site)) { Say("设备已启用"); return; }
    if (site == 1 && !(fieldFlags & 1)) { Say("信标缺电，先启动供电箱"); return; }
    fieldOperating = site;
    fieldProgress = .001f;
    searchCache = -1;
    trigger = aimed = sprintEnabled = false;
    weapon.Cancel();
    Play(4,.67f);
}

Vec Game::GatePosition(int gate) const
{
    if (gate == 4) return station.district.exit;
    Vec point = Maps[station.map].gates[gate];
    point.z = station.Floor(point);
    return point;
}

tl::Grid* Game::Container(int group)
{
    if (group == 0) return &carry.Rig;
    if (group == 1) return &carry.Pack;
    if (group == 2) return &carry.Pouch;
    if (group == 3 && openCache >= 0 && openCache < static_cast<int>(caches.size()))
        return &caches[openCache].content;
    return nullptr;
}

float Game::GearMass() const
{
    return Weapons[weaponChoice].mass + Armors[armorChoice].mass + Packs[packChoice].mass + parts.Mass();
}

float Game::Movement() const
{
    return (.59f + .41f * health.Mobility()) *
        std::clamp(1.f - (carry.Mass() + GearMass() - 6.6f) * .023f, .49f, 1.f);
}

void Game::Command(int action, int a, int b, int c)
{
    if (action == CancelInput)
    {
        aimed = trigger = sprintEnabled = running = false;
        fieldOperating = -1;
        fieldProgress = 0;
        return;
    }
    if (action == Deploy)
    {
        if (phase == 0) Start();
        else if (phase != 1)
        {
            phase = bag = 0;
            position = Maps[station.map].spawn;
            position.z = station.Floor(position);
            health = {};
            yaw = Maps[station.map].yaw;
            pitch = 0;
            notice.clear();
            enemies.clear();
            caches.clear();
            bullets.clear();
        }
        return;
    }
    if (action == Repair && phase != 1)
    {
        Gear* weapon = FindGear(equippedWeapon);
        if (!weapon || weapon->Kind < 0 || weapon->Kind > 2) { Say("没有可保养的武器"); return; }
        if (weapon->Wear > .999f) { Say("武器已保养"); return; }
        const int cost = static_cast<int>((1.f - weapon->Wear) * 260.f) + 1;
        if (cash < cost) { Say("余额不足"); return; }
        const auto gearBackup = gear;
        const float kept = weapon->Wear;
        weapon->Wear = 1.f;
        weaponCondition = 1.f;
        if (!Save(locker, cash - cost))
        {
            // Keep the purchase atomic when the save cannot be written.
            gear = gearBackup;
            weaponCondition = kept;
            Say("存档失败，保养未生效");
            return;
        }
        cash -= cost;
        Say("武器已保养");
        return;
    }
    if (action == RepairArmor && phase != 1)
    {
        Gear* armor = FindGear(equippedArmor);
        if (!armor || armor->Kind < 3 || armor->Kind > 8) { Say("没有可维修的护甲"); return; }
        if (armor->Wear > .999f) { Say("护甲完好"); return; }
        const int tier = static_cast<int>(Armors[armor->Kind - 3].tier);
        if (armor->Wear >= armor->Ceiling - .001f) { Say("护甲已是最佳状态"); return; }
        const int cost = static_cast<int>((armor->Ceiling - armor->Wear) * tier * 75.f) + 1;
        if (cash < cost) { Say("余额不足"); return; }
        const auto gearBackup = gear;
        const float kept = armor->Wear;
        armor->Ceiling = std::max(.5f, armor->Ceiling - tier * .01f);
        armor->Wear = std::min(armor->Ceiling, armor->Wear + 1.f);
        armorWear = armor->Wear;
        if (!Save(locker, cash - cost))
        {
            gear = gearBackup;
            armorWear = kept;
            Say("存档失败，维修未生效");
            return;
        }
        cash -= cost;
        Say("护甲已修复");
        return;
    }
    if (action == ResetSave && phase != 1)
    {
        locker.clear();
        cash = 50000;
        carry = {};
        gear.clear();
        equippedWeapon = equippedArmor = equippedPack = 0;
        presetWeapon = presetArmor = presetPack = 0;
        GrantStarterGear();
        SyncLoadoutFromGear();
        carry.Pack = tl::Grid(Packs[packChoice].width, Packs[packChoice].height);
        Save(locker, cash);
        Say("存档已重置");
        return;
    }
    if (action == Abort && phase == 1)
    {
        Finish(5);
        return;
    }
    if (action == Bag && phase <= 1)
    {
        const bool wasOpen = bag != 0;
        bag = wasOpen ? 0 : (phase == 0 ? 3 : 1);
        openCache = searchCache = -1;
        fieldOperating = -1;
        fieldProgress = 0;
        searching = 0;
        trigger = aimed = sprintEnabled = false;
        weapon.Cancel();
        treating = medTime = 0;
        return;
    }
    if (phase == 0)
    {
        if (action == SelectMap && a >= 0 && a < static_cast<int>(std::size(Maps)) && a != station.map)
        {
            station = Station(a);
            position = Maps[a].spawn;
            position.z = station.Floor(position);
            yaw = Maps[a].yaw;
            raid.Limit = Maps[a].duration;
        }
        if (action == EquipGear)
        {
            Gear* piece = FindGear(b);
            if (!piece) { Say("装备不存在"); return; }
            if (a == 0)
            {
                if (piece->Kind < 0 || piece->Kind > 2) { Say("这不是武器"); return; }
                equippedWeapon = b;
            }
            else if (a == 1)
            {
                if (piece->Kind < 3 || piece->Kind > 8) { Say("这不是护甲"); return; }
                equippedArmor = b;
            }
            else if (a == 3)
            {
                if (piece->Kind < 12 || piece->Kind > 13) { Say("这不是头盔"); return; }
                equippedHelmet = b;
            }
            else if (a == 4)
            {
                if (piece->Kind != 14) { Say("这不是耳机"); return; }
                equippedHeadset = b;
            }
            else if (a == 2)
            {
                if (piece->Kind < 9 || piece->Kind > 11) { Say("这不是背包"); return; }
                const int nextChoice = piece->Kind - 9;
                tl::Grid replacement(Packs[nextChoice].width, Packs[nextChoice].height);
                for (const auto& entry : carry.Pack.Items())
                    if (!replacement.Insert(entry.Value, entry.X, entry.Y, entry.Rotated) && !replacement.AutoPlace(entry.Value))
                    {
                        Say("新背包放不下已预留的物资");
                        return;
                    }
                carry.Pack = std::move(replacement);
                packChoice = nextChoice;
                equippedPack = b;
            }
            else return;
            SyncLoadoutFromGear();
            if (!Save(locker, cash)) Say("存档失败");
            Say("已更换装备");
            return;
        }
        if (action == BuyGear)
        {
            if (a < 0 || a >= 15) return;
            if (static_cast<int>(gear.size()) >= snap::GearMax) { Say("装备库已满"); return; }
            if (ReputationLevel() < GearMinLevel[a])
            {
                char text[64];
                std::snprintf(text, sizeof(text), "需要联络人信誉 %d 级", GearMinLevel[a]);
                Say(text);
                return;
            }
            if (gearBought[a] >= 2) { Say("本局配给已用完"); return; }
            const int price = GearPrices[a];
            if (cash < price) { Say("余额不足"); return; }
            ++gearBought[a];
            gear.push_back({++nextId, a, 1.f, 1.f, 0u});
            if (!Save(locker, cash - price)) { gear.pop_back(); Say("存档失败"); return; }
            cash -= price;
            Say("已购入装备");
            return;
        }
        if (action == SellGear)
        {
            Gear* piece = FindGear(a);
            if (!piece) { Say("装备不存在"); return; }
            if (a == equippedWeapon || a == equippedArmor || a == equippedPack || a == equippedHelmet
                || a == equippedHeadset) { Say("先卸下该装备"); return; }
            if (piece->Parts != 0) { Say("先拆卸配件"); return; }
            const int kind = piece->Kind;
            const int price = GearPrices[std::clamp(kind, 0, 14)] * 7 / 10;
            const auto gearBackup = gear;
            DestroyGear(a);
            if (!Save(locker, cash + price)) { gear = gearBackup; Say("存档失败"); return; }
            cash += price;
            Say("已出售装备");
            return;
        }
        if (action == Attach)
        {
            Gear* weapon = FindGear(equippedWeapon);
            if (!weapon || weapon->Kind < 0 || weapon->Kind > 2) { Say("未装备武器"); return; }
            if (a < 0 || a > 3) return;
            const unsigned bit = 1u << a;
            if (weapon->Parts & bit) { Say("该槽位已安装"); return; }
            const tl::Kind kind = AttachmentKinds[a];
            if (!StashHas(kind)) { Say("没有可用配件"); return; }
            const auto gearBackup = gear;
            const auto lockerBackup = locker;
            const auto carryBackup = carry;
            if (!ConsumeStash(kind, 1)) { Say("没有可用配件"); return; }
            weapon->Parts |= bit;
            SyncLoadoutFromGear();
            if (!Save(locker, cash))
            {
                gear = gearBackup; locker = lockerBackup; carry = carryBackup;
                Say("存档失败，配件未安装");
                return;
            }
            Say("配件已安装");
            return;
        }
        if (action == Detach)
        {
            Gear* weapon = FindGear(equippedWeapon);
            if (!weapon || weapon->Kind < 0 || weapon->Kind > 2) { Say("未装备武器"); return; }
            if (a < 0 || a > 3) return;
            const unsigned bit = 1u << a;
            if (!(weapon->Parts & bit)) { Say("该槽位为空"); return; }
            const auto gearBackup = gear;
            const auto carryBackup = carry;
            const tl::Item item{++nextId, AttachmentKinds[a], 1};
            if (!carry.Pack.AutoPlace(item) && !carry.Rig.AutoPlace(item) && !carry.Pouch.AutoPlace(item))
            {
                Say("携带栏已满，无法拆卸");
                return;
            }
            weapon->Parts &= ~bit;
            SyncLoadoutFromGear();
            if (!Save(locker, cash))
            {
                gear = gearBackup; carry = carryBackup;
                Say("存档失败，配件未拆卸");
                return;
            }
            Say("配件已拆卸");
            return;
        }
        if (action == InsureAll)
    {
        if (phase != 0) return;
        int total = 0, count = 0;
        for (const int id : {equippedWeapon, equippedWeapon2, equippedArmor, equippedPack, equippedHelmet})
        {
            Gear* piece = FindGear(id);
            if (!piece || piece->Insured) continue;
            const int premium = std::max(1, GearPrices[std::clamp(piece->Kind, 0, 13)] * 8 / 100);
            total += premium;
            ++count;
        }
        if (count == 0) { Say("身上装备已全部投保"); return; }
        if (cash < total) { char text[96]; std::snprintf(text, sizeof(text), "余额不足，需 %d CR", total); Say(text); return; }
        const auto gearBackup = gear;
        for (const int id : {equippedWeapon, equippedArmor, equippedPack, equippedHelmet})
            if (Gear* piece = FindGear(id)) piece->Insured = true;
        if (!Save(locker, cash - total)) { gear = gearBackup; Say("存档失败"); return; }
        cash -= total;
        { char text[96]; std::snprintf(text, sizeof(text), "已投保 %d 件，费用 %d CR", count, total); Say(text); }
        return;
    }
    if (action == MergeStacks)
    {
        // Lobby reservations link a stash stack to a carried copy by item id. Merging must never
        // orphan either side, otherwise the player could duplicate reserved goods.
        auto reserved = [&](uint32_t id)
        {
            return carry.Rig.Find(id) || carry.Pack.Find(id) || carry.Pouch.Find(id);
        };
        auto inLocker = [&](uint32_t id)
        {
            for (const auto& item : locker) if (item.Id == id) return true;
            return false;
        };
        auto mergeInto = [&](std::vector<tl::Item>& items, bool lockerSide) -> int
        {
            int mergedStacks = 0;
            for (size_t i = 0; i < items.size(); ++i)
            {
                if (!tl::Stackable(items[i].Type)) continue;
                if (!lockerSide && inLocker(items[i].Id)) continue;      // carried copy of a stash stack
                for (size_t j = i + 1; j < items.size();)
                {
                    if (items[j].Type != items[i].Type || items[j].Id == items[i].Id) { ++j; continue; }
                    if (lockerSide ? reserved(items[j].Id) : inLocker(items[j].Id)) { ++j; continue; }
                    const int room = 1000 - items[i].Count;
                    if (room <= 0) break;
                    const int take = std::min(room, items[j].Count);
                    items[i].Count += take;
                    items[j].Count -= take;
                    ++mergedStacks;
                    if (items[j].Count <= 0) items.erase(items.begin() + j);
                    else ++j;
                }
            }
            return mergedStacks;
        };
        if (a == 4)
        {
            if (phase != 0) { Say("只能在大厅整理仓库"); return; }
            const auto backup = locker;
            const int stacks = mergeInto(locker, true);
            if (!stacks) { Say("没有可叠加的物品"); return; }
            if (!Save(locker, cash)) { locker = backup; Say("存档失败"); return; }
            { char text[64]; std::snprintf(text, sizeof(text), "已叠加 %d 组", stacks); Say(text); }
            return;
        }
        tl::Grid* grid = Container(a);
        if (!grid) return;
        std::vector<tl::Item> items;
        for (const auto& entry : grid->Items()) items.push_back(entry.Value);
        const int stacks = mergeInto(items, false);
        if (!stacks) { Say("没有可叠加的物品"); return; }
        tl::Grid rebuilt(grid->Width(), grid->Height());
        for (const auto& item : items)
            if (!rebuilt.AutoPlace(item)) { Say("叠加后放不下"); return; }
        *grid = std::move(rebuilt);
        if (phase == 0 && !Save(locker, cash)) Say("存档失败");
        { char text[64]; std::snprintf(text, sizeof(text), "已叠加 %d 组", stacks); Say(text); }
        return;
    }
    if (action == AmmoLoadout && phase == 0)
    {
        if (a >= 0 && a <= 2) ammoChoice = a;
        return;
    }
    if (action == RepairHelmet && phase != 1)
    {
        Gear* helmet = FindGear(equippedHelmet);
        if (!helmet || helmet->Kind < 12 || helmet->Kind > 13) { Say("没有可维修的头盔"); return; }
        if (helmet->Wear >= helmet->Ceiling - .001f) { Say("头盔已是最佳状态"); return; }
        const int tier = helmet->Kind == 12 ? 2 : 4;
        const int cost = static_cast<int>((helmet->Ceiling - helmet->Wear) * tier * 55.f) + 1;
        if (cash < cost) { Say("余额不足"); return; }
        const auto gearBackup = gear;
        const float kept = helmet->Wear, ceiling = helmet->Ceiling;
        helmet->Ceiling = std::max(.5f, helmet->Ceiling - tier * .01f);
        helmet->Wear = helmet->Ceiling;
        if (!Save(locker, cash - cost))
        {
            gear = gearBackup; helmet = FindGear(equippedHelmet);
            helmet->Wear = kept; helmet->Ceiling = ceiling;
            Say("存档失败");
            return;
        }
        cash -= cost;
        SyncLoadoutFromGear();
        Say("头盔已维修");
        return;
    }
    if (action == SavePreset)
        {
            presetWeapon = equippedWeapon;
            presetArmor = equippedArmor;
            presetPack = equippedPack;
            presetHelmet = equippedHelmet;
            if (!Save(locker, cash)) { Say("存档失败"); return; }
            Say("配装已保存");
            return;
        }
        if (action == LoadPreset)
        {
            const Gear* weapon = FindGear(presetWeapon);
            const Gear* pack = FindGear(presetPack);
            if (!weapon || weapon->Kind < 0 || weapon->Kind > 2 || !pack || pack->Kind < 9 || pack->Kind > 11)
            {
                Say("预设装备已遗失，请重新保存");
                return;
            }
            const Gear* armor = FindGear(presetArmor);
            const int nextChoice = pack->Kind - 9;
            tl::Grid replacement(Packs[nextChoice].width, Packs[nextChoice].height);
            for (const auto& entry : carry.Pack.Items())
                if (!replacement.Insert(entry.Value, entry.X, entry.Y, entry.Rotated) && !replacement.AutoPlace(entry.Value))
                {
                    Say("新背包放不下已预留的物资");
                    return;
                }
            carry.Pack = std::move(replacement);
            equippedWeapon = presetWeapon;
            equippedArmor = (armor && armor->Kind >= 3 && armor->Kind <= 8) ? presetArmor : 0;
            const Gear* helmet = FindGear(presetHelmet);
            equippedHelmet = (helmet && helmet->Kind >= 12 && helmet->Kind <= 13) ? presetHelmet : 0;
            equippedPack = presetPack;
            SyncLoadoutFromGear();
            if (!Save(locker, cash)) Say("存档失败");
            Say("已载入配装");
            return;
        }
        if (action == SetDifficulty) difficulty = std::clamp(a, 0, 2);
        if (action == SellMarket)
        {
            // Player market: 120% valuation, 3% listing + 5% sale fee (single-player instant simulation).
            const auto found = std::find_if(locker.begin(), locker.end(), [a](const auto& item)
                { return item.Id == static_cast<uint32_t>(a); });
            if (found == locker.end()) { Say("物品不存在"); return; }
            const bool reserved = carry.Rig.Find(a) || carry.Pack.Find(a) || carry.Pouch.Find(a);
            if (reserved) { Say("先取消出战预留"); return; }
            const int gross = tl::Spec(found->Type).Price * found->Count * 12 / 10;
            const int net = gross * 92 / 100;
            auto next = locker;
            next.erase(next.begin() + (found - locker.begin()));
            if (!Save(next, cash + net)) { Say("存档失败"); return; }
            cash += net;
            locker = std::move(next);
            Say("已挂单售出");
            return;
        }
        if (action == Shop)
        {
            const auto found = std::find_if(locker.begin(), locker.end(), [a](const auto& i)
                { return i.Id == static_cast<uint32_t>(a); });
            if (b == 2)
            {
                if (a < 0 || a >= static_cast<int>(tl::Kind::Count)) return;
                if (ReputationLevel() < ShopMinLevel[a])
                {
                    char text[64];
                    std::snprintf(text, sizeof(text), "需要联络人信誉 %d 级", ShopMinLevel[a]);
                    Say(text);
                    return;
                }
                const auto kind = static_cast<tl::Kind>(a);
                const int qty = kind <= tl::Kind::Hp ? 30 : 1;
                if (bought[a] + qty > ShopRation[a]) { Say("本局配给已用完"); return; }
                const int total = tl::Spec(kind).Price * qty;
                if (total <= 0) return;
                if (cash < total) { Say("余额不足"); return; }
                bought[a] += qty;
                auto next = locker;
                // Merge into an existing stack first so repeated purchases do not fill the locker.
                const auto stack = std::find_if(next.begin(), next.end(), [kind, qty](const tl::Item& item)
                    { return item.Type == kind && item.Count + qty <= 1000; });
                if (stack != next.end()) stack->Count += qty;
                else if (LockerFits(next, {++nextId, kind, qty})) next.push_back({nextId, kind, qty});
                else { Say("仓库已满"); return; }
                if (Save(next, cash - total))
                {
                    cash -= total;
                    locker = std::move(next);
                }
                else Say("存档失败");
            }
            else if (found != locker.end())
            {
                const bool reserved = carry.Rig.Find(a) || carry.Pack.Find(a) || carry.Pouch.Find(a);
                if (b == 1)
                {
                    if (reserved) { Say("先取消出战预留"); return; }
                    auto next = locker;
                    // Direct sale to the trader: 70% valuation minus a 5% transaction tax.
                    const int gross = tl::Spec(found->Type).Price * found->Count * 7 / 10;
                    const int total = cash + gross * 95 / 100;
                    next.erase(next.begin() + (found - locker.begin()));
                    if (Save(next, total)) { cash = total; locker = std::move(next); }
                }
                else if (reserved)
                {
                    carry.Rig.Remove(a); carry.Pack.Remove(a); carry.Pouch.Remove(a);
                    if (!Save(locker, cash)) Say("存档失败");
                }
                else if (!carry.Stow(*found)) Say("携带栏已满");
                else if (!Save(locker, cash)) Say("存档失败");
            }
        }
    }
    if (action == MoveItem && (a & 0x80))
    {
        if (phase != 0) return;
        auto found = std::find_if(locker.begin(), locker.end(), [b](const tl::Item& item)
            { return item.Id == static_cast<uint32_t>(b); });
        if (found == locker.end()) return;
        if (!stashManual) { lockerSlots = LockerLayout(locker); stashManual = true; }
        const int x = c & 255, y = (c >> 8) & 255;
        const bool rotated = (a & 64) != 0;
        tl::Item moved = *found;
        const auto* existing = lockerSlots.Find(moved.Id);
        const int fromX = existing ? existing->X : 0, fromY = existing ? existing->Y : 0;
        const bool fromRot = existing ? existing->Rotated : false;
        if (existing) lockerSlots.Remove(moved.Id);
        if (!lockerSlots.Insert(moved, x, y, rotated))
        {
            if (existing) lockerSlots.Insert(moved, fromX, fromY, fromRot);
            Say("该位置放不下");
            return;
        }
        const auto backup = locker;
        if (!Save(locker, cash)) { locker = backup; Say("存档失败"); }
        return;
    }
    if (action == MoveItem && bag)
    {
        auto* source = Container(a & 7);
        auto* target = Container((a >> 3) & 7);
        if (!source || !target) { Say("物品放不下"); return; }
        const auto* place = source->Find(static_cast<uint32_t>(b));
        if (!place) return;
        if (source != target)
        {
            // Manual stacking: only when the player drops directly onto a compatible stack.
            if (tl::Stackable(place->Value.Type))
            {
                const int merged = target->MergeStackAt(c & 255, (c >> 8) & 255, place->Value);
                if (merged > 0)
                {
                    source->Take(static_cast<uint32_t>(b), merged);
                    return;
                }
            }
            if (!source->MoveTo(*target, static_cast<uint32_t>(b), c & 255, (c >> 8) & 255, (a & 64) != 0))
                Say("物品放不下");
            return;
        }
        if (!source->MoveTo(*target, b, c & 255, (c >> 8) & 255, a & 64)) Say("物品放不下");
        return;
    }
    if (action == QuickItem && bag)
    {
        auto* source = Container(a);
        if (!source) return;
        bool moved = false;
        if (a == 3) moved = source->AutoMoveTo(carry.Pack, b) || source->AutoMoveTo(carry.Rig, b);
        else if (auto* destination = Container(3)) moved = source->AutoMoveTo(*destination, b);
        else moved = source->AutoMoveTo(carry.Pack, b) || source->AutoMoveTo(carry.Rig, b);
        if (!moved) Say("没有空位");
        return;
    }
    if (phase != 1) return;
    if (action == QuickSet)
    {
        if (a < 0 || a > 3) return;
        const bool med = (b >= 3 && b <= 7) || b == static_cast<int>(tl::Kind::Ifak);
        if (b != -1 && !med) { Say("快取栏只能放药品"); return; }
        if (b != -1 && carry.Count(static_cast<tl::Kind>(b)) <= 0 && StashCount(static_cast<tl::Kind>(b)) <= 0)
        { Say("没有这种药品"); return; }
        quickMed[a] = b;
        return;
    }
    if (action == QuickUse)
    {
        if (phase != 1 || a < 0 || a > 3) return;
        const int kind = quickMed[a];
        if (kind < 0) { Say("快取栏为空"); return; }
        if (carry.Count(static_cast<tl::Kind>(kind)) <= 0) { Say("身上没有这种药品"); return; }
        if (!health.CanTreat(static_cast<tl::Kind>(kind))) { Say("当前没有对应伤势"); return; }
        med = static_cast<tl::Kind>(kind);
        treatKind = med;
        trigger = aimed = false;
        searchCache = -1;
        weapon.Cancel();
        treating = .001f;
        medTime = tl::MedicalSeconds(med);
        Play(7, .8f);
        Say("快取使用");
        return;
    }
    if (action == Jump) { jumpQueued = true; return; }
    if (action == TakeAll)
    {
        if (bag != 2 || openCache < 0 || openCache >= static_cast<int>(caches.size())) return;
        const auto items = caches[openCache].content.Items();
        int moved = 0;
        for (const auto& entry : items)
        {
            const uint32_t id = entry.Value.Id;
            if (caches[openCache].content.Find(id) == nullptr) continue;
            bool ok = caches[openCache].content.AutoMoveTo(carry.Pack, id);
            if (!ok) ok = caches[openCache].content.AutoMoveTo(carry.Rig, id);
            if (!ok) ok = caches[openCache].content.AutoMoveTo(carry.Pouch, id);
            if (ok) ++moved;
        }
        if (moved == 0) Say("背包与胸挂没有空位");
        else
        {
            char text[64];
            std::snprintf(text, sizeof(text), "已拾取 %d 件物资", moved);
            Say(text);
        }
        Play(4, .6f);
        return;
    }
    if (action == DropItem)
    {
        tl::Grid* source = Container(a);
        if (!source) return;
        const auto* placement = source->Find(static_cast<uint32_t>(b));
        if (!placement) return;
        const tl::Item dropped = placement->Value;
        Cache drop;
        drop.at = position + Direction(yaw) * .6f + Vec{0,0,.12f};
        drop.label = 23;
        drop.bag = drop.searched = true;
        drop.content = tl::Grid(4, 4);
        if (!drop.content.AutoPlace(dropped)) return;
        if (!source->Remove(static_cast<uint32_t>(b))) return;
        caches.push_back(std::move(drop));
        Play(4, .5f);
        Say("已将物资丢在地上");
        return;
    }
    if (action == EquipWeapon)
    {
        tl::Grid* source = a >= 0 && a <= 2 ? Container(a)
            : (a == 3 && bag == 2 && openCache >= 0 && openCache < static_cast<int>(caches.size()))
                ? &caches[openCache].content : nullptr;
        if (!source) return;
        const auto* placement = source->Find(static_cast<uint32_t>(b));
        if (!placement) return;
        const int picked = WeaponKindFromLoot(placement->Value.Type);
        if (picked < 0) { Say("这不是枪械"); return; }
        if (!source->Remove(static_cast<uint32_t>(b))) return;
        // Prefer the free secondary slot so both guns can be carried and switched.
        if (FindGear(equippedWeapon2) == nullptr && FindGear(equippedWeapon) != nullptr)
        {
            Gear secondary{};
            secondary.Id = ++nextId;
            secondary.Kind = picked;
            secondary.Wear = Random(.40f, .85f);
            secondary.Ceiling = 1.f;
            secondary.Parts = 0;
            gear.push_back(secondary);
            equippedWeapon2 = secondary.Id;
            weaponRounds[1] = 0;
            weaponLoaned[1] = 0;
            weaponCond[1] = secondary.Wear;
            weaponLoaded[1] = weapon.Loaded;
            Say(picked == 0 ? "副武器：DRIFT / 9" : picked == 1 ? "副武器：KITE / 5" : "副武器：BREAKER");
            Play(8, .7f);
            return;
        }
        // Both slots are taken: replace the active slot and drop its gun where the player stands.
        const int slot = activeWeaponSlot;
        const int oldId = ActiveWeaponId();
        Cache ground;
        ground.at = position + Direction(yaw) * .6f + Vec{0,0,.12f};
        ground.label = 23;
        ground.bag = ground.searched = true;
        ground.content = tl::Grid(6, 6);
        if (Gear* old = FindGear(oldId); old && old->Kind >= 0 && old->Kind < 3)
        {
            ground.content.AutoPlace({++nextId, WeaponLootKinds[std::clamp(old->Kind, 0, 2)], 1});
            for (int s = 0; s < 4; ++s)
                if (old->Parts & (1u << s)) ground.content.AutoPlace({++nextId, AttachmentKinds[s], 1});
            if (weapon.Rounds > 0) ground.content.AutoPlace({++nextId, weapon.Loaded, weapon.Rounds});
            DestroyGear(old->Id);
        }
        caches.push_back(std::move(ground));
        Gear gun{};
        gun.Id = ++nextId;
        gun.Kind = picked;
        gun.Wear = Random(.40f, .85f);
        gun.Ceiling = 1.f;
        gun.Parts = 0;
        gear.push_back(gun);
        if (slot == 1) equippedWeapon2 = gun.Id; else equippedWeapon = gun.Id;
        activeWeaponSlot = slot;
        weaponLoaded[slot] = weapon.Loaded;
        weaponLoaned[slot] = 0;
        SyncLoadoutFromGear();
        weapon = {};
        weapon.Parts = parts;
        weapon.Rounds = weapon.LoanedRounds = 0;
        weapon.Loaded = tl::Kind::Fmj;
        weapon.Condition = std::clamp(gun.Wear, 0.f, 1.f);
        weapon.Automatic = Weapons[picked].automatic;
        weaponRounds[activeWeaponSlot] = 0;
        weaponCond[activeWeaponSlot] = weapon.Condition;
        Say(picked == 0 ? "已换装 DRIFT / 9" : picked == 1 ? "已换装 KITE / 5" : "已换装 BREAKER");
        Play(8, .7f);
        return;
    }
    if (action == SwitchWeapon)
    {
        if (phase != 1) return;
        const int target = a == 1 ? equippedWeapon2 : equippedWeapon;
        const Gear* other = FindGear(target);
        if (!other || other->Kind < 0 || other->Kind > 2) { Say("该武器槽为空"); return; }
        if ((a == 1 ? 1 : 0) == activeWeaponSlot) { Say("已在当前武器"); return; }
        dryNotified = false;
        // Stash current gun's live ammo/condition, then build the other slot from its gear.
        weaponRounds[activeWeaponSlot] = weapon.Rounds;
        weaponCond[activeWeaponSlot] = weapon.Condition;
        weaponLoaned[activeWeaponSlot] = weapon.LoanedRounds;
        activeWeaponSlot = a == 1 ? 1 : 0;
        SyncLoadoutFromGear();
        weapon = {};
        weapon.Parts = parts;
        weapon.Rounds = std::max(0, weaponRounds[activeWeaponSlot]);
        weapon.LoanedRounds = weapon.Rounds;
        weapon.Loaded = weaponLoaded[activeWeaponSlot];
        weapon.Selected = weapon.Loaded;
        weapon.LoanedRounds = std::min(weaponLoaned[activeWeaponSlot], weapon.Rounds);
        weapon.Condition = std::clamp(weaponCond[activeWeaponSlot], 0.f, 1.f);
        weapon.Automatic = Weapons[weaponChoice].automatic;
        trigger = aimed = false;
        weapon.Cancel();
        Say(a == 1 ? "已切换到副武器" : "已切换到主武器");
        Play(3, .6f);
        return;
    }
    if (action == EquipLootGear)
    {
        if (phase != 1) return;
        tl::Grid* source = a >= 0 && a <= 2 ? Container(a)
            : (a == 3 && bag == 2 && openCache >= 0 && openCache < static_cast<int>(caches.size()))
                ? &caches[openCache].content : nullptr;
        if (!source) return;
        const auto* placement = source->Find(static_cast<uint32_t>(b));
        if (!placement) return;
        const tl::Kind type = placement->Value.Type;
        if (type != tl::Kind::LootArmor && type != tl::Kind::LootPack && type != tl::Kind::LootHelmet
            && type != tl::Kind::LootHelmetLight && type != tl::Kind::LootHelmetHeavy) return;
        Gear piece{};
        piece.Id = ++nextId;
        piece.Ceiling = 1.f;
        tl::Grid replacement;
        bool swappingPack = false;
        if (type == tl::Kind::LootArmor)
        {
            piece.Kind = 3 + static_cast<int>(Random(0.f, 5.99f));
            piece.Wear = Random(.45f, .9f);
        }
        else if (type == tl::Kind::LootPack)
        {
            piece.Kind = 9 + static_cast<int>(Random(0.f, 2.99f));
            piece.Wear = 1.f;
            // The carried grid has to fit the new pack, otherwise the swap is refused.
            replacement = tl::Grid(Packs[piece.Kind - 9].width, Packs[piece.Kind - 9].height);
            for (const auto& entry : carry.Pack.Items())
                if (!replacement.Insert(entry.Value, entry.X, entry.Y, entry.Rotated) && !replacement.AutoPlace(entry.Value))
                {
                    Say("新背包放不下随身物资");
                    return;
                }
            swappingPack = true;
        }
        else
        {
            piece.Kind = type == tl::Kind::LootHelmetLight ? 12 : type == tl::Kind::LootHelmetHeavy ? 13
                : (Random() < .5f ? 12 : 13);
            piece.Wear = Random(.5f, .95f);
        }
        if (!source->Remove(static_cast<uint32_t>(b))) return;
        // Drop the replaced piece as the loot item that maps back to its tier.
        auto dropGear = [&](int gearId, tl::Kind lootKind)
        {
            if (gearId == 0) return;
            Cache ground;
            ground.at = position + Direction(yaw) * .6f + Vec{0,0,.12f};
            ground.label = 23;
            ground.bag = ground.searched = true;
            ground.content = tl::Grid(6, 6);
            ground.content.AutoPlace({++nextId, lootKind, 1});
            caches.push_back(std::move(ground));
            DestroyGear(gearId);
        };
        if (type == tl::Kind::LootArmor)
        {
            dropGear(equippedArmor, tl::Kind::LootArmor);
            equippedArmor = piece.Id;
        }
        else if (swappingPack)
        {
            dropGear(equippedPack, tl::Kind::LootPack);
            carry.Pack = std::move(replacement);
            equippedPack = piece.Id;
        }
        else
        {
            const Gear* old = FindGear(equippedHelmet);
            dropGear(equippedHelmet, old && old->Kind == 13 ? tl::Kind::LootHelmetHeavy : tl::Kind::LootHelmetLight);
            equippedHelmet = piece.Id;
        }
        gear.push_back(piece);
        SyncLoadoutFromGear();
        Say(type == tl::Kind::LootArmor ? "已装备护甲" : type == tl::Kind::LootPack ? "已换背包" : "已戴上头盔");
        Play(8, .6f);
        return;
    }
    if (action == InstallAttachment)
    {
        if (a < 0 || a > 3) return;
        Gear* gun = FindGear(ActiveWeaponId());
        if (!gun || gun->Kind < 0 || gun->Kind > 2) { Say("未装备武器"); return; }
        const unsigned bit = 1u << a;
        if (gun->Parts & bit) { Say("该槽位已安装"); return; }
        for (int g = 0; g < 3; ++g)
        {
            tl::Grid* grid = g == 0 ? &carry.Rig : g == 1 ? &carry.Pack : &carry.Pouch;
            for (const auto& entry : grid->Items())
                if (entry.Value.Type == AttachmentKinds[a])
                {
                    const uint32_t id = entry.Value.Id;
                    if (!grid->Remove(id)) return;
                    gun->Parts |= bit;
                    SyncLoadoutFromGear();
                    weapon.Parts = parts;
                    weapon.Rounds = std::min(weapon.Rounds, parts.Capacity());
                    weapon.Cancel();
                    Say("配件已安装");
                    Play(8, .6f);
                    return;
                }
        }
        Say("背包里没有该配件");
        return;
    }
    if (action == StripAttachment)
    {
        if (a < 0 || a > 3) return;
        Gear* gun = FindGear(ActiveWeaponId());
        if (!gun || gun->Kind < 0 || gun->Kind > 2) { Say("未装备武器"); return; }
        const unsigned bit = 1u << a;
        if (!(gun->Parts & bit)) { Say("该槽位为空"); return; }
        const tl::Item part{++nextId, AttachmentKinds[a], 1};
        if (!carry.Pack.AutoPlace(part) && !carry.Rig.AutoPlace(part) && !carry.Pouch.AutoPlace(part))
        {
            Say("背包已满，无法拆下");
            return;
        }
        gun->Parts &= ~bit;
        SyncLoadoutFromGear();
        weapon.Parts = parts;
        weapon.Rounds = std::min(weapon.Rounds, parts.Capacity());
        weapon.Cancel();
        Say("配件已拆下");
        Play(4, .55f);
        return;
    }
    if (action == AutoMed)
    {
        if (fieldOperating >= 0) return;
        // Pick the highest-priority medicine that matches the current injuries.
        tl::Kind choice = tl::Kind::Bandage;
        bool found = false;
        for (const auto candidate : {tl::Kind::Bandage, tl::Kind::Splint, tl::Kind::Painkiller,
                 tl::Kind::Ifak, tl::Kind::Surgery, tl::Kind::Adrenaline})
            if (health.CanTreat(candidate) && carry.Count(candidate) > 0) { choice = candidate; found = true; break; }
        if (!found) { Say("没有对症药品"); return; }
        med = choice;
        treatKind = choice;
        trigger = aimed = false;
        searchCache = -1;
        weapon.Cancel();
        treating = .001f;
        medTime = tl::MedicalSeconds(med);
        Play(7, .8f);
        Say("应急处理");
        return;
    }
    if (action == FireUp) { trigger = false; return; }
    if (action == Ammo && weapon.Current == tl::Action::Ready)
        weapon.Selected = static_cast<tl::Kind>((static_cast<int>(weapon.Selected) + 1) % 3);
    if (action == FireMode && Weapons[weaponChoice].automatic) weapon.Automatic = !weapon.Automatic;
    if (action == SelectMed && ((a >= 3 && a <= 7) || a == static_cast<int>(tl::Kind::Ifak)))
    {
        if (medTime > 0) { treating = medTime = 0; Say("已切换药品，治疗取消"); }
        med = static_cast<tl::Kind>(a);
    }
    if (bag) return;
    switch (action)
    {
        case Aim:
            if (fieldOperating < 0) { aimed = !aimed; sprintEnabled = false; }
            break;
        case FireDown:
            fieldOperating = -1;
            fieldProgress = 0;
            trigger = true;
            TryFire();
            break;
        case Load:
            if (fieldOperating >= 0) break;
            if (!running && medTime <= 0 && weapon.BeginService(carry, Weapons[weaponChoice].reload, 1.10f)) { dryNotified = false; Play(4, .77f); }
            else if (weapon.Current == tl::Action::Ready) Say("检查弹药或当前动作");
            break;
        case Crouch:
            if (!crouch || station.Walkable(position, .28f, 1.67f)) crouch = !crouch;
            sprintEnabled = false;
            break;
        case Sprint: sprintEnabled = (a != 0); aimed = false; break;
        case Search:
        {
            if (running || medTime > 0) break;
            const int field = NearbyFieldSite();
            if (field >= 0)
            {
                OperateFieldSite(field);
                break;
            }
            searchCache = Nearby();
            if (searchCache < 0) Say("靠近设备或物资箱并对准");
            else if (caches[searchCache].powered && !(fieldFlags & 1))
            {
                searchCache = -1;
                Say("封存仓未供电");
            }
            else
            {
                trigger = aimed = false;
                searching = caches[searchCache].searched ? 1.08f : .02f;
                AddNoise(caches[searchCache].at, 6.f);
                Play(4, .5f);
            }
            break;
        }
        case Medical:
            if (running || medTime > 0 || fieldOperating >= 0) break;
            {
                // Fall back to whatever medicine is actually carried and useful, so looted
                // medicine works without opening the bag first.
                tl::Kind choice = med;
                if (!carry.Count(choice) || !health.CanTreat(choice))
                    for (const tl::Kind candidate : {tl::Kind::Bandage, tl::Kind::Splint, tl::Kind::Painkiller,
                             tl::Kind::Ifak, tl::Kind::Surgery, tl::Kind::Adrenaline})
                        if (carry.Count(candidate) > 0 && health.CanTreat(candidate)) { choice = candidate; break; }
                if (!carry.Count(choice)) Say("医疗品不足");
                else if (!health.CanTreat(choice)) Say("当前没有对应伤势");
                else
                {
                    med = choice;
                    trigger = aimed = false;
                    searchCache = -1;
                    weapon.Cancel();
                    treatKind = choice;
                    treating = .001f;
                    medTime = tl::MedicalSeconds(choice);
                    Play(7, .8f);
                }
            }
            break;
        default: break;
    }
}

void Game::Frame(float dt, float forward, float side, float turn, float look)
{
    if (phase == 1 && !bag)
    {
        // In the Z-up view, positive world yaw turns left. Input is measured in screen directions.
        yaw = std::remainder(yaw - turn * (1 - .45f * sight), 2 * Pi);
        pitch = std::clamp(pitch + look * (1 - .48f * sight), -1.40f, 1.40f);
    }
    accumulator += std::clamp(dt, 0.f, .10f);
    constexpr float step = 1.f / 120;
    while (accumulator >= step)
    {
        if (phase == 1) RefreshQuickBelt();
        Step(step, forward, side);
        accumulator -= step;
    }
}

void Game::Step(float dt, float forward, float side)
{
    clock += dt;
    flash = std::max(0.f, flash - dt);
    hurt = std::max(0.f, hurt - dt * 2.3f);
    hurtTimer = std::max(0.f, hurtTimer - dt);
    confirmed = std::max(0.f, confirmed - dt);
    dry = std::max(0.f, dry - dt);
    fallDamageApplied = false;
    noticeTime -= dt;
    if (noticeTime < 0) notice.clear();
    const float tail = recoilVelocity + 9.2f * kick;
    kick = (kick + tail * dt) * std::exp(-9.2f * dt);
    recoilVelocity = (recoilVelocity - 9.2f * tail * dt) * std::exp(-9.2f * dt);
    lateralKick = Smooth(lateralKick, 0, 12.f, dt);
    const bool busy = weapon.Current != tl::Action::Ready;
    sight = Smooth(sight, phase == 1 && aimed && !bag && !busy && medTime <= 0 ? 1 : 0, 11 * parts.AimScale(), dt);
    if (phase != 1) return;

    raid.Elapsed += dt;
    const auto& profile = Maps[station.map];
    const float storm = .46f + .36f * std::sin(raid.Elapsed * .019f + (seed % 9) * .29f);
    const float exposure = 2.9f * std::max(0.f, 1 - FlatDistance(position, profile.hazard) / 8.6f);
    health.Step(dt, exposure);
    if (health.Dead)
    {
        // Bleeding or radiation finished the player between hits: no hit part applies.
        deathPart = -1;
        Finish(3);
        return;
    }
    if (raid.Elapsed >= raid.Limit) { Finish(4); return; }
    float input = std::hypot(side, forward);
    if (input > 1.f) { side /= input; forward /= input; input = 1.f; }
    if (bag) input = side = forward = 0;
    running = sprintEnabled && input > .42f && !crouch && !aimed && stamina > .08f;
    stamina = std::clamp(stamina + dt * (running ? -.11f - (carry.Mass() + GearMass()) * .004f : .19f), 0.f, 1.f);
    if (stamina < .085f) sprintEnabled = false;
    if (running)
    {
        weapon.Cancel();
        if (medTime > 0) { treating = medTime = 0; Say("治疗已中断"); }
    }
    const Vec travel = Direction(yaw)*forward + Direction(yaw-Pi/2)*side;
    const float ahead = station.Floor(position + travel.Unit()*.7f) - station.Floor(position);
    const float slopeFactor = std::clamp(1.f - std::max(0.f, ahead / .7f) * .35f, .60f, 1.f);
    const float speed = (running ? 5.65f : (crouch ? 2.15f : 3.67f)) * Movement()
        * (1 - .34f * sight) * (medTime > 0 ? .54f : 1.f) * slopeFactor;
    const Vec desired = travel * speed;
    moveVelocity = moveVelocity + (desired - moveVelocity) * std::min(1.f, dt * 11.f);
    const Vec mov = moveVelocity * dt;
    // Vertical motion is integrated once per tick; the two horizontal axes slide separately.
    const float support = station.Floor(position);
    const bool grounded = position.z <= support+.024f && verticalVelocity <= 0;
    if (grounded) { position.z = support; verticalVelocity = 0; }
    else verticalVelocity -= 9.8f * dt;
    if (jumpQueued)
    {
        if (!bag && fieldOperating < 0 && !crouch && stamina > .12f && health.Hp[5] > 1.f && health.Hp[6] > 1.f &&
            position.z <= support + .05f && verticalVelocity <= 0.f)
        {
            verticalVelocity = 4.4f;
            stamina = std::max(0.f, stamina - .12f);
            Play(5, .5f);
        }
        jumpQueued = false;
    }
    landShake = std::max(0.f, landShake - dt * 2.4f);
    float verticalZ = position.z + verticalVelocity * dt;
    if (verticalZ <= support + .001f && verticalVelocity < 0.f)
    {
        const float impact = -verticalVelocity;
        verticalZ = support;
        verticalVelocity = 0.f;
        if (impact > 5.5f)
        {
            landShake = std::min(.6f, .10f + impact * .02f);
            if (!fallDamageApplied && impact > 10.5f)
            {
                fallDamageApplied = true;
                const float damage = std::min(90.f, (impact - 10.5f) * 7.f);
                const tl::Part leg = Random() < .5f ? tl::Part::LeftLeg : tl::Part::RightLeg;
                health.Hit(leg, damage * .55f, .85f);
                Play(12, .8f);
            }
        }
    }
    position.z = verticalZ;
    const Vec prev = position;
    for (const Vec delta : {Vec{mov.x,0,0}, Vec{0,mov.y,0}})
    {
        Vec next{position.x + delta.x, position.y + delta.y, position.z};
        const float floor = station.Floor(next);
        if (floor > next.z+.32f) continue;
        if (floor > next.z || (grounded && verticalVelocity <= 0.f && next.z-floor <= .30f))
            next.z = floor;
        if (station.Walkable(next, .27f, crouch ? 1.17f : 1.67f)) position = next;
    }
    motion = Smooth(motion, std::min(1.f, FlatDistance(position, prev) / (dt * 5.5f)), 10.f, dt);
    stepCycle += dt * (6 + motion * 10);
    rhythm -= dt;
    if (motion > .16f && rhythm <= 0)
    {
        rhythm = running ? .30f : (crouch ? .58f : .43f);
        const bool raised = support-station.terrain.Height(position.x,position.y) > .5f;
        Play(raised ? 6 : 5, running ? .56f : (crouch ? .25f : .39f));
        const float overload = std::max(0.f, carry.Mass() + GearMass() - 22.f);
        const float loudness = 1.f + std::min(.5f, overload * .05f);
        AddNoise(position, (running ? 26.f : (crouch ? 6.3f : 13.f)) * (1.f - storm * .22f) * loudness);
    }
    pulseAt -= dt;
    if (pulseAt <= 0 && (stamina < .28f || health.PerceivedPain() > .38f))
    {
        Play(10, .36f);
        pulseAt = .78f;
    }
    if (searchCache >= 0)
    {
        if (Nearby() != searchCache || input > .20f) { searchCache = -1; searching = 0; }
        else if ((searching += dt) >= 1.08f)
        {
            openCache = searchCache;
            AddNoise(caches[openCache].at, 11.f);
            caches[openCache].searched = true;
            ++searched;
            bag = 2;
            searchCache = -1;
            searching = 0;
            weapon.Cancel();
        }
    }
    if (fieldOperating >= 0)
    {
        if (bag || input > .21f || NearbyFieldSite() != fieldOperating)
        {
            fieldOperating = -1;
            fieldProgress = 0;
            Say("操作已中断");
        }
        else if ((fieldProgress += dt) >= FieldDurations[fieldOperating])
        {
            const int site = fieldOperating;
            fieldOperating = -1;
            fieldProgress = 0;
            fieldFlags |= 1 << site;
            station.OpenShutter((fieldFlags & 1) != 0);
            raid.ServiceReady = fieldFlags == 3;
            AddNoise(station.district.sites[site],site == 0 ? 20.f : 24.f);
            Play(site == 0 ? 8 : 11,.71f);
            Say(site == 0 ? "供电恢复：封存仓开启" : "信标上线：可使用检修撤离");
        }
    }
    if (medTime > 0 && (treating += dt) >= medTime)
    {
        if (health.CanTreat(treatKind) && carry.Consume(treatKind, 1))
        {
            health.Treat(treatKind);
            Say("治疗完成");
        }
        treating = medTime = 0;
    }

    const auto before = weapon.Current;
    const float beforeProgress = weapon.Progress();
    weapon.Step(dt, carry, nextId);
    if (before != tl::Action::Ready && beforeProgress < .66f && weapon.Progress() >= .66f) Play(8, .68f);
    if (trigger && weapon.Automatic) TryFire();

    for (int i = 0; i < static_cast<int>(enemies.size()); ++i) EnemyStep(enemies[i], dt, i + 1);
    if (waveAt > 0 && raid.Elapsed >= waveAt)
    {
        Enemy unit{};
        unit.at = unit.origin = unit.goal = profile.reinforcement[position.y > 0 ? 0 : 1];
        unit.at.z = station.Floor(unit.at);
        unit.origin = unit.goal = unit.at;
        unit.memory = position + Vec{Random(-12.f, 12.f), Random(-12.f, 12.f), 0};
        unit.guard = true;
        unit.alert = kHunt + .6f;
        enemies.push_back(unit);
        waveAt = 0;
        Say("敌方增援已抵达");
    }
    UpdateRounds(dt);
    if (phase != 1) return;

    int gate = -1;
    for (int i=0; i<5; ++i)
    {
        const Vec at = GatePosition(i);
        if (FlatDistance(position,at) < 2.0f && std::abs(position.z-at.z) < 1.18f) gate = i;
    }
    if (raid.StepHold(gate, carry.Count(tl::Kind::Key) > 0, dt)) Finish(2);
}

void Game::AddNoise(Vec point, float radius)
{
    // Hearing gives a rough fix, never the exact position. Footsteps and rummaging only raise
    // suspicion (below kHunt); gunfire is loud enough to start a hunt.
    const bool loud = radius >= 35.f;
    for (auto& enemy : enemies)
    {
        if (enemy.health.Dead || FlatDistance(point, enemy.at) > radius) continue;
        int hit = -1;
        const bool blocked = station.Trace(enemy.at + Vec{0,0,1.4f}, point + Vec{0,0,1.38f}, hit) < 1;
        if (blocked && FlatDistance(point, enemy.at) > radius * .49f) continue;
        const float error = radius * .12f;
        enemy.memory = point + Vec{Random(-error, error), Random(-error, error), 0};
        enemy.alert = std::max(enemy.alert, loud ? 5.f : (enemy.guard ? 1.8f : 1.4f));
    }
}

void Game::TryFire()
{
    if (phase != 1 || bag || medTime > 0 || searchCache >= 0 || running ||
        weapon.Cooldown > 0 || weapon.Current != tl::Action::Ready) return;
    const auto& spec = Weapons[weaponChoice];
    const auto result = weapon.Fire(Random(), spec.interval);
    if (result != tl::Trigger::Shot)
    {
        if (!dryNotified)
        {
            // One soft click per empty magazine; holding the trigger must not
            // machine-gun the dry-fire sound.
            Play(3, .55f);
            Say(result == tl::Trigger::Stoppage ? "卡壳 · 点装填排障" : "弹匣已空");
            dryNotified = true;
            dry = .48f;
        }
        return;
    }
    auto ammo = tl::Ammo(weapon.Loaded);
    ammo.Damage *= spec.damage;
    const float spread = spec.spread * (.0043f + .014f * (1 - sight) + motion * .008f) *
        (1.f + (1.f - weapon.Condition) * .55f) + health.AimInstability() * .014f;
    const Vec aim = Direction(yaw + Random(-spread, spread) + lateralKick * .45f,
        pitch + kick * .48f + Random(-spread, spread));
    const Vec origin = Eye() + aim * .11f;
    bullets.push_back({origin, aim * (ammo.Speed * .01f * spec.velocity), ammo, ammo.Energy, 0, true, 0});
    Play(parts.Suppressor ? 2 : 1, .85f);
    AddNoise(origin, parts.Suppressor ? 37.f : 69.f);
    const float power = spec.recoil * parts.RecoilScale() * (1.f + health.AimInstability() * .29f);
    recoilVelocity += .49f * power;
    kick += .008f * power;
    lateralKick += Random(-.008f, .011f) * power;
    flash = parts.Suppressor ? 0 : .054f;
    dryNotified = false;
    ++shotSerial;
}

void Game::EnemyStep(Enemy& e, float dt, int owner)
{
    if (e.health.Dead) return;
    e.health.Step(dt, 0);
    if (e.health.Dead)
    {
        if (e.objective) raid.Guards = std::max(0, raid.Guards - 1);
        if (!e.counted) { e.counted = true; ++kills; }
        Cache bagged;
        bagged.at = e.at + Vec{0,0,.16f};
        bagged.label = e.guard ? 21 : 20;
        bagged.bag = bagged.searched = true;
        Loot(bagged, e.guard ? tl::Kind::Ap : tl::Kind::Fmj, 16);
        Loot(bagged, e.guard ? tl::Kind::Relay : tl::Kind::Bandage);
        if (Random() < .22f) Loot(bagged, static_cast<tl::Kind>(15 + static_cast<int>(Random(0.f, 2.99f))));
        if (Random() < .25f) Loot(bagged, tl::Kind::Ifak);
        Loot(bagged, WeaponLootKinds[e.guard ? 2 : static_cast<int>(Random(0.f, 1.99f))]);
        if (Random() < .35f) Loot(bagged, AttachmentKinds[static_cast<int>(Random(0.f, 3.99f))]);
        if (Random() < .30f)
            Loot(bagged, e.guard ? tl::Kind::LootArmor
                 : (Random() < .5f ? tl::Kind::LootPack
                    : (Random() < .5f ? tl::Kind::LootHelmetLight : tl::Kind::LootHelmetHeavy)));
        caches.push_back(std::move(bagged));
        return;
    }
    e.alert = std::max(0.f, e.alert - dt);
    e.timer -= dt;
    e.cadence -= dt;
    const float range = FlatDistance(e.at, position);
    // Two alert tiers: below kHunt an enemy only investigates a noise and keeps its normal
    // vision cone; at or above it the enemy hunts and may spot the player outside the cone.
    const bool hunting = e.alert >= kHunt;
    if (e.timer <= 0.f)
    {
        int hit = -1;
        const Vec from = e.at + Vec{0,0,1.43f};
        const Vec eye = Eye();
        const float cone = Direction(e.yaw).Dot((position - e.at).Unit());
        const float visibility = (e.guard ? 51.f : 38.f) * (1.f - .26f * std::min(1.f, raid.Elapsed / 630.f));
        const bool seen = range < visibility && (cone > .16f || range < 6.f || hunting) &&
            station.Trace(from, eye, hit) > 1.f;
        if (seen)
        {
            if (e.alert <= 0) e.cadence = .88f - difficulty * .16f;
            e.memory = position;
            e.alert = 8.5f;
            if (e.guard)
            {
                for (auto& peer : enemies)
                    if (&peer != &e && peer.guard && FlatDistance(peer.at, e.at) < 65.f && peer.alert < 3)
                    {
                        // Comrades only get a rough bearing; they still have to see the player.
                        peer.memory = position + Vec{Random(-7.f, 7.f), Random(-7.f, 7.f), 0};
                        peer.alert = std::max(peer.alert, kHunt + .4f);
                    }
                if (!reinforcements && raid.Elapsed < raid.Limit - 100 && difficulty > 0)
                {
                    reinforcements = true;
                    waveAt = raid.Elapsed + 17.f;
                }
            }
            if (e.cadence <= 0 && range < (e.guard ? 44.f : 33.f))
            {
                const auto ammo = tl::Ammo(tl::Kind::Fmj);
                const Vec aim = (position + Vec{Random(-.20f,.20f),Random(-.32f,.32f),Random(.54f,1.30f)} - from).Unit();
                const Vec err{Random(-.035f,.035f),Random(-.035f,.035f),Random(-.026f,.026f)};
                bullets.push_back({from, (aim + err).Unit() * (ammo.Speed * .01f), ammo, ammo.Energy, 0, false, owner});
                e.cadence = Random(.61f, 1.09f) * (e.guard ? .83f : 1.f);
                if (range < 66) Play(9, .71f / (1 + range * .04f));
            }
        }
        if (e.alert > 0)
        {
            e.goal = e.memory;
            if (seen && range < 24.f)
                e.goal = e.guard && e.health.Hp[1] < 62 ?
                    e.at + Direction(e.yaw + (e.origin.y > 12 ? Pi / 2 : -Pi / 2)) * 6.5f : e.at;
            else if (!seen && FlatDistance(e.at, e.memory) < 1.8f)
            {
                // Reached the last known spot without contact: fall back to searching around it.
                e.alert = std::min(e.alert, kHunt - .4f);
                e.memory = e.memory + Vec{Random(-9.f, 9.f), Random(-9.f, 9.f), 0};
            }
        }
        else if (FlatDistance(e.at, e.goal) < 1.6f)
        {
            e.goal = e.origin + Vec{Random(-12,12),Random(-13,13),0};
        }
        e.goal.z = station.Floor(e.goal);
        if (station.Trace(e.at + Vec{0,0,1}, e.goal + Vec{0,0,1}, hit) < 1)
        {
            float best = 200.f;
            const Vec goal = e.goal;
            for (const auto& node : station.nodes)
            {
                const float distance = FlatDistance(e.at, node);
                const float score = distance * .52f + FlatDistance(node, goal);
                if (distance < 1.2f || distance > 27.f || score >= best) continue;
                if (station.Trace(e.at + Vec{0,0,1}, node + Vec{0,0,1}, hit) < 1) continue;
                best = score;
                e.goal = node;
            }
        }
        e.timer = Random(.15f, .24f);
    }
    const Vec goal = e.goal - e.at;
    const Vec look = e.alert > 0 ? e.memory - e.at : goal;
    if (look.Length() > .20f)
        e.yaw += std::remainder(std::atan2(look.y, look.x) - e.yaw, 2 * Pi) * std::min(1.f, dt * 9);
    if (goal.Length() <= .68f) return;
    const float pace = hunting ? 2.62f : (e.alert > 0 ? 2.0f : 1.60f);
    const Vec move = Vec{goal.x,goal.y,0}.Unit() * (pace * dt * e.health.Mobility());
    for (const Vec add : {Vec{move.x,0,0},Vec{0,move.y,0}})
    {
        Vec at = e.at + add;
        at.z = station.Floor(at);
        if (std::abs(at.z-e.at.z) < .36f && station.Walkable(at, .34f, 1.73f)) e.at = at;
    }
    e.gait += dt * 10.5f;
}

void Game::UpdateRounds(float dt)
{
    for (int i = static_cast<int>(bullets.size()) - 1; i >= 0; --i)
    {
        auto& b = bullets[i];
        b.age += dt;
        b.speed = b.speed * (1 - dt * b.ammo.Drag);
        b.speed.z -= b.ammo.Drop * .01f * dt;
        const Vec delta = b.speed * dt;
        int hit = -1;
        const float wall = station.Trace(b.at, b.at + delta, hit);
        float closest = wall;
        Enemy* enemy = nullptr;
        bool player = false;
        if (b.player)
        {
            for (auto& target : enemies)
            {
                if (target.health.Dead) continue;
                const float time = Raybox(b.at - target.at - Vec{0,0,.87f}, delta, {.32f,.34f,.87f});
                if (time < closest) { closest = time; enemy = &target; }
            }
        }
        else
        {
            const float halfHeight = crouch ? .58f : .865f;
            const float time = Raybox(b.at - position - Vec{0,0,halfHeight}, delta, {.30f,.32f,halfHeight});
            if (time < closest) { closest = time; player = true; }
        }
        if (enemy || player)
        {
            const Vec base = enemy ? enemy->at : position;
            const float bodyYaw = enemy ? enemy->yaw : yaw;
            // Rotate the impact offset into the body frame (+x forward, +y the character's left)
            // so left/right limbs follow the facing direction instead of the world axes.
            const Vec local = Local(b.at + delta * closest - base, bodyYaw);
            const float normalized = local.z / (player && crouch ? 1.16f : 1.74f);
            const bool left = local.y > 0;
            tl::Part part = tl::Part::Chest;
            if (normalized > .86f) part = tl::Part::Head;
            else if (normalized < .39f) part = left ? tl::Part::LeftLeg : tl::Part::RightLeg;
            else if (std::abs(local.y) > .205f) part = left ? tl::Part::LeftArm : tl::Part::RightArm;
            else if (normalized < .59f) part = tl::Part::Abdomen;
            const float power = b.ammo.Damage * (b.energy / b.ammo.Energy);
            if (enemy)
            {
                float dealt = power;
                if ((part == tl::Part::Chest || part == tl::Part::Abdomen) && enemy->armorWear > .01f)
                {
                    const auto resolved = ResolveArmor(power, b.ammo.Penetration, enemy->armorTier, enemy->armorWear);
                    dealt = resolved.Damage;
                    if (resolved.Ricochet) Play(3, .7f);
                    const float maxDurability = std::max(1.f, Armors[std::clamp(enemy->armorTier - 1, 0, 5)].durability);
                    enemy->armorWear = std::clamp(enemy->armorWear - resolved.DurabilityLoss / maxDurability, 0.f, 1.f);
                }
                enemy->health.Hit(part, dealt, .65f);
                lastHitDamage = dealt;
                lastHitKilled = enemy->health.Dead;
                ++hitSerial;
                // Record the drop and objective before clearing this shot.
                if (enemy->health.Dead)
                {
                    if (enemy->objective) raid.Guards = std::max(0, raid.Guards - 1);
                    if (!enemy->counted) { enemy->counted = true; ++kills; }
                    Cache drop;
                    drop.at = enemy->at + Vec{0,0,.17f};
                    drop.label = enemy->guard ? 21 : 20;
                    drop.bag = drop.searched = true;
                    Loot(drop, enemy->guard ? tl::Kind::Ap : tl::Kind::Fmj, 17);
                    Loot(drop, enemy->guard ? tl::Kind::Relay : tl::Kind::Bandage);
                    if (Random() < .22f) Loot(drop, static_cast<tl::Kind>(15 + static_cast<int>(Random(0.f, 2.99f))));
                    if (Random() < .25f) Loot(drop, tl::Kind::Ifak);
                    caches.push_back(std::move(drop));
                }
                else { enemy->alert = 7.2f; enemy->memory = position + Vec{Random(-4.f, 4.f), Random(-4.f, 4.f), 0}; }
                confirmed = .22f;
            }
            else
            {
                float taken = power * (.37f + .12f * difficulty);
                if (part == tl::Part::Head && helmetWear > .01f && helmetTier > 0)
                {
                    const auto resolved = ResolveArmor(taken, b.ammo.Penetration, helmetTier, helmetWear);
                    taken = resolved.Damage;
                    if (resolved.Ricochet) { Say("跳弹"); Play(3, .8f); }
                    const float maxDurability = std::max(1.f, Armors[std::clamp(helmetTier - 1, 0, 5)].durability);
                    helmetWear = std::clamp(helmetWear - resolved.DurabilityLoss / maxDurability, 0.f, 1.f);
                    if (Gear* helmet = FindGear(equippedHelmet)) helmet->Wear = helmetWear;
                }
                if ((part == tl::Part::Chest || part == tl::Part::Abdomen) && armorWear > .01f)
                {
                    if (const Gear* armor = FindGear(equippedArmor); armor && armor->Kind >= 3 && armor->Kind <= 8)
                    {
                        const int tier = armor->Kind - 2;   // kinds 3..8 -> tiers 1..6
                        const auto resolved = ResolveArmor(taken, b.ammo.Penetration, tier, armorWear);
                        taken = resolved.Damage;
                        if (resolved.Ricochet) { Say("跳弹"); Play(3, .8f); }
                        const float maxDurability = std::max(1.f, Armors[armor->Kind - 3].durability);
                        armorWear = std::clamp(armorWear - resolved.DurabilityLoss / maxDurability, 0.f, 1.f);
                    }
                }
                health.Hit(part, taken, .68f);
                hurt = 1;
                hurtTimer = 1.8f;
                hurtAngle = std::atan2(-b.speed.y, -b.speed.x);
                ++hurtSerial;
                lastHurtDamage = taken;
                damageTaken += taken;
                deathPart = static_cast<int>(part);
                deathDamage = taken;
                deathKiller = 0;
                deathDistance = 0;
                if (b.owner > 0 && b.owner <= static_cast<int>(enemies.size()))
                {
                    const auto& shooter = enemies[b.owner - 1];
                    deathKiller = shooter.guard ? 2 : 1;
                    deathDistance = FlatDistance(position, shooter.at);
                }
                treating = medTime = 0;
                searchCache = -1;
                fieldOperating = -1;
                fieldProgress = 0;
                Play(12, .72f);
            }
            bullets.erase(bullets.begin() + i);
            if (health.Dead) { Finish(3); return; }
            continue;
        }
        if (hit >= 0)
        {
            const auto& box = station.shapes[hit];
            const float width = std::min(box.size.x, box.size.y);
            const bool thin = width <= .29f && (box.material == 2 || box.material == 3 || box.material == 4);
            const float resistance = box.material == 4 ? .32f : .62f;
            if (thin && wall > .001f && b.energy > resistance + .14f)
            {
                const Vec dir = b.speed.Unit();
                const Vec local = Local(dir, box.yaw);
                const float inc = std::abs(box.size.x < box.size.y ? local.x : local.y);
                if (inc > .28f)
                {
                    b.at = b.at + delta * wall + dir * (width / inc + .025f);
                    b.energy -= resistance;
                    b.speed = b.speed * .76f;
                    continue;
                }
            }
        }
        if (wall <= 1.f || b.age > 1.12f) bullets.erase(bullets.begin() + i);
        else b.at = b.at + delta;
    }
}

void Game::Snapshot(float* f, int size) const
{
    if (size < snap::Size) return;
    std::fill(f, f + size, 0.f);
    using namespace snap;
    // Snapshot weather is biased wetter and starts at dusk so the coast reads
    // overcast for most of a raid. Gameplay noise (Step/AddNoise) keeps the old curve.
    const float stormBase = station.map == 1 ? .20f : .58f;
    const float stormSwing = station.map == 1 ? .42f : .28f;
    const float storm = std::clamp(stormBase + stormSwing * std::sin(raid.Elapsed * .019f + (seed % 9) * .29f), 0.f, .94f);
    f[Player]=phase; f[BagMode]=bag; f[X]=position.x; f[Y]=position.y; f[EyeZ]=Eye().z;
    f[Yaw]=yaw + lateralKick*.48f; f[Pitch]=pitch + kick*.48f; f[Sight]=sight; f[WeaponProgress]=weapon.Progress();
    f[Treat]=medTime > 0 ? treating / medTime : 0; f[SearchProgress]=searchCache >= 0 ? searching / 1.08f : 0;
    f[Rounds]=weapon.Rounds; f[Spare]=carry.Count(weapon.Selected); f[Loaded]=static_cast<int>(weapon.Loaded);
    f[Selected]=static_cast<int>(weapon.Selected); f[Capacity]=weapon.Parts.Capacity(); f[Jam]=weapon.Jam;
    {
        const Gear* second = FindGear(equippedWeapon2);
        const bool hasSecond = second && second->Kind >= 0 && second->Kind < 3;
        f[EquippedWeapon2Id] = hasSecond ? static_cast<float>(second->Id) : 0.f;
        f[SecondaryKind] = hasSecond ? static_cast<float>(second->Kind) : 0.f;
        f[SecondaryRounds] = hasSecond ? static_cast<float>(std::max(0, weaponRounds[1])) : 0.f;
        f[SecondaryCapacity] = hasSecond
            ? static_cast<float>((second->Parts & 8) ? Weapons[second->Kind].extended : Weapons[second->Kind].magazine)
            : 0.f;
        f[SecondaryCondition] = hasSecond ? std::clamp(weaponCond[1], 0.f, 1.f) : 0.f;
        f[ActiveWeaponSlot] = static_cast<float>(activeWeaponSlot);
    }
    f[Condition]=weapon.Condition;
    f[Automatic]=weapon.Automatic; f[Stamina]=stamina; f[Chest]=health.Hp[1]/tl::MaxHealth[1];
    f[Bleeding]=health.Bleeding();
    f[Fractured]=health.Fractured(); f[Concussion]=health.Concussion; f[Hurt]=hurt;
    f[Mass]=carry.Mass() + GearMass();
    const float darkBase = station.map == 1 ? .06f : .20f;
    const float darkRate = station.map == 1 ? .78f : .92f;
    f[TimeLeft]=std::max(0.f, raid.Limit - raid.Elapsed); f[Storm]=storm;
    f[Dark]=std::min(1.f, darkBase + raid.Elapsed / 670.f * darkRate);
    f[ActiveGate]=raid.ActiveGate + 1; f[Hold]=raid.Hold;
    const bool hasKey = carry.Count(tl::Kind::Key)>0;
    for (int i=0; i<5; ++i) if (raid.Eligible(static_cast<tl::Gate>(i),hasKey)) f[GateMask]+=1<<i;
    f[Seed]=seed; f[Parts]=(parts.Optic ? 1 : 0)+(parts.Suppressor ? 2 : 0)+(parts.Grip ? 4 : 0)+(parts.Extended ? 8 : 0);
    f[Difficulty]=difficulty;
    const int near = phase == 1 && !bag ? Nearby() : -1;
    f[NearLabel]=near >= 0 ? caches[near].label + 1 : 0;
    f[Med]=static_cast<int>(med); f[Cash]=cash; f[Recovered]=recovered; f[Value]=value;
    f[Flash]=flash; f[StepCycle]=stepCycle; f[Crouched]=crouch; f[Motion]=motion; f[MedCount]=carry.Count(med);
    f[West]=raid.WestOpen ? 0 : 1; f[Guards]=raid.Guards; f[AudioSerial]=audioSerial; f[AudioId]=audioId;
    f[AudioGain]=lastSoundGain; f[Kick]=kick;
    const int cacheCount = std::min<int>(CacheLimit, caches.size());
    const int enemyCount = std::min<int>(12, enemies.size());
    f[CacheCount]=cacheCount; f[EnemyCount]=enemyCount;
    f[Confirmed]=confirmed; f[Running]=running; f[Radiation]=health.Radiation;
    f[OpenLabel]=openCache >= 0 ? caches[openCache].label + 1 : 0;
    f[WornFlag]=worn; f[ShotSerial]=shotSerial; f[Clock]=clock;
    // Lobby loadout and the extended counters sit after the item segment.
    f[Map]=station.map; f[Weapon]=weaponChoice; f[Armor]=armorChoice; f[Pack]=packChoice;
    f[PackCols]=carry.Pack.Width(); f[PackRows]=carry.Pack.Height();
    f[GunCapacity]=parts.Capacity(); f[HasAuto]=Weapons[weaponChoice].automatic;
    f[CacheCols]=openCache >= 0 ? caches[openCache].content.Width() : 6;
    f[CacheRows]=openCache >= 0 ? caches[openCache].content.Height() : 5;
    f[Duration]=Maps[station.map].duration;
    f[HurtTimer]=hurtTimer; f[HurtAngle]=hurtAngle; f[Kills]=kills; f[Searched]=searched; f[Elapsed]=raid.Elapsed;
    f[HitSerial]=hitSerial; f[HitDamage]=lastHitDamage; f[HitKilled]=lastHitKilled ? 1.f : 0.f;
    f[DeathKiller]=deathKiller; f[DeathDistance]=deathDistance; f[DeathDamage]=deathDamage; f[DeathPart]=deathPart;
    f[HurtSerial]=hurtSerial; f[HurtDamage]=lastHurtDamage; f[DamageTaken]=damageTaken;
    f[WeaponCondition]=weaponCondition; f[LandShake]=landShake;
    // Loadout, gear library and world hints for the lobby / schematic map.
    f[ArmorWear]=armorWear;
    for (int i = 0; i < 4; ++i) f[QuickBase + i] = static_cast<float>(quickMed[i]);
    f[EquippedHeadsetId] = static_cast<float>(equippedHeadset);
    f[Reputation] = static_cast<float>(reputation);
    for (int i = 0; i < 31; ++i) f[RationBase + i] = static_cast<float>(bought[i]);
    for (int i = 0; i < 15; ++i) f[GearRationBase + i] = static_cast<float>(gearBought[i]);
    f[HeadsetRange] = static_cast<float>(HearingRange());
    {
        const float range = HearingRange();
        int out = 0;
        if (phase == 1 && range > 0.f)
            for (const auto& e : enemies)
            {
                if (out >= NoiseMax) break;
                if (e.health.Dead) continue;
                const float d = FlatDistance(position, e.at);
                if (d > range) continue;
                float* n = f + NoiseBase + out * NoiseStride;
                n[0] = std::atan2(e.at.y - position.y, e.at.x - position.x) - yaw;
                n[1] = d;
                n[2] = e.alert >= kHunt ? 1.f : 0.f;
                ++out;
            }
        f[NoiseCount] = static_cast<float>(out);
    }
    f[EquippedHelmetId]=equippedHelmet;
    f[PresetHelmetId]=presetHelmet;
    f[HelmetTier]=helmetTier;
    f[HelmetWear]=helmetWear;
    if (const Gear* armor = FindGear(equippedArmor); armor && armor->Kind >= 3 && armor->Kind <= 8)
        f[ArmorCeiling]=armor->Ceiling;
    else
        f[ArmorCeiling]=0.f;
    f[EquippedWeaponId]=equippedWeapon; f[EquippedArmorId]=equippedArmor; f[EquippedPackId]=equippedPack;
    f[PresetWeaponId]=presetWeapon; f[PresetArmorId]=presetArmor; f[PresetPackId]=presetPack;
    for (int i=0; i<4; ++i) f[AttachCountBase+i]=StashCount(AttachmentKinds[i]);
    const auto& profile = Maps[station.map];
    f[HazardX]=profile.hazard.x; f[HazardY]=profile.hazard.y;
    f[MapMinX]=profile.bounds[0]; f[MapMaxX]=profile.bounds[1];
    f[MapMinY]=profile.bounds[2]; f[MapMaxY]=profile.bounds[3];
    f[FieldNear] = phase == 1 && !bag ? NearbyFieldSite()+1 : 0;
    f[FieldOperating] = phase == 1 ? fieldOperating+1 : 0;
    f[FieldFlags] = fieldFlags;
    f[FieldProgress] = fieldOperating >= 0 ? fieldProgress/FieldDurations[fieldOperating] : 0.f;
    for (int i=0; i<2; ++i)
    {
        const Vec site = station.district.sites[i];
        f[FieldSiteBase+i*FieldSiteStride] = site.x;
        f[FieldSiteBase+i*FieldSiteStride+1] = site.y;
        f[FieldSiteBase+i*FieldSiteStride+2] = site.z;
    }
    const Vec door = station.district.shutter, service = GatePosition(4);
    f[FieldDoor]=door.x; f[FieldDoor+1]=door.y; f[FieldDoor+2]=door.z; f[FieldDoor+3]=station.district.heading;
    f[FieldExit]=service.x; f[FieldExit+1]=service.y; f[FieldExit+2]=service.z;
    int ceiling = -1;
    f[Sheltered] = phase == 1 && station.Trace(Eye(),Eye()+Vec{0,0,6},ceiling)<1.f;
    std::copy(station.topography.begin(),station.topography.end(),f+MapTopography);
    const int gearCount = std::min<int>(GearMax, gear.size());
    f[GearCount]=gearCount;
    for (int i=0; i<gearCount; ++i)
    {
        const auto& piece=gear[i]; float* at=f+GearBase+i*GearStride;
        at[0]=piece.Id; at[1]=piece.Kind; at[2]=piece.Wear; at[3]=piece.Parts;
    }
    for (int i=0; i<4; ++i)
    {
        const Vec gate=GatePosition(i);
        f[GateBase+i*3]=gate.x; f[GateBase+i*3+1]=gate.y; f[GateBase+i*3+2]=gate.z;
    }
    for (int i=0; i<7; ++i) f[BodyBase+i]=health.Max[i] > .01f ? health.Hp[i]/health.Max[i] : 0.f;
    f[AdrenalineBuff]=health.Adrenaline;
    f[PainMaskBuff]=health.PainMask;
    f[IfakCount]=carry.Count(tl::Kind::Ifak);
    for (int i=0; i<5; ++i) f[AmmoBase+i]=carry.Count(static_cast<tl::Kind>(3+i));
    for (int i=0; i<enemyCount; ++i)
    {
        const auto& e=enemies[i]; float* at=f+EnemyBase+i*EnemyStride;
        at[0]=e.at.x; at[1]=e.at.y; at[2]=e.at.z; at[3]=e.yaw;
        at[4]=e.guard; at[5]=e.health.Dead; at[6]=e.gait; at[7]=e.alert;
    }
    for (int i=0; i<cacheCount; ++i)
    {
        const auto& box=caches[i]; float* at=f+CacheBase+i*CacheStride;
        at[0]=box.at.x; at[1]=box.at.y; at[2]=box.at.z; at[3]=box.label; at[4]=box.bag; at[5]=box.searched;
    }
    int n=0;
    auto writeItem = [&](const tl::Item& item, int grid, int x, int y, int w, int h, bool rotated)
    {
        if (n >= ItemMax) return;
        float* at=f+ItemBase+n++*ItemStride;
        at[0]=item.Id; at[1]=static_cast<int>(item.Type); at[2]=item.Count; at[3]=grid;
        at[4]=x; at[5]=y; at[6]=w; at[7]=h; at[8]=(item.Loaned ? 1 : 0) | (rotated ? 2 : 0);
    };
    if (bag)
    {
        const tl::Grid* grids[]{&carry.Rig,&carry.Pack,&carry.Pouch,openCache>=0 ? &caches[openCache].content : nullptr};
        for(int g=0;g<4;++g)
            if (grids[g]) for(const auto& e:grids[g]->Items())
                writeItem(e.Value,g,e.X,e.Y,e.Width(),e.Height(),e.Rotated);
        if (phase == 0)
        {
            if (stashManual) RefreshStashSlots();
            const tl::Grid* layout = &lockerSlots;
            if (!stashManual)
            {
                // The auto layout is a pure function of the locker contents, so it is
                // recomputed only when the contents actually changed since the last
                // snapshot instead of on every frame the stash stays open.
                bool changed = lockerLayoutSource.size() != locker.size();
                for (size_t i = 0; !changed && i < locker.size(); ++i)
                {
                    const tl::Item& now = locker[i];
                    const tl::Item& was = lockerLayoutSource[i];
                    changed = now.Id != was.Id || now.Type != was.Type
                        || now.Count != was.Count || now.Loaned != was.Loaned;
                }
                if (changed)
                {
                    lockerLayoutCache = LockerLayout(locker);
                    lockerLayoutSource = locker;
                }
                layout = &lockerLayoutCache;
            }
            for (const auto& entry : layout->Items())
                writeItem(entry.Value, 4, entry.X, entry.Y, entry.Width(), entry.Height(), entry.Rotated);
        }
    }
    f[ItemCount]=n;
    int tracer=0;
    for (const auto& b : bullets)
    {
        if (tracer >= TracerLimit) break;
        if (b.age > .42f) continue;
        const Vec dir = b.speed.Unit();
        float* t = f + TracerBase + tracer * TracerStride;
        t[0]=b.at.x; t[1]=b.at.y; t[2]=b.at.z;
        t[3]=dir.x; t[4]=dir.y; t[5]=dir.z;
        t[6]=b.player ? 1.f : 0.f;
        ++tracer;
    }
    f[TracerCount]=tracer;
}
}
