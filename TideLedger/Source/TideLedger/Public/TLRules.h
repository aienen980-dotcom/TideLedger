#pragma once

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <utility>
#include <vector>

// The game and native tests use these same rules. World queries and presentation live in UE.
namespace tl
{
enum class Kind : uint8_t
{
    Fmj, Ap, Hp, Bandage, Splint, Painkiller, Surgery, Adrenaline, Key,
    Relay, Fuse, Logbook, Capacitor, Film, Rifle,
    SignalCell, MedAlcohol, ToolCrate, Optic, Suppressor, Grip, ExtendedMag, Ifak,
    LootRifle0, LootRifle1, LootRifle2, LootArmor, LootPack, LootHelmet, LootHelmetLight, LootHelmetHeavy,
    Headset, Count
};

struct ItemSpec
{
    const char* Name;
    int W;
    int H;
    float Mass;
    int Price;
};

inline constexpr std::array<ItemSpec, static_cast<size_t>(Kind::Count)> Specs{{
    {"02-FMJ",      1, 1, .024f, 5}, {"04-AP",        1, 1, .025f, 10},
    {"06-HP",       1, 1, .025f, 8}, {"BANDAGE",      1, 1, .08f, 29},
    {"SPLINT",      1, 2, .22f, 46}, {"PAIN RELIEF",  1, 1, .06f, 70},
    {"TRAUMA KIT",  2, 2, .83f, 190},{"ADRENALINE",   1, 1, .10f, 120},
    {"SLUICE KEY",  1, 1, .04f, 115},{"CONTROL RELAY",2, 1, 2.6f, 265},
    {"CERAMIC FUSE",1, 1, .42f, 89}, {"STATION LOG",  2, 1, .29f, 390},
    {"CAPACITOR",   2, 2, 4.1f, 480},{"SIGNAL FILM",  1, 1, .16f, 148},
    {"DRIFT / 9",   4, 2, 4.0f, 750},
    {"SIGNAL CELL", 1, 1, .11f, 95}, {"MED ALCOHOL",  1, 2, .34f, 140},
    {"TOOL CRATE",  2, 2, 3.4f, 320},
    {"OPTIC",       1, 1, .33f, 180}, {"SUPPRESSOR",  1, 2, .52f, 260},
    {"TACTICAL GRIP",1,1, .12f,  90}, {"MAG EXT",     1, 1, .32f, 140},
    {"IFAK",        1, 1, .22f, 160},
    {"DRIFT / 9",   4, 2, 4.00f, 750}, {"KITE / 5", 4, 2, 3.10f, 640}, {"BREAKER", 4, 2, 4.60f, 980},
    {"战利品护甲",  2, 2, 4.20f, 220}, {"战利品背包", 2, 2, 1.80f, 180}, {"战利品头盔", 2, 2, 1.60f, 240},
    {"战术头盔 T2",  2, 2, 1.50f, 260}, {"重型头盔 T4", 2, 2, 2.20f, 520},
    {"拾音耳机",     1, 1, 0.30f, 240}
}};

inline constexpr const ItemSpec& Spec(Kind Type)
{
    return Specs[static_cast<size_t>(Type)];
}

struct Item
{
    uint32_t Id = 0;
    Kind Type = Kind::Fuse;
    int Count = 1;
    bool Loaned = false;
};

inline bool Stackable(Kind kind)
{
    switch (kind)
    {
        case Kind::Fmj: case Kind::Ap: case Kind::Hp:
        case Kind::Bandage: case Kind::Splint: case Kind::Painkiller:
        case Kind::Adrenaline: case Kind::Ifak:
            return true;
        default:
            return false;
    }
}

struct Placement
{
    Item Value;
    int X;
    int Y;
    bool Rotated;
    int Width() const { return Rotated ? Spec(Value.Type).H : Spec(Value.Type).W; }
    int Height() const { return Rotated ? Spec(Value.Type).W : Spec(Value.Type).H; }
};

class Grid
{
public:
    Grid(int Width = 1, int Height = 1) : W(Width), H(Height) {}

    int Width() const { return W; }
    int Height() const { return H; }
    const std::vector<Placement>& Items() const { return Data; }

