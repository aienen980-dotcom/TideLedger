#include "raid.hpp"

namespace tide
{
namespace
{
struct DistrictPlan
{
    Vec relay, survey, shutter, exit;
    float heading;
    std::array<Vec, 4> caches;
    std::array<Vec, 2> patrols;
};

constexpr DistrictPlan Plans[] = {
    {{99,-86,0},{119,-110,0},{104,-128,0},{132,-144,0},0,
        {{{98,-53,0},{61,-110,0},{110,-100,0},{126,-136,0}}},
        {{{103,-73,0},{124,-127,0}}}},
    {{133,-8,0},{151,18,0},{144,-31,0},{165,38,0},0,
        {{{128,-32,0},{137,12,0},{160,-56,0},{160,31,0}}},
        {{{137,-19,0},{163,25,0}}}},
    {{-133,-10,0},{-152,23,0},{-145,-42,0},{-165,49,0},Pi,
        {{{-130,-34,0},{-138,13,0},{-163,-56,0},{-163,36,0}}},
        {{{-136,-24,0},{-162,27,0}}}}
};

constexpr float CellSpan = 14.f;
enum SurfaceMaterial {
    Concrete=1, PaintedSteel=2, Rust=3, Canvas=4, Steel=5, Marking=9, Amber=11, Rock=17, Grass=18,
    Tread=21, Ballast=22, DepotLabel=23, Fir=24
};
enum LandscapeMesh { ContainerMesh=14, PumpMesh=17, CabinetMesh=18, SkidMesh=19,
    RockMesh=24, GrassMesh=25, WindbreakMesh=26, PipeSpool=30, WorkLamp=31, BayBadge=32 };

class SurfaceBuilder
{
public:
    void Quad(int material, Vec a, Vec b, Vec c, Vec d,
              std::array<float,4> coverage={1.f,1.f,1.f,1.f})
    {
        Triangle(material,{a,b,c},{coverage[0],coverage[1],coverage[2]});
        Triangle(material,{a,c,d},{coverage[0],coverage[2],coverage[3]});
    }

    void Publish(std::vector<SurfaceBatch>& batches)
    {
        for (int material=0; material<static_cast<int>(data.size()); ++material)
            if (!data[material].empty()) batches.push_back({material,std::move(data[material])});
    }

private:
    void Triangle(int material, const std::array<Vec,3>& corners, const std::array<float,3>& coverage)
    {
        const Vec u=corners[1]-corners[0], v=corners[2]-corners[0];
        const Vec normal=Vec{u.y*v.z-u.z*v.y,u.z*v.x-u.x*v.z,u.x*v.y-u.y*v.x}.Unit();
        if (normal.Length()<.9f) return;
        for (size_t i=0; i<corners.size(); ++i)
        {
            const Vec p=corners[i];
            // Ballast uses world coordinates for its tiling. UV.x carries the
            // coverage of the gravel at the end caps and terrain-facing edges.
            const float uvs=material==Ballast ? coverage[i] : p.x*.5f;
            data[material].insert(data[material].end(),{p.x,p.y,p.z,normal.x,normal.y,normal.z,uvs,p.y*.5f});
        }
    }

