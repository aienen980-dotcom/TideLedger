package com.tideledger.mobile;

public final class MobileInputTest {
    public static void main(String[] args){
        gyroscopeFollowsScreen();
        inventoryDropMatchesGrid();
        renderPacingRespectsCap();
        controlsAreRebindable();
        fieldSnapshotMatchesHud();
        System.out.println("PASS gyro orientation and inversion, grid drag and rotation, display pacing, "
                + "controls, rebinds and field snapshot layout");
    }

    private static void gyroscopeFollowsScreen(){
        // Turning toward screen right is negative rotation around screen Y.
        // Turning toward screen top is positive rotation around screen X.
        float[][] right={{0,-1},{-1,0},{0,1},{1,0}};
        float[][] up={{1,0},{0,-1},{-1,0},{0,1}};
        float[] out=new float[2];
        for(int rotation=0;rotation<4;rotation++){
            float rx=right[rotation][0],ry=right[rotation][1];
            float ux=up[rotation][0],uy=up[rotation][1];
            ControlLayout.gyroDelta(rx,ry,rotation,.02f,1,false,false,out);
            assert out[0]>.019f&&out[1]==0;
            ControlLayout.gyroDelta(ux,uy,rotation,.02f,1,false,false,out);
            assert out[1]>.019f&&out[0]==0;
            ControlLayout.gyroDelta(rx+ux,ry+uy,rotation,.02f,1,true,false,out);
            assert out[0]<-.019f&&out[1]>.019f;
            ControlLayout.gyroDelta(rx+ux,ry+uy,rotation,.02f,1,false,true,out);
            assert out[0]>.019f&&out[1]<-.019f;
            ControlLayout.gyroDelta(-rx-ux,-ry-uy,rotation,.02f,1,false,false,out);
            assert out[0]<-.019f&&out[1]<-.019f;
        }
        ControlLayout.gyroDelta(.007f,-.008f,1,.02f,2,false,false,out);
        assert out[0]==0&&out[1]==0;
        ControlLayout.gyroDelta(2,-2,3,.3f,1,false,false,out);
        assert out[0]==0&&out[1]==0;
        ControlLayout.gyroDelta(2,-2,3,Float.NaN,1,false,false,out);
        assert out[0]==0&&out[1]==0;
    }

    private static void inventoryDropMatchesGrid(){
        float[] f=new float[Snapshot.SIZE];
        item(f,0,100,1,2,1,2,1,1);
        item(f,1,101,3,3,3,1,1,0);
        assert InventoryPlacement.hit(f,1,3.6f,1.8f)==400;
        assert InventoryPlacement.find(f,100,1)==400;
        assert InventoryPlacement.loaned(f,400)&&!InventoryPlacement.rotated(f,400);
        InventoryPlacement.Drop same=InventoryPlacement.preview(f,400,1,8,6,2.2f,1.2f,0,0,false,false);
        assert same.fits&&same.col==2&&same.row==1;
        InventoryPlacement.Drop occupied=InventoryPlacement.preview(f,400,3,6,5,2.1f,3.4f,0,0,false,false);
        assert !occupied.fits;
        InventoryPlacement.Drop edge=InventoryPlacement.preview(f,400,3,6,5,5.9f,.1f,.15f,.6f,false,true);
        assert edge.fits&&edge.col==4&&edge.row==0;
        InventoryPlacement.Drop rotated=InventoryPlacement.preview(f,400,3,6,5,4.3f,2.8f,1.45f,.7f,true,true);
        assert rotated.fits&&rotated.width==1&&rotated.height==2&&rotated.col==4&&rotated.row==1;
        InventoryPlacement.Drop tooSmall=InventoryPlacement.preview(f,400,2,1,1,.2f,.2f,0,0,true,true);
        assert !tooSmall.fits;
    }

    private static void item(float[] f,int n,int id,int group,int x,int y,int w,int h,int flags){
        int o=Snapshot.ITEM_BASE+Snapshot.ITEM_STRIDE*n;
        f[o]=id;f[o+3]=group;f[o+4]=x;f[o+5]=y;f[o+6]=w;f[o+7]=h;f[o+8]=flags;
        f[Snapshot.ITEM_COUNT]=n+1;
    }