    const Placement* Find(uint32_t Id) const
    {
        for (const auto& P : Data)
            if (P.Value.Id == Id) return &P;
        return nullptr;
    }

    const Placement* At(int X, int Y) const
    {
        for (const auto& P : Data)
            if (X >= P.X && Y >= P.Y && X < P.X + P.Width() && Y < P.Y + P.Height())
                return &P;
        return nullptr;
    }

    bool Fits(const Item& Value, int X, int Y, bool Rotation, uint32_t Ignore = 0) const
    {
        if (!Value.Id || Value.Count < 1 || Value.Type >= Kind::Count) return false;
        const Placement Proposed{Value, X, Y, Rotation};
        if (X < 0 || Y < 0 || X + Proposed.Width() > W || Y + Proposed.Height() > H)
            return false;
        for (const auto& Other : Data)
            if (Other.Value.Id != Ignore &&
                X < Other.X + Other.Width() && X + Proposed.Width() > Other.X &&
                Y < Other.Y + Other.Height() && Y + Proposed.Height() > Other.Y)
                return false;
        return true;
    }

    bool Insert(const Item& Value, int X, int Y, bool Rotation)
    {
        if (Find(Value.Id) || !Fits(Value, X, Y, Rotation)) return false;
        Data.push_back({Value, X, Y, Rotation});
        return true;
    }

    bool AutoPlace(const Item& Value)
    {
        if (Value.Type >= Kind::Count || Find(Value.Id)) return false;
        const int Orientations = Spec(Value.Type).W == Spec(Value.Type).H ? 1 : 2;
        for (int R = 0; R < Orientations; ++R)
            for (int Y = 0; Y < H; ++Y)
                for (int X = 0; X < W; ++X)
                    if (Insert(Value, X, Y, R != 0)) return true;
        return false;
    }

    // Merge a stack into the stack under a cell (manual drag-on-stack), returns merged count.
    int MergeStackAt(int X, int Y, const Item& Value)
    {
        if (!Stackable(Value.Type)) return 0;
        for (auto& P : Data)
        {
            if (X < P.X || Y < P.Y || X >= P.X + P.Width() || Y >= P.Y + P.Height()) continue;
            if (P.Value.Type != Value.Type || P.Value.Loaned != Value.Loaned) return 0;
            if (P.Value.Count >= 1000) return 0;
            const int add = std::min(1000 - P.Value.Count, Value.Count);
            P.Value.Count += add;
            return add;
        }
        return 0;
    }

    // Merge a stack into existing stacks of the same kind and ownership; returns the leftover count.
    int MergeInto(const Item& Value)
    {
        if (Value.Type >= Kind::Count || Value.Count < 1 || !Stackable(Value.Type)) return Value.Count;
        int remaining = Value.Count;
        for (auto& P : Data)
        {
            if (P.Value.Type != Value.Type || P.Value.Loaned != Value.Loaned) continue;
            if (P.Value.Count >= 1000) continue;
            const int add = std::min(1000 - P.Value.Count, remaining);
            P.Value.Count += add;
            remaining -= add;
            if (remaining == 0) break;
        }
        return remaining;
    }

    bool MoveTo(Grid& Target, uint32_t Id, int X, int Y, bool Rotation)
    {
        const auto* P = Find(Id);
        if (!P) return false;
        const Item Copy = P->Value;
        if (this == &Target)
        {
            if (!Fits(Copy, X, Y, Rotation, Id)) return false;
            for (auto& Entry : Data)
                if (Entry.Value.Id == Id) Entry = {Copy, X, Y, Rotation};
            return true;
        }
        if (!Target.Insert(Copy, X, Y, Rotation)) return false;
        return Remove(Id);
    }

    bool AutoMoveTo(Grid& Target, uint32_t Id)
    {
        if (this == &Target) return false;
        const auto* P = Find(Id);
        if (!P || !Target.AutoPlace(P->Value)) return false;
        return Remove(Id);
    }

