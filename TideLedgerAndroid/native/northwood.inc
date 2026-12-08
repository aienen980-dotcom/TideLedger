    // Northwood gate frames: timber trestles instead of the depot steel gates.
    {
        auto Ground = [&](Vec p)
        {
            p.z += terrain.Height(p.x * .01f, p.y * .01f) * 100.f;
            return p;
        };
        for (int g = 0; g < 4; ++g)
        {
            const Vec at = GatePosition(g);
            for (const int side : {-1, 1})
            {
                Box(Ground(at + V(0, side * 232, 132)), V(43, 43, 264), "YardCrate", 0, false);
                Box(Ground(at + V(0, side * 232, 24)), V(83, 79, 48), "YardCrate", 0, false);
            }
            Box(Ground(at + V(0, 0, 285)), V(39, 503, 35), "YardCrate", 0, false);
            Box(Ground(at + V(0, 0, 2)), V(28, 420, 3), "Stripe", 0, false);
        }
    }
