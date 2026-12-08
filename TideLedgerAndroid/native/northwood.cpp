#include "raid.hpp"

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <vector>

namespace tide
{
namespace
{
// Engine material / mesh indices used by the woodland sample block.
enum : int
{
    BarkMaterial = 16,  // Silt: grey-brown conifer bark
    ShaleMaterial = 17, // Shale: rocks
    GrassMaterial = 18, // SaltGrass: scrub
    ShaleMesh = 24,
    GrassMesh = 25,
    WindbreakMesh = 26,
    SpruceYoung = 45,
    SpruceMid = 46,
    SpruceTall = 47,
    FirTree = 51,
    StumpMesh = 48,
    BoulderMesh = 49,
    MossyBoulderMesh = 50
};

constexpr float SampleX0 = -238.f, SampleX1 = -142.f;
constexpr float SampleY0 = -58.f, SampleY1 = 58.f;

} // namespace

void Station::BuildNorthwood()
{
    uint32_t rng = 0x4e4f5254u;
    auto random = [&]()
    {
        rng ^= rng << 13;
        rng ^= rng >> 17;
        rng ^= rng << 5;
        return static_cast<float>(rng & 65535u) / 65535.f;
    };
    auto ground = [&](Vec p)
    {
        p.z = terrain.Height(p.x, p.y);
        return p;
    };
    // Sink a prop into the terrain so sloped ground never opens a gap under it.
    auto addSunk = [&](Vec p, Vec size, float yaw, int material, int mesh, float sink)
    {
        Vec q = ground(p);
        q.z -= sink;
        shapes.push_back({q, size, yaw, 0, material, mesh, false});
    };
    // Trees and stumps are sunk deep enough that the trunk/root flare stays buried on
    // slopes. No add-on mounds: flat boxes read as crates, not as ground.
    auto addRooted = [&](Vec p, Vec size, float yaw, int material, int mesh, float sink)
    {
        Vec q = ground(p);
        q.z -= sink;
        shapes.push_back({q, size, yaw, 0, material, mesh, false});
    };

    // Keep spawn, gates and landmarks clear of trunks (kept in sync with maps.inc).
    const Vec spawn{-226.f, -54.f, 0};
    const std::array<Vec, 4> gates{{{ -218.f, 205.f, 0}, {-72.f, 188.f, 0}, {142.f, -178.f, 0}, {-182.f, -202.f, 0}}};
    auto clear = [&](Vec p)
    {
        if (FlatDistance(p, spawn) < 11.f) return true;
        for (const Vec& gate : gates) if (FlatDistance(p, gate) < 13.f) return true;
        if (FlatDistance(p, Vec{-150.f, -25.f, 0}) < 15.f) return true;  // ranger hut
        if (FlatDistance(p, Vec{-186.f, 40.f, 0}) < 12.f) return true;   // watchtower
        return false;
    };

    // 1. Dense mixed conifer stand: grid with jitter so rows never read.
    std::vector<Vec> trees;
    trees.reserve(260);
    constexpr float cell = 5.2f;
    for (float x = SampleX0; x < SampleX1; x += cell)
        for (float y = SampleY0; y < SampleY1; y += cell)
        {
            const Vec p{x + (random() - .5f) * cell * 1.5f, y + (random() - .5f) * cell * 1.5f, 0};
            if (p.x < SampleX0 || p.x > SampleX1 || p.y < SampleY0 || p.y > SampleY1) continue;
            if (clear(p)) continue;
            if (random() < .27f) continue; // clearings
            const float roll = random();
            const float yaw = random() * 6.2831853f;
            trees.push_back(p);
            if (roll < .16f)
            {
                const float s = .85f + random() * .13f;
                addRooted(p, {s, s, s}, yaw, 38, FirTree, .60f);
            }
            else if (roll < .58f)
            {
                const float s = .68f + random() * .14f;
                addRooted(p, {s, s, s}, yaw, 38, FirTree, .50f);
            }
            else if (roll < .86f)
            {
                const float s = .85f + random() * .5f;
                addRooted(p, {s * 1.1f, s * 1.1f, s * .9f}, yaw, BarkMaterial, SpruceYoung, .90f);
            }
            else if (roll < .94f)
            {
                const float s = .8f + random() * 1.6f;
                addSunk(p, {s * 1.4f, s * 1.2f, s * .8f}, yaw, ShaleMaterial, ShaleMesh, .45f);
            }
            else
            {
                const float s = .5f + random() * .7f;
                addSunk(p, {s, s, s}, yaw, GrassMaterial, GrassMesh, .08f);
            }
        }

    // 2. Undergrowth along the sample block skirt.
    for (int i = 0; i < 180; ++i)
    {
        const Vec p{SampleX0 + random() * (SampleX1 - SampleX0), SampleY0 + random() * (SampleY1 - SampleY0), 0};
        if (clear(p)) continue;
        const float s = .42f + random() * .6f;
        addSunk(p, {s * 1.3f, s, s * .7f}, random() * 6.2831853f, GrassMaterial, GrassMesh, .08f);
    }

    // 2b. Grass tufts between trunks so the floor never reads as bare ground.
    for (int i = 0; i < 260; ++i)
    {
        const Vec p{SampleX0 + random() * (SampleX1 - SampleX0), SampleY0 + random() * (SampleY1 - SampleY0), 0};
        const float s = .3f + random() * .45f;
        addSunk(p, {s * 1.2f, s * 1.2f, s}, random() * 6.2831853f, GrassMaterial, GrassMesh, .06f);
    }

    // 2d. Fallen stumps and granite boulders layer the floor, kept off trunks.
    auto nearTree = [&](Vec p, float radius)
    {
        for (const Vec& t : trees) if (FlatDistance(p, t) < radius) return true;
        return false;
    };
    for (int i = 0; i < 40; ++i)
    {
        const Vec p{SampleX0 + random() * (SampleX1 - SampleX0), SampleY0 + random() * (SampleY1 - SampleY0), 0};
        const float s = .8f + random() * .5f;
        if (clear(p) || nearTree(p, 2.2f)) continue;
        addRooted(p, {s, s, s}, random() * 6.2831853f, BarkMaterial, StumpMesh, .80f);
    }
    for (int i = 0; i < 20; ++i)
    {
        const Vec p{SampleX0 + random() * (SampleX1 - SampleX0), SampleY0 + random() * (SampleY1 - SampleY0), 0};
        const float s = .7f + random() * .7f;
        if (clear(p) || nearTree(p, 3.2f)) continue;
        addSunk(p, {s, s, s}, random() * 6.2831853f, ShaleMaterial, BoulderMesh, .45f);
    }
    for (int i = 0; i < 20; ++i)
    {
        const Vec p{SampleX0 + random() * (SampleX1 - SampleX0), SampleY0 + random() * (SampleY1 - SampleY0), 0};
        const float s = .7f + random() * .6f;
        if (clear(p) || nearTree(p, 3.2f)) continue;
        addSunk(p, {s, s, s}, random() * 6.2831853f, ShaleMaterial, MossyBoulderMesh, .45f);
    }

    // 2e. District hook points: the shared cache/patrol slots must not stay at
    // the origin, or Start() drops five crates and two scouts at (0,0).
    constexpr float cacheX[5] = {-214.f, -198.f, -168.f, -150.f, -178.f};
    constexpr float cacheY[5] = {12.f, -24.f, 36.f, 6.f, -44.f};
    for (int i = 0; i < 5; ++i) district.caches[i] = ground(Vec{cacheX[i], cacheY[i], 0}) + Vec{0, 0, .25f};
    constexpr float patrolX[2] = {-210.f, -160.f};
    constexpr float patrolY[2] = {42.f, -40.f};
    for (int i = 0; i < 2; ++i) district.patrol[i] = ground(Vec{patrolX[i], patrolY[i], 0});

    // 3. Ranger hut: timber footing, walls and pitched roof.
    const Vec hut{-150.f, -25.f, 0};
    float base = terrain.Height(hut.x, hut.y);
    const int wood = 35; // YardCrate: timber
    const int metal = 5; // Hardware
    shapes.push_back({Vec{hut.x, hut.y, base + .08f}, Vec{8.4f, 6.2f, .16f}, 0.f, 0, wood, 0, false});
    for (int sx : {-1, 1})
        for (int sy : {-1, 1})
            shapes.push_back({Vec{hut.x + sx * 3.9f, hut.y + sy * 2.8f, base + 1.55f}, Vec{.26f, .26f, 3.1f}, 0.f, 0, wood, 0, true});
    shapes.push_back({Vec{hut.x, hut.y - 3.f, base + 1.55f}, Vec{8.2f, .2f, 3.1f}, 0.f, 0, wood, 0, false});
    shapes.push_back({Vec{hut.x, hut.y + 3.f, base + 1.55f}, Vec{8.2f, .2f, 3.1f}, 0.f, 0, wood, 0, false});
    shapes.push_back({Vec{hut.x - 4.1f, hut.y, base + 1.55f}, Vec{.2f, 6.2f, 3.1f}, 0.f, 0, wood, 0, false});
    shapes.push_back({Vec{hut.x + 4.1f, hut.y, base + 1.55f}, Vec{.2f, 6.2f, 3.1f}, 0.f, 0, wood, 0, false});
    shapes.push_back({Vec{hut.x, hut.y, base + 3.65f}, Vec{9.6f, 7.4f, .22f}, 0.f, 0, metal, 0, false});
    shapes.push_back({Vec{hut.x, hut.y, base + 4.25f}, Vec{7.4f, 5.2f, .2f}, 0.f, 0, metal, 0, false});
    shapes.push_back({Vec{hut.x + .1f, hut.y - 3.05f, base + 1.25f}, Vec{1.1f, .12f, 2.2f}, 0.f, 0, metal, 0, false});

    // 4. Fire watchtower on the western rise.
    const Vec tower{-186.f, 40.f, 0};
    float top = terrain.Height(tower.x, tower.y);
    for (int sx : {-1, 1})
        for (int sy : {-1, 1})
            shapes.push_back({Vec{tower.x + sx * 2.1f, tower.y + sy * 2.1f, top + 4.9f}, Vec{.3f, .3f, 10.4f}, 0.f, 0, wood, 0, true});
    shapes.push_back({Vec{tower.x, tower.y, top + 8.6f}, Vec{4.9f, 4.9f, .3f}, 0.f, 0, wood, 0, false});
    shapes.push_back({Vec{tower.x, tower.y, top + 9.3f}, Vec{3.6f, 3.6f, .16f}, 0.f, 0, metal, 0, false});
    for (int sx : {-1, 1})
        shapes.push_back({Vec{tower.x + sx * 1.8f, tower.y, top + 9.75f}, Vec{.16f, 3.6f, 1.0f}, 0.f, 0, wood, 0, false});
    shapes.push_back({Vec{tower.x, tower.y - 1.8f, top + 9.75f}, Vec{3.6f, .16f, 1.0f}, 0.f, 0, wood, 0, false});

    // 5. Fallen trunk props along the creek skirt: cylinders laid flat.
    for (int i = 0; i < 10; ++i)
    {
        const Vec p{-136.f - random() * 8.f, -40.f + random() * 80.f, 0};
        const float s = 1.1f + random() * .7f;
        addSunk(p, {s * .22f, s * 6.f, s * .22f}, random() * 3.14f, BarkMaterial, WindbreakMesh, .12f);
    }
}
} // namespace tide