    bool Take(uint32_t Id, int Count = 1)
    {
        if (Count < 1) return false;
        for (auto It = Data.begin(); It != Data.end(); ++It)
        {
            if (It->Value.Id != Id) continue;
            if (It->Value.Count < Count) return false;
            It->Value.Count -= Count;
            if (!It->Value.Count) Data.erase(It);
            return true;
        }
        return false;
    }

    bool Remove(uint32_t Id)
    {
        const auto* P = Find(Id);
        return P && Take(Id, P->Value.Count);
    }

    int Count(Kind Type) const
    {
        int Sum = 0;
        for (const auto& P : Data)
            if (P.Value.Type == Type) Sum += P.Value.Count;
        return Sum;
    }

    int Consume(Kind Type, int Requested)
    {
        int Taken = 0;
        // Preserve owned stock while borrowed rounds or items remain.
        for (bool Loaned : {true, false})
        {
            for (auto It = Data.begin(); It != Data.end() && Taken < Requested;)
            {
                if (It->Value.Type != Type || It->Value.Loaned != Loaned)
                {
                    ++It;
                    continue;
                }
                const int N = std::min(It->Value.Count, Requested - Taken);
                Taken += N;
                It->Value.Count -= N;
                if (!It->Value.Count) It = Data.erase(It);
                else ++It;
            }
        }
        return Taken;
    }

    float Mass() const
    {
        float Sum = 0;
        for (const auto& P : Data) Sum += P.Value.Count * Spec(P.Value.Type).Mass;
        return Sum;
    }

private:
    int W;
    int H;
    std::vector<Placement> Data;
};

struct Kit
{
    Grid Rig{5, 3};
    Grid Pack{6, 5};
    Grid Pouch{2, 2};

    int Count(Kind Type) const { return Rig.Count(Type) + Pack.Count(Type) + Pouch.Count(Type); }
    float Mass() const { return Rig.Mass() + Pack.Mass() + Pouch.Mass(); }
    int Consume(Kind Type, int N)
    {
        const int A = Rig.Consume(Type, N);
        const int B = Pack.Consume(Type, N - A);
        return A + B + Pouch.Consume(Type, N - A - B);
    }
    bool Stow(const Item& I) { return Pack.AutoPlace(I) || Rig.AutoPlace(I); }
};

// Projectile parameters describe the fictional setting and use Unreal world units.
struct AmmoRule
{
    float Speed;
    float Drop;
    float Drag;
    float Damage;
    float Energy;
    float Penetration;   // armour penetration depth, 10 per armour tier roughly
};
inline constexpr AmmoRule Ammo(Kind Type)
{
    switch (Type)
    {
        case Kind::Ap: return {26500, 1500, .14f, 31, 1.28f, 48.f};
        case Kind::Hp: return {18200, 1910, .18f, 49, .45f, 8.f};
        default:       return {22100, 1680, .15f, 38, .85f, 30.f};
    }
}

enum class Part : uint8_t { Head, Chest, Abdomen, LeftArm, RightArm, LeftLeg, RightLeg, Count };

inline constexpr std::array<float, 7> MaxHealth{34, 92, 79, 56, 56, 68, 68};

struct Vitals
{
    std::array<float, 7> Hp = MaxHealth;
    std::array<float, 7> Max = MaxHealth;   // per-part ceiling; surgery lowers it like Tarkov
    std::array<float, 7> Bleed{};
    std::array<bool, 7> Fracture{};
    float Pain = 0;
    float Concussion = 0;
    float Radiation = 0;
    float PainMask = 0;
    float Adrenaline = 0;
    bool Dead = false;

    void Hit(Part Zone, float Amount, float Trauma)
    {
        if (Dead || Amount <= 0 || Zone >= Part::Count) return;
        const auto N = static_cast<size_t>(Zone);
        const float Overflow = std::max(0.f, Amount - Hp[N]);
        Hp[N] = std::max(0.f, Hp[N] - Amount);
        if (N > 1) Hp[1] = std::max(0.f, Hp[1] - Overflow * .25f);
        Bleed[N] = std::min(2.8f, Bleed[N] + std::max(0.f, Trauma) * Amount * .046f);
        if (N >= 3 && (Amount >= 29 || Hp[N] <= 8)) Fracture[N] = true;
        if (Zone == Part::Head) Concussion = std::max(Concussion, 7.f);
        Pain = std::min(1.f, Pain + Amount * .012f);
        CheckDeath();
    }

