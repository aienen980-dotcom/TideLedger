#include "raid.hpp"

#include <cstdint>
#include <cmath>
#include <limits>

namespace tide
{
namespace
{
float Ease(float t)
{
    const float u = std::clamp(t, 0.f, 1.f);
    return u * u * (3.f - 2.f * u);
}

float Mound(float x, float y, float cx, float cy, float rx, float ry)
{
    const float dx = (x - cx) / rx, dy = (y - cy) / ry;
    return std::exp(-(dx * dx + dy * dy));
}

// Deterministic value noise for the forest heightfield (no state, platform stable).
std::uint32_t HashCell(int x, int y)
{
    std::uint32_t h = static_cast<std::uint32_t>(x) * 374761393u + static_cast<std::uint32_t>(y) * 668265263u;
    h = (h ^ (h >> 13)) * 1274126177u;
    return h ^ (h >> 16);
}

float Noise2(float x, float y)
{
    const float fx = std::floor(x), fy = std::floor(y);
    const int ix = static_cast<int>(fx), iy = static_cast<int>(fy);
    const float tx = x - fx, ty = y - fy;
    const float ux = tx * tx * (3.f - 2.f * tx), uy = ty * ty * (3.f - 2.f * ty);
    const float a = static_cast<float>(HashCell(ix, iy) & 65535u);
    const float b = static_cast<float>(HashCell(ix + 1, iy) & 65535u);
    const float c = static_cast<float>(HashCell(ix, iy + 1) & 65535u);
    const float d = static_cast<float>(HashCell(ix + 1, iy + 1) & 65535u);
    const float ab = a + (b - a) * ux, cd = c + (d - c) * ux;
    return (ab + (cd - ab) * uy) / 65535.f;
}

float Fbm2(float x, float y, int octaves)
{
    float v = 0.f, amp = .5f, f = 1.f;
    for (int i = 0; i < octaves; ++i)
    {
        v += amp * Noise2(x * f, y * f);
        amp *= .5f;
        f *= 2.07f;
    }
    return v * 2.f - 1.f;
}

float Landscape(int map, float x, float y)
{
    if (map == 3)
    {
        // 北境林场（480 m 连续地形）：西侧南北走向的山脊带（三座峰头）向东南降为
        // 丘陵与谷地；一条蜿蜒溪谷自北向南下切；脊面与坡面用多层噪声刻画沟壑，
        // 西部 100 × 120 m 森林样板区落在山坡中段。高度单位米，域 [-240, 240]²。
        const float ridgeWave = 26.f * Fbm2(y * .005f, 3.7f, 3);
        const float cx = -170.f - ridgeWave;
        float z = 44.f * std::exp(-std::pow((x - cx) / 100.f, 2.f)); // 西侧主山体
        constexpr float peakY[3] = {-150.f, -10.f, 140.f};
        constexpr float peakH[3] = {10.f, 14.f, 9.f};
        for (int i = 0; i < 3; ++i) // 山脊线上的三座峰头
            z += peakH[i] * std::exp(-(std::pow((x - cx) / 74.f, 2.f) + std::pow((y - peakY[i]) / 96.f, 2.f)));
        z += 20.f * Mound(x, y, -18, 208, 96, 84);   // 北侧副峰
        z += 15.f * Mound(x, y, 152, -148, 98, 88);  // 东南丘陵
        z += 9.f * Mound(x, y, 52, 44, 118, 108);    // 中部缓丘
        const float ridgeMask = std::exp(-std::pow((x - cx) / 60.f, 2.f));
        z += 8.f * (1.f - std::abs(Fbm2(x * .014f + 2.1f, y * .014f + 5.3f, 4))) * ridgeMask; // 脊线尖化
        const float gully = 1.f - std::abs(Fbm2(x * .021f + 7.7f, y * .021f + 3.1f, 3));
        z -= 6.f * gully * gully * gully * std::clamp(z / 18.f, 0.f, 1.f);  // 坡面冲沟
        const float creekX = -64.f + 24.f * Fbm2(y * .01f, 1.3f, 3);
        z -= 11.f * std::exp(-std::pow((x - creekX) / 15.f, 2.f))
           * std::clamp((220.f - std::abs(y)) / 120.f, .35f, 1.f);          // 蜿蜒溪谷
        const float detail = Fbm2(x * .05f, y * .05f, 5); // 分形细节：坡面粗糙、谷底平缓
        z += detail * (1.4f + 2.2f * std::clamp(z / 25.f, 0.f, 1.f));
        return z;
    }
    constexpr float old[3][4] = {
        {-86.f, 86.f, -96.f, 65.f}, {-86.f, 121.f, -65.f, 65.f}, {-121.f, 86.f, -65.f, 65.f}
    };
    const auto& edge = old[map];
    const float outside = std::max({edge[0] - x, x - edge[1], edge[2] - y, y - edge[3], 0.f});
    // Keep the legacy concrete yards and their stations level, then blend into the new district.
    const float natural = Ease(outside / 19.f);
    float z = 1.05f * std::sin(x * .084f + y * .047f) + .66f * std::sin(y * .116f - x * .05f);
    if (map == 0)
    {
        z += 9.6f * Mound(x, y, 122, -111, 30, 37);
        z += 5.6f * Mound(x, y, -68, -137, 49, 24);
        z -= 3.6f * Mound(x, y, 56, -126, 26, 15);
    }
    else if (map == 1)
    {
        z += 11.2f * Mound(x, y, 155, 25, 26, 40);
        z += 6.f * Mound(x, y, -55, 92, 56, 28);
        z -= 3.5f * Mound(x, y, 134, -51, 24, 21);
    }
    else
    {
        z += 9.9f * Mound(x, y, -155, 31, 31, 42);
        z += 5.3f * Mound(x, y, 29, 101, 57, 25);
        z -= 4.f * Mound(x, y, -151, -46, 18, 26);
    }
    float bottom = -.018f + natural * (1.25f + z);
    if (map == 2)
    {
        // The water surfaces already exist in the basin model. Sink the underwater floor.
        const float shore = Ease((53.1f - std::abs(x - .4f)) / 5.5f);
        const float south = Ease((11.05f - std::abs(y + 8.45f)) / 5.5f);
        const float north = Ease((10.30f - std::abs(y - 22.f)) / 5.5f);
        bottom -= 2.32f * shore * std::max(south, north);
    }
    return bottom;
}
}

Terrain::Terrain(int map, float minX, float maxX, float minY, float maxY)
    : x0(std::floor(minX / Spacing) * Spacing), y0(std::floor(minY / Spacing) * Spacing),
      cols(1 + static_cast<int>(std::ceil((maxX - x0) / Spacing))),
      rows(1 + static_cast<int>(std::ceil((maxY - y0) / Spacing))), heights(cols * rows)
{
    for (int y = 0; y < rows; ++y)
        for (int x = 0; x < cols; ++x)
            heights[y * cols + x] = Landscape(map, x0 + x * Spacing, y0 + y * Spacing);
}

float Terrain::Height(float x, float y) const
{
    const float u = std::clamp((x - x0) / Spacing, 0.f, static_cast<float>(cols - 1));
    const float v = std::clamp((y - y0) / Spacing, 0.f, static_cast<float>(rows - 1));
    const int ix = std::min(static_cast<int>(u), cols - 2), iy = std::min(static_cast<int>(v), rows - 2);
    const float a = u - ix, b = v - iy;
    if (a + b <= 1.f)
        return At(ix, iy) * (1.f - a - b) + At(ix + 1, iy) * a + At(ix, iy + 1) * b;
    return At(ix + 1, iy + 1) * (a + b - 1.f) + At(ix + 1, iy) * (1.f - b) + At(ix, iy + 1) * (1.f - a);
}

void Terrain::LevelPad(Vec center, float halfX, float halfY)
{
    const float elevation = Height(center.x,center.y);
    constexpr float margin = 4.6f;
    for (int y=0; y<rows; ++y)
        for (int x=0; x<cols; ++x)
        {
            const float edgeX = std::abs(x0+x*Spacing-center.x)-halfX;
            const float edgeY = std::abs(y0+y*Spacing-center.y)-halfY;
            const float blend = Ease(std::max(edgeX,edgeY)/margin);
            if (blend < 1.f)
                heights[y*cols+x] = elevation+(heights[y*cols+x]-elevation)*blend;
        }
}

float Terrain::Trace(Vec from, Vec to, float limit) const
{
    const Vec delta = to - from;
    const float u = (from.x - x0) / Spacing, v = (from.y - y0) / Spacing;
    const float du = delta.x / Spacing, dv = delta.y / Spacing;
    float first = 0.f, last = std::min(1.f, limit);
    auto clip = [&](float start, float speed, float end)
    {
        if (std::abs(speed) < 1.e-7f) return start >= 0.f && start <= end;
        const float a = -start / speed, b = (end - start) / speed;
        first = std::max(first, std::min(a, b));
        last = std::min(last, std::max(a, b));
        return first <= last;
    };
    if (!clip(u, du, cols - 1.f) || !clip(v, dv, rows - 1.f)) return limit;

    auto cell = [](float value, float speed, int count)
    {
        if (speed < 0.f) value = std::nextafter(value, -std::numeric_limits<float>::infinity());
        return std::clamp(static_cast<int>(std::floor(value)), 0, count - 2);
    };
    int ix = cell(u + du * first, du, cols), iy = cell(v + dv * first, dv, rows);
    const int sx = du > 1.e-7f ? 1 : du < -1.e-7f ? -1 : 0;
    const int sy = dv > 1.e-7f ? 1 : dv < -1.e-7f ? -1 : 0;
    const float inf = std::numeric_limits<float>::infinity();
    auto gap = [&](float t)
    {
        const Vec point = from + delta * t;
        return point.z - Height(point.x, point.y);
    };
    auto crossing = [&](float a, float b)
    {
        const float g0 = gap(a), g1 = gap(b);
        if (g0 < -.0005f) return a;
        if (g1 <= 0.f && g1 < g0)
            return a + (b - a) * std::max(0.f, g0) / (g0 - g1);
        return inf;
    };
    for (int guard = 0; guard < cols + rows + 4; ++guard)
    {
        const float tx = sx ? (ix + (sx > 0) - u) / du : inf;
        const float ty = sy ? (iy + (sy > 0) - v) / dv : inf;
        const float end = std::max(first, std::min({tx, ty, last}));
        float diagonal = end;
        if (std::abs(du + dv) > 1.e-7f)
            diagonal = std::clamp((ix + iy + 1.f - u - v) / (du + dv), first, end);
        const float hit = std::min(crossing(first, diagonal), crossing(diagonal, end));
        if (hit < limit) return hit;
        if (end >= last) break;
        if (tx <= ty) ix += sx;
        if (ty <= tx) iy += sy;
        if (ix < 0 || iy < 0 || ix >= cols - 1 || iy >= rows - 1) break;
        first = end;
    }
    return limit;
}

std::vector<float> Terrain::Vertices() const
{
    std::vector<float> out;
    out.reserve(static_cast<size_t>(cols - 1) * (rows - 1) * 48);
    auto vertex = [&](int ix, int iy)
    {
        const float x = x0 + ix * Spacing, y = y0 + iy * Spacing, z = At(ix, iy);
        const float dx = Height(x - Spacing, y) - Height(x + Spacing, y);
        const float dy = Height(x, y - Spacing) - Height(x, y + Spacing);
        const Vec normal = Vec{dx, dy, Spacing * 2.f}.Unit();
        out.insert(out.end(), {x, y, z, normal.x, normal.y, normal.z, x * .41f, y * .41f});
    };
    for (int row = 0; row < rows - 1; ++row)
        for (int col = 0; col < cols - 1; ++col)
        {
            vertex(col, row); vertex(col + 1, row); vertex(col, row + 1);
            vertex(col + 1, row + 1); vertex(col, row + 1); vertex(col + 1, row);
        }
    return out;
}
// Expand the exterior ring from the same border samples as the playable height field.
std::vector<float> Terrain::Horizon(int map) const
{
    std::vector<Vec> border;
    auto add=[&](int x,int y){ border.push_back({x0+x*Spacing,y0+y*Spacing,At(x,y)}); };
    for (int x=0; x<cols-1; ++x) add(x,0);
    for (int y=0; y<rows-1; ++y) add(cols-1,y);
    for (int x=cols-1; x>0; --x) add(x,rows-1);
    for (int y=rows-1; y>0; --y) add(0,y);
    constexpr std::array<float,6> rings{0,4,12,29,57,112};
    const float width=(cols-1)*Spacing, height=(rows-1)*Spacing;
    const Vec center{x0+width*.5f,y0+height*.5f,0};
    const auto count=border.size();
    std::vector<Vec> points(rings.size()*count);
    for (size_t layer=0; layer<rings.size(); ++layer)
    {
        const float distance=rings[layer];
        for (size_t i=0; i<count; ++i)
        {
            const auto b=border[i];
            Vec p={center.x+(b.x-center.x)*(1.f+2.f*distance/width),
                   center.y+(b.y-center.y)*(1.f+2.f*distance/height),b.z};
            const float hill=5.f+7.8f*std::sin(p.x*.028f+p.y*.017f+map*.64f)
                 +3.3f*std::sin(p.y*.043f-p.x*.021f)+2.1f*std::cos(p.x*.087f+p.y*.071f);
            const float blend=Ease(distance/84.f);
            p.z+=(hill-p.z)*blend;
            points[layer*count+i]=p;
        }
    }
    std::vector<Vec> normals(points.size());
    for (size_t i=0; i<count; ++i)
    {
        const Vec p=points[i];
        normals[i]=Vec{Height(p.x-Spacing,p.y)-Height(p.x+Spacing,p.y),
                       Height(p.x,p.y-Spacing)-Height(p.x,p.y+Spacing),Spacing*2.f}.Unit();
    }
    for (size_t layer=1; layer<rings.size(); ++layer)
        for (size_t i=0; i<count; ++i)
        {
            const auto row=layer*count;
            const Vec tangent=points[row+(i+1)%count]-points[row+(i+count-1)%count];
            const Vec outward=points[std::min(layer+1,rings.size()-1)*count+i]-points[(layer-1)*count+i];
            normals[row+i]=Vec{outward.y*tangent.z-outward.z*tangent.y,
                outward.z*tangent.x-outward.x*tangent.z,outward.x*tangent.y-outward.y*tangent.x}.Unit();
        }
    std::vector<float> out;
    out.reserve((rings.size()-1)*count*48);
    auto vertex=[&](size_t i)
    {
        const Vec p=points[i], n=normals[i];
        out.insert(out.end(),{p.x,p.y,p.z,n.x,n.y,n.z,p.x*.41f,p.y*.41f});
    };
    for (size_t layer=0; layer+1<rings.size(); ++layer)
        for (size_t i=0; i<count; ++i)
        {
            const size_t start=layer*count, next=(i+1)%count;
            const size_t a=start+i, b=start+count+i, c=start+count+next, d=start+next;
            for (size_t k : {a,b,c,a,c,d}) vertex(k);
        }
    return out;
}

}
