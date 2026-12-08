#include "raid.hpp"

#include <cassert>
#include <iostream>
#include <queue>

// Trader standing and rations are progression rules; tests that just need stock unlock them.
static void Trader(tide::Game& game)
{
    game.reputation = 10;
    for (int& b : game.bought) b = 0;
    for (int& b : game.gearBought) b = 0;
}


namespace
{
void Wait(tide::Game& game, float seconds)
{
    for (int i=0; i<static_cast<int>(seconds*120); ++i) game.Frame(1.f/120,0,0,0,0);
}

// Equip the owned gear of one tier: weapon/armor/pack kind offsets are 0/3/6.
void EquipTier(tide::Game& game, int tier)
{
    game.reputation = 10;                       // trader standing unlocks every tier
    for (int& b : game.bought) b = 0;           // and the rations are per raid
    for (int& b : game.gearBought) b = 0;
    Trader(game);
    game.Command(tide::BuyGear, tier, 0, 0);
    assert(game.gear.back().Kind == tier);
    game.Command(tide::EquipGear, 0, static_cast<int>(game.gear.back().Id), 0);
    Trader(game);
    game.Command(tide::BuyGear, 3 + tier, 0, 0);
    game.Command(tide::EquipGear, 1, static_cast<int>(game.gear.back().Id), 0);
    Trader(game);
    game.Command(tide::BuyGear, 9 + tier, 0, 0);
    game.Command(tide::EquipGear, 2, static_cast<int>(game.gear.back().Id), 0);
}

// Check a continuous path from the insertion point to each objective at player collision size.
struct Routes
{
    int minX, minY, cols, rows;
    std::vector<bool> visited;

    Routes(const tide::Station& station, tide::Vec spawn)
        : minX(std::ceil(station.minX)), minY(std::ceil(station.minY)),
          cols(static_cast<int>(std::floor(station.maxX))-minX+1),
          rows(static_cast<int>(std::floor(station.maxY))-minY+1), visited(cols*rows)
    {
        auto openAt = [&](float x, float y)
        {
            tide::Vec at{x,y,station.terrain.Height(x,y)};
            at.z = station.Floor(at);
            return station.Walkable(at,.28f,1.67f);
        };
        std::queue<std::pair<int,int>> open;
        open.push({std::lround(spawn.x),std::lround(spawn.y)});
        visited[Index(open.front().first,open.front().second)]=true;
        while (!open.empty())
        {
            const auto [x,y]=open.front();
            open.pop();
            for (const auto& [dx,dy] : {std::pair{1,0},{-1,0},{0,1},{0,-1}})
            {
                const int nx=x+dx,ny=y+dy;
                if (!Inside(nx,ny) || visited[Index(nx,ny)]) continue;
                if (!openAt(nx,ny) || !openAt(x+dx*.5f,y+dy*.5f)) continue;
                visited[Index(nx,ny)]=true;
                open.push({nx,ny});
            }
        }
    }

    bool Inside(int x, int y) const
    {
        return x>=minX && y>=minY && x<minX+cols && y<minY+rows;
    }

    int Index(int x, int y) const { return (y-minY)*cols+x-minX; }

