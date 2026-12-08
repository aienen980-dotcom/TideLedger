    // Five connected ground strips leave room for two recessed reservoirs.
    Box(V(0,-4275,-75),V(17400,4650,150),"Ground");
    Box(V(0,715,-75),V(17400,910,150),"Concrete");
    Box(V(0,4915,-75),V(17400,3370,150),"Ground");
    Box(V(-6985,640,-75),V(3430,5180,150),"Ground");
    Box(V(7025,640,-75),V(3350,5180,150),"Ground");
    auto Reservoir = [&](float y,float length)
    {
        Box(V(40,y,-126),V(10620,length,31),"Water",0,false);
        for (const int s : {-1,1})
        {
            Box(V(40,y+s*length*.5f,-31),V(10660,56,236),"Concrete");
            Box(V(40,y+s*length*.5f,88),V(10670,64,19),"Teal",0,false);
            Box(V(40+s*5310,y,-31),V(60,length,236),"Concrete");
        }
        for (const int X : {-3690,-1440,1150,3590})
        {
            Box(V(X,y,-18),V(145,220,236),"Concrete",0,false);
            Box(V(X,y+length*.26f,-28),V(36,length*.50f,40),"Oxide",0,false);
        }
    };
    Reservoir(-845,2210);
    Reservoir(2200,2060);
    // The service pipes run above the water and the center path on concrete piers.
    for (const int Y : {-845,2200})
    {
        Box(V(-1910,Y,59),V(256,173,383),"Concrete",0,false);
        Box(V(-1910,Y,268),V(410,209,48),"Hardware",0,false);
    }
    for (const int X : {-2000,-1815})
    {
        for (int section=0; section<7; ++section)
            Tube(V(X,-1636+section*770,314),V(770,91,91),section%5==2?"Oxide":"Teal",90);
        for (const int Y : {-845,2200})
            Box(V(X,Y,259),V(113,64,63),"Hardware",0,false);
    }
    Box(V(-1910,-1910,290),V(363,151,62),"Hardware",0,false);
    Box(V(-1910,3250,290),V(363,151,62),"Hardware",0,false);
    for (const int X : {-4370,-1980,390,2760,4700})
        Box(V(X,724,2),V(285,21,4),"Stripe",0,false);
    for (const int Y : {-4520,-2660,-1180,1460,3230,5400})
    {
        Box(V(-7670,Y,94),V(1760,72,188),"Concrete");
        Prop(V(-7380,Y+177,0),"Skid","Oxide",-6);
    }
    for (const int X : {-4270,-2260,440,2690,4800})
    {
        Box(V(X,-2680,70),V(920,69,140),"Concrete");
        Box(V(X,4580,70),V(970,77,140),"Concrete");
    }
    // Valve room. Narrow doorways contrast with the exposed middle causeway.
    Box(V(6710,210,460),V(2350,2740,35),"Hardware");
    Box(V(7880,210,221),V(44,2700,442),"Teal");
    Box(V(6720,-1150,221),V(2370,44,442),"Concrete");
    Box(V(6720,1560,221),V(2370,44,442),"Concrete");
    Box(V(5540,-735,218),V(51,848,436),"Teal");
    Box(V(5540,1190,219),V(50,715,438),"Teal");
    Box(V(5540,260,378),V(62,1080,116),"Hardware");
    Prop(V(5504,290,411),"PumpSign","Hardware",180);
    Prop(V(7270,-665,0),"Pump","Hardware",0);
    Prop(V(7390,1040,0),"Cabinet","Teal",180);
    Box(V(7080,-411,49),V(318,121,98),"Hardware");
    for (const int X : {-4600,-2250,600,3280,5220})
    {
        Box(V(X,5560,87),V(214,210,174),"Concrete");
        Box(V(X,5560,234),V(41,45,125),"Hardware",0,false);
        Box(V(X,5560,283),V(86,61,25),"Signal",0,false);
    }
    Prop(V(3980,4800,0),"Cabinet","Oxide",180);
    Prop(V(4500,4790,0),"Skid","Oxide",90);
    Prop(V(-4010,-3990,0),"Pump","Hardware",0);
    // 05 / 西侧沉淀池：西墙缺口外的新区域
    Box(V(-10450,0,-75),V(3500,12400,150),"Ground");
    Box(V(-12140,-4410,190),V(120,3780,380),"Concrete");
    Box(V(-12140,2800,190),V(120,7000,380),"Concrete");
    Box(V(-10450,6260,190),V(3500,120,380),"Concrete");
    Box(V(-10450,-6260,190),V(3500,120,380),"Concrete");
    for (int I=0; I<4; ++I)
    {
        Box(V(-11950,-4400+I*2100,140),V(700,700,280),"Concrete");
        Box(V(-11950,-4400+I*2100,282),V(740,740,18),"Teal",0,false);
    }
    Box(V(-11200,4900,110),V(1600,560,220),"Concrete");
    Box(V(-11200,4900,224),V(1640,600,20),"Hardware",0,false);
    Box(V(-9550,-4500,54),V(500,300,108),"Concrete");
    Box(V(-9600,4500,54),V(420,260,108),"Oxide");
    Prop(V(-11600,-1500,0),"Pump","Hardware",0);
    Prop(V(-11300,1800,0),"Cabinet","Teal",180);
    Prop(V(-9800,-2200,0),"Skid","Cargo",5);
    Prop(V(-9300,2300,0),"Skid","Oxide",80);
    Label(V(-12000,0,520),"05  /  SETTLING",90);

    Nodes={V(-7590,-5120,0),V(-6360,-4350,0),V(-6250,-2380,0),V(-6370,-960,0),
        V(-6400,724,0),V(-6220,2130,0),V(-6610,3840,0),V(-7610,5080,0),
        V(-4730,3830,0),V(-2500,3910,0),V(-130,3850,0),V(2430,3850,0),
        V(5100,3880,0),V(6430,3780,0),V(7120,5030,0),V(6490,2320,0),
        V(5990,520,0),V(6730,467,0),V(4990,721,0),V(2950,716,0),V(820,724,0),
        V(-1260,724,0),V(-3590,732,0),V(-6220,715,0),V(6370,-2310,0),
        V(4790,-3470,0),V(2720,-3300,0),V(440,-3750,0),V(-2050,-3990,0),V(-4610,-3360,0),
        V(-9100,-4200,0),V(-9900,-5400,0),V(-10400,0,0),V(-9900,4500,0),
        V(-11400,-3500,0),V(-11700,3000,0)};

    // Reservoir access clutter: drums and pallets along the causeway and inspection walkways.
    Prop(V(-7850,-5230,1),"YardDrum","Oxide",-30,.9f);
    Prop(V(-7630,-5110,1),"YardCrate","Teal",20,.85f);
    Prop(V(-7410,-5260,1),"Skid","Oxide",10,1.f);
    Prop(V(-7180,-5090,1),"YardBarrier","Hardware",-12,1.f);
    Prop(V(-6940,-5220,1),"Duffel","SalvageCanvas",55,.9f);
    Prop(V(-6680,-5000,1),"Crate","Cargo",26,1.f);
    Prop(V(-6300,-4740,1),"YardRack","Hardware",90,1.f);
    Prop(V(-5860,-4560,1),"YardDrum","Teal",-40,.95f);
    Prop(V(-5440,-4820,1),"YardCrate","Cargo",8,.85f);
    Prop(V(-5000,-4620,1),"Skid","Oxide",70,1.f);
    Prop(V(-4520,-4400,1),"Crate","Cargo",-16,1.f);
    Prop(V(-4080,-4660,1),"YardDrum","Cargo",48,.9f);
    Prop(V(4200,-5060,1),"YardCrate","Oxide",22,.9f);
    Prop(V(6400,-4880,1),"YardDrum","Teal",-8,1.f);
    Prop(V(-9600,-3500,1),"Skid","Cargo",15,1.f);
    Prop(V(-9800,2600,1),"YardCrate","Cargo",-25,.9f);
