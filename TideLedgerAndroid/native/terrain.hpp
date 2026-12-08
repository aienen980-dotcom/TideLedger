#pragma once

#include <vector>

namespace tide
{
struct Vec;

// The render mesh and collision surface use the same diagonal in every heightfield cell.
class Terrain
{
public:
    Terrain(int map, float minX, float maxX, float minY, float maxY);
    float Height(float x, float y) const;
    void LevelPad(Vec center, float halfX, float halfY);
    float Trace(Vec from, Vec to, float limit) const;
    std::vector<float> Vertices() const;
    std::vector<float> Horizon(int map) const;

private:
    float At(int x, int y) const { return heights[y * cols + x]; }
    static constexpr float Spacing = 2.f;
    float x0, y0;
    int cols, rows;
    std::vector<float> heights;
};
}