    void Step(float Dt, float Exposure)
    {
        if (Dead || Dt <= 0) return;
        Radiation = std::clamp(Radiation + (Exposure > 0 ? Exposure : -.065f) * Dt, 0.f, 100.f);
        float Total = 0;
        for (float B : Bleed) Total += B;
        Hp[1] = std::max(0.f, Hp[1] - (Total + std::max(0.f, Radiation - 40.f) * .025f) * Dt);
        Pain = std::max(Fractured() ? .15f : 0.f, Pain - Dt * .011f);
        Concussion = std::max(0.f, Concussion - Dt);
        PainMask = std::max(0.f, PainMask - Dt);
        Adrenaline = std::max(0.f, Adrenaline - Dt);
        CheckDeath();
    }

    bool Fractured() const
    {
        return std::find(Fracture.begin(), Fracture.end(), true) != Fracture.end();
    }

    float Bleeding() const
    {
        float Sum = 0;
        for (float B : Bleed) Sum += B;
        return Sum;
    }

    float PerceivedPain() const { return Pain * (PainMask > 0 || Adrenaline > 0 ? .20f : 1.f); }
    float Mobility() const
    {
        const float Leg = .66f + .34f * std::min(Hp[5] / Max[5], Hp[6] / Max[6]);
        return Leg * (Fracture[5] || Fracture[6] ? .72f : 1.f) * (Adrenaline > 0 ? 1.20f : 1.f);
    }

    float AimInstability() const
    {
        return PerceivedPain() * .65f + (Fracture[3] || Fracture[4] ? .48f : 0.f) +
            std::max(0.f, 1.f - std::min(Hp[3], Hp[4]) / Max[3]) * .30f +
            (Concussion > 0.f ? .24f : 0.f);
    }

    bool CanTreat(Kind Med) const
    {
        if (Dead) return false;
        switch (Med)
        {
            case Kind::Bandage: return Bleeding() > .01f;
            case Kind::Splint: return Fractured();
            case Kind::Painkiller: return Pain > .08f || Concussion > 0.f;
            case Kind::Surgery:
                for (size_t I = 2; I < Hp.size(); ++I)
                    if (Hp[I] < Max[I] * .68f) return true;
                return false;
            case Kind::Ifak:
                // A real first-aid kit: usable whenever any non-head part is below its ceiling.
                for (size_t I = 1; I < Hp.size(); ++I)
                    if (Hp[I] < Max[I] - .01f) return true;
                return Bleeding() > .01f;
            case Kind::Adrenaline: return true;
            default: return false;
        }
    }