    bool Reaches(tide::Vec p) const
    {
        for (int x=std::floor(p.x-1.8f); x<=std::ceil(p.x+1.8f); ++x)
            for (int y=std::floor(p.y-1.8f); y<=std::ceil(p.y+1.8f); ++y)
                if (Inside(x,y) && visited[Index(x,y)] &&
                    tide::FlatDistance(p,{float(x),float(y),0})<1.8f) return true;
        return false;
    }
};

tide::Vec Vertex(const tide::SurfaceBatch& batch, size_t i)
{
    const auto& v=batch.vertices;
    return {v[i*8],v[i*8+1],v[i*8+2]};
}

void VisualSeams()
{
    using namespace tide;
    for (int map=0; map<3; ++map)
    {
        const Station station(map);
        for (const auto& batch : station.dressing)
        {
            assert(batch.material>=0 && batch.material<static_cast<int>(Materials.size()));
            assert(!batch.vertices.empty() && batch.vertices.size()%24==0);
            for (float value : batch.vertices) assert(std::isfinite(value));
            for (size_t i=0; i<batch.vertices.size(); i+=8)
                assert(std::abs(Vec{batch.vertices[i+3],batch.vertices[i+4],batch.vertices[i+5]}.Length()-1.f)<.0001f);
        }
        const auto horizon=std::find_if(station.dressing.begin(),station.dressing.end(),
            [](const SurfaceBatch& mesh){return mesh.material==16;});
        assert(horizon!=station.dressing.end());
        // The first emitted quad shares the native height field’s southern border.
        for (size_t vertex : {0,5})
        {
            const Vec p=Vertex(*horizon,vertex);
            assert(std::abs(station.terrain.Height(p.x,p.y)-p.z)<.00005f);
        }
        assert(!station.Walkable(Vertex(*horizon,1),.28f,1.67f));
        const auto plate=std::find_if(station.dressing.begin(),station.dressing.end(),
            [](const SurfaceBatch& mesh){return mesh.material==21;});
        assert(plate!=station.dressing.end() && plate->vertices.size()>=18*8);
        const Vec rampTop=(Vertex(*plate,1)+Vertex(*plate,2))*.5f;
        const Vec deckStart=(Vertex(*plate,6)+Vertex(*plate,11))*.5f;
        const Vec deckEnd=(Vertex(*plate,7)+Vertex(*plate,8))*.5f;
        const Vec firstStep=(Vertex(*plate,12)+Vertex(*plate,17))*.5f;
        assert((rampTop-deckStart).Length()<.00005f);
        assert((deckEnd-firstStep).Length()<.00005f);
        for (Vec p : {rampTop,deckStart,deckEnd,firstStep})
            assert(std::abs(station.Floor(p)-p.z)<.0005f);
        if (map!=1) continue;
        const auto ballast=std::find_if(station.dressing.begin(),station.dressing.end(),
            [](const SurfaceBatch& mesh){return mesh.material==22;});
        assert(ballast!=station.dressing.end());
        constexpr size_t segments=13, vertsPerSegment=18;
        assert(ballast->vertices.size()==2*segments*vertsPerSegment*8);
        for (size_t lane=0; lane<2; ++lane)
        {
            for (size_t segment=0; segment<segments; ++segment)
            {
                const size_t i=(lane*segments+segment)*vertsPerSegment;
                const Vec near=(Vertex(*ballast,i)+Vertex(*ballast,i+5))*.5f;
                const Vec far=(Vertex(*ballast,i+1)+Vertex(*ballast,i+2))*.5f;
                const Vec middle=(near+far)*.5f;
                assert(std::abs(station.Floor(middle)-middle.z)<.0005f);
                assert(std::abs(far.z-near.z)<=.085f*1.5f+.0001f);
                const auto weight=[&](size_t vertex){return ballast->vertices[(i+vertex)*8+6];};
                assert(weight(0)==(segment==0?0.f:1.f));
                assert(weight(1)==(segment+1==segments?0.f:1.f));
                for (size_t edge : {6,7,14,16,17}) assert(weight(edge)==0.f);
                assert(weight(8)==weight(1) && weight(11)==weight(0));
                assert(weight(12)==weight(0) && weight(13)==weight(1));
                if (segment+1<segments)
                {
                    assert((Vertex(*ballast,i+1)-Vertex(*ballast,i+vertsPerSegment)).Length()<.00005f);
                    assert((Vertex(*ballast,i+2)-Vertex(*ballast,i+vertsPerSegment+5)).Length()<.00005f);
                }
            }
        }
    }
}

void RailStreetRoute()
{
    using namespace tide;
    const Station station(1);
    // The painted road is now part of the terrain. Thin overlay slabs would
    // reintroduce a material step or depth fighting at the shoulder.
    assert(std::none_of(station.shapes.begin(),station.shapes.end(),
        [](const Solid& shape){return shape.visible&&(shape.material==25||shape.material==28);}));
    constexpr float x=-61.15f;
    for (int i=0;i<58;++i)
    {
        Vec p{x,-53.9f+i*.28f,.09f};
        p.z=station.Floor(p);
        assert(station.Walkable(p,.28f,1.67f));
    }
    int hit=-1;
    assert(station.Trace({x,-53.9f,1.64f},{x,-38.0f,1.64f},hit)>1.f);
    assert(station.Trace({-67.4f,-47.75f,1.55f},{-67.4f,-46.9f,1.55f},hit)<1.f && hit>=0);
    assert(station.Trace({x,-44.0f,1.65f},{x,-44.0f,7.65f},hit)<1.f && hit>=0);
}

void Maps()
{
    std::array<std::size_t,3> solids{};
    for (int map=0; map<3; ++map)
    {
        tide::Game game;
        game.Command(tide::SelectMap,map,0,0);
        game.Command(tide::SetDifficulty,2,0,0);
        game.Start(43321);
        game.Command(tide::SelectMap,(map+1)%3,0,0); // Selections are only editable before deploying.
        assert(game.station.map==map && game.caches.size()==25 && game.enemies.size()==9);
        assert(game.station.Walkable(game.position,.28f,1.67f));
        solids[map]=game.station.shapes.size();
        float f[tide::snap::Size];
        game.Snapshot(f,tide::snap::Size);
        assert(f[tide::snap::Duration]==(map==0?780:map==1?750:760));
        const Routes routes(game.station,game.position);
        for (const auto& enemy : game.enemies)
            assert(game.station.Walkable(enemy.at,.28f,1.67f) && routes.Reaches(enemy.at));
        for (const auto& cache : game.caches)
        {
            if (!cache.powered) assert(routes.Reaches(cache.at));
        }
        for (int gate=0; gate<4; ++gate)
            assert(routes.Reaches({f[tide::snap::GateBase+gate*3],f[tide::snap::GateBase+gate*3+1],0}));
        assert(routes.Reaches(game.station.district.sites[0]));
        assert(routes.Reaches(game.station.district.exit));
        const float oldArea = map==0 ? 171.8f*161.f : 207.1f*129.6f;
        assert((game.station.maxX-game.station.minX)*(game.station.maxY-game.station.minY)>oldArea*2.f);
        const auto [low,high] = std::minmax_element(game.station.topography.begin(),game.station.topography.end());
        assert(*high-*low>7.f);
        const auto surface = game.station.terrain.Vertices();
        for (size_t v=0; v<surface.size(); v+=8)
            assert(std::abs(surface[v+2]-game.station.terrain.Height(surface[v],surface[v+1]))<.0001f);
        game.enemies.clear();
        const auto cache=game.caches[0].at;
        game.position={cache.x-1.68f,cache.y,game.station.Floor(cache)};
        game.yaw=0;
        game.pitch=-.64f;
        game.Command(tide::Search,0,0,0);
        Wait(game,1.25f);
        assert(game.openCache==0 && game.bag==2);
        const auto item=game.caches[0].content.Items()[0].Value;
        game.Command(tide::MoveItem,3|(1<<3),item.Id,0);
        assert(game.carry.Pack.Find(item.Id) && !game.caches[0].content.Find(item.Id));
        game.Command(tide::Bag,0,0,0);
        game.raid.Elapsed=120;
        const int gate=game.raid.WestOpen?0:1;
        game.position={f[tide::snap::GateBase+gate*3],f[tide::snap::GateBase+gate*3+1],f[tide::snap::GateBase+gate*3+2]};
        Wait(game,8.2f);
        assert(game.phase==2 && game.recovered>=1);
    }
    assert(solids[0]!=solids[1] && solids[1]!=solids[2] && solids[0]!=solids[2]);
}

void LookAt(tide::Game& game, tide::Vec target)
{
    const auto vector = target - game.position - tide::Vec{0,0,1.61f};
    game.yaw = std::atan2(vector.y,vector.x);
    game.pitch = std::atan2(vector.z,std::hypot(vector.x,vector.y));
}

void FieldRoute()
{
    using namespace tide;
    using namespace tide::snap;
    for (int map=0; map<3; ++map)
    {
        Game game;
        game.Command(SelectMap,map,0,0);
        game.Start(8823);
        game.enemies.clear();
        const auto& field = game.station.district;
        const Vec direction = tide::Direction(field.heading);
        const Vec beforeDoor = field.shutter-direction, afterDoor = field.shutter+direction;
        int hit = -1;
        assert(game.station.Trace(beforeDoor,afterDoor,hit)<1.f && hit>=0);
        assert(!game.raid.Eligible(tl::Gate::Service,false));
        game.position=field.sites[1]-direction*1.60f;
        LookAt(game,field.sites[1]+Vec{0,0,.88f});
        game.Command(Search,0,0,0);
        float frame[Size];
        game.Snapshot(frame,Size);
        assert(frame[FieldOperating]==0 && frame[FieldFlags]==0);

        game.position = field.sites[0] - direction*1.60f;
        game.position.z = game.station.Floor(game.position);
        LookAt(game,field.sites[0]+Vec{0,0,.88f});
        game.Command(Search,0,0,0);
        game.Snapshot(frame,Size);
        assert(frame[FieldOperating]==1.f && frame[FieldFlags]==0.f);
        game.Frame(1.f/60.f,1.f,0,0,0);
        Wait(game,.1f);
        game.Snapshot(frame,Size);
        assert(frame[FieldOperating]==0.f && frame[FieldFlags]==0.f);
        game.Command(Search,0,0,0);
        Wait(game,2.30f);
        game.Snapshot(frame,Size);
        assert(frame[FieldFlags]==1.f && !game.raid.ServiceReady);
        assert(game.station.Trace(beforeDoor,afterDoor,hit)>1.f);
        const auto sealed=std::find_if(game.caches.begin(),game.caches.end(),[](const Cache& box){return box.powered;});
        assert(sealed!=game.caches.end());
        game.position=beforeDoor-direction;
        game.position.z=game.station.Floor(game.position);
        game.yaw=field.heading;
        game.pitch=0;
        for(int i=0;i<800 && FlatDistance(game.position,sealed->at)>1.75f;++i)
            game.Frame(1.f/120,1.f,0,0,0);
        assert(FlatDistance(game.position,sealed->at)<1.80f);
        Wait(game,.34f);
        LookAt(game,sealed->at+Vec{0,0,.10f});
        game.Command(Search,0,0,0);
        Wait(game,1.3f);
        assert(game.openCache==sealed-game.caches.begin() && !sealed->content.Items().empty());
        const auto contents=sealed->content.Items()[0].Value;
        game.Command(MoveItem,3|(1<<3),contents.Id,0);
        assert(game.carry.Pack.Find(contents.Id) && !sealed->content.Find(contents.Id));
        game.Command(Bag,0,0,0);

        const Vec terrainPoint = field.exit;
        const auto above = terrainPoint+Vec{0,0,2}, below = terrainPoint-Vec{0,0,2};
        const float land = game.station.Trace(above,below,hit);
        assert(hit==-2 && std::abs(land-.5f)<.02f);

        game.position = field.sites[1]-direction*18.35f;
        game.position.z = game.station.Floor(game.position);
        const float entry = game.position.z;
        game.yaw = field.heading;
        game.pitch = 0;
        for (int i=0; i<1200 && FlatDistance(game.position,field.sites[1])>1.25f; ++i)
            game.Frame(1.f/120,1.f,0,0,0);
        assert(FlatDistance(game.position,field.sites[1])<1.45f);
        assert(game.position.z>entry+1.35f && std::abs(game.position.z-field.sites[1].z)<.12f);
        Wait(game,.40f);
        LookAt(game,field.sites[1]+Vec{0,0,.88f});
        game.Command(Search,0,0,0);
        Wait(game,3.5f);
        assert(game.raid.ServiceReady);
        const auto stairsStart=field.sites[1]+direction*12.55f;
        game.position=stairsStart;
        game.position.z=game.station.Floor(game.position);
        const float stairsBottom=game.position.z;
        game.yaw=field.heading+Pi;
        game.pitch=0;
        for(int i=0;i<900 && FlatDistance(game.position,field.sites[1])>1.40f;++i)
            game.Frame(1.f/120,1.f,0,0,0);
        assert(FlatDistance(game.position,field.sites[1])<1.50f);
        assert(game.position.z>stairsBottom+1.40f && std::abs(game.position.z-field.sites[1].z)<.12f);
        Wait(game,.40f);
        game.raid.Elapsed=89.f;
        assert(!game.raid.Eligible(tl::Gate::Service,false));
        game.raid.Elapsed=121.f;
        assert(game.raid.Eligible(tl::Gate::Service,false));
        game.position = field.exit;
        Wait(game,7.25f);
        assert(game.phase==2 && game.recovered>=contents.Count && game.value>0);
        game.Command(Deploy,0,0,0);
        game.Start(8823);
        assert(!game.raid.ServiceReady && game.station.Trace(beforeDoor,afterDoor,hit)<1.f);
    }
}

void Gear()
{
    std::array<float,3> speed{},damage{},motion{};
    std::array<float,3> capacity{};
    for (int i=0; i<3; ++i)
    {
        tide::Game game;
        game.cash=10000;
        EquipTier(game,i);
        // Buy and install the extended magazine so capacity matches the tier tests.
        game.Command(tide::Shop,18+3,2,0);
        game.Command(tide::Attach,3,0,0);
        game.Start(62287);
        game.enemies.clear();
        int armorKind = -1;
        for (const auto& piece : game.gear)
            if (piece.Id == static_cast<uint32_t>(game.equippedArmor)) armorKind = piece.Kind;
        assert(armorKind == 3 + i);
        assert(game.armorWear > .99f);
        capacity[i]=(float)game.weapon.Rounds;
        game.Command(tide::FireDown,0,0,0);
        game.Command(tide::FireUp,0,0,0);
        assert(game.bullets.size()==1);
        speed[i]=game.bullets[0].speed.Length();
        damage[i]=game.bullets[0].ammo.Damage;
        const tide::Vec spawn=game.position;
        for(int n=0;n<75;++n)game.Frame(1.f/120,1,0,0,0);
        motion[i]=tide::FlatDistance(spawn,game.position);
        game.Finish(4);   // timeout keeps the loadout
        assert(game.carry.Pack.Width()==(i==0?6:i==1?5:i==2?8:0));
    }
    assert(capacity[0]==28 && capacity[1]==34 && capacity[2]==18);
    assert(speed[1]<speed[0] && speed[0]<speed[2]);
    assert(damage[1]<damage[0] && damage[0]<damage[2]);
    assert(motion[2]<motion[0] && motion[2]<motion[1]);

    // Pack swap migrates reserved items; movement rejects a full destination.
    tide::Game inventory;
    inventory.cash=10000;
    inventory.Command(tide::BuyGear,11,0,0);   // freight pack
    inventory.Command(tide::EquipGear,2,static_cast<int>(inventory.gear.back().Id),0);
    for (int i=0; i<2; ++i) assert(inventory.carry.Pack.AutoPlace({100u+i,tl::Kind::Capacitor,1}));
    inventory.Command(tide::BuyGear,10,0,0);   // compact pack
    const int compact=static_cast<int>(inventory.gear.back().Id);
    inventory.Command(tide::EquipGear,2,compact,0);
    assert(inventory.carry.Pack.Width()==5);
    assert(inventory.carry.Pack.Find(100) && inventory.carry.Pack.Find(101));
    for (int i=0; i<2; ++i) inventory.carry.Pack.Remove(100+i);
    inventory.Command(tide::Bag,0,0,0);
    assert(inventory.carry.Rig.Insert({200,tl::Kind::Relay,1},2,0,true));
    inventory.Command(tide::MoveItem,0|(1<<3),200,255);
    assert(inventory.carry.Rig.Find(200) && !inventory.carry.Pack.Find(200));
    inventory.Command(tide::MoveItem,0|(1<<3)|64,200,4);
    assert(!inventory.carry.Rig.Find(200) && inventory.carry.Pack.Find(200)->Rotated);
}
}


int main()
{
    VisualSeams();
    RailStreetRoute();
    Maps();
    FieldRoute();
    Gear();
    std::cout << "PASS workshop entry, through route and roof, joined deck and rail sections match collision, expanded routes, rendered heightfield, ramp and stair movement, powered loot, survey beacons, service extraction, gear and inventory\n";
    return 0;
}
