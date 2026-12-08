package com.tideledger.mobile;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;

/** Owns the native simulation, including save transactions, independently of the GL thread. */
final class RaidDriver {
    static final class Scene {
        final int map;
        final float[] layout, terrain, dressing;
        Scene(int map,float[] layout,float[] terrain,float[] dressing){
            this.map=map;
            this.layout=layout;
            this.terrain=terrain;
            this.dressing=dressing;
        }
    }
    static final class Frame {
        final float[] data;
        Scene scene;
        Frame(float[] data){this.data=data;}
    }

    private final HandlerThread thread=new HandlerThread("Tide simulation",Process.THREAD_PRIORITY_DISPLAY);
    private final Handler handler;
    private final float[] input=new float[4];
    // Double buffering: C++ writes the back buffer, the render thread reads the
    // published one. Swapping two preallocated arrays removes the per-frame clone.
    private final float[][] buffers={new float[Snapshot.SIZE],new float[Snapshot.SIZE],new float[Snapshot.SIZE]};
    private final Frame[] frames={new Frame(buffers[0]),new Frame(buffers[1]),new Frame(buffers[2])};
    private int bufferAt;
    private final Runnable ticker=this::tick;
    private volatile Frame published;
    private volatile boolean enabled,closed;
    private long core,lastStep,lastHud;
    private RaidHud hud;
    private RaidSound sound;
    private Scene scene;

    RaidDriver(){
        thread.start();
        handler=new Handler(thread.getLooper());
    }

    void start(String path,RaidHud hud,RaidSound sound){
        handler.post(()->{
            if(closed) return;
            this.hud=hud;
            this.sound=sound;
            try {
                core=Core.create(path);
                tick();
            } catch (RuntimeException | LinkageError error) {
                hud.publish(buffers[0],"战局初始化失败 "+error.getMessage());
            }
        });
    }

    void command(int what,int a,int b,int c){
        if(!closed) handler.post(()->{
            if(!closed&&core!=0) Core.command(core,what,a,b,c);
        });
    }

    void active(boolean active){
        enabled=active;
        handler.post(()->lastStep=0);
    }

    Frame latest(){return published;}

    private void tick(){
        if(closed||core==0) return;
        long now=System.nanoTime();
        float dt=enabled&&lastStep!=0?Math.min(.08f,(now-lastStep)*1.e-9f):0f;
        lastStep=now;
        if(enabled||published==null){
            hud.consume(input);
            float[] target=buffers[bufferAt];
            Core.advance(core,hud.blocksSimulation()?0f:dt,input[0],input[1],input[2],input[3],target);
            int map=(int)target[Snapshot.MAP];
            if(scene==null||scene.map!=map)
                scene=new Scene(map,Core.layout(core),Core.terrain(core),Core.dressing(core));
            Frame frame=frames[bufferAt];
            frame.scene=scene;
            published=frame;
            bufferAt=(bufferAt+1)%buffers.length;
            if(now-lastHud>=36_000_000L){
                lastHud=now;
                sound.observe(target);
                hud.publish(target,Core.notice(core));
            }
        }
        handler.postDelayed(ticker,enabled?Math.max(1L,16L-(System.nanoTime()-now)/1_000_000L):80L);
    }

    void close(){
        closed=true;
        handler.removeCallbacks(ticker);
        handler.post(()->{
            if(core!=0){Core.destroy(core);core=0;}
        });
        thread.quitSafely();
    }
}
