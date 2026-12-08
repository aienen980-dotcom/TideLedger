
    Box(V(0, 0, -75), V(17400, 13200, 150), TXT("Ground"));
    Box(V(0, 12800, -151), V(42000, 12500, 26), TXT("Water"), 0, false);
    Box(V(0, 6550, 104), V(17600, 100, 214), TXT("Concrete"));
    Box(V(-5700, -6570, 160), V(6200, 100, 326), TXT("Concrete"));
    Box(V(5700, -6570, 160), V(6200, 100, 326), TXT("Concrete"));
    Box(V(-8700, -4650, 140), V(100, 3900, 285), TXT("Concrete"));
    Box(V(-8700, 2700, 140), V(100, 7800, 285), TXT("Concrete"));
    Box(V(8700, -5000, 140), V(100, 3200, 285), TXT("Concrete"));
    Box(V(8700, 2000, 140), V(100, 9200, 285), TXT("Concrete"));

    // Yard lanes and painted curbs double as silhouettes players can navigate by.
    for (int X = -7700; X <= 8050; X += 750)
    {
        Box(V(X, -3330, .5), V(420, 13, 1), TXT("Stripe"), 0, false);
        Box(V(X, 4280, .5), V(420, 13, 1), TXT("Stripe"), 0, false);
    }
    for (int I = 0; I < 14; ++I)
    {
        const double X = -8120 + I * 469;
        const double Y = I % 3 == 0 ? 3050 : 1840;
        const char* Coating = I % 3 == 0 ? TXT("Oxide") : TXT("Teal");
        Cover(V(X, Y, 130), V(361, 760, 260), Coating);
        Prop(V(X, Y, 1), TXT("Container"), Coating, 90.f, 1.f);
        Box(V(X - 170, Y, 261), V(8, 755, 12), TXT("Hardware"), 0, false);
        if (I % 4 == 1)
        {
            Cover(V(X, Y, 389), V(361, 760, 260), TXT("Oxide"));
            Prop(V(X, Y, 262), TXT("Container"), TXT("Oxide"), I % 8 == 1 ? 90.f : -90.f);
        }
    }

    for (int X = -1480; X < 2660; X += 480)
    {
        Box(V(X, -1838, 293), V(38, 50, 564), TXT("Hardware"), 0, false);
        Box(V(X, -1850, 30), V(89, 56, 17), TXT("Oxide"), 0, false);
    }
    Box(V(400, -1877, 673), V(4920, 102, 45), TXT("Hardware"), 0, false);
    Box(V(-410, -1827, 79), V(260, 47, 157), TXT("Cargo"), 0, false);
    Box(V(-725, -1839, 182), V(930, 15, 17), TXT("Oxide"), 0, false);

    // Pump hall. Both entrances and the raised catwalk use the same physical floor queries.
    Box(V(480, -110, 5), V(4740, 3400, 10), TXT("Concrete"));
    Box(V(480, 1580, 310), V(4740, 24, 620), TXT("Concrete"));
    Box(V(-950, -1810, 308), V(1870, 30, 616), TXT("Concrete"));
    Box(V(1720, -1810, 308), V(2170, 30, 616), TXT("Concrete"));
    Box(V(-1900, -1150, 305), V(26, 1320, 610), TXT("Concrete"));
    Box(V(-1900, 1110, 305), V(26, 955, 610), TXT("Concrete"));
    Box(V(2850, -1080, 306), V(30, 1450, 612), TXT("Concrete"));
    Box(V(2850, 1100, 306), V(30, 940, 612), TXT("Concrete"));
    Box(V(480, -110, 628), V(4850, 3470, 42), TXT("Hardware"));
    Box(V(-1900, 0, 524), V(48, 1300, 145), TXT("Hardware"));
    Box(V(2850, 75, 530), V(58, 1100, 155), TXT("Hardware"));
    Label(V(-1940, 3, 526), TXT("02  /  PUMP HALL"), 180);
    Label(V(2900, 60, 525), TXT("MAINTENANCE"), 0);

    Box(V(-930, 1058, 136), V(1800, 335, 24), TXT("Hardware"), 0, true, 9.f);
    Box(V(1360, 1090, 278), V(3000, 390, 28), TXT("Hardware"));
    Box(V(1360, 892, 343), V(2920, 15, 109), TXT("Stripe"));
    for (int X = -1150; X < 2800; X += 920)
    {
        Box(V(X, 1400, 320), V(55, 52, 640), TXT("Hardware"));
        Box(V(X, 1270, 514), V(540, 51, 51), TXT("Signal"), 0, false);
    }
    for (const V Pos : {V(-1050, -785, 0), V(620, -840, 0), V(2180, 590, 0)})
    {
        Cover(Pos + V(0, 0, 48), V(400, 255, 96), TXT("Teal"));
        Prop(Pos, TXT("Pump"), TXT("Teal"));
    }
    Box(V(1860, -1450, 185), V(580, 24, 350), TXT("Teal"), 0, false);
    Box(V(1920, -1580, 164), V(500, 20, 318), TXT("Oxide"));
    Label(V(1930, -1558, 222), TXT("SLUICE  /  S1"), 90);

    for (int I = 0; I < 9; ++I)
    {
        const double X = 3420 + (I % 3) * 1340;
        const double Y = 850 + (I / 3) * 1420;
        Cover(V(X,Y,119),V(320,800,238),I%2?TXT("Teal"):TXT("Oxide"));
        Prop(V(X, Y, 1), TXT("Container"), I % 2 ? TXT("Teal") : TXT("Oxide"), 90);
        Box(V(X + 510, Y + 420, 53), V(160, 125, 106), TXT("Cargo"), 12);
    }
    for (int I = 0; I < 6; ++I)
    {
        const double X = 3040 + I * 830;
        Box(V(X, 5850, 471), V(78, 78, 942), TXT("Hardware"));
        Box(V(X, 5850, 930), V(850, 124, 124), TXT("Oxide"));
    }
    Box(V(6170, -400, 168), V(32, 1940, 336), TXT("Concrete"));
    Box(V(4810, -1950, 60), V(26, 600, 120), TXT("Teal"));
    Box(V(-3860, -2925, 66), V(880, 26, 132), TXT("Cargo"));
    Box(V(-5160, -2390, 68), V(770, 115, 136), TXT("Concrete"));
    Box(V(-5400, -4780, 68), V(940, 120, 136), TXT("Concrete"));
    Box(V(-6620, -1125, 172), V(95, 1880, 344), TXT("Concrete"));

    for (int G = 0; G < 4; ++G)
    {
        const V At = GatePosition(G);
        Box(At + V(0, 0, 2), V(408, 408, 2), TXT("Stripe"), 0, false);
        Box(At + V(0, 0, 4), V(356, 356, 2), TXT("Hardware"), 0, false);
        for (int Sign : {-1, 1})
        {
            Box(At + V(0, Sign * 232, 132), V(56, 56, 264), TXT("Hardware"));
            Box(At + V(0, Sign * 232, 269), V(68, 68, 24), TXT("ColdSignal"), 0, false);
        }
        Box(At + V(0, 0, 294), V(52, 530, 32), TXT("Hardware"), 0, false);
        Label(At + V(30, 0, 336), GateName(G), 0, FColor(155, 225, 220));
        Label(At + V(-30, 0, 336), GateName(G), 180, FColor(155, 225, 220));
    }

    const V Tower(-6130,-5120,0);
    Box(Tower+V(0,0,373),V(58,66,746),TXT("Hardware"));
    Box(Tower+V(0,0,44),V(128,143,88),TXT("Concrete"));
    Box(Tower+V(0,286,708),V(93,651,60),TXT("Oxide"));
    Box(Tower+V(0,554,649),V(29,36,102),TXT("Hardware"),0,false);
    Box(Tower+V(0,555,594),V(155,113,44),TXT("Hardware"),0,false);
    Box(Tower+V(0,555,573),V(117,79,9),TXT("Signal"),0,false);
    Box(Tower+V(0,123,635),V(29,300,27),TXT("Hardware"),90,false,28);
    Prop(V(-6550,-4780,155), TXT("YardSign"), TXT("Hardware"), 180);
    Prop(V(-6920,-4740,0), TXT("Cabinet"), TXT("Oxide"), 180);
    Cover(V(-6920,-4740,97), V(58,107,194), TXT("Oxide"));
    Prop(V(-7380,-3820,1), TXT("Skid"), TXT("Oxide"), 12);
    Prop(V(-6900,-5300,1), TXT("YardAmmoStack"), TXT("Cargo"), 8.f);
    Prop(V(-6740,-5360,1), TXT("YardAmmoStack"), TXT("Hardware"), -14.f);
    Prop(V(-5310,-4570,1), TXT("Skid"), TXT("Oxide"), 93);
    Prop(V(-5320,-4685,1), TXT("Skid"), TXT("Oxide"), 91);
    Prop(V(-1200,1420,0), TXT("Cabinet"), TXT("Teal"), -90);
    Prop(V(1750,1470,0), TXT("Cabinet"), TXT("Teal"), -90);
    Prop(V(2220,-1270,0), TXT("Skid"), TXT("Oxide"), 84);
    Prop(V(1940,1040,293), TXT("Cabinet"), TXT("Teal"), 180, .72f);
    Prop(V(4915,4400,1), TXT("Skid"), TXT("Cargo"), 2);
    Prop(V(5100,4400,1), TXT("Skid"), TXT("Cargo"), -3);
    Cover(V(-6680,-5560,130),V(761,372,260),TXT("Oxide"));
    Prop(V(-6680,-5560,1),TXT("Container"),TXT("Oxide"),180);
    Cover(V(-6090,-3860,129),V(761,369,258),TXT("Teal"));
    Prop(V(-6090,-3860,1),TXT("Container"),TXT("Teal"),0);
    Cover(V(-5280,-3900,128),V(755,369,256),TXT("Teal"));
    Prop(V(-5280,-3900,1),TXT("Container"),TXT("Teal"),180);
    for (int I=0; I<7; ++I)
        Box(V(-7330+I*195,-5362,1),V(103,12,2),TXT("Stripe"),0,false);
    Box(V(-6070,-5360,52),V(222,36,104),TXT("Oxide"),0);
    Box(V(-5850,-5360,52),V(202,36,104),TXT("Oxide"),0);
    Label(V(6100, 4760, 265), TXT("03  /  FREIGHT"), 180);


    // 04 / 南岸码头：从南墙缺口延伸出去的新区域
    Box(V(0,-8100,-75),V(17600,3400,150),TXT("Ground"));
    Box(V(-4740,-9740,190),V(8340,120,380),TXT("Concrete"));
    Box(V(2640,-9740,190),V(4720,120,380),TXT("Concrete"));
    Box(V(8130,-9740,190),V(1540,120,380),TXT("Concrete"));
    Box(V(-8740,-8100,140),V(120,3400,285),TXT("Concrete"));
    Box(V(8740,-7130,140),V(120,1450,285),TXT("Concrete"));
    Box(V(8740,-9340,140),V(120,920,285),TXT("Concrete"));
    for (int I=0;I<5;++I)
    {
        const double X=-7200+I*1500, Y=-8200+(I%2)*900;
        Box(V(X,Y,141),V(761,372,282),TXT(I%2?"Teal":"Oxide"));
        Prop(V(X,Y,1),TXT("Container"),TXT(I%2?"Teal":"Oxide"),90.f);
        Box(V(X+520,Y,53),V(160,125,106),TXT("Cargo"),12);
    }
    Box(V(-6900,-9300,260),V(900,420,520),TXT("Concrete"));
    Box(V(-6900,-9330,520),V(920,20,18),TXT("Hardware"),0,false);
    Label(V(-6880,-9230,330),TXT("04  /  SOUTH DOCK"),90);
    Box(V(4200,-9200,54),V(520,260,108),TXT("Hardware"));
    Box(V(5400,-9250,54),V(420,220,108),TXT("Oxide"));
    Prop(V(6800,-9100,0),TXT("Skid"),TXT("Cargo"),12);
    for (int I=0;I<6;++I) Box(V(-7800+I*320,-9050,1),V(160,16,2),TXT("Stripe"),0,false);

    Nodes = {
        V(-7650,-5050,0), V(-6500,-3850,0), V(-4530,-3790,0),
        V(-2950,-3850,0), V(-1500,-3370,0), V(104,-2640,0),
        V(61,-1470,0), V(-940,-239,0), V(-2350,-10,0),
        V(-3850,-380,0), V(-5520,575,0), V(-7530,675,0),
        V(-7830,4540,0), V(-6200,4680,0), V(-4560,4570,0),
        V(-2320,4490,0), V(-788,3910,0), V(1620,3660,0),
        V(2930,4655,0), V(4790,4643,0), V(6890,4560,0),
        V(7300,2640,0), V(6500,1260,0), V(5340,143,0),
        V(4000,-260,0), V(3140,213,0), V(1980,115,0),
        V(410,23,0), V(2170,-798,0), V(2780,-2950,0),
        V(5240,-3070,0), V(7300,-3550,0), V(7950,-4880,0),
        V(2740,1936,0), V(-2440,2390,0), V(-7670,3220,0),
        V(0,-6900,0), V(-4200,-7900,0), V(-6800,-8600,0),
        V(4200,-8700,0), V(7400,-7600,0), V(0,-9300,0), V(-6000,-9100,0)
    };

    // Loose yard clutter: drums, pallets, skids and tarps around the spawn and service lanes.
    Prop(V(-8050,-5100,1),"YardDrum","Oxide",22,.95f);
    Prop(V(-7910,-4970,1),"YardDrum","Teal",-40,1.05f);
    Prop(V(-7760,-5140,1),"YardCrate","Cargo",12,.85f);
    Prop(V(-7590,-5020,1),"Skid","Oxide",6,1.f);
    Prop(V(-8110,-5340,1),"YardBarrier","Hardware",-8,1.f);
    Prop(V(-7480,-4780,1),"Duffel","SalvageCanvas",33,.9f);
    Prop(V(-7280,-4640,1),"YardDrum","Cargo",70,.9f);
    Prop(V(-7000,-4490,1),"YardCrate","Oxide",-18,.8f);
    Prop(V(-6640,-4330,1),"Skid","Cargo",80,1.f);
    Prop(V(-6350,-4180,1),"Crate","Cargo",15,1.f);
    Prop(V(-6060,-4040,1),"YardRack","Hardware",90,1.f);
    Prop(V(-5750,-3950,1),"YardDrum","Teal",-25,.95f);
    Prop(V(-5480,-4210,1),"YardDolly","Hardware",46,1.f);
    Prop(V(-5200,-4380,1),"YardCrate","Cargo",-9,.9f);
    Prop(V(-4920,-4520,1),"YardDrum","Oxide",58,.9f);
    Prop(V(-4600,-4380,1),"Skid","Teal",-33,1.f);
    Prop(V(-4200,-4280,1),"Crate","Cargo",22,1.f);
    Prop(V(-1200,-3050,1),"YardDrum","Oxide",-15,.9f);
    Prop(V(760,-2680,1),"YardCrate","Teal",40,.85f);
    Prop(V(2460,-2260,1),"Skid","Oxide",5,1.f);
    Prop(V(4220,-1260,1),"YardBarrier","Hardware",-30,1.f);
    Prop(V(5290,880,1),"Crate","Cargo",20,1.f);
    Prop(V(-2980,1620,1),"YardDrum","Cargo",55,.95f);