    std::array<std::vector<float>,25> data;
};
}

void Station::BuildDistrict()
{
    const auto& plan = Plans[map];
    const Vec forward = Direction(plan.heading), across = Direction(plan.heading + Pi / 2);
    if (map==1)
        terrain.LevelPad(plan.shutter+forward*14.5f+across*9.8f,12.1f,5.4f);
    terrain.LevelPad(plan.shutter+forward*3.8f,6.8f,5.4f);
    auto ground = [&](Vec p) { p.z = terrain.Height(p.x, p.y); return p; };
    SurfaceBuilder surfacesArt;
    auto box = [&](Vec at, Vec size, int material, bool collision = true, float yaw = 0.f, float pitch = 0.f)
    {
        shapes.push_back({at,size,yaw,pitch,material,0,collision});
    };
    auto prop = [&](Vec at, Vec scale, int material, int mesh, float yaw = 0.f, bool collision = false)
    {
        shapes.push_back({at,scale,yaw,0.f,material,mesh,false});
        if (collision)
            shapes.push_back({at + Vec{0,0,scale.z * .30f},scale * .75f,yaw,0.f,material,0,true,false});
    };

    // Long components are placed from their actual end coordinates so saddles and flanges meet.
    auto span = [&](Vec a, Vec b, float width, float depth, int material, int mesh=0)
    {
        const Vec run=b-a;
        if (run.Length()<.015f) return;
        shapes.push_back({(a+b)*.5f,{run.Length(),width,depth},std::atan2(run.y,run.x),
            std::atan2(run.z,std::hypot(run.x,run.y)),material,mesh,false});
    };
    auto slab = [&](Vec a, Vec b, float width, float thickness)
    {
        const Vec side=across*(width*.5f), bottom{0,0,-thickness};
        surfacesArt.Quad(Tread,a-side,b-side,b+side,a+side);
        surfacesArt.Quad(Steel,a-side,a-side+bottom,b-side+bottom,b-side);
        surfacesArt.Quad(Steel,a+side,b+side,b+side+bottom,a+side+bottom);
        surfacesArt.Quad(Steel,a+side,a+side+bottom,a-side+bottom,a-side);
        surfacesArt.Quad(Steel,b-side,b-side+bottom,b+side+bottom,b+side);
        surfacesArt.Quad(Steel,a-side+bottom,a+side+bottom,b+side+bottom,b-side+bottom);
    };

    district.heading = plan.heading;
    district.sites[0] = ground(plan.relay);
    district.shutter = ground(plan.shutter);
    district.exit = ground(plan.exit);
    for (size_t i = 0; i < plan.caches.size(); ++i)
        district.caches[i] = ground(plan.caches[i]) + Vec{0,0,.25f};
    for (size_t i = 0; i < plan.patrols.size(); ++i)
        district.patrol[i] = ground(plan.patrols[i]);

    // The equipment bay has a genuine opening with a collision-bearing rolling shutter.
    const Vec bay = district.shutter;
    auto bayAt = [&](float x, float y, float z) { return bay + forward*x + across*y + Vec{0,0,z}; };
    box(bayAt(4,0,.03f), {8.8f,7.6f,.18f},Concrete,true,plan.heading);
    shapes.back().footing = true;
    surfaces.push_back({bayAt(-.40f,0,.12f), forward,8.8f,7.6f,0});
    box(bayAt(4,0,3.3f), {8.6f,7.8f,.24f},Steel,true,plan.heading);
    for (float side : {-1.f,1.f})
    {
        box(bayAt(4,side*3.66f,1.68f),{8.7f,.22f,3.24f},PaintedSteel,true,plan.heading);
        box(bayAt(0,side*2.76f,1.68f),{.29f,1.82f,3.24f},Concrete,true,plan.heading);
        box(bayAt(.20f,side*1.80f,1.65f),{.34f,.16f,3.20f},Marking,true,plan.heading);
    }
    box(bayAt(8.14f,0,1.68f),{.24f,7.6f,3.24f},PaintedSteel,true,plan.heading);
    box(bayAt(-.02f,0,2.99f),{.52f,4.02f,.54f},Steel,true,plan.heading);
    for (int rib=1; rib<=7; ++rib)
    {
        for (const float side : {-1.f,1.f})
            box(bayAt(rib,3.81f*side,1.74f),{.11f,.20f,3.50f},rib%3==0 ? Rust : Steel,false,plan.heading);
        box(bayAt(rib,0,3.38f),{.12f,8.02f,.13f},Steel,false,plan.heading);
    }
    box(bayAt(.17f,0,2.68f),{.29f,3.66f,.13f},Marking,false,plan.heading);
    // Flush threshold, wall base and a durable seam cover finish the panel joins.
    box(bayAt(-.24f,0,.122f),{.31f,3.76f,.024f},Tread,false,plan.heading);
    box(bayAt(-.55f,0,.018f),{.28f,3.76f,.024f},Marking,false,plan.heading);
    for (float side : {-1.f,1.f})
    {
        box(bayAt(4.02f,side*3.48f,.28f),{8.25f,.16f,.30f},Steel,false,plan.heading);
        box(bayAt(.11f,side*1.82f,1.46f),{.19f,.09f,2.82f},Steel,false,plan.heading);
        box(bayAt(4.08f,side*3.90f,3.46f),{8.99f,.17f,.16f},Rust,false,plan.heading);
        box(bayAt(4.08f,side*3.78f,3.38f),{8.99f,.13f,.34f},Steel,false,plan.heading);
        span(bayAt(.31f,side*3.31f,2.65f),bayAt(7.94f,side*3.31f,2.65f),.060f,.060f,PaintedSteel,PipeSpool);
        for (float x : {1.66f,6.62f})
            prop(bayAt(x,side*2.73f,3.07f),{.90f,1.f,1.f},Steel,WorkLamp,plan.heading);
    }
    prop(bayAt(-.31f,2.78f,2.08f),{1.f,1.f,1.f},DepotLabel,BayBadge,plan.heading);
    prop(bayAt(-.39f,-2.50f,2.65f),{.89f,1.f,1.f},Steel,WorkLamp,plan.heading);
    prop(bayAt(6.91f,-2.58f,.13f),{.81f,.81f,.81f},Rust,SkidMesh,plan.heading);
    prop(bayAt(7.55f,2.25f,.13f),{.69f,.69f,.69f},PaintedSteel,CabinetMesh,plan.heading);
    box(bayAt(3.6f,0,3.08f),{5.85f,.20f,.10f},Steel,false,plan.heading);
    for (float side : {-1.f,1.f})
    {
        box(bayAt(-.76f,side*2.09f,.64f),{.18f,.18f,1.23f},Marking,true,plan.heading);
        box(bayAt(-.78f,side*2.09f,.80f),{.20f,.19f,.22f},Rust,false,plan.heading);
    }
    district.shutter = bayAt(0,0,1.47f);
    shutterShape = static_cast<int>(shapes.size());
    shapes.push_back({district.shutter,{.22f,3.52f,2.74f},plan.heading,0.f,Rust,0,true,false});
    district.caches[4] = bayAt(5.4f,0,.39f);
    prop(bayAt(5.82f,2.45f,.13f),{.72f,.72f,.72f},Canvas,SkidMesh,plan.heading);
    prop(bayAt(6.44f,-2.41f,.13f),{.82f,.82f,.82f},PaintedSteel,CabinetMesh,plan.heading);

    const Vec relay = district.sites[0];
    box(relay + Vec{0,0,.06f}, {2.65f,2.55f,.16f}, Concrete,false,plan.heading);
    prop(relay + forward*.34f, {.72f,.72f,.72f},PaintedSteel,CabinetMesh,plan.heading + Pi);
    box(relay + forward*.57f + across*.91f + Vec{0,0,1.26f},
        {.16f,.16f,2.5f},Steel,true,plan.heading);

    // The survey post is reached from a long ramp or the opposite set of steps.
    const Vec plaza = ground(plan.survey);
    const Vec approach = ground(plaza - forward*18.f);
    const Vec stairsEnd = ground(plaza + forward*12.f);
    const float upper = std::max({plaza.z,approach.z,stairsEnd.z}) + 1.85f;
    const Vec rampTop{plaza.x - forward.x*3.2f,plaza.y - forward.y*3.2f,upper};
    const float incline = upper - approach.z;
    const float rampRun = 14.8f;
    const float tilt = std::atan2(incline,rampRun);
    surfaces.push_back({approach,forward,rampRun,3.70f,incline});
    const Vec rampNormal=Direction(plan.heading,-Pi*.5f+tilt)*-1.f;
    box((approach+rampTop)*.5f-rampNormal*.10f,
        {std::hypot(rampRun,incline),3.70f,.20f},Steel,true,plan.heading,tilt);
    shapes.back().footing = true;
    shapes.back().visible = false;
    slab(approach,rampTop,3.70f,.20f);
    const Vec deck = Vec{plaza.x,plaza.y,upper};
    surfaces.push_back({rampTop,forward,6.4f,4.2f,0.f});
    box(deck - Vec{0,0,.13f},{6.40f,4.2f,.26f},Steel,true,plan.heading);
    shapes.back().footing = true;
    shapes.back().visible = false;
    slab(rampTop,deck+forward*3.20f,4.2f,.26f);
    for (float side : {-1.f,1.f})
    {
        const Vec edge=across*(side*1.83f);
        const Vec railStart=approach+(rampTop-approach)*.18f+edge;
        const Vec railEnd=rampTop+edge;
        span(railStart+Vec{0,0,1.04f},railEnd+Vec{0,0,1.04f},.084f,.091f,Marking);
        span(railStart+Vec{0,0,.54f},railEnd+Vec{0,0,.54f},.051f,.059f,Steel);
        for (float t : {.18f,.36f,.56f,.77f,1.f})
            box(approach+(rampTop-approach)*t+edge+Vec{0,0,.49f},{.081f,.081f,1.09f},Steel,false,plan.heading);
        for (float t : {.39f,.72f})
        {
            Vec top=approach+(rampTop-approach)*t+edge*.92f;
            Vec base=ground(top);
            if (top.z>base.z+.36f)
            {
                box(base+Vec{0,0,.12f},{.68f,.64f,.35f},Concrete,false,plan.heading);
                span(base,top-Vec{0,0,.10f},.22f,.22f,Steel);
            }
        }
        box(deck + across*(side*2.04f) + Vec{0,0,.79f},{6.40f,.12f,.91f},Steel,true,plan.heading);
        box(deck + across*(side*2.07f) + Vec{0,0,1.28f},{6.50f,.18f,.13f},Marking,false,plan.heading);
        for (float x : {-2.30f,2.30f})
            box(deck + forward*x + across*(side*1.83f) - Vec{0,0,(upper-plaza.z)*.5f},
                {.37f,.37f,upper-plaza.z},Concrete,true,plan.heading);
    }
    const int steps = std::max(10,static_cast<int>(std::ceil((upper-stairsEnd.z)/.21f)));
    const float stairLength = 8.8f;
    const Vec stairStart = deck + forward*3.20f;
    surfaces.push_back({stairStart,forward,stairLength,3.35f,stairsEnd.z-upper,steps});
    for (int step = 0; step < steps; ++step)
    {
        const float tread = stairLength / steps;
        const float z = upper + (stairsEnd.z - upper) * step / steps;
        Vec center = stairStart + forward*((step+.5f)*tread);
        center.z = z - .11f;
        box(center,{tread+.018f,3.35f,.22f},Steel,true,plan.heading);
        shapes.back().footing = true;
        shapes.back().visible = false;
        const Vec start{center.x-forward.x*tread*.5f,center.y-forward.y*tread*.5f,z};
        slab(start,start+forward*tread,3.35f,.22f);
        box(start+forward*(tread-.035f)+Vec{0,0,.007f},{.074f,3.32f,.014f},Marking,false,plan.heading);
    }
    for (float side : {-1.f,1.f})
    {
        const Vec edge=across*(side*1.65f);
        span(stairStart+edge+Vec{0,0,.90f},stairsEnd+edge+Vec{0,0,1.04f},.086f,.091f,Marking);
        span(stairStart+edge-Vec{0,0,.24f},stairsEnd+edge-Vec{0,0,.12f},.19f,.28f,Steel);
        for (float t : {.04f,.26f,.49f,.72f,.96f})
            box(stairStart+(stairsEnd-stairStart)*t+edge+Vec{0,0,.51f},{.081f,.081f,1.03f},Steel,false,plan.heading);
    }
    district.sites[1] = deck;
    prop(deck + across*.70f,{.67f,.67f,.67f},Steel,CabinetMesh,plan.heading);
    box(deck + across*1.46f + Vec{0,0,2.05f},{.14f,.14f,4.10f},Steel,true,plan.heading);
    box(deck + across*1.46f + Vec{0,0,3.86f},{.30f,1.83f,.15f},Marking,false,plan.heading);
    prop(deck+across*.71f-forward*.17f+Vec{0,0,3.53f},{.72f,.82f,.72f},Steel,WorkLamp,plan.heading);
    prop(deck+across*1.44f+Vec{0,0,2.47f},{.85f,.78f,.78f},DepotLabel,BayBadge,plan.heading);

    const Vec gate = district.exit;
    for (float side : {-1.f,1.f})
    {
        box(gate+across*(side*2.24f)+Vec{0,0,1.49f},{.27f,.28f,2.98f},PaintedSteel,true,plan.heading);
        box(gate+across*(side*2.24f)+Vec{0,0,2.91f},{.43f,.43f,.28f},Marking,false,plan.heading);
    }
    box(gate+Vec{0,0,3.03f},{.36f,4.83f,.25f},Steel,false,plan.heading);

    // Each district has an identifying industrial silhouette beside the routes.
    auto gantry = [&](Vec center,float width,float height,int material)
    {
        center = ground(center);
        for (float side : {-1.f,1.f})
        {
            const Vec base = ground(center+across*(side*width*.5f));
            const float extension = center.z+height-base.z;
            box(base+Vec{0,0,.24f},{1.21f,1.25f,.48f},Concrete,true,plan.heading);
            box(base+Vec{0,0,extension*.50f},{.43f,.43f,extension},Steel,true,plan.heading);
            box(base+Vec{0,0,.93f},{.47f,.47f,.26f},Marking,false,plan.heading);
        }
        box(center+Vec{0,0,height},{.69f,width+.92f,.48f},material,true,plan.heading);
        box(center+Vec{0,0,height-.31f},{.54f,width+.54f,.15f},Steel,false,plan.heading);
        for (float side : {-1.f,1.f})
            span(center+across*(side*(width*.50f-.13f))+Vec{0,0,height-1.86f},
                center+across*(side*(width*.50f-1.80f))+Vec{0,0,height-.29f},.17f,.19f,Steel);
        prop(center+Vec{0,0,height-.53f},{.83f,.85f,.82f},Steel,WorkLamp,plan.heading);
    };

    if (map == 0)
    {
        const Vec line=plaza-across*12.f;
        const float bridgeZ=plaza.z+5.4f;
        std::array<Vec,3> rigs{};
        for (size_t i=0; i<rigs.size(); ++i)
        {
            const Vec foot=ground(line+forward*(static_cast<float>(i)*9.f-8.f));
            rigs[i]={foot.x,foot.y,bridgeZ};
            gantry(foot,5.6f,bridgeZ-foot.z,PaintedSteel);
        }
        const Vec stack=ground(line+forward*13.4f);
        const Vec cap=stack+Vec{0,0,9.12f};
        span(stack-Vec{0,0,.11f},cap,1.56f,1.56f,PaintedSteel,PipeSpool);
        box(stack+Vec{0,0,.14f},{1.99f,2.06f,.49f},Concrete,true,plan.heading);
        for (float lift : {0.f,.75f})
        {
            const Vec lateral=across*((lift-.375f)*2.f)+Vec{0,0,.57f+lift};
            for (size_t i=1; i<rigs.size(); ++i)
                span(rigs[i-1]+lateral,rigs[i]+lateral,.42f,.42f,lift>0 ? Rust : PaintedSteel,PipeSpool);
            const Vec elbow{stack.x,stack.y,bridgeZ+lateral.z};
            span(rigs.back()+lateral,elbow,.42f,.42f,PaintedSteel,PipeSpool);
            span(rigs.front()+lateral-forward*4.f,rigs.front()+lateral,.42f,.42f,Rust,PipeSpool);
            span(ground(rigs.front()+lateral-forward*4.f),rigs.front()+lateral-forward*4.f,.42f,.42f,Rust,PipeSpool);
        }
        for (float lift : {3.2f,6.1f,8.2f})
            span(stack+Vec{0,0,lift},stack+Vec{0,0,lift+.18f},1.75f,1.75f,lift>7.f ? Marking : Steel,PipeSpool);
        prop(ground(plaza-across*14.5f),{.84f,.91f,1.06f},PaintedSteel,PumpMesh,plan.heading);
    }
    else if (map == 1)
    {
        const Vec a=ground(bay+forward*10.f+across*10.f);
        const Vec b=ground(bay+forward*20.f+across*10.f);
        const float beamHeight=std::max(a.z,b.z)+6.70f;
        gantry(a,10.4f,beamHeight-a.z,Marking);
        gantry(b,10.4f,beamHeight-b.z,Rust);
        for (float side : {-1.f,1.f})
        {
            const Vec offset=across*(side*5.2f)+Vec{0,0,beamHeight+.31f};
            span(Vec{a.x,a.y,0}+offset,Vec{b.x,b.y,0}+offset,.43f,.31f,PaintedSteel);
        }
        const Vec hoist{(a.x+b.x)*.5f,(a.y+b.y)*.5f,beamHeight};
        span(hoist-across*5.47f,hoist+across*5.47f,.39f,.29f,Steel);
        box(hoist+Vec{0,0,-.29f},{.95f,1.27f,.59f},Rust,false,plan.heading);
        span(hoist+Vec{0,0,-.51f},hoist+Vec{0,0,-2.25f},.048f,.048f,Steel,PipeSpool);
        box(hoist+Vec{0,0,-2.31f},{.23f,.38f,.21f},Marking,false,plan.heading);

        // One grade profile and shared cross sections replace the old horizontal rail blocks.
        constexpr float spacing=1.5f, maxRise=spacing*.085f;
        using Grade=std::array<Vec,14>;
        for (int lane=0; lane<2; ++lane)
        {
            Grade grade{};
            for (size_t j=0; j<grade.size(); ++j)
            {
                auto& at=grade[j];
                at=ground(bay+forward*(5.5f+static_cast<float>(j)*spacing)+across*(7.f+lane*5.60f));
                at.z=std::max({at.z,ground(at-across).z,ground(at+across).z})+.073f;
            }
            for (size_t j=1; j<grade.size(); ++j) grade[j].z=std::max(grade[j].z,grade[j-1].z-maxRise);
            for (size_t j=grade.size()-1; j>0; --j) grade[j-1].z=std::max(grade[j-1].z,grade[j].z-maxRise);
            for (size_t j=1; j<grade.size(); ++j)
            {
                const Vec p=grade[j-1],q=grade[j];
                const Vec bed=across*1.22f;
                const float nearCoverage=j==1 ? 0.f : 1.f;
                const float farCoverage=j+1==grade.size() ? 0.f : 1.f;
                surfacesArt.Quad(Ballast,p-bed,q-bed,q+bed,p+bed,
                                 {nearCoverage,farCoverage,farCoverage,nearCoverage});
                const Vec l=across*1.58f;
                const Vec metering{0,0,.007f};
                surfacesArt.Quad(Ballast,ground(p-l)+metering,ground(q-l)+metering,q-bed,p-bed,
                                 {0.f,0.f,farCoverage,nearCoverage});
                surfacesArt.Quad(Ballast,p+bed,q+bed,ground(q+l)+metering,ground(p+l)+metering,
                                 {nearCoverage,farCoverage,0.f,0.f});
                surfaces.push_back({p,forward,spacing,2.44f,q.z-p.z});
                const Vec tie=(p+q)*.5f;
                const float slope=std::atan2(q.z-p.z,spacing);
                box(tie+Vec{0,0,.035f},{.265f,2.35f,.085f},Concrete,false,plan.heading,slope);
                for (float sign : {-1.f,1.f})
                {
                    const Vec line=across*(sign*.79f)+Vec{0,0,.18f};
                    const Vec near=p+line, far=q+line, lip=across*.059f, depth{0,0,.105f};
                    surfacesArt.Quad(Steel,near-lip,far-lip,far+lip,near+lip);
                    surfacesArt.Quad(Rust,near-lip-depth,far-lip-depth,far-lip,near-lip);
                    surfacesArt.Quad(Rust,near+lip-depth,near+lip,far+lip,far+lip-depth);
                    box(tie+line-Vec{0,0,.086f},{.16f,.27f,.056f},Rust,false,plan.heading,slope);
                }
            }
        }
        prop(ground(bay+forward*17.f-across*6.4f),{.72f,.72f,.78f},Rust,ContainerMesh,plan.heading,true);
        prop(ground(bay+forward*22.f-across*7.f),{.74f,.78f,.80f},PaintedSteel,ContainerMesh,plan.heading,true);
    }
    else
    {
        const Vec wall = ground(plaza+forward*8.f+across*11.2f);
        box(wall+Vec{0,0,1.94f},{17.1f,1.18f,4.50f},Concrete,true,plan.heading);
        box(wall+Vec{0,0,4.24f},{17.6f,1.47f,.14f},Steel,false,plan.heading);
        for (int pier=-2; pier<=2; ++pier)
            box(wall+forward*(pier*3.8f)-across*.78f+Vec{0,0,1.79f},
                {1.12f,1.48f,4.38f},pier%2==0 ? Concrete : PaintedSteel,true,plan.heading);
        gantry(plaza+forward*7.f+across*7.8f,4.1f,5.6f,PaintedSteel);
        prop(ground(plaza+forward*4.f-across*14.f),{1.15f,1.07f,1.20f},PaintedSteel,PumpMesh,plan.heading);
        for (float x : {-5.5f,1.2f,7.9f})
        {
            const Vec a=wall+forward*x-across*2.6f+Vec{0,0,4.14f};
            const Vec b=ground(a)-Vec{0,0,.09f};
            span(b,a,.38f,.38f,PaintedSteel,PipeSpool);
            span(a,a+across*1.99f,.38f,.38f,Rust,PipeSpool);
            box(b+Vec{0,0,.095f},{.82f,.74f,.30f},Concrete,false,plan.heading);
            for (float z : {1.4f,2.8f})
                box(b+Vec{0,0,z},{.53f,.53f,.17f},Steel,false,plan.heading);
        }
    }

    for (int i=0; i<12; ++i)
    {
        const float side = i%2 ? 1.f : -1.f;
        const Vec grove = ground(plaza+forward*(static_cast<float>(i)*2.35f-14.f)+across*(side*(7.65f+(i%3)*1.87f)));
        if (i%3==1)
            prop(grove,{.87f,.87f,1.23f},Fir,WindbreakMesh,plan.heading+i*1.74f);
        else
        {
            const float size = 1.38f+static_cast<float>(i%5)*.31f;
            prop(grove,{size,size*.96f,size*.75f},Rock,RockMesh,plan.heading+i*1.74f);
            prop(ground(grove+forward*1.3f),{1.21f,1.36f,1.12f},Grass,GrassMesh,static_cast<float>(i));
        }
    }

    for (Vec p : district.patrol) nodes.push_back(p);
    nodes.push_back(ground(plan.relay - forward*3.5f));
    nodes.push_back(ground(plan.shutter - forward*4.5f));
    nodes.push_back(approach);
    nodes.push_back(ground(plan.exit - forward*4.0f));
    for (size_t i = 0; i < plan.caches.size(); ++i)
    {
        const Vec p = district.caches[i] + across*1.7f;
        prop(ground(p),{.73f,.73f,.73f},i%2 == 0 ? Canvas : Rust,SkidMesh,plan.heading);
    }

    // Build the extended landscape in repeatable groups, leaving marked routes usable.
    uint32_t rng = 0x71267011u + static_cast<uint32_t>(map) * 197u;
    auto random = [&]()
    {
        rng ^= rng << 13;
        rng ^= rng >> 17;
        rng ^= rng << 5;
        return static_cast<float>(rng & 65535u) / 65535.f;
    };
    for (int i = 0; i < 380; ++i)
    {
        const Vec p = ground({minX + 4 + random()*(maxX-minX-8),
                              minY + 4 + random()*(maxY-minY-8),0});
        const bool extension = map == 0 ? p.y < -98 || p.x > 88 || p.x < -91 :
            map == 1 ? p.x > 123 || p.y > 67 || p.y < -69 || p.x < -91 :
                       p.x < -123 || p.y > 67 || p.y < -69 || p.x > 89;
        if (!extension || FlatDistance(p,plaza)<22 || FlatDistance(p,relay)<8 ||
            FlatDistance(p,bay)<12 || FlatDistance(p,gate)<10 ||
            std::any_of(district.caches.begin(),district.caches.end(),[&](Vec cache){return FlatDistance(p,cache)<5;}))
            continue;
        const float az = random()*Pi*2.f;
        if (i%6 == 0)
        {
            const float scale = 1.4f + random()*3.8f;
            prop(p,{scale,scale*.86f,scale*.71f},Rock,RockMesh,az,true);
        }
        else if (i%5 == 0)
        {
            const float scale = .63f + random()*.65f;
            prop(p,{scale,scale,scale},Fir,WindbreakMesh,az);
        }
        else
        {
            const float scale = .52f + random()*1.25f;
            prop(p,{scale,scale,scale},Grass,GrassMesh,az);
        }
    }
    // Shelter belts emphasize the broken skyline without occupying the playable routes.
    for (int row=0; row<2; ++row)
        for (int i=0; i<25; ++i)
        {
            const float along=-36.f+static_cast<float>(i)*2.85f+random()*1.8f;
            const float setback=18.f+row*7.8f+random()*3.5f;
            const Vec p=ground(plaza+forward*along+across*(map==1?setback:-setback));
            if (p.x<minX+2.f || p.x>maxX-2.f || p.y<minY+2.f || p.y>maxY-2.f ||
                FlatDistance(p,bay)<12.f || FlatDistance(p,gate)<8.f) continue;
            const float scale=.57f+random()*.59f;
            prop(p,{scale,scale,scale*(.92f+random()*.21f)},Fir,WindbreakMesh,random()*Pi*2.f);
        }
    for (int i=0; i<24; ++i)
    {
        const float side=i%2?1.f:-1.f;
        const Vec p=ground(approach+forward*(static_cast<float>(i)*.91f)+across*(side*(2.66f+random()*2.05f)));
        const float height=.44f+random()*.74f;
        prop(p,{1.1f,1.0f,height},Grass,GrassMesh,random()*Pi*2.f);
    }
    surfacesArt.Publish(dressing);
    dressing.push_back({16,terrain.Horizon(map)});
}

void Station::OpenShutter(bool open)
{
    if (shutterShape >= 0) shapes[shutterShape].collision = !open;
}

int Station::CellX(float x) const
{
    return std::clamp(static_cast<int>(std::floor((x-minX)/CellSpan)),0,colliderCols-1);
}

int Station::CellY(float y) const
{
    return std::clamp(static_cast<int>(std::floor((y-minY)/CellSpan)),0,colliderRows-1);
}

void Station::IndexColliders()
{
    colliderCols = 1 + static_cast<int>((maxX-minX)/CellSpan);
    colliderRows = 1 + static_cast<int>((maxY-minY)/CellSpan);
    colliderCells.resize(colliderCols*colliderRows);
    for (int index : colliders)
    {
        const auto& s = shapes[index];
        const float spanX = s.size.x * std::abs(std::cos(s.pitch)) + s.size.z * std::abs(std::sin(s.pitch));
        const float c = std::abs(std::cos(s.yaw)), d = std::abs(std::sin(s.yaw));
        const float rx = .55f + (c*spanX + d*s.size.y)*.5f, ry = .55f + (d*spanX + c*s.size.y)*.5f;
        for (int y = CellY(s.at.y-ry); y <= CellY(s.at.y+ry); ++y)
            for (int x = CellX(s.at.x-rx); x <= CellX(s.at.x+rx); ++x)
                colliderCells[y*colliderCols+x].push_back(index);
    }
    indexedColliders = colliders.size();
}
}