    bool Treat(Kind Med)
    {
        if (!CanTreat(Med)) return false;
        switch (Med)
        {
            case Kind::Bandage:
            {
                // Stops the worst bleed, halves the rest and patches a little health back.
                *std::max_element(Bleed.begin(), Bleed.end()) = 0;
                for (float& b : Bleed) b *= .5f;
                size_t weakest = 1;
                bool found = false;
                for (size_t I = 1; I < Hp.size(); ++I)
                    if (Hp[I] < Max[I] - .01f && (!found || Hp[I] / Max[I] < Hp[weakest] / Max[weakest]))
                    { weakest = I; found = true; }
                if (found) Hp[weakest] += std::min(15.f, Max[weakest] - Hp[weakest]);
                break;
            }
            case Kind::Splint:
                for (int I : {5, 6, 3, 4}) if (Fracture[I]) { Fracture[I] = false; break; }
                break;
            case Kind::Painkiller: PainMask = 49; Concussion *= .45f; break;
            case Kind::Surgery:
            {
                size_t Weakest = 2;
                for (size_t I = 3; I < Hp.size(); ++I)
                    if (Hp[I] / Max[I] < Hp[Weakest] / Max[Weakest]) Weakest = I;
                Hp[Weakest] = Max[Weakest] * .68f;
                Max[Weakest] = std::max(MaxHealth[Weakest] * .40f, Max[Weakest] * .80f);  // permanent penalty
                Bleed[Weakest] *= .45f;
                break;
            }
            case Kind::Ifak:
            {
                // Restores a 60 point health pool across the most damaged body parts.
                float budget = 60.f;
                while (budget > .01f)
                {
                    size_t weakest = 1;
                    bool found = false;
                    for (size_t I = 1; I < Hp.size(); ++I)
                        if (Hp[I] < Max[I] - .01f && (!found || Hp[I] / Max[I] < Hp[weakest] / Max[weakest]))
                        { weakest = I; found = true; }
                    if (!found) break;
                    const float add = std::min({budget, 25.f, Max[weakest] - Hp[weakest]});
                    Hp[weakest] += add;
                    budget -= add;
                }
                break;
            }
            case Kind::Adrenaline: Adrenaline = 19; PainMask = std::max(PainMask, 19.f); break;
            default: return false;
        }
        return true;
    }

private:
    void CheckDeath() { Dead = Hp[0] <= 0 || Hp[1] <= 0; }
};

inline constexpr float MedicalSeconds(Kind Med)
{
    switch (Med)
    {
        case Kind::Bandage: return 2.4f;
        case Kind::Splint: return 4.0f;
        case Kind::Painkiller: return 2.0f;
        case Kind::Surgery: return 8.0f;
        case Kind::Ifak: return 3.6f;
        case Kind::Adrenaline: return 1.5f;
        default: return 0.f;
    }
}

struct Attachments
{
    bool Optic = false;
    bool Suppressor = false;
    bool Grip = false;
    bool Extended = false;
    int StandardCapacity = 20;
    int ExtendedCapacity = 28;
    int Capacity() const { return Extended ? ExtendedCapacity : StandardCapacity; }
    float ReloadScale() const { return Extended ? 1.22f : 1.f; }
    float NoiseScale() const { return Suppressor ? .56f : 1.f; }
    float RecoilScale() const { return (Grip ? .78f : 1.f) * (Suppressor ? .94f : 1.f); }
    float AimScale() const { return (Optic ? .8f : 1.f) * (Suppressor ? .92f : 1.f); }
    float Mass() const { return (Optic ? .33f : 0) + (Suppressor ? .52f : 0) +
        (Grip ? .12f : 0) + (Extended ? .32f : 0); }
};

enum class Trigger : uint8_t { Shot, Busy, Empty, Stoppage };
enum class Action : uint8_t { Ready, Reloading, Clearing };

struct Weapon
{
    Attachments Parts;
    Kind Selected = Kind::Fmj;
    Kind Loaded = Kind::Fmj;
    int Rounds = 20;
    int LoanedRounds = 20;
    float Condition = .86f;
    float Cooldown = 0;
    float Elapsed = 0;
    float Duration = 0;
    bool Jam = false;
    bool Committed = false;
    bool Automatic = true;
    Action Current = Action::Ready;

    Trigger Fire(float JamRoll, float Interval)
    {
        if (Current != Action::Ready || Cooldown > 0) return Trigger::Busy;
        if (Jam) return Trigger::Stoppage;
        if (Rounds <= 0) return Trigger::Empty;
        Cooldown = std::max(.001f, Interval + Cooldown);
        const float Wear = 1.f - Condition;
        if (JamRoll < .001f + Wear * Wear * Wear * .25f)
        {
            Jam = true;
            return Trigger::Stoppage;
        }
        --Rounds;
        if (LoanedRounds) --LoanedRounds;
        Condition = std::max(0.f, Condition - .0015f * (Parts.Suppressor ? 1.25f : 1.f));
        return Trigger::Shot;
    }

    bool BeginService(const Kit& K, float ReloadTime, float ClearTime)
    {
        if (Current != Action::Ready) return false;
        if (Jam) Current = Action::Clearing;
        else if ((Rounds < Parts.Capacity() || Loaded != Selected) && K.Count(Selected))
            Current = Action::Reloading;
        else return false;
        Duration = Current == Action::Reloading ? ReloadTime * Parts.ReloadScale() : ClearTime;
        Elapsed = 0;
        Committed = false;
        return true;
    }

