#include "raid.hpp"

namespace tide
{
namespace
{
enum Material {
    PaintedSteel=2, Oxide=3, Cargo=4, Steel=5, Stripe=9, Amber=11, Silt=16, Shale=17, Tread=21,
    ConcreteScan=26, Sheet=27, Brick=29, FloorScan=30,
    Drum=31, Dolly=32, Rack=33, Barrier=34, Crate=35, ShopSign=36, Canopy=37, FirCanopy=24
};

enum Model {
    Container=14, Pump=17, Cabinet=18, Skid=19, Rock=24, Weed=25, Pipe=30, Lamp=31, TireMesh=42,
    DrumMesh=34, DollyMesh=35, RackMesh=36, BarrierMesh=37, CrateMesh=38, SignMesh=39, FenceMesh=40, FirMesh=41, WorkbenchMesh=43
};

constexpr float West=-69.3f, East=-43.4f, Front=-47.2f, Back=-39.5f;
constexpr float Eave=4.72f;
constexpr float PortalLeft=-63.8f, PortalRight=-58.5f;
}

void Station::BuildRailStreet()
{
    if (map!=1) return;
    auto box=[&](Vec p,Vec size,int material,bool collision=false,float yaw=0.f,float pitch=0.f)
    {
        shapes.push_back({p,size,yaw,pitch,material,0,collision});
    };
    auto prop=[&](Vec p,int mesh,int material,float yaw=0.f,Vec size={1,1,1})
    {
        shapes.push_back({p,size,yaw,0.f,material,mesh,false});
    };
    auto placed=[&](Vec p,int mesh,int material,float yaw,Vec scale,Vec hull)
    {
        prop(p,mesh,material,yaw,scale);
        box(p+Vec{0,0,hull.z*.5f},hull,Steel,true,yaw);
        shapes.back().visible=false;
    };
    auto span=[&](Vec a,Vec b,float wide,float deep,int material,int mesh=0,bool collision=false)
    {
        const Vec d=b-a;
        if (d.Length()<.001f) return;
        shapes.push_back({(a+b)*.50f,{d.Length(),wide,deep},std::atan2(d.y,d.x),
                          std::atan2(d.z,std::hypot(d.x,d.y)),material,mesh,collision});
    };
    auto ground=[&](float x,float y){return Vec{x,y,terrain.Height(x,y)};};

    // world.frag paints the asphalt and shoulder on the collision height field.
    // Keep the raised concrete curb and drains as separate meshes.
    box({-47.5f,-48.083f,-.02f},{74.f,1.014f,.056f},ConcreteScan);
    box({-47.5f,-48.568f,.012f},{74.f,.103f,.041f},FloorScan);
    for (float x : {-80.f,-73.f,-65.3f,-55.1f,-43.8f,-35.4f,-27.f,-17.f})
    {
        box({x,-51.68f,.012f},{2.82f,.102f,.008f},Stripe);
        box({x+1.2f,-48.53f,.038f},{.61f,.33f,.064f},Steel);
        for (int slot=-3;slot<=3;++slot)
            box({x+1.2f+slot*.073f,-48.53f,.075f},{.031f,.269f,.013f},Oxide);
    }
    for (float y : {-52.4f,-51.4f,-50.4f,-49.4f})
        box({-43.92f,y,.015f},{.31f,.51f,.007f},Stripe);

    auto wall=[&](float a,float b,float y,float bottom,float top,int material)
    {
        box({(a+b)*.5f,y,(top+bottom)*.5f},{b-a,.35f,top-bottom},material,true);
    };
    auto frontWing=[&](float a,float b)
    {
        wall(a,b,Front,0,.72f,ConcreteScan);
        wall(a,b,Front,.72f,Eave,Brick);
        box({(a+b)*.5f,Front-.19f,.74f},{b-a,.086f,.14f},ConcreteScan);
    };
    // A real masonry opening/corner has a quoined pier, plinth and cap instead
    // of an infinitely thin box cut. It also gives the edge a readable
    // silhouette at grazing angles.
    auto pier=[&](float x,float y,float bottom,float top)
    {
        const float h=top-bottom;
        if(h<.25f) return;
        box({x,y,bottom+h*.5f},{.54f,.54f,h},Brick,true);
        box({x,y,bottom+.28f},{.64f,.64f,.56f},ConcreteScan,true);
        box({x,y,top-.055f},{.62f,.62f,.11f},ConcreteScan,true);
        for(int i=0;i<7;i++)
        {
            const float z=bottom+.62f+i*(h-.80f)/6.0f;
            const float w=(i%2==0)?.61f:.53f;
            box({x,y,z},{w,w,.095f},i%2==0?Brick:ConcreteScan);
        }
        // Individual brick ends on the four exposed pier faces. Without these
        // the side of a wall is still a flat textured plane at grazing angles.
        const int rows=(int)std::max(4.f,std::min(9.f,h/.52f));
        for(int row=0;row<rows;row++)
        {
            const float z=bottom+.16f+row*(h-.32f)/std::max(1,rows-1);
            for(int face=0;face<4;face++)
            {
                const float nx=face==0?1.f:face==1?-1.f:0.f;
                const float ny=face==2?1.f:face==3?-1.f:0.f;
                const float tx=-ny,ty=nx;
                for(int col=-1;col<=1;col+=2)
                {
                    const float off=col*.145f;
                    const float depth=.276f+((row+col)&1?(.028f):(.010f));
                    const float sx=nx!=0.f?.065f:.145f;
                    const float sy=ny!=0.f?.065f:.145f;
                    box({x+nx*depth+tx*off,y+ny*depth+ty*off,z},{sx,sy,.075f},Brick,true);
                }
            }
        }
    };

    frontWing(West,PortalLeft);
    frontWing(PortalRight,-52.2f);
    frontWing(-48.4f,East);
    wall(PortalLeft,PortalRight,Front,3.25f,Eave,Brick);
    wall(-52.2f,-48.4f,Front,2.69f,Eave,Brick);
    wall(West,-62.1f,Back,0,Eave,Brick);
    wall(-58.25f,-49.5f,Back,0,Eave,Brick);
    wall(-45.8f,East,Back,0,Eave,Brick);
    wall(-62.1f,-58.25f,Back,2.82f,Eave,Brick);
    wall(-49.5f,-45.8f,Back,2.51f,Eave,Brick);
    // Quoins at exposed wall ends and portal jambs.
    for (float x : {West,PortalLeft,PortalRight,-52.2f,-48.4f,East})
        pier(x,Front,0.f,Eave);
    for (float x : {West,-62.1f,-58.25f,-49.5f,-45.8f,East})
        pier(x,Back,0.f,Eave);
    for (float y : {Front,Back})
    {
        pier(West,y,0.f,Eave);
        pier(East,y,0.f,Eave);
    }
    for (float x : {West,East})
    {
        box({x,(Front+Back)*.5f,2.36f},{.36f,Back-Front+.35f,Eave},Brick,true);
        box({x,(Front+Back)*.5f,.42f},{.45f,Back-Front+.45f,.81f},ConcreteScan);
    }
    box({(West+East)*.5f,(Front+Back)*.5f,.035f},{East-West-.19f,Back-Front-.15f,.082f},FloorScan,true);
    shapes.back().footing=true;
    surfaces.push_back({{West+.098f,(Front+Back)*.5f,.076f},{1,0,0},East-West-.196f,Back-Front-.16f,0.f});
    for (float x : {-55.3f,-45.8f})
    {
        // Deep frames and dark backing give the upper windows a readable recess.
        box({x,Front-.224f,3.51f},{2.43f,.105f,1.21f},ConcreteScan);
        box({x,Front-.287f,3.52f},{2.23f,.081f,1.025f},Steel);
        for (float edge : {-.51f,.51f})
            box({x,Front-.345f,3.52f+edge},{2.29f,.073f,.082f},PaintedSteel);
        for (int mullion=-2;mullion<=2;++mullion)
            box({x+mullion*.55f,Front-.346f,3.52f},{.075f,.075f,1.085f},PaintedSteel);
        box({x,Front-.385f,3.522f},{2.29f,.087f,.062f},PaintedSteel);
        box({x,Front-.254f,2.91f},{2.56f,.24f,.135f},ConcreteScan);
    }

    const float middle=(Front+Back)*.5f;
    const Vec ridge{(West+East)*.5f,middle,5.89f};
    span({ridge.x,Front-.47f,4.52f},ridge,East-West+.92f,.21f,Sheet,0,true);
    span(ridge,{ridge.x,Back+.45f,4.52f},East-West+.92f,.21f,Sheet,0,true);
    span({West-.53f,middle,5.99f},{East+.53f,middle,5.99f},.295f,.155f,Steel);
    for (float side : {Front-.48f,Back+.47f})
    {
        span({West-.43f,side,4.52f},{East+.44f,side,4.52f},.15f,.16f,Steel,Pipe);
        for (float x : {West+.25f,East-.25f})
            span({x,side,.11f},{x,side,4.57f},.117f,.117f,Oxide,Pipe);
    }
    SurfaceBatch gables{Brick,{}};
    for (float x : {West,East})
    {
        const float sign=x==West?-1.f:1.f;
        for (Vec point : {Vec{x,Front,4.66f},Vec{x,middle,5.85f},Vec{x,Back,4.66f}})
            gables.vertices.insert(gables.vertices.end(),{point.x,point.y,point.z,sign,0,0,point.y*.35f,point.z*.35f});
    }
    dressing.push_back(std::move(gables));

    // A loading canopy frames a direct entrance while the two rear doors stay usable.
    const float door=(PortalLeft+PortalRight)*.50f;
    box({door,(Front-2.10f),3.33f},{6.07f,4.52f,.174f},Sheet,true);
    for (float side : {-1.f,1.f})
    {
        const Vec post{door+side*2.91f,Front-4.14f,0};
        box(post+Vec{0,0,.17f},{.57f,.56f,.34f},ConcreteScan,true);
        box(post+Vec{0,0,1.69f},{.147f,.17f,3.34f},Steel,true);
        box(post+Vec{0,0,.74f},{.182f,.18f,.64f},Stripe);
        span(post+Vec{0,.0f,2.75f},post+Vec{0,.83f,3.22f},.115f,.09f,Steel);
        box({door+side*2.64f,Front-.242f,1.60f},{.20f,.24f,3.2f},Oxide);
    }
    prop({door,Front-.286f,3.93f},SignMesh,ShopSign,Pi*.5f,{.83f,.83f,.66f});
    for (float x : {-65.7f,-59.8f,-53.8f,-47.5f})
    {
        span({x,Front+.21f,4.34f},{x,Back-.21f,4.34f},.17f,.26f,Steel);
        span({x,Front+.21f,4.34f},{x,middle,5.70f},.098f,.12f,Oxide);
        span({x,middle,5.70f},{x,Back-.21f,4.34f},.098f,.12f,Oxide);
        prop({x,middle,4.18f},Lamp,Steel,Pi*.5f,{2.52f,.84f,1.41f});
    }
    span({West+.47f,Back-.66f,2.99f},{East-.47f,Back-.66f,2.99f},.193f,.193f,PaintedSteel,Pipe);
    span({West+.47f,Back-.66f,2.65f},{East-.47f,Back-.66f,2.65f},.143f,.143f,Oxide,Pipe);
    for (float x : {-54.80f,-47.07f})
    {
        box({x,Back-.58f,.145f},{1.88f,1.32f,.473f},ConcreteScan,true);
        prop({x,Back-.60f,.399f},Pump,PaintedSteel,Pi*.50f,{.57f,.57f,.64f});
    }

    // A wheelset on inspection stands and a tool bench give the room a visible purpose.
    constexpr float trackY=-43.25f;
    const Vec axleA{-67.15f,trackY,.86f}, axleB{-64.32f,trackY,.86f};
    box({-65.74f,trackY,.19f},{3.36f,1.49f,.27f},ConcreteScan,true);
    box({-65.74f,trackY,.352f},{3.12f,1.28f,.11f},Steel);
    for (float x : {-66.84f,-64.66f})
    {
        box({x,trackY,.57f},{.32f,.69f,.43f},PaintedSteel);
        span({x-.108f,trackY,.86f},{x+.095f,trackY,.86f},1.08f,1.08f,Steel,Pipe);
        span({x-.132f,trackY,.86f},{x+.136f,trackY,.86f},.29f,.29f,Oxide,Pipe);
    }
    span(axleA,axleB,.16f,.16f,Steel,Pipe);
    for(float side : {-1.f,1.f}){
        box({-65.74f,trackY+side*.78f,.095f},{3.39f,.087f,.024f},Stripe);
        box({-54.86f+side*1.28f,-42.96f,.453f},{.14f,.82f,.77f},PaintedSteel,true);
    }
    // Proper framed workbench: thin top, four legs, under-frame and lower
    // shelf. The old version was two solid slabs and read as a red box.
    prop({-54.86f,-42.96f,.076f},WorkbenchMesh,Oxide,0.f,{1,1,1});
    box({-54.86f,-42.96f,.49f},{3.04f,.98f,.86f},Steel,true);
    shapes.back().visible=false;
    prop({-54.14f,-43.11f,.963f},CrateMesh,Crate,Pi*.50f,{.58f,.40f,.55f});
    prop({-56.37f,-41.78f,.076f},CrateMesh,Crate,.12f,{.76f,.79f,.76f});
    box({-56.15f,-42.73f,1.02f},{.36f,.24f,.13f},PaintedSteel);
    box({-54.41f,-43.55f,.09f},{3.07f,.078f,.016f},Stripe);
    span({-53.46f,Back-.28f,2.26f},{-53.46f,Back-.28f,3.97f},.067f,.067f,Oxide,Pipe);
    box({-53.46f,Back-.29f,2.21f},{.46f,.19f,.32f},Steel);
    prop({-57.43f,Back-1.27f,.076f},Skid,Oxide,-.13f,{.78f,.78f,.8f});

    // Stock and workshop clutter stay to the edges of the through route.
    auto drum=[&](float x,float y,float angle)
    {
        placed(ground(x,y),DrumMesh,Drum,angle,{1.12f,1.12f,1.12f},{.61f,.61f,1.00f});
    };
    for (float x : {-68.45f,-67.72f,-66.98f}) drum(x,Front-1.47f,.19f*x);
    drum(-48.55f,Back-1.89f,.48f);
    drum(-44.48f,Front-1.82f,1.13f);
    placed({-66.62f,Back-1.24f,.077f},RackMesh,Rack,Pi,{.98f,1.f,.96f},{.83f,.48f,.79f});
    placed({-46.62f,Back-.97f,.077f},RackMesh,Rack,Pi,{1.10f,1.f,.96f},{.92f,.49f,.79f});
    prop({-54.66f,Front+1.18f,.08f},DollyMesh,Dolly,Pi*.77f);
    placed(ground(-67.3f,Front-1.13f),CrateMesh,Crate,.10f,{1.02f,1.02f,1.03f},{.51f,1.16f,.46f});
    placed(ground(-57.21f,Front-1.42f),CrateMesh,Crate,Pi*.55f,{1.09f,1.09f,1.09f},{.55f,1.24f,.46f});
    prop({-65.09f,Back-1.23f,.076f},CrateMesh,Crate,-.16f,{.87f,.87f,.87f});
    prop(ground(-55.07f,Front-1.64f),Skid,Oxide,.33f,{1.21f,.92f,.94f});
    prop({-64.7f,Back-.67f,.08f},Cabinet,PaintedSteel,-Pi*.5f,{1.23f,1.23f,1.23f});

    for (float x : {-73.6f,-55.3f,-42.3f,-28.5f})
        placed(ground(x,-54.17f),BarrierMesh,Barrier,.041f*x,{1.20f,1.02f,1.02f},{1.81f,.39f,1.08f});
    for (int i=0;i<18;++i)
    {
        const float x=-80.5f+i*3.28f;
        if (i==4||i==12) continue;
        prop(ground(x,-59.92f),FenceMesh,Steel,Pi*.50f);
        if (i%3!=1)
        {
            const float shift=static_cast<float>((i*7)%13)*.33f;
            const float height=.98f+static_cast<float>(i%4)*.21f;
            prop(ground(x+shift,-63.27f-static_cast<float>(i%3)*.35f),FirMesh,Canopy,i*1.1f,{1.1f,1.1f,height});
        }
    }
    for (int i=0;i<34;++i)
    {
        const float x=-81.1f+static_cast<float>(i)*1.68f;
        const float y=-55.65f-std::sin(i*1.77f)*.57f;
        const float scale=.41f+static_cast<float>((i*13)%17)*.042f;
        prop(ground(x,y),Weed,18,i*1.37f,{scale,scale,scale});
    }

    for (float x : {-76.3f,-39.1f,-16.1f})
    {
        const Vec post=ground(x,-56.14f);
        box(post+Vec{0,0,.19f},{.44f,.44f,.40f},ConcreteScan,true);
        span(post,post+Vec{0,0,5.82f},.13f,.13f,Steel,Pipe);
        span(post+Vec{0,0,5.75f},post+Vec{0,1.14f,5.90f},.082f,.082f,Steel,Pipe);
        prop(post+Vec{0,1.16f,5.81f},Lamp,Steel,Pi*.5f,{1.18f,1.03f,1.06f});
    }

    // ---- Rail-yard dressing pass (0.24) -------------------------------------
    // Reference: weathered freight yard with overhead trusses, tire stacks,
    // pallets, weeds and a working warehouse facade. Everything below is
    // decoration: no collision, no route/ loot changes.
    auto tireStack=[&](float x,float y,int count,float phase)
    {
        const Vec base=ground(x,y);
        for (int i=0;i<count;++i)
            prop(base+Vec{0,0,i*.225f},TireMesh,Tread,phase+i*.31f,{1.0f,1.0f,1.0f});
    };
    auto pallet=[&](float x,float y,float yaw,float lift)
    {
        prop(ground(x,y)+Vec{0,0,.055f+lift},Skid,Oxide,yaw,{1.18f,1.18f,.95f});
    };
    auto gantry=[&](float x)
    {
        for (float y : {-56.9f,-48.15f})
        {
            box({x,y,3.60f},{.38f,.38f,7.20f},Steel);
            box({x,y,.12f},{.94f,.94f,.24f},ConcreteScan);
        }
        for (float z : {6.34f,6.96f})
            box({x,-52.52f,z},{.22f,8.80f,.18f},Steel);
        int bay=0;
        for (float y=-56.9f;y<-48.6f;y+=1.25f,++bay)
        {
            if (bay%2==0) span({x,y,6.34f},{x,y+1.25f,6.96f},.070f,.070f,Steel);
            else span({x,y,6.96f},{x,y+1.25f,6.34f},.070f,.070f,Steel);
        }
        // Drop lamp under the truss.
        prop({x,-52.5f,5.72f},Lamp,Steel,Pi*.5f,{1.30f,1.10f,1.15f});
    };
    gantry(-74.9f);
    gantry(-56.5f);

    // Overhead cables between the two portals and the yard poles.
    for (float y : {-54.4f,-52.4f,-50.4f})
        span({-74.9f,y,6.58f},{-56.5f,y,6.58f},.032f,.032f,Oxide);
    for (float x : {-80.4f,-66.2f,-47.2f})
    {
        const Vec base=ground(x,-57.35f);
        box(base+Vec{0,0,.18f},{.50f,.50f,.36f},ConcreteScan);
        span(base,base+Vec{0,0,6.30f},.13f,.13f,Steel,Pipe);
        box(base+Vec{0,0,6.10f},{.30f,2.10f,.12f},Steel);
    }

    // West gable: pilasters and three recessed windows make the blank brick
    // wall read as a real elevation.
    for (float y : {-46.7f,-44.5f,-42.3f,-40.1f})
        box({West-.34f,y,2.30f},{.32f,.46f,4.55f},Brick);
    for (float y : {-45.55f,-43.75f,-41.95f})
    {
        box({West-.23f,y,3.34f},{.10f,1.20f,1.30f},Sheet);
        box({West-.25f,y,3.34f},{.07f,1.40f,.08f},Steel);
        box({West-.25f,y,4.06f},{.07f,1.40f,.08f},Steel);
        box({West-.25f,y,2.62f},{.07f,1.40f,.08f},Steel);
        box({West-.25f,y-.66f,3.34f},{.07f,.08f,1.44f},Steel);
        box({West-.25f,y+.66f,3.34f},{.07f,.08f,1.44f},Steel);
        box({West-.23f,y,2.56f},{.16f,1.55f,.10f},ConcreteScan);
    }
    // Personnel door on the gable, with frame and step.
    box({West-.23f,-41.05f,1.24f},{.10f,1.44f,2.48f},Oxide);
    for (float y : {-41.82f,-40.28f})
        box({West-.27f,y,1.26f},{.08f,.12f,2.56f},Steel);
    box({West-.27f,-41.05f,2.53f},{.08f,1.44f,.12f},Steel);
    box({West-.27f,-41.05f,1.24f},{.08f,1.44f,.08f},Steel);
    box({West-.35f,-41.05f,.10f},{.34f,1.20f,.20f},ConcreteScan);
    prop({West-.20f,-41.05f,3.10f},SignMesh,ShopSign,0.f,{1.0f,1.0f,.86f});

    // South (street) elevation: roll-up door, windows, cable tray, downpipes.
    box({-66.85f,-47.44f,1.36f},{3.05f,.10f,2.72f},Sheet);
    for (float z : {.32f,1.02f,1.72f,2.42f})
        box({-66.85f,-47.50f,z},{3.12f,.04f,.055f},Oxide);
    for (float x : {-68.45f,-65.25f})
        box({x,-47.50f,1.36f},{.12f,.07f,2.80f},Steel);
    box({-66.85f,-47.50f,2.78f},{3.26f,.09f,.12f},Steel);
    for (float x : {-64.55f,-57.40f,-53.50f,-50.45f})
    {
        box({x,-47.45f,3.38f},{1.14f,.10f,1.22f},Sheet);
        box({x,-47.52f,3.38f},{1.30f,.06f,.07f},Steel);
        box({x,-47.52f,4.02f},{1.30f,.06f,.07f},Steel);
        box({x,-47.52f,2.74f},{1.30f,.06f,.07f},Steel);
        box({x-.62f,-47.52f,3.38f},{.07f,.06f,1.36f},Steel);
        box({x+.62f,-47.52f,3.38f},{.07f,.06f,1.36f},Steel);
    }
    span({-69.4f,-47.52f,4.16f},{-44.0f,-47.52f,4.16f},.10f,.10f,Oxide);
    for (float x : {-68.95f,-48.20f})
        span({x,-47.50f,.12f},{x,-47.50f,4.32f},.085f,.085f,Oxide,Pipe);
    for (float x : {-66.85f,-52.10f})
        box({x,-47.56f,4.10f},{.42f,.26f,.22f},PaintedSteel);

    // Tire stacks and pallets at the shoulder, clear of the walking lane.
    tireStack(-75.55f,-55.80f,3,.13f);
    tireStack(-74.35f,-55.62f,3,.71f);
    tireStack(-67.05f,-55.55f,3,1.22f);
    tireStack(-61.55f,-55.40f,2,1.65f);
    tireStack(-55.45f,-55.20f,2,.92f);
    tireStack(-48.55f,-55.05f,2,1.38f);
    // Two weathered containers inside the fence line read as the rail yard's yard stock.
    prop({-62.0f,-58.05f,.012f},Container,Cargo,0.f,{1.0f,1.0f,1.0f});
    prop({-51.0f,-58.15f,.012f},Container,Oxide,0.f,{1.0f,1.0f,1.0f});
    for (int i=0;i<9;++i)
    {
        const float x=-78.0f+i*3.7f;
        const float y=(i%2==0)?-54.95f:-56.95f;
        box(ground(x,y)+Vec{0,0,.030f},{1.55f+i%3*.35f,.78f,.055f},Silt,false,.21f*i);
    }
    for (int i=0;i<6;++i)
        prop(ground(-77.0f+i*5.4f,-58.4f-.35f*float(i%2)),Rock,Shale,i*1.31f,
             {.62f+.08f*float(i%3),.62f+.08f*float(i%3),.48f+.06f*float(i%3)});
    pallet(-77.10f,-55.15f,.18f,0.f);
    pallet(-76.80f,-55.25f,.34f,.10f);
    pallet(-63.05f,-55.70f,1.07f,0.f);
    pallet(-52.80f,-55.35f,.62f,0.f);
    prop(ground(-76.10f,-54.85f),CrateMesh,Crate,.22f,{.72f,.72f,.72f});
    prop(ground(-68.15f,-55.05f),CrateMesh,Crate,-.31f,{.86f,.86f,.86f});
    prop(ground(-49.45f,-55.10f),CrateMesh,Crate,.48f,{.80f,.80f,.80f});
    // Scrap planks and broken board piles.
    for (int i=0;i<9;++i)
    {
        const float x=-78.0f+i*3.05f;
        const float y=-56.35f+std::sin(i*1.3f)*.42f;
        box(ground(x,y)+Vec{0,0,.055f+i%3*.012f},{1.05f+i%4*.16f,.24f,.075f},Crate,false,.37f*i);
    }
    for (float x : {-68.9f,-64.2f,-57.9f,-47.9f})
        box({x,-47.62f,1.55f},{.18f,.18f,2.85f},Oxide);

    // Layered eave fascia, corner quoins and plinth trim soften the big box edges.
    box({West-.30f,(Front+Back)*.5f,4.56f},{.20f,Back-Front+.55f,.22f},Sheet);
    box({(West+East)*.5f,Front-.31f,4.56f},{East-West+.40f,.20f,.22f},Sheet);
    for (float y : {Front+.18f,Back-.18f})
    {
        for (int i=0;i<9;++i)
        {
            const float z=.34f+i*.48f;
            box({West-.28f,y,z},{i%2==0?.26f:.18f,.34f,.38f},i%2==0?ConcreteScan:Brick);
        }
    }
    box({West-.26f,(Front+Back)*.5f,.20f},{.20f,Back-Front-.10f,.34f},ConcreteScan);
    for (float x : {-64.55f,-57.40f,-53.50f,-50.45f})
        box({x,-47.52f,4.03f},{1.34f,.10f,.12f},ConcreteScan);

    // Verge vegetation: denser than a mown strip, but still short of the fence.
    for (int i=0;i<48;++i)
    {
        const float x=-80.2f+i*1.35f;
        const float y=-56.55f-std::sin(i*.83f)*.38f-float(i%4)*.07f;
        const float s=.30f+float((i*7)%13)*.019f;
        prop(ground(x,y),Weed,18,i*1.71f,{s,s,s});
    }
    for (int i=0;i<18;++i)
    {
        const float x=-81.0f+i*3.45f;
        const float y=-60.55f-float(i%3)*.62f;
        const float s=.72f+float((i*5)%7)*.07f;
        const float h=1.55f+float((i*3)%6)*.13f;
        prop(ground(x,y),FirMesh,Canopy,i*1.23f,{s,s,h});
    }
    for (int i=0;i<14;++i)
    {
        const float x=-79.4f+i*4.10f;
        const float y=-57.85f-float(i%2)*.45f;
        prop(ground(x,y),FirMesh,Canopy,i*2.11f,{1.05f,1.05f,.62f});
    }
}
}
