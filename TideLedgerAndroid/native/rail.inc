    // Parallel tracks connected by gaps between freight cars and the south service shed.
    Box(V(0,0,-75),V(17400,13200,150),"Ground");
    Box(V(0,6970,-124),V(32000,760,35),"Ground",0,false);
    for (const int Y : {-3650,-1270,1230,3480})
    {
        Box(V(0,Y,3),V(15900,276,6),"Oxide",0,false);
        for (int X=-7900; X<8000; X+=355)
            Box(V(X,Y,7),V(62,249,6),"Hardware",0,false);
        for (const int Offset : {-76,76})
            Box(V(0,Y+Offset,12),V(15900,12,12),"Hardware",0,false);
    }
    auto FreightCar = [&](float x,float y,const char* coating)
    {
        Cover(V(x,y,204),V(777,359,408),coating);
        Box(V(x,y,63),V(804,311,86),"Hardware");
        Prop(V(x,y,111),"Container",coating,0,1.03f);
        for (const int s : {-1,1}) for (const int t : {-1,1})
            Box(V(x+s*276,y+t*94,35),V(85,64,68),"Hardware",0,false);
    };
    for (const int X : {-5040,-2890,1000,2700,4900})
        FreightCar(X,-1270,X<0?"Teal":"Oxide");
    for (const int X : {-4300,-1720,1450,4220,6300})
        FreightCar(X,1230,X<0?"Oxide":"Cargo");
    for (const int X : {-5630,-4340,-1050,3650,5560})
        FreightCar(X,3480,X<0?"Cargo":"Teal");

    // Elevated signal gantry frames the switchyard and leaves both service lanes open.
    for (const int Y : {-4630,152})
    {
        Box(V(-2880,Y,52),V(168,175,104),"Concrete");
        Box(V(-2880,Y,345),V(62,69,690),"Hardware");
        Box(V(-2880,Y,122),V(87,94,148),"Stripe",0,false);
    }
    for (const int H : {643,765})
        Box(V(-2880,-2240,H),V(55,4830,42),"Oxide",0,false);
    for (int Y=-4430; Y<151; Y+=360)
    {
        Box(V(-2880,Y,705),V(39,43,141),"Hardware",0,false);
        Box(V(-2880,Y+175,705),V(383,29,39),"Oxide",90,false,18);
    }
    for (const int Y : {-3660,-1270})
    {
        Box(V(-2910,Y,551),V(79,63,149),"Hardware",0,false);
        Box(V(-2957,Y,553),V(16,42,35),"Signal",0,false);
    }
    Box(V(-2700,-2230,739),V(80,4780,24),"Hardware",0,false);

    // Service shed with open bays to the south and a cross-track entrance.
    Box(V(5730,-3790,548),V(3090,2450,46),"Hardware");
    Box(V(5740,-4990,270),V(3090,48,540),"Teal");
    Box(V(7270,-3790,270),V(48,2450,540),"Teal");
    Box(V(4200,-4570,270),V(48,840,540),"Concrete");
    Box(V(4200,-2990,270),V(48,840,540),"Concrete");
    Box(V(4810,-2590,270),V(1260,48,540),"Teal");
    Box(V(6770,-2590,270),V(1040,48,540),"Teal");
    Box(V(5760,-2590,477),V(870,54,142),"Hardware");
    Prop(V(5780,-2570,500),"FreightSign","Hardware",-90);
    Prop(V(6880,-4520,0),"Cabinet","Teal",180);
    Prop(V(5590,-4720,0),"Pump","Hardware",-90);
    Box(V(5100,-4530,47),V(400,95,94),"Hardware");
    Box(V(6490,-3450,51),V(207,375,102),"Concrete");
    for (const int X : {-7150,-5820,-4500,-3290,-1960,-630,700,2030,3350})
        Box(V(X,-5630,45),V(450,80,90),"Concrete");
    for (const int X : {-6930,-4000,-1930,1030,3120,5320})
    {
        Prop(V(X,5220,0),"Skid","Oxide",5);
        Box(V(X,5430,54),V(340,95,108),"Concrete");
    }
    Box(V(-7510,4030,62),V(270,170,124),"Concrete");
    Box(V(-7510,4030,407),V(47,51,636),"Hardware",0,false);
    Box(V(-7510,4030,740),V(50,65,35),"Signal",0,false);
    Box(V(2270,4020,70),V(560,65,140),"Concrete");
    Box(V(1900,4110,56),V(62,221,112),"Concrete");
    Prop(V(2610,4040,0),"Cabinet","Oxide",0);
    // 04 / 东侧货运支线：东墙缺口外的新区域
    Box(V(10450,0,-75),V(3500,12400,150),"Ground");
    Box(V(12140,-4070,190),V(120,4480,380),"Concrete");
    Box(V(12140,3500,190),V(120,5600,380),"Concrete");
    Box(V(10450,6260,190),V(3500,120,380),"Concrete");
    Box(V(10450,-6260,190),V(3500,120,380),"Concrete");
    for (const int Y : {-3650,-1270,1230,3480})
    {
        Box(V(10450,Y,3),V(3500,276,6),"Oxide",0,false);
        for (int X=8800; X<12200; X+=355)
            Box(V(X,Y,7),V(62,249,6),"Hardware",0,false);
        Box(V(10450,Y-76,12),V(3500,12,12),"Hardware",0,false);
        Box(V(10450,Y+76,12),V(3500,12,12),"Hardware",0,false);
    }
    FreightCar(9600,-1270,"Teal");
    FreightCar(11200,1230,"Oxide");
    Box(V(10300,5200,54),V(620,260,108),"Concrete");
    Box(V(11200,5200,54),V(420,220,108),"Concrete");
    Box(V(9800,-5400,54),V(820,220,108),"Oxide");
    Prop(V(11800,-4900,0),"Skid","Cargo",5);
    Label(V(11900,0,520),"04  /  FREIGHT SPUR",90);

    Nodes={V(-7800,-5090,0),V(-6000,-4400,0),V(-5300,-2310,0),V(-3220,-2170,0),
        V(-1180,-2130,0),V(460,-2300,0),V(3740,-2340,0),V(6490,-2250,0),
        V(5890,-3220,0),V(5030,-3690,0),V(3460,-3680,0),V(1770,-4960,0),
        V(-2600,-4800,0),V(-6380,100,0),V(-3100,0,0),V(-700,-20,0),V(800,0,0),
        V(3900,100,0),V(6600,130,0),V(7680,2330,0),V(5720,2290,0),V(2730,2340,0),
        V(-490,2370,0),V(-3900,2420,0),V(-6750,2360,0),V(-7050,5350,0),
        V(-3210,4650,0),V(760,4680,0),V(3970,4720,0),V(6720,4890,0),
        V(9100,-3500,0),V(9900,0,0),V(10700,-2200,0),V(11200,2400,0),
        V(11800,-200,0),V(10400,4900,0)};

    // Service street clutter around the rail spawn and the walking lanes between roads.
    Prop(V(-8110,-5060,1),"YardDrum","Teal",18,.95f);
    Prop(V(-7930,-4940,1),"YardCrate","Cargo",-12,.9f);
    Prop(V(-7710,-5120,1),"Skid","Oxide",8,1.f);
    Prop(V(-7480,-5010,1),"YardBarrier","Hardware",-22,1.f);
    Prop(V(-7240,-5160,1),"Duffel","SalvageCanvas",70,.9f);
    Prop(V(-6960,-4920,1),"Crate","Cargo",30,1.f);
    Prop(V(-6520,-4720,1),"YardRack","Hardware",90,1.f);
    Prop(V(-6020,-4560,1),"YardDrum","Oxide",44,.9f);
    Prop(V(-5600,-4860,1),"YardCrate","Teal",-7,.85f);
    Prop(V(-5220,-4620,1),"Skid","Cargo",62,1.f);
    Prop(V(-4820,-4420,1),"Crate","Cargo",14,1.f);
    Prop(V(-4420,-4680,1),"YardDrum","Cargo",-37,.9f);
    Prop(V(1200,-5060,1),"YardCrate","Oxide",25,.9f);
    Prop(V(3600,-4900,1),"YardDrum","Teal",-18,1.0f);
    Prop(V(6100,-4720,1),"Skid","Cargo",3,1.f);
    Prop(V(7600,-4300,1),"YardBarrier","Hardware",-45,1.f);
