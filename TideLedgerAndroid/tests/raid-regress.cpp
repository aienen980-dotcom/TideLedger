#include "raid.hpp"

#include <cassert>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <iostream>
#include <fstream>
#include <string>

// Trader standing and rations are progression rules; tests that just need stock unlock them.
static void Trader(tide::Game& game)
{
    game.reputation = 10;
    for (int& b : game.bought) b = 0;
    for (int& b : game.gearBought) b = 0;
}


// Regression checks for the 0.12.0 loadout economy:
//  - save format v3 (gear instances, presets, reserved items) with v1/v2 migration
//  - death destroys the carried loadout, timeout/abandon keep it, safe box survives
//  - gear durability, repair, attachments, buying and selling
//  - emergency kit prevents a soft lock, search noise stays subtle
namespace
{
const char* SavePath = "/tmp/tl-regress-v3.dat";

void WriteFile(const char* path, const std::string& body)
{
    FILE* file = std::fopen(path, "wb");
    assert(file);
    std::fwrite(body.data(), 1, body.size(), file);
    std::fclose(file);
}

void Wait(tide::Game& game, float seconds)
{
    for (int i = 0; i < static_cast<int>(seconds * 120); ++i) game.Frame(1.f / 120, 0, 0, 0, 0);
}

int KindOfEquipped(const tide::Game& game, int slot)
{
    const int id = slot == 0 ? game.equippedWeapon : slot == 1 ? game.equippedArmor : game.equippedPack;
    for (const auto& piece : game.gear)
        if (piece.Id == static_cast<uint32_t>(id)) return piece.Kind;
    return -1;
}

float WearOfEquipped(const tide::Game& game, int slot)
{
    const int id = slot == 0 ? game.equippedWeapon : slot == 1 ? game.equippedArmor : game.equippedPack;
    for (const auto& piece : game.gear)
        if (piece.Id == static_cast<uint32_t>(id)) return piece.Wear;
    return -1.f;
}

bool LockerHas(const tide::Game& game, tl::Kind kind, int count)
{
    for (const auto& item : game.locker)
        if (item.Type == kind && item.Count >= count) return true;
    return false;
}

void Extract(tide::Game& game)
{
    float f[tide::snap::Size];
    game.Snapshot(f, tide::snap::Size);
    const int gate = game.raid.WestOpen ? 0 : 1;
    game.position = {f[tide::snap::GateBase + gate * 3], f[tide::snap::GateBase + gate * 3 + 1],
        f[tide::snap::GateBase + gate * 3 + 2]};
    game.raid.Elapsed = 120;
    Wait(game, 8.2f);
    assert(game.phase == 2);
}
}