    private static void controlsAreRebindable(){
        ControlLayout layout=new ControlLayout();
        assert layout.binding(ControlLayout.FIRE)==4;      // FIRE_DOWN
        layout.cycleBinding(ControlLayout.FIRE,1);
        assert layout.binding(ControlLayout.FIRE)!=4;
        layout.cycleBinding(ControlLayout.FIRE,-1);
        assert layout.binding(ControlLayout.FIRE)==4;
        layout.setBinding(ControlLayout.MOVE,7);           // the joystick must stay movement-only
        assert layout.binding(ControlLayout.MOVE)==0;
        assert !layout.fireAimDrag;                        // independent switch defaults to off
        layout.split=.5f;
        assert layout.movementZone(200,200,600,400)&&!layout.movementZone(400,200,600,400);
        layout.deadzone=.20f;
        assert ControlLayout.clamp(layout.deadzone,0f,.25f)==.20f;
        assert !layout.autoSprint;                              // auto sprint is opt-in
        assert ControlLayout.clamp(.40f,.55f,.98f)==.55f;
        layout.autoSprint=true;
        layout.sprintThreshold=ControlLayout.clamp(.82f,.55f,.98f);
        assert layout.autoSprint&&layout.sprintThreshold==.82f;
        float[] io={.02f,.01f};
        layout.gyroDeadzone=.03f;
        layout.applyGyroDeadzone(io);
        assert io[0]==0&&io[1]==0;
    }

    private static void fieldSnapshotMatchesHud(){
        assert Snapshot.SIZE==8192;
        assert Snapshot.FIELD_SITE_BASE+2*Snapshot.FIELD_SITE_STRIDE==Snapshot.FIELD_DOOR;
        assert Snapshot.FIELD_DOOR+4==Snapshot.FIELD_EXIT;
        assert Snapshot.FIELD_EXIT+3==Snapshot.SHELTERED;
        assert Snapshot.MAP_TOPOGRAPHY+Snapshot.MAP_TOPO_COLS*Snapshot.MAP_TOPO_ROWS<Snapshot.CACHE_BASE;
        assert Snapshot.CACHE_BASE+Snapshot.CACHE_STRIDE*Snapshot.CACHE_LIMIT<Snapshot.TRACER_COUNT;
        assert Snapshot.TRACER_BASE+Snapshot.TRACER_STRIDE*Snapshot.TRACER_LIMIT<=Snapshot.SIZE;
        float[] duration={8f,8f,6f,10f,7f};
        float[] snapshot=new float[Snapshot.SIZE];
        for(int i=0;i<duration.length;i++){
            assert Snapshot.gateSeconds(i)==duration[i];
            assert Snapshot.gateOffset(i)==(i==4?Snapshot.FIELD_EXIT:Snapshot.GATE_BASE+i*3);
            snapshot[Snapshot.gateOffset(i)+2]=i+.5f;
        }
        for(int i=0;i<duration.length;i++) assert snapshot[Snapshot.gateOffset(i)+2]==i+.5f;
    }

    private static void renderPacingRespectsCap(){
        for(int hz:new int[]{60,90,120}) for(int cap:RenderOptions.FPS){
            RenderOptions.FramePacer pacer=new RenderOptions.FramePacer(cap);
            long start=1_000_000_000;
            int frames=0;
            for(int i=0;i<hz*10;i++) if(pacer.due(start+Math.round(i*1e9/hz)))frames++;
            assert Math.abs(frames-10*(cap==0?hz:Math.min(hz,cap)))<=1 : hz+"/"+cap+" rendered "+frames;
        }
        assert RenderOptions.renderScale(0,2400,1080)==.4f;
        assert RenderOptions.renderScale(3,2400,1080)==.8f;
        assert RenderOptions.validQuality(92)==1&&RenderOptions.validFps(55)==60;
        assert RenderOptions.lowFpsThreshold(30)==28;
        assert RenderOptions.lowFpsThreshold(60)==55;
        assert RenderOptions.lowFpsThreshold(90)==83;
        assert RenderOptions.lowFpsThreshold(120)==110;
        assert RenderOptions.severeFpsThreshold(30)==15;
        assert RenderOptions.severeFpsThreshold(60)==30;
        assert RenderOptions.severeFpsThreshold(120)==60;
    }
}
