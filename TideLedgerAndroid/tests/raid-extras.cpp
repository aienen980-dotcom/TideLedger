#include "raid.hpp"

#include <cassert>
#include <cmath>
#include <iostream>

// Trader standing and rations are progression rules; tests that just need stock unlock them.
static void Trader(tide::Game& game)
{
    game.reputation = 10;
    for (int& b : game.bought) b = 0;
    for (int& b : game.gearBought) b = 0;
}


// Regression checks for the 0.4.x-0.12.x extensions: abort action, extended snapshot fields,
// repair, attachment purchase/installation and the new loadout snapshot block.

int main()
{
    float f[tide::snap::Size];

    tide::Game game("");
    game.Snapshot(f, tide::snap::Size);
    assert(f[0] == 0.f);                          // preparation area
    assert(static_cast<int>(f[tide::snap::GearCount]) >= 3);  // starter gear is granted
    assert(static_cast<int>(f[tide::snap::EquippedWeaponId]) != 0);

    game.Command(tide::Deploy, 0, 0, 0);
    game.Frame(1.f / 120, 0, 0, 0, 0);
    game.Snapshot(f, tide::snap::Size);
    assert(f[0] == 1.f);
    assert(f[tide::snap::HurtTimer] == 0.f);
    assert(f[tide::snap::Kills] == 0.f);
    assert(f[tide::snap::Searched] == 0.f);
    assert(f[tide::snap::Elapsed] >= 0.f);

    game.Command(tide::Abort, 0, 0, 0);           // timeout/abandon keeps the loadout
    game.Snapshot(f, tide::snap::Size);
    assert(f[0] == 5.f);
    assert(static_cast<int>(f[tide::snap::EquippedWeaponId]) != 0);
    game.Command(tide::Deploy, 0, 0, 0);
    game.Snapshot(f, tide::snap::Size);
    assert(f[0] == 0.f);

    assert(f[tide::snap::HitSerial] == 0.f);
    assert(f[tide::snap::TracerCount] >= 0.f);
    game.Command(tide::ResetSave, 0, 0, 0);
    game.Snapshot(f, tide::snap::Size);
    assert(f[tide::snap::Cash] == 50000.f);

    // Market shortcut buys a bandage for 29 CR and merges repeat purchases.
    Trader(game);
    game.Command(tide::Shop, 3, 2, 0);
    game.Snapshot(f, tide::snap::Size);
    assert(f[tide::snap::Cash] == 50000.f - 29.f);

    // Repair writes the weapon condition back to the owned gear instance.
    game.cash = 500;
    game.Command(tide::Deploy, 0, 0, 0);
    game.enemies.clear();
    game.weapon.Condition = .40f;
    game.Command(tide::Abort, 0, 0, 0);
    game.Command(tide::Deploy, 0, 0, 0);          // back to the lobby
    game.Snapshot(f, tide::snap::Size);
    assert(f[tide::snap::WeaponCondition] < .45f);
    game.Command(tide::Repair, 0, 0, 0);
    game.Snapshot(f, tide::snap::Size);
    assert(f[tide::snap::WeaponCondition] > .99f);
    assert(f[tide::snap::Cash] == static_cast<float>(500 - 157));

    // Attachment purchase and installation are reflected in the snapshot block.
    game.cash = 1000;
    Trader(game);
    game.Command(tide::Shop, 18, 2, 0);           // buy an optic
    game.Snapshot(f, tide::snap::Size);
    assert(f[tide::snap::AttachCountBase] == 1.f);
    game.Command(tide::Attach, 0, 0, 0);
    game.Snapshot(f, tide::snap::Size);
    assert(f[tide::snap::AttachCountBase] == 0.f);
    assert((static_cast<int>(f[tide::snap::Parts]) & 1) != 0);
    game.Command(tide::Detach, 0, 0, 0);
    game.Snapshot(f, tide::snap::Size);
    assert(f[tide::snap::AttachCountBase] == 1.f);
    assert((static_cast<int>(f[tide::snap::Parts]) & 1) == 0);

    std::cout << "PASS abort action, reset save, repair, attachments and extended snapshot fields" << std::endl;
    return 0;
}