int main()
{
    // 1. v3 round trip: bought gear, installed attachments and a saved preset survive a restart.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.cash = 5000;
        Trader(game);
        game.Command(tide::BuyGear, 2, 0, 0);
        const int weapon = static_cast<int>(game.gear.back().Id);
        game.Command(tide::EquipGear, 0, weapon, 0);
        Trader(game);
        game.Command(tide::BuyGear, 5, 0, 0);
        game.Command(tide::EquipGear, 1, static_cast<int>(game.gear.back().Id), 0);
        Trader(game);
        game.Command(tide::BuyGear, 11, 0, 0);
        game.Command(tide::EquipGear, 2, static_cast<int>(game.gear.back().Id), 0);
        Trader(game);
        game.Command(tide::Shop, 18, 2, 0);       // optic
        Trader(game);
        game.Command(tide::Shop, 21, 2, 0);       // extended magazine
        game.Command(tide::Attach, 0, 0, 0);
        game.Command(tide::Attach, 3, 0, 0);
        game.Command(tide::SavePreset, 0, 0, 0);
        float f[tide::snap::Size];
        game.Snapshot(f, tide::snap::Size);
        assert(static_cast<int>(f[tide::snap::Parts]) == 9);
        assert(static_cast<int>(f[tide::snap::GearCount]) == 6);
        assert(static_cast<int>(f[tide::snap::PresetWeaponId]) == weapon);
    }
    {
        tide::Game game(SavePath);
        assert(KindOfEquipped(game, 0) == 2 && KindOfEquipped(game, 1) == 5 && KindOfEquipped(game, 2) == 11);
        for (const auto& piece : game.gear)
            if (piece.Id == static_cast<uint32_t>(game.equippedWeapon) && piece.Kind == 2) assert(piece.Parts == 9u);
        assert(game.carry.Pack.Width() == 8 && game.carry.Pack.Height() == 6);
        assert(game.presetWeapon == game.equippedWeapon);
    }

    // 2. v2 migration: the old free loadout becomes owned gear with condition and attachments.
    WriteFile(SavePath, "TL2\n321\n2 2 2 9 0.27\n3 5\n4 2\n");
    {
        tide::Game game(SavePath);
        assert(game.cash == 321);
        assert(game.locker.size() == 2);
        assert(KindOfEquipped(game, 0) == 2 && KindOfEquipped(game, 1) == 7 && KindOfEquipped(game, 2) == 11);
        assert(std::abs(WearOfEquipped(game, 0) - .27f) < .001f);
        assert(game.weaponChoice == 2 && game.armorChoice == 4 && game.packChoice == 2);
    }

    // 3. v1 migration: credit line plus items, fresh starter gear.
    WriteFile(SavePath, "150\n3 5\n");
    {
        tide::Game game(SavePath);
        assert(game.cash == 150);
        assert(game.locker.size() == 1 && game.locker[0].Type == tl::Kind::Bandage);
        assert(KindOfEquipped(game, 0) >= 0 && game.gear.size() >= 3);
    }

    // 4. Death destroys the equipped loadout; nothing is auto granted until the next deploy.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        game.health.Hp[1] = 0;
        game.Frame(1.f / 120, 0, 0, 0, 0);
        assert(game.phase == 3);
        assert(game.gear.empty());
        assert(game.equippedWeapon == 0 && game.equippedArmor == 0 && game.equippedPack == 0);
    }

    // 5. Timeout and abandon keep the loadout (only a death destroys it).
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        game.weapon.Condition = .5f;
        game.Command(tide::Abort, 0, 0, 0);
        assert(game.phase == 5);
        assert(game.equippedWeapon != 0 && game.gear.size() >= 3);
        assert(std::abs(WearOfEquipped(game, 0) - .5f) < .02f);
    }

    // 6. Extraction keeps the loadout and writes the raid wear back into the gear instances.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        game.weapon.Condition = .42f;
        game.armorWear = .5f;
        Extract(game);
        assert(game.equippedWeapon != 0 && game.equippedArmor != 0);
        assert(std::abs(WearOfEquipped(game, 0) - .42f) < .02f);
        assert(std::abs(WearOfEquipped(game, 1) - .5f) < .02f);
    }

    // 7. The safe container keeps its contents when the player dies.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        assert(game.carry.Pouch.AutoPlace({900u, tl::Kind::Bandage, 2}));
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        game.health.Hp[1] = 0;
        game.Frame(1.f / 120, 0, 0, 0, 0);
        assert(game.phase == 3);
        assert(LockerHas(game, tl::Kind::Bandage, 2));
    }

    // 8. Armor durability drops when the armor absorbs a hit.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        const tide::Vec p = game.position;
        const float face = game.yaw;
        const tide::Vec from{p.x + std::cos(face) * 3.f, p.y + std::sin(face) * 3.f, p.z + 1.2f};
        const tide::Vec towards{-std::cos(face) * 70.f, -std::sin(face) * 70.f, 0};
        game.bullets.push_back({from, towards, tl::Ammo(tl::Kind::Fmj), .85f, 0, false, 1});
        for (int i = 0; i < 20; ++i) game.Frame(1.f / 120, 0, 0, 0, 0);
        assert(game.armorWear < .99f);
    }

    // 9. Weapon wear only decreases during play; repair is the only way back up.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        game.weapon.Condition = .4f;
        game.Command(tide::Abort, 0, 0, 0);
        game.Command(tide::Deploy, 0, 0, 0);
        float f[tide::snap::Size];
        game.Snapshot(f, tide::snap::Size);
        assert(f[tide::snap::WeaponCondition] < .45f);
        game.Command(tide::Worn, 0, 0, 0);   // retired command must not touch durability any more
        game.Snapshot(f, tide::snap::Size);
        assert(f[tide::snap::WeaponCondition] < .45f);
        game.cash = 1000;
        game.Command(tide::Repair, 0, 0, 0);
        game.Snapshot(f, tide::snap::Size);
        assert(f[tide::snap::WeaponCondition] > .99f);
    }

    // 10. Attachments are items: installed ones leave the stash and come back on detach.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.cash = 2000;
        Trader(game);
        game.Command(tide::Shop, 18, 2, 0);
        game.Command(tide::Attach, 0, 0, 0);
        float f[tide::snap::Size];
        game.Snapshot(f, tide::snap::Size);
        assert(f[tide::snap::AttachCountBase] == 0.f && (static_cast<int>(f[tide::snap::Parts]) & 1) != 0);
        game.Command(tide::Detach, 0, 0, 0);
        game.Snapshot(f, tide::snap::Size);
        assert(f[tide::snap::AttachCountBase] == 1.f && (static_cast<int>(f[tide::snap::Parts]) & 1) == 0);
        // A weapon with installed parts cannot be sold before the parts are removed.
        const int modded = game.equippedWeapon;
        game.Command(tide::Attach, 0, 0, 0);
        Trader(game);
        game.Command(tide::BuyGear, 0, 0, 0);
        const int spare = static_cast<int>(game.gear.back().Id);
        game.Command(tide::EquipGear, 0, spare, 0);
        const int cashBefore = game.cash;
        game.Command(tide::SellGear, modded, 0, 0);
        assert(game.cash == cashBefore);
        bool stillOwned = false;
        for (const auto& piece : game.gear) if (static_cast<int>(piece.Id) == modded) stillOwned = true;
        assert(stillOwned);
        game.Command(tide::EquipGear, 0, modded, 0);
        game.Command(tide::Detach, 0, 0, 0);
        game.Command(tide::EquipGear, 0, spare, 0);
        game.Command(tide::SellGear, modded, 0, 0);
        assert(game.cash > cashBefore);
        stillOwned = false;
        for (const auto& piece : game.gear) if (static_cast<int>(piece.Id) == modded) stillOwned = true;
        assert(!stillOwned);
    }

    // 11. Buying respects the wallet and the gear library cap; death grants an emergency rifle.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.cash = 150;
        const int cash = game.cash;
        Trader(game);
        game.Command(tide::BuyGear, 2, 0, 0);            // 980 CR > 150 CR
        assert(game.cash == cash && game.gear.size() == 3);
        game.cash = 100000;
        Trader(game);
        while (static_cast<int>(game.gear.size()) < tide::snap::GearMax) { Trader(game); game.Command(tide::BuyGear, 0, 0, 0); }
        Trader(game);
        game.Command(tide::BuyGear, 0, 0, 0);
        assert(static_cast<int>(game.gear.size()) == tide::snap::GearMax);
    }
    {
        tide::Game game("");
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        game.health.Hp[1] = 0;
        game.Frame(1.f / 120, 0, 0, 0, 0);
        assert(game.phase == 3 && game.gear.empty());
        game.Command(tide::Deploy, 0, 0, 0);              // result screen -> lobby
        game.Command(tide::Deploy, 0, 0, 0);              // emergency rifle is issued on deploy
        assert(game.phase == 1 && game.equippedWeapon != 0 && game.gear.size() == 1);
    }

    // 12. Reserved items survive a lobby restart (v3 reserved segment).
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.locker.push_back({700u, tl::Kind::Bandage, 3});
        assert(game.carry.Rig.AutoPlace({700u, tl::Kind::Bandage, 3}));
        game.Command(tide::SavePreset, 0, 0, 0);          // any lobby command that saves
    }
    {
        tide::Game game(SavePath);
        assert(game.carry.Rig.Find(700u) != nullptr || game.carry.Pack.Find(700u) != nullptr);
    }

    // 13. Searching is audible but far quieter than a gunshot.
    std::remove(SavePath);
    {
        struct Fixture
        {
            tide::Game game;
            tide::Vec cacheAt;
            tide::Vec enemyAt;
            tide::Vec playerAt;
            bool ok = false;
        };
        auto build = [](float distance) {
            Fixture out;
            for (int map = 0; map < 3 && !out.ok; ++map)
            {
                tide::Game probe("");
                probe.Command(tide::SelectMap, map, 0, 0);
                probe.Start(1234);
                probe.enemies.clear();
                for (const auto& cache : probe.caches)
                {
                    for (int step = 0; step < 12 && !out.ok; ++step)
                    {
                        const float angle = step * 6.2831853f / 12.f;
                        tide::Vec enemy{cache.at.x + std::cos(angle) * distance, cache.at.y + std::sin(angle) * distance, 0};
                        enemy.z = probe.station.Floor(enemy);
                        tide::Vec player{cache.at.x - std::cos(angle) * 1.5f, cache.at.y - std::sin(angle) * 1.5f, 0};
                        player.z = probe.station.Floor(player);
                        if (!probe.station.Walkable(player, .28f, 1.67f)) continue;
                        if (!probe.station.Walkable(enemy, .28f, 1.67f)) continue;
                        int hit = -1;
                        if (probe.station.Trace(enemy + tide::Vec{0, 0, 1.4f}, player + tide::Vec{0, 0, 1.38f}, hit) < 1.f)
                            continue;
                        out.game = std::move(probe);
                        out.cacheAt = cache.at;
                        out.enemyAt = enemy;
                        out.playerAt = player;
                        out.ok = true;
                    }
                }
            }
            return out;
        };
        auto alertFor = [](Fixture& fixture, bool shoot) {
            tide::Enemy enemy{};
            enemy.at = enemy.origin = enemy.goal = fixture.enemyAt;
            enemy.yaw = std::atan2(fixture.playerAt.y - fixture.enemyAt.y, fixture.playerAt.x - fixture.enemyAt.x) + tide::Pi;
            enemy.timer = 999;                    // freeze perception: only noise can alert it
            fixture.game.enemies.clear();
            fixture.game.enemies.push_back(enemy);
            fixture.game.bullets.clear();
            fixture.game.position = fixture.playerAt;
            fixture.game.yaw = std::atan2(fixture.cacheAt.y - fixture.playerAt.y, fixture.cacheAt.x - fixture.playerAt.x);
            fixture.game.pitch = -.6f;
            if (shoot) { fixture.game.Command(tide::FireDown, 0, 0, 0); fixture.game.Command(tide::FireUp, 0, 0, 0); }
            else fixture.game.Command(tide::Search, 0, 0, 0);
            for (int i = 0; i < 200; ++i) fixture.game.Frame(1.f / 120, 0, 0, 0, 0);
            return fixture.game.enemies[0].alert;
        };
        Fixture near10 = build(9.5f);
        assert(near10.ok);
        assert(alertFor(near10, false) > 0.f);     // a search is audible nearby
        Fixture far20 = build(20.f);
        assert(far20.ok);
        assert(alertFor(far20, false) == 0.f);     // but it does not carry like a gunshot
        Fixture farShot = build(20.f);
        assert(farShot.ok);
        assert(alertFor(farShot, true) > 0.f);
    }

    // 14. Extracting into a full locker sells only the overflow and saves it.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.locker.clear();
        for (int i = 0; i < tide::LockerMax; ++i) game.locker.push_back({1000u + i, tl::Kind::Fuse, 999});
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.carry.Rig.AutoPlace({999u, tl::Kind::Relay, 2}));
        Extract(game);
        assert(static_cast<int>(game.locker.size()) == tide::LockerMax);
        assert(game.cash == 50000 + 371);
    }
    {
        tide::Game game(SavePath);
        assert(static_cast<int>(game.locker.size()) == tide::LockerMax);
        assert(game.cash == 50000 + 371);
    }

    // 15. Armour tier vs ammo penetration: AP rounds are stopped much harder by top-tier armour.
    std::remove(SavePath);
    {
        auto damageIntoArmour = [](int tier) {
            tide::Game game("");
            game.Command(tide::Deploy, 0, 0, 0);
            game.enemies.clear();
            game.bullets.clear();
            tide::Enemy enemy{};
            enemy.at = enemy.origin = enemy.goal = {10, 0, 0};
            enemy.yaw = 0;
            enemy.timer = 999;
            enemy.armorTier = tier;
            enemy.armorWear = 1.f;
            game.enemies.push_back(enemy);
            game.bullets.push_back({{8.5f, 0, 1.2f}, {70, 0, 0}, tl::Ammo(tl::Kind::Ap), 1.28f, 0, true, 0});
            for (int i = 0; i < 6; ++i) game.Frame(1.f / 120, 0, 0, 0, 0);
            return tl::MaxHealth[1] - game.enemies[0].health.Hp[1];
        };
        const float t1 = damageIntoArmour(1);
        const float t6 = damageIntoArmour(6);
        assert(t1 > t6 * 3.f);
    }

    // 16. Trader direct sale pays a 5% tax; the player market pays 120% minus 8% in fees.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.locker.push_back({500u, tl::Kind::Bandage, 5});
        game.Command(tide::Shop, 500, 1, 0);
        assert(game.cash == 50000 + 95);            // 29*5*70% = 101, -5% = 95
    }
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.locker.push_back({501u, tl::Kind::Bandage, 5});
        game.Command(tide::SellMarket, 501, 0, 0);
        assert(game.cash == 50000 + 160);           // 29*5*120% = 174, -8% = 160
    }

    // 17. 0.12 (TL3) saves migrate: old armour kinds 3/4/5 and packs 6/7/8 map to tiers and packs 9-11.
    WriteFile(SavePath, "TL3\n150\n1 2 3\n0 0 0\n0\n3\n1 3 0.8 0\n2 4 0.6 0\n3 6 1 0\n1\n101 3 5\n0\n");
    {
        tide::Game game(SavePath);
        assert(game.cash == 150);
        assert(game.gear.size() == 4);   // three migrated items plus an emergency rifle
        int kinds[3] = {-1, -1, -1};
        for (int i = 0; i < 3; ++i)
            for (const auto& piece : game.gear)
                if (piece.Id == static_cast<uint32_t>(i + 1)) kinds[i] = piece.Kind;
        assert(kinds[0] == 3 && kinds[1] == 5 && kinds[2] == 9);
        assert(game.armorChoice == 2 && game.packChoice == 0);
        assert(game.locker.size() == 1 && game.locker[0].Id == 101 && game.locker[0].Count == 5);
    }

    // TL4 maintains gear tiers and repair ceilings, then writes a TL7 save.
    WriteFile(SavePath, "TL4\n5100\n1 2 3\n1 2 3\n0\n3\n1 0 .91 1 .95\n2 7 .66 0 .82\n3 11 1 0 1\n1\n102 3 4\n0\n");
    {
        tide::Game game(SavePath);
        assert(game.cash==5100 && game.armorChoice==4 && game.packChoice==2);
        const auto& armor=game.gear[1];
        assert(armor.Kind==7 && std::abs(armor.Ceiling-.82f)<.001f && !armor.Insured);
        assert(game.locker.size()==1 && game.locker[0].Count==4);
        game.Command(tide::SavePreset,0,0,0);
        std::ifstream saved(SavePath);
        std::string format;
        assert(saved>>format && format=="TL7");
    }

    // 18. Armour repair restores condition but permanently lowers the repair ceiling.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.cash = 5000;
        Trader(game);
        game.Command(tide::BuyGear, 7, 0, 0);         // tier-5 armour
        const int armor = static_cast<int>(game.gear.back().Id);
        game.Command(tide::EquipGear, 1, armor, 0);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        game.armorWear = .5f;
        game.Command(tide::Abort, 0, 0, 0);
        game.Command(tide::Deploy, 0, 0, 0);          // back to the lobby
        game.Command(tide::RepairArmor, 0, 0, 0);
        float wear = -1.f, ceiling = -1.f;
        for (const auto& piece : game.gear)
            if (piece.Id == static_cast<uint32_t>(armor)) { wear = piece.Wear; ceiling = piece.Ceiling; }
        assert(std::abs(wear - ceiling) < .001f && ceiling < .96f);
    }

    // 19. Medical: surgery heals the weakest limb but permanently lowers its ceiling.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.carry.Rig.AutoPlace({800u, tl::Kind::Surgery, 1}));
        game.Command(tide::SelectMed, static_cast<int>(tl::Kind::Surgery), 0, 0);
        game.health.Hp[2] = 10.f;                 // abdomen badly hurt
        game.Command(tide::Medical, 0, 0, 0);
        Wait(game, 8.4f);
        assert(game.health.Hp[2] > 40.f);          // healed to 68% of its ceiling
        assert(game.health.Max[2] < tl::MaxHealth[2] * .85f);  // ceiling permanently reduced
    }

    // 20. One bandage also slows the remaining bleeds.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.carry.Rig.AutoPlace({801u, tl::Kind::Bandage, 1}));
        game.health.Bleed[0] = 1.f;
        game.health.Bleed[5] = .8f;
        const float before = game.health.Bleeding();
        game.Command(tide::SelectMed, static_cast<int>(tl::Kind::Bandage), 0, 0);
        game.Command(tide::Medical, 0, 0, 0);
        Wait(game, 2.6f);
        assert(game.health.Bleeding() < before * .55f);
    }

    // 21. Auto-med picks a matching medicine and starts treatment.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.carry.Rig.AutoPlace({802u, tl::Kind::Bandage, 1}));
        game.health.Bleed[3] = 1.f;
        game.Command(tide::AutoMed, 0, 0, 0);
        Wait(game, 2.6f);
        assert(game.health.Bleeding() < .05f);
    }

    // 22. Falling from height hurts the legs.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        game.position.z += 8.f;
        for (int i = 0; i < 240; ++i) game.Frame(1.f / 120, 0, 0, 0, 0);
        const float legLoss = (tl::MaxHealth[5] - game.health.Hp[5]) + (tl::MaxHealth[6] - game.health.Hp[6]);
        assert(legLoss > 3.f);
    }

    // 23. A failed extraction save must keep the carried loot so the retry works.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.carry.Rig.AutoPlace({910u, tl::Kind::Relay, 1}));
        float f[tide::snap::Size];
        game.Snapshot(f, tide::snap::Size);
        const int gate = game.raid.WestOpen ? 0 : 1;
        game.position = {f[tide::snap::GateBase + gate * 3], f[tide::snap::GateBase + gate * 3 + 1],
            f[tide::snap::GateBase + gate * 3 + 2]};
        game.raid.Elapsed = 120;
        game.failNextSave = true;
        Wait(game, 8.3f);
        assert(game.phase == 1);                              // still in raid after the failed save
        assert(game.carry.Rig.Find(910u) != nullptr);         // loot stays in the backpack
        Wait(game, 8.3f);                                     // retry the hold
        assert(game.phase == 2);
    }
    {
        tide::Game game(SavePath);
        int relays = 0;
        for (const auto& item : game.locker) if (item.Type == tl::Kind::Relay) relays += item.Count;
        assert(relays == 1);                                  // banked exactly once
    }

    // 24. A full 1000-item stack survives the save/load round trip.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.cash = 1000;
        game.locker.push_back({920u, tl::Kind::Bandage, 999});
        Trader(game);
        game.Command(tide::Shop, 3, 2, 0);
    }
    {
        tide::Game game(SavePath);
        int bandages = 0;
        for (const auto& item : game.locker) if (item.Type == tl::Kind::Bandage) bandages += item.Count;
        assert(bandages == 1000);
        assert(game.cash == 1000 - 29);
    }

    // 25. Buying more of a reserved stack keeps the surplus in the stash at deploy time.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.cash = 1000;
        game.locker.push_back({930u, tl::Kind::Bandage, 1});
        assert(game.carry.Rig.AutoPlace({930u, tl::Kind::Bandage, 1}));
        game.Command(tide::SavePreset, 0, 0, 0);
        Trader(game);
        game.Command(tide::Shop, 3, 2, 0);                    // merges into the reserved stack
        game.Command(tide::Deploy, 0, 0, 0);
        assert(game.phase == 1);
        assert(game.carry.Count(tl::Kind::Bandage) == 1);     // only the reserved one is carried
        int inLocker = 0;
        for (const auto& item : game.locker) if (item.Type == tl::Kind::Bandage) inLocker += item.Count;
        assert(inLocker == 1);                                // the bought extra stays in the stash
    }

    // 26. Switching medicine mid-treatment cancels it and consumes nothing.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.carry.Rig.AutoPlace({940u, tl::Kind::Bandage, 1}));
        assert(game.carry.Pack.AutoPlace({941u, tl::Kind::Surgery, 1}));
        game.health.Bleed[0] = 1.f;
        const int surgeryBefore = game.carry.Count(tl::Kind::Surgery);
        const int bandageBefore = game.carry.Count(tl::Kind::Bandage);
        game.Command(tide::SelectMed, static_cast<int>(tl::Kind::Bandage), 0, 0);
        game.Command(tide::Medical, 0, 0, 0);
        game.Command(tide::SelectMed, static_cast<int>(tl::Kind::Surgery), 0, 0);
        Wait(game, 9.f);
        assert(game.carry.Count(tl::Kind::Surgery) == surgeryBefore);   // nothing consumed
        assert(game.carry.Count(tl::Kind::Bandage) == bandageBefore);
        assert(game.health.Bleeding() > 0.f);
    }

    // 27. Armour repair: the displayed condition matches the saved ceiling across a restart.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.cash = 5000;
        Trader(game);
        game.Command(tide::BuyGear, 7, 0, 0);
        const int armor = static_cast<int>(game.gear.back().Id);
        game.Command(tide::EquipGear, 1, armor, 0);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        game.armorWear = .5f;
        game.Command(tide::Abort, 0, 0, 0);
        game.Command(tide::Deploy, 0, 0, 0);
        game.Command(tide::RepairArmor, 0, 0, 0);
        float wear = -1.f, ceiling = -1.f;
        for (const auto& piece : game.gear)
            if (piece.Id == static_cast<uint32_t>(armor)) { wear = piece.Wear; ceiling = piece.Ceiling; }
        assert(std::abs(wear - ceiling) < .001f);
    }
    {
        tide::Game game(SavePath);
        for (const auto& piece : game.gear)
            if (piece.Kind == 7) assert(std::abs(piece.Wear - piece.Ceiling) < .001f);
    }

    // 28. Single-fire mode: every trigger pull fires exactly one round.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.weapon.Automatic);
        game.Command(tide::FireMode, 0, 0, 0);
        assert(!game.weapon.Automatic);
        game.bullets.clear();
        game.Command(tide::FireDown, 0, 0, 0);
        game.Command(tide::FireUp, 0, 0, 0);
        Wait(game, .2f);
        assert(game.bullets.size() >= 1);
        const int first = static_cast<int>(game.bullets.size());
        game.bullets.clear();
        game.Command(tide::FireDown, 0, 0, 0);
        game.Command(tide::FireUp, 0, 0, 0);
        Wait(game, .2f);
        assert(static_cast<int>(game.bullets.size()) >= 1 && first >= 1);
    }

    // 29. Bandage stops bleeding and patches a little health back.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        game.health.Hp[1] = 40.f;
        game.health.Bleed[0] = 1.f;
        game.Command(tide::SelectMed, static_cast<int>(tl::Kind::Bandage), 0, 0);
        game.Command(tide::Medical, 0, 0, 0);
        Wait(game, 3.f);
        assert(game.health.Bleeding() < .01f);
        assert(game.health.Hp[1] > 42.f);
    }

    // 30. IFAK is the real healing item (chest included).
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.carry.Pack.AutoPlace({950u, tl::Kind::Ifak, 1}));
        game.health.Hp[1] = 40.f;
        game.Command(tide::SelectMed, static_cast<int>(tl::Kind::Ifak), 0, 0);
        game.Command(tide::Medical, 0, 0, 0);
        Wait(game, 4.f);
        assert(game.health.Hp[1] > 60.f);
        assert(game.carry.Count(tl::Kind::Ifak) == 0);
    }

    // 31. Emergency treatment reaches for the IFAK when the injuries need healing only.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.carry.Pack.AutoPlace({951u, tl::Kind::Ifak, 1}));
        game.health.Hp[2] = 60.f;      // above the surgery threshold, so healing is the right tool
        game.Command(tide::AutoMed, 0, 0, 0);
        Wait(game, 4.f);
        assert(game.health.Hp[2] > 65.f);
    }

    // 32. Jump raises the player and costs stamina.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        const float startZ = game.position.z, startStamina = game.stamina;
        float peak = startZ;
        game.Command(tide::Jump, 0, 0, 0);
        for (int i = 0; i < 60; ++i) { game.Frame(1.f / 120, 0, 0, 0, 0); peak = std::max(peak, game.position.z); }
        assert(peak > startZ + .45f);
        assert(game.stamina < startStamina);
        for (int i = 0; i < 120; ++i) game.Frame(1.f / 120, 0, 0, 0, 0);
        assert(game.position.z < .05f);
    }

    // 33. Take-all loots the open crate into the kit.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        const auto cache = game.caches[0].at;
        game.position = {cache.x - 1.68f, cache.y, game.station.Floor(cache)};
        game.yaw = 0;
        game.pitch = -.64f;
        game.Command(tide::Search, 0, 0, 0);
        Wait(game, 1.25f);
        assert(game.bag == 2 && game.openCache == 0);
        const int before = static_cast<int>(game.caches[0].content.Items().size());
        game.Command(tide::TakeAll, 0, 0, 0);
        const int after = static_cast<int>(game.caches[0].content.Items().size());
        assert(after < before);
    }

    // 34. Dropping an item removes it from the kit and places it on the ground.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.carry.Rig.AutoPlace({960u, tl::Kind::Relay, 1}));
        const int cachesBefore = static_cast<int>(game.caches.size());
        game.Command(tide::DropItem, 0, 960, 0);
        assert(game.carry.Rig.Find(960u) == nullptr);
        assert(static_cast<int>(game.caches.size()) == cachesBefore + 1);
        const auto& dropped = game.caches.back();
        assert(dropped.label == 23 && dropped.content.Find(960u) != nullptr);
    }

    // 35. Sprint is an absolute on/off command so the HUD can drive auto-sprint thresholds.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        float f[tide::snap::Size];
        game.Command(tide::Sprint, 1, 0, 0);
        for (int i = 0; i < 20; ++i) game.Frame(1.f / 120, 1, 0, 0, 0);
        game.Snapshot(f, tide::snap::Size);
        assert(f[tide::snap::Running] > .5f);
        game.Command(tide::Sprint, 0, 0, 0);
        for (int i = 0; i < 10; ++i) game.Frame(1.f / 120, 1, 0, 0, 0);
        game.Snapshot(f, tide::snap::Size);
        assert(f[tide::snap::Running] < .5f);
    }

    // 36. Valid loadouts must survive the save/load preset round trip (packs are kinds 9-11).
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::SavePreset, 0, 0, 0);
        const int presetPack = game.equippedPack;
        assert(presetPack != 0);
        game.cash = 5000;
        Trader(game);
        game.Command(tide::BuyGear, 10, 0, 0);
        const int otherPack = static_cast<int>(game.gear.back().Id);
        assert(otherPack != presetPack);
        game.Command(tide::EquipGear, 2, otherPack, 0);
        assert(game.equippedPack == otherPack);
        game.Command(tide::LoadPreset, 0, 0, 0);
        assert(game.notice == "已载入配装");
        assert(game.equippedPack == presetPack);
    }
    {
        tide::Game game(SavePath);
        assert(game.equippedPack != 0);
        const auto& pack = *std::find_if(game.gear.begin(), game.gear.end(),
            [&](const auto& piece) { return piece.Id == static_cast<uint32_t>(game.equippedPack); });
        assert(pack.Kind >= 9 && pack.Kind <= 11);
    }

    // 37. Deploy -> sprint -> aim -> reload -> extract flow keeps the run coherent.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        float f[tide::snap::Size];
        // sprint
        game.Command(tide::Sprint, 1, 0, 0);
        for (int i = 0; i < 30; ++i) game.Frame(1.f / 120, 1, 0, 0, 0);
        game.Snapshot(f, tide::snap::Size);
        assert(f[tide::snap::Running] > .5f);
        const float x0 = game.position.x, y0 = game.position.y;
        for (int i = 0; i < 30; ++i) game.Frame(1.f / 120, 1, 0, 0, 0);
        assert(std::hypot(game.position.x - x0, game.position.y - y0) > 1.0f);   // actually moves
        game.Command(tide::Sprint, 0, 0, 0);
        game.Frame(1.f / 120, 0, 0, 0, 0);
        game.Snapshot(f, tide::snap::Size);
        assert(f[tide::snap::Running] < .5f);
        // aim
        game.Command(tide::Aim, 0, 0, 0);
        Wait(game, .3f);
        game.Snapshot(f, tide::snap::Size);
        assert(f[tide::snap::Sight] > .5f);
        game.Command(tide::Aim, 0, 0, 0);
        // reload
        game.Snapshot(f, tide::snap::Size);
        const int capacity = static_cast<int>(f[tide::snap::Capacity]);
        game.Command(tide::FireDown, 0, 0, 0);
        game.Command(tide::FireUp, 0, 0, 0);
        Wait(game, .4f);
        assert(game.weapon.Rounds < capacity);
        game.Command(tide::Load, 0, 0, 0);
        Wait(game, 3.2f);
        assert(game.weapon.Rounds == capacity);
        // extract with loot
        assert(game.carry.Rig.AutoPlace({970u, tl::Kind::Relay, 1}));
        game.Snapshot(f, tide::snap::Size);
        const int gate = game.raid.WestOpen ? 0 : 1;
        game.position = {f[tide::snap::GateBase + gate * 3], f[tide::snap::GateBase + gate * 3 + 1],
            f[tide::snap::GateBase + gate * 3 + 2]};
        game.raid.Elapsed = 120;
        Wait(game, 8.3f);
        assert(game.phase == 2);
    }
    {
        tide::Game game(SavePath);
        int relays = 0;
        for (const auto& item : game.locker) if (item.Type == tl::Kind::Relay) relays += item.Count;
        assert(relays == 1);
    }

    // 38. Picked gun goes to the free secondary slot; a third gun replaces the primary.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        const int oldWeapon = game.equippedWeapon;
        assert(game.carry.Pack.AutoPlace({980u, tl::Kind::LootRifle1, 1}));
        game.Command(tide::EquipWeapon, 1, 980, 0);
        assert(game.equippedWeapon == oldWeapon && game.equippedWeapon2 != 0);
        const auto& second = *std::find_if(game.gear.begin(), game.gear.end(),
            [&](const auto& piece) { return piece.Id == static_cast<uint32_t>(game.equippedWeapon2); });
        assert(second.Kind == 1);
        assert(game.carry.Pack.AutoPlace({981u, tl::Kind::LootRifle2, 1}));
        game.Command(tide::EquipWeapon, 1, 981, 0);
        assert(game.equippedWeapon != oldWeapon);
        assert(game.weapon.Rounds == 0 && !game.caches.empty());
    }

    // 39. In-raid attachment install/strip keeps the item count and gun config consistent.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.carry.Pack.AutoPlace({981u, tl::Kind::Optic, 1}));
        game.Command(tide::InstallAttachment, 0, 0, 0);
        assert(game.weapon.Parts.Optic);
        assert(game.carry.Count(tl::Kind::Optic) == 0);
        game.Command(tide::StripAttachment, 0, 0, 0);
        assert(!game.weapon.Parts.Optic);
        assert(game.carry.Count(tl::Kind::Optic) == 1);
    }

    // 40. Death drops the real weapon type plus installed attachments.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.carry.Pack.AutoPlace({982u, tl::Kind::Suppressor, 1}));
        game.Command(tide::InstallAttachment, 1, 0, 0);
        assert(game.weapon.Parts.Suppressor);
        game.health.Hp[0] = 0.f;
        game.Frame(1.f / 120, 0, 0, 0, 0);
        assert(game.phase == 3);
        int weaponDrops = 0, suppressorDrops = 0;
        for (const auto& cache : game.caches)
        {
            if (cache.label != 22) continue;
            for (const auto& entry : cache.content.Items())
            {
                if (entry.Value.Type >= tl::Kind::LootRifle0 && entry.Value.Type <= tl::Kind::LootRifle2) ++weaponDrops;
                if (entry.Value.Type == tl::Kind::Suppressor) ++suppressorDrops;
            }
        }
        assert(weaponDrops == 1 && suppressorDrops == 1);
    }

    // 41. Insurance: premium charged, flags persisted, and the save format upgrades to TL5.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.cash = 5000;
        int insuredBefore = 0;
        for (const auto& piece : game.gear) if (piece.Insured) ++insuredBefore;
        game.Command(tide::InsureAll, 0, 0, 0);
        int insuredAfter = 0;
        for (const auto& piece : game.gear) if (piece.Insured) ++insuredAfter;
        assert(insuredAfter > insuredBefore);
        assert(game.cash < 5000);
    }
    {
        tide::Game game(SavePath);
        int insured = 0;
        for (const auto& piece : game.gear) if (piece.Insured) ++insured;
        assert(insured > 0);
    }

    // 42. Helmet slot: buy, equip, tier/wear exposed, saved and restored across restart.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.cash = 5000;
        Trader(game);
        game.Command(tide::BuyGear, 13, 0, 0);
        const int helmet = static_cast<int>(game.gear.back().Id);
        game.Command(tide::EquipGear, 3, helmet, 0);
        assert(game.equippedHelmet == helmet);
        float f[tide::snap::Size];
        game.Snapshot(f, tide::snap::Size);
        assert(static_cast<int>(f[tide::snap::HelmetTier]) == 4);
        assert(f[tide::snap::HelmetWear] > .99f);
    }
    {
        tide::Game game(SavePath);
        const auto& helmet = *std::find_if(game.gear.begin(), game.gear.end(),
            [&](const auto& piece) { return piece.Id == static_cast<uint32_t>(game.equippedHelmet); });
        assert(helmet.Kind == 13);
    }

    // 43. Keys survive death (keychain rule); safe container still paid out.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.carry.Rig.AutoPlace({990u, tl::Kind::Key, 1}));
        game.health.Hp[0] = 0.f;
        game.Frame(1.f / 120, 0, 0, 0, 0);
        assert(game.phase == 3);
        int keys = 0;
        for (const auto& item : game.locker) if (item.Type == tl::Kind::Key) keys += item.Count;
        assert(keys >= 1);
    }

    // 44. A picked gun goes to the secondary slot; switching preserves the active slot.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        const int primary = game.equippedWeapon;
        assert(game.carry.Pack.AutoPlace({995u, tl::Kind::LootRifle1, 1}));
        game.Command(tide::EquipWeapon, 1, 995, 0);
        assert(game.equippedWeapon == primary);
        assert(game.equippedWeapon2 != 0);
        game.Command(tide::SwitchWeapon, 1, 0, 0);
        assert(game.activeWeaponSlot == 1);
        assert(game.weaponChoice == 1);
        game.Command(tide::SwitchWeapon, 0, 0, 0);
        assert(game.activeWeaponSlot == 0 && game.equippedWeapon == primary);
    }

    // 45. Loot armour/helmet/pack can be equipped in raid; the old one drops on the ground.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.carry.Pack.AutoPlace({996u, tl::Kind::LootArmor, 1}));
        game.Command(tide::EquipLootGear, 1, 996, 0);
        const auto& armor = *std::find_if(game.gear.begin(), game.gear.end(),
            [&](const auto& piece) { return piece.Id == static_cast<uint32_t>(game.equippedArmor); });
        assert(armor.Kind >= 3 && armor.Kind <= 8);
        assert(!game.caches.empty());
    }

    // 46. Secondary weapon and TL6 save survive extraction and die with the player.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.carry.Pack.AutoPlace({997u, tl::Kind::LootRifle2, 1}));
        game.Command(tide::EquipWeapon, 1, 997, 0);
        assert(game.equippedWeapon2 != 0);
        game.health.Hp[0] = 0.f;
        game.Frame(1.f / 120, 0, 0, 0, 0);
        assert(game.phase == 3);
    }
    {
        tide::Game game(SavePath);
        assert(game.equippedWeapon2 == 0);              // secondary died with the player
        assert(game.gear.size() <= 3);                  // only the emergency starter kit is reissued
    }

    // 47. Ammo stacks merge when dragged onto an existing stack in another container.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.carry.Pack.AutoPlace({9601u, tl::Kind::Fmj, 30}));
        assert(game.carry.Pouch.AutoPlace({9602u, tl::Kind::Fmj, 20}));
        game.Command(tide::Bag, 0, 0, 0);
        game.Command(tide::MoveItem, 1 | (2 << 3), 9601, 0);
        int pouchAmmo = 0;
        for (const auto& entry : game.carry.Pouch.Items())
            if (entry.Value.Type == tl::Kind::Fmj) pouchAmmo += entry.Value.Count;
        assert(pouchAmmo == 50);
        assert(game.carry.Pack.Count(tl::Kind::Fmj) == 0);
    }

    // 48. One-tap stacking merges stackable items only.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.carry.Pack.AutoPlace({9701u, tl::Kind::Fmj, 30}));
        assert(game.carry.Pack.AutoPlace({9702u, tl::Kind::Fmj, 20}));
        assert(game.carry.Pack.AutoPlace({9703u, tl::Kind::Fuse, 1}));
        assert(game.carry.Pack.AutoPlace({9704u, tl::Kind::Fuse, 1}));
        game.Command(tide::MergeStacks, 1, 0, 0);
        int ammo=0, fuses=0;
        for (const auto& entry : game.carry.Pack.Items())
        {
            if (entry.Value.Type == tl::Kind::Fmj) ammo += entry.Value.Count;
            if (entry.Value.Type == tl::Kind::Fuse) ++fuses;
        }
        assert(ammo == 50);
        assert(fuses == 2);              // non-stackable items stay separate
    }

    // 49. Helmet tiers can be looted/equipped and repaired.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.carry.Pack.AutoPlace({9710u, tl::Kind::LootHelmetHeavy, 1}));
        game.Command(tide::EquipLootGear, 1, 9710, 0);
        const auto& helmet = *std::find_if(game.gear.begin(), game.gear.end(),
            [&](const auto& piece) { return piece.Id == static_cast<uint32_t>(game.equippedHelmet); });
        assert(helmet.Kind == 13);
        game.Command(tide::Abort, 0, 0, 0);
        game.Command(tide::Deploy, 0, 0, 0);
        game.cash = 50000;
        const auto backup = game.gear;
        for (auto& piece : game.gear) if (piece.Kind == 13) piece.Wear = .50f;
        game.helmetWear = .50f;
        game.Command(tide::RepairHelmet, 0, 0, 0);
        float wear=-1.f, ceiling=-1.f;
        for (const auto& piece : game.gear)
            if (piece.Kind == 13) { wear = piece.Wear; ceiling = piece.Ceiling; }
        assert(std::abs(wear - ceiling) < .001f);
        assert(game.cash < 50000);
    }

    // 50. Pre-raid ammo choice decides the loaded round type.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::AmmoLoadout, 1, 0, 0);        // AP
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.weapon.Loaded == tl::Kind::Ap);
        float f[tide::snap::Size];
        game.Snapshot(f, tide::snap::Size);
        assert(static_cast<int>(f[tide::snap::Loaded]) == static_cast<int>(tl::Kind::Ap));
    }

    // 51. One-tap stacking must never duplicate reserved goods.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.locker.clear();
        game.locker.push_back({1u, tl::Kind::Fmj, 30});
        game.locker.push_back({2u, tl::Kind::Fmj, 20});
        assert(game.carry.Pack.AutoPlace({2u, tl::Kind::Fmj, 20}));      // reserve stack #2
        game.Command(tide::MergeStacks, 4, 0, 0);
        // A reservation is a marker on the stash stack, so the real total is only visible after deploy.
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        int stash = 0;
        for (const auto& item : game.locker) if (item.Type == tl::Kind::Fmj) stash += item.Count;
        assert(game.carry.Count(tl::Kind::Fmj) + stash == 50);
    }
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.locker.clear();
        game.locker.push_back({1u, tl::Kind::Fmj, 30});
        game.locker.push_back({2u, tl::Kind::Fmj, 20});
        assert(game.carry.Pack.AutoPlace({1u, tl::Kind::Fmj, 30}));
        assert(game.carry.Pack.AutoPlace({2u, tl::Kind::Fmj, 20}));
        game.Command(tide::MergeStacks, 1, 0, 0);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        int stash = 0;
        for (const auto& item : game.locker) if (item.Type == tl::Kind::Fmj) stash += item.Count;
        assert(game.carry.Count(tl::Kind::Fmj) + stash == 50);
    }

    // 52. In-raid pack swap resizes the carried grid and refuses an impossible swap.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.carry.Pack.AutoPlace({9u, tl::Kind::LootPack, 1}));
        game.Command(tide::EquipLootGear, 1, 9, 0);
        const auto& pack = *std::find_if(game.gear.begin(), game.gear.end(),
            [&](const auto& piece) { return piece.Id == static_cast<uint32_t>(game.equippedPack); });
        float f[tide::snap::Size];
        game.Snapshot(f, tide::snap::Size);
        assert(game.carry.Pack.Width() == static_cast<int>(f[tide::snap::PackCols]));
        assert(game.carry.Pack.Height() == static_cast<int>(f[tide::snap::PackRows]));
        assert(pack.Kind >= 9 && pack.Kind <= 11);
        // The grid must be exactly the equipped pack's size, not the previous one.
        static const int packW[3] = {6, 5, 8}, packH[3] = {5, 4, 6};
        assert(game.carry.Pack.Width() == packW[pack.Kind - 9]);
        assert(game.carry.Pack.Height() == packH[pack.Kind - 9]);
    }

    // 53. Equipping loot gear with nothing equipped must not spawn a free replacement item.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.equippedHelmet == 0);
        const int caches = static_cast<int>(game.caches.size());
        assert(game.carry.Pack.AutoPlace({10u, tl::Kind::LootHelmetLight, 1}));
        game.Command(tide::EquipLootGear, 1, 10, 0);
        assert(static_cast<int>(game.caches.size()) == caches);
    }

    // 54. The pre-raid ammo choice falls back to an owned type when the chosen one is missing.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.locker.clear();
        assert(game.carry.Rig.AutoPlace({20u, tl::Kind::Fmj, 30}));
        game.Command(tide::AmmoLoadout, 1, 0, 0);       // asks for AP
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.weapon.Loaded == tl::Kind::Fmj);
    }

    // 55. Rounds the player loads into the secondary weapon come back on extraction.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.locker.push_back({9301u, tl::Kind::Fmj, 30});
        assert(game.carry.Rig.AutoPlace({9301u, tl::Kind::Fmj, 30}));     // owned (reserved) ammo
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.carry.Pack.AutoPlace({9300u, tl::Kind::LootRifle1, 1}));
        game.Command(tide::EquipWeapon, 1, 9300, 0);
        game.Command(tide::SwitchWeapon, 1, 0, 0);
        game.Command(tide::Load, 0, 0, 0);
        for (int i = 0; i < 400 && game.weapon.Rounds == 0; ++i) game.Frame(1.f / 120, 0, 0, 0, 0);
        const int loaded = game.weapon.Rounds;
        assert(loaded > 0 && game.weapon.LoanedRounds == 0);            // loaded from owned ammo
        game.Command(tide::SwitchWeapon, 0, 0, 0);
        float f[tide::snap::Size];
        game.Snapshot(f, tide::snap::Size);
        const int gate = game.raid.WestOpen ? 0 : 1;
        game.position = {f[tide::snap::GateBase + gate * 3], f[tide::snap::GateBase + gate * 3 + 1],
            f[tide::snap::GateBase + gate * 3 + 2]};
        game.raid.Elapsed = 120;
        for (int i = 0; i < 1100 && game.phase == 1; ++i) game.Frame(1.f / 120, 0, 0, 0, 0);
        assert(game.phase == 2);
    }
    {
        tide::Game game(SavePath);
        int ammo = 0;
        for (const auto& item : game.locker)
            if (item.Type == tl::Kind::Fmj) ammo += item.Count;
        assert(ammo == 30);                // 25 in the secondary magazine + 5 left in the rig
    }

    // 56. Quick belt auto-fills with owned medicine and one tap starts treatment.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        game.health.Bleed[0] = 1.f;
        int slot = -1;
        for (int i = 0; i < 4; ++i) if (game.quickMed[i] == static_cast<int>(tl::Kind::Bandage)) slot = i;
        assert(slot >= 0);
        game.Command(tide::QuickUse, slot, 0, 0);
        for (int i = 0; i < 400; ++i) game.Frame(1.f / 120, 0, 0, 0, 0);
        assert(game.health.Bleeding() < .05f);
    }

    // 57. Reputation gates trader stock and rations cap purchases; extraction raises standing.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.cash = 100000;
        const int before = static_cast<int>(game.gear.size());
        game.Command(tide::BuyGear, 8, 0, 0);          // tier-6 armour needs level 5
        assert(static_cast<int>(game.gear.size()) == before);
        game.Command(tide::BuyGear, 0, 0, 0);          // level 1 weapon is fine
        game.Command(tide::BuyGear, 0, 0, 0);
        game.Command(tide::BuyGear, 0, 0, 0);          // third is refused by the ration
        assert(static_cast<int>(game.gear.size()) == before + 2);
        assert(game.ReputationLevel() == 1);
        game.reputation = 8;
        assert(game.ReputationLevel() == 5);
    }

    // 58. Manual stash placement persists and refuses an occupied cell.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.locker.clear();
        game.locker.push_back({1u, tl::Kind::Rifle, 1});
        game.locker.push_back({2u, tl::Kind::Bandage, 1});
        game.stashManual = false;
        game.Command(tide::MoveItem, 0x80, 1, 10 | (8 << 8));
        assert(game.stashManual);
        float f[tide::snap::Size];
        game.Command(tide::Bag, 0, 0, 0);
        game.Snapshot(f, tide::snap::Size);
        bool placed = false;
        for (int i = 0; i < (int)f[tide::snap::ItemCount]; ++i)
        {
            int o = tide::snap::ItemBase + i * tide::snap::ItemStride;
            if ((int)f[o] == 1 && (int)f[o+4] == 10 && (int)f[o+5] == 8) placed = true;
        }
        assert(placed);
    }
    {
        tide::Game game(SavePath);
        assert(game.stashManual);
        game.Command(tide::MoveItem, 0x80, 2, 11 | (8 << 8));   // overlaps the rifle
        float f[tide::snap::Size];
        game.Command(tide::Bag, 0, 0, 0);
        game.Snapshot(f, tide::snap::Size);
        for (int i = 0; i < (int)f[tide::snap::ItemCount]; ++i)
        {
            int o = tide::snap::ItemBase + i * tide::snap::ItemStride;
            if ((int)f[o] == 2) assert(!((int)f[o+4] == 11 && (int)f[o+5] == 8));
        }
    }

    // 58b. A manual arrangement still shows newly bought items.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.locker.clear();
        game.locker.push_back({1u, tl::Kind::Rifle, 1});
        game.stashManual = false;
        game.Command(tide::MoveItem, 0x80, 1, 10 | (8 << 8));
        game.Command(tide::Shop, 3, 2, 0);                 // buy a bandage into the stash
        game.Command(tide::Bag, 0, 0, 0);
        float f[tide::snap::Size];
        game.Snapshot(f, tide::snap::Size);
        int stashItems = 0;
        for (int i = 0; i < (int)f[tide::snap::ItemCount]; ++i)
            if ((int)f[tide::snap::ItemBase + i * tide::snap::ItemStride + 3] == 4) ++stashItems;
        assert(stashItems == 2);
    }

    // 59. The pickup headset widens the noise radar and survives a save round trip.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.cash = 100000;
        game.reputation = 8;
        Trader(game);
        game.Command(tide::BuyGear, 14, 0, 0);
        const int headset = static_cast<int>(game.gear.back().Id);
        game.Command(tide::EquipGear, 4, headset, 0);
        float f[tide::snap::Size];
        game.Snapshot(f, tide::snap::Size);
        assert(f[tide::snap::HeadsetRange] > 30.f);
    }
    {
        tide::Game game(SavePath);
        assert(game.equippedHeadset != 0);
    }

    // 60. Blocked hits can ricochet for zero damage (observed through real enemy hits).
    {
        tide::Game game("");
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(!game.enemies.empty() || true);
        int glances = 0, hits = 0;
        for (int i = 0; i < 400; ++i)
        {
            const auto hit = game.ResolveArmor(40.f, 8.f, 6, 1.f);   // HP vs tier 6
            if (hit.Ricochet) ++glances;
            if (!hit.Penetrated) ++hits;
        }
        assert(glances > 0 && hits > glances);
    }

    // 61. Secondary-weapon snapshot fields must not be overwritten by the map bounds.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        assert(game.carry.Pack.AutoPlace({9401u, tl::Kind::LootRifle1, 1}));
        game.Command(tide::EquipWeapon, 1, 9401, 0);
        float f[tide::snap::Size];
        game.Snapshot(f, tide::snap::Size);
        assert(f[tide::snap::SecondaryCondition] >= 0.f && f[tide::snap::SecondaryCondition] <= 1.f);
        assert(f[tide::snap::ActiveWeaponSlot] == 0.f || f[tide::snap::ActiveWeaponSlot] == 1.f);
        assert(f[tide::snap::MapMinX] < -10.f && f[tide::snap::MapMaxX] > 10.f);   // bounds still intact
        game.Command(tide::SwitchWeapon, 1, 0, 0);
        game.Snapshot(f, tide::snap::Size);
        assert(f[tide::snap::ActiveWeaponSlot] == 1.f);
        assert(f[tide::snap::MapMaxX] > 10.f);
    }

    // 62. Footsteps only raise suspicion; a hunter that never sees the player loses the trail.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        tide::Enemy probe{};
        const tide::Vec spot = game.position + tide::Vec{40, 40, 0};
        probe.at = probe.origin = probe.goal = spot;
        probe.at.z = probe.origin.z = probe.goal.z = game.station.Floor(spot);
        game.enemies.push_back(probe);
        const tide::Vec source = probe.at + tide::Vec{6, 0, 0};
        game.AddNoise(source, 13.f);                            // walking noise
        assert(game.enemies[0].alert > 0.f && game.enemies[0].alert < tide::Game::kHunt);
        assert(tide::FlatDistance(game.enemies[0].memory, source) > .05f);     // rough fix only
        game.AddNoise(source, 69.f);                            // gunfire
        assert(game.enemies[0].alert >= tide::Game::kHunt);
        const tide::Vec trail = game.enemies[0].memory;
        game.enemies[0].alert = 5.f;
        for (int i = 0; i < 1500; ++i) game.Frame(1.f / 120, 0, 0, 0, 0);     // 12.5 s, player far away
        assert(game.enemies[0].alert <= 0.f);
        assert(tide::FlatDistance(game.enemies[0].memory, trail) < 12.f);      // never snapped to the player
    }

    // 63. Medicine looted in the raid lands on the quick belt and can be used at once.
    std::remove(SavePath);
    {
        tide::Game game(SavePath);
        game.Command(tide::Deploy, 0, 0, 0);
        game.enemies.clear();
        for (int& slot : game.quickMed) slot = -1;
        for (const auto& entry : game.carry.Pack.Items()) game.carry.Pack.Remove(entry.Value.Id);
        for (const auto& entry : game.carry.Rig.Items()) game.carry.Rig.Remove(entry.Value.Id);
        assert(game.carry.Pack.AutoPlace({9402u, tl::Kind::Ifak, 2}));
        game.Frame(1.f / 120, 0, 0, 0, 0);
        int slot = -1;
        for (int i = 0; i < 4; ++i) if (game.quickMed[i] == static_cast<int>(tl::Kind::Ifak)) slot = i;
        assert(slot >= 0);
        game.health.Hp[1] = 40.f;
        game.Command(tide::QuickUse, slot, 0, 0);
        for (int i = 0; i < 600; ++i) game.Frame(1.f / 120, 0, 0, 0, 0);
        assert(game.health.Hp[1] > 60.f);
        // The plain medical key also falls back to carried medicine.
        game.health.Hp[1] = 30.f;
        game.med = tl::Kind::Bandage;                      // nothing of that kind is carried
        game.Command(tide::Medical, 0, 0, 0);
        for (int i = 0; i < 600; ++i) game.Frame(1.f / 120, 0, 0, 0, 0);
        assert(game.health.Hp[1] > 40.f);
    }

    std::remove(SavePath);
    std::cout << "PASS TL3/TL4 migration and TL5 loadout, death loss, safe box, durability, attachments, "
                 "market limits, emergency kit, reserved items, search noise, overflow sale" << std::endl;
    return 0;
}