    // Return a retained round only when a place for the packet is available.
    void Step(float Dt, Kit& K, uint32_t& NextId)
    {
        Cooldown = Cooldown > 0.f ? std::max(-.084f, Cooldown - Dt) : 0.f;
        if (Current == Action::Ready) return;
        Elapsed = std::min(Duration, Elapsed + Dt);
        if (!Committed && Elapsed >= Duration * .66f)
        {
            if (Current == Action::Clearing)
            {
                Jam = false;
                if (Rounds) --Rounds;
                if (LoanedRounds) --LoanedRounds;
            }
            else
            {
                const int Wanted = K.Count(Selected);
                if (Wanted && Loaded != Selected)
                {
                    // Refuse a swap if its removed rounds cannot fit. Use a copy for the transaction.
                    Kit Candidate = K;
                    uint32_t CandidateId = NextId;
                    const int Borrowed = LoanedRounds;
                    const int Owned = Rounds - LoanedRounds;
                    // Free incoming stacks before stowing the outgoing packet.
                    const int LoanedBefore = CountLoaned(Candidate, Selected);
                    const int N = Candidate.Consume(Selected, Parts.Capacity());
                    if ((Borrowed == 0 || Candidate.Stow({++CandidateId, Loaded, Borrowed, true})) &&
                        (Owned == 0 || Candidate.Stow({++CandidateId, Loaded, Owned, false})))
                    {
                        K = std::move(Candidate);
                        NextId = CandidateId;
                        Rounds = N;
                        LoanedRounds = LoanedBefore - CountLoaned(K, Selected);
                        Loaded = Selected;
                    }
                }
                else if (Wanted)
                {
                    const int LoanedBefore = CountLoaned(K, Selected);
                    Rounds += K.Consume(Selected, Parts.Capacity() - Rounds);
                    LoanedRounds += LoanedBefore - CountLoaned(K, Selected);
                }
            }
            Committed = true;
        }
        if (Elapsed >= Duration) Cancel();
    }

    float Progress() const { return Current == Action::Ready || Duration <= 0 ? 0.f : Elapsed / Duration; }
    void Cancel() { Current = Action::Ready; Elapsed = 0; Duration = 0; Committed = false; }

private:
    static int CountLoaned(const Kit& K, Kind Type)
    {
        int N = 0;
        for (const Grid* G : {&K.Rig, &K.Pack, &K.Pouch})
            for (const auto& P : G->Items())
                if (P.Value.Loaned && P.Value.Type == Type) N += P.Value.Count;
        return N;
    }
};

enum class Gate : uint8_t { West, East, Sluice, Freight, Service };
inline constexpr float GateHold(Gate G)
{
    return G == Gate::Freight ? 10.f : G == Gate::Service ? 7.f : G == Gate::Sluice ? 6.f : 8.f;
}

struct Raid
{
    float Limit = 720.f;
    float Elapsed = 0;
    float Hold = 0;
    int Guards = 2;
    bool WestOpen = true;
    bool ServiceReady = false;
    int ActiveGate = -1;

    bool Eligible(Gate G, bool HasKey) const
    {
        const float Left = Limit - Elapsed;
        if (Left <= 0) return false;
        switch (G)
        {
            case Gate::West: return WestOpen && Elapsed >= 90 && Left > 30;
            case Gate::East: return !WestOpen && Elapsed >= 90 && Left > 30;
            case Gate::Sluice: return HasKey && Left <= Limit * .75f;
            case Gate::Freight: return Guards == 0 && Left <= Limit / 3.f;
            case Gate::Service: return ServiceReady && Elapsed >= 90 && Left > 15;
        }
        return false;
    }

    bool StepHold(int GateIndex, bool HasKey, float Dt)
    {
        if (GateIndex != ActiveGate) Hold = 0;
        ActiveGate = GateIndex;
        if (GateIndex < 0 || GateIndex > static_cast<int>(Gate::Service) || !Eligible(static_cast<Gate>(GateIndex), HasKey))
        {
            Hold = 0;
            return false;
        }
        Hold += Dt;
        return Hold >= GateHold(static_cast<Gate>(GateIndex));
    }
};
}
