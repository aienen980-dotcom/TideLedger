package com.tideledger.mobile;

import android.app.Activity;
import android.content.ContentValues;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.SystemClock;
import android.os.Handler;
import android.os.Looper;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.opengl.GLSurfaceView;
import android.provider.MediaStore;
import android.view.Choreographer;
import android.view.Display;
import android.view.PixelCopy;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.Toast;

import com.tideledger.mobile.game.economy.FileIo;
import com.tideledger.mobile.game.economy.SaveStore;
import com.tideledger.mobile.game.economy.Stash;
import com.tideledger.mobile.game.items.ItemDb;
import com.tideledger.mobile.game.items.ItemDef;
import com.tideledger.mobile.game.ui.LobbyView;
import com.tideledger.mobile.game.ui.StashPanel;
import com.tideledger.mobile.game.ui.Theme;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.io.IOException;
import java.io.OutputStream;

public final class MainActivity extends Activity implements SensorEventListener {
    private GLSurfaceView surface;
    private RaidHud hud;
    private RaidSound sound;
    private RaidDriver driver;
    private TideRenderer renderer;
    private Settings settings;
    private SensorManager sensors;
    private Sensor gyro;
    private long lastGyro;
    private int gyroRotation=-1;
    private int frameLimit=60,quality=1,bufferWidth,bufferHeight;
    private boolean rendering;
    private UpdateChecker updater;
    private BootView bootView;
    private LobbyView lobby;
    private StashPanel stashPanel;
    private Stash stash;
    private ItemDb itemDb;
    private long raidEndAt;
    private float resolutionScale=1f;
    private long lastAdaptive;
    private long adaptiveHoldUntil;
    private int lowFrames;
    private int belowFrames;
    private int lastSceneSerial=-1;
    private boolean resolutionAdjusted;
    private boolean autoQualityUsed;
    private RenderOptions.FramePacer pacer=new RenderOptions.FramePacer(frameLimit);
    private final Choreographer.FrameCallback frames=new Choreographer.FrameCallback(){
        @Override public void doFrame(long time){
            if(!rendering)return;
            if(pacer.due(time)) surface.requestRender();
            adaptResolution(time);
            watchRaid();
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        immersive();
        updater=new UpdateChecker(this);
        getWindow().getDecorView().postDelayed(()->{ if(updater!=null) updater.checkOnLaunch(); },4000);
        settings=new Settings(this);
        driver=new RaidDriver();
        surface=new GLSurfaceView(this);
        surface.setEGLContextClientVersion(3);
        surface.setPreserveEGLContextOnPause(true);
        surface.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->updateBufferSize());
        surface.getHolder().addCallback(new SurfaceHolder.Callback(){
            @Override public void surfaceCreated(SurfaceHolder holder){applyRefreshRate();}
            @Override public void surfaceChanged(SurfaceHolder holder,int format,int w,int h){}
            @Override public void surfaceDestroyed(SurfaceHolder holder){}
        });
        sound=new RaidSound(this,settings);
        renderer=new TideRenderer(this,driver,settings);
        hud=new RaidHud(this,renderer,new RaidHud.GraphicsListener(){
            @Override public void changed(int fps,int quality){setGraphics(fps,quality);}
            @Override public void settingsChanged(){
                if(sound!=null)sound.applySettings();
                if(surface!=null)surface.requestRender();
            }
            @Override public void screenshot(){saveScreenshot();}
        },settings);
        hud.setSound(sound);
        sensors=(SensorManager)getSystemService(SENSOR_SERVICE);
        gyro=sensors==null ? null : sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        hud.setGyroscopeAvailable(gyro!=null);
        renderer.hud=hud;
        surface.setRenderer(renderer);
        surface.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY);
        driver.start(getFilesDir().getAbsolutePath()+"/locker-v1.dat",hud,sound);
        FrameLayout layers=new FrameLayout(this);
        layers.addView(surface);
        layers.addView(hud);
        setContentView(layers);
        // Opaque preload cover: stays above HUD until the renderer has uploaded
        // assets and baked the default scene. The stage text is real readiness.
        bootView=new BootView(this);
        layers.addView(bootView,new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,FrameLayout.LayoutParams.MATCH_PARENT));
        beginBoot(layers,bootView);
        installGameLayer(layers);
        boolean upgraded=hud.applyVisualUpgrade(1,2);
        setGraphics(hud.frameLimit(),hud.quality());
        if(upgraded) toast("画面已加重：阴雨氛围 + 冷色分级，可在 设置 → 画面 调整");
    }
    private void updateBufferSize(){
        int w=surface.getWidth(),h=surface.getHeight();
        if(w<=0||h<=0)return;
        float base=RenderOptions.renderScale(quality,w,h);
        int bw=Math.max(2,Math.round(w*base)),bh=Math.max(2,Math.round(h*base));
        if(bw!=bufferWidth||bh!=bufferHeight){
            bufferWidth=bw;bufferHeight=bh;
            surface.getHolder().setFixedSize(bw,bh);
        }
        if(renderer!=null)renderer.setRenderScale(resolutionScale);
    }
    private void beginBoot(final FrameLayout layers,final BootView boot){
        final long start=SystemClock.uptimeMillis();
        final Handler handler=new Handler(Looper.getMainLooper());
        class Poll implements Runnable{
            @Override public void run(){
                if(boot.getParent()==null)return;
                if(renderer==null){handler.postDelayed(this,120);return;}
                String error=renderer.bootError();
                if(error!=null){boot.error(error);handler.postDelayed(this,500);return;}
                boot.stage(renderer.bootStage());
                long elapsed=SystemClock.uptimeMillis()-start;
                if(renderer.bootReady()&&elapsed>=900){
                    lastSceneSerial=renderer.sceneSerial();
                    adaptiveHoldUntil=System.nanoTime()+4_000_000_000L;
                    boot.playIntro(()->layers.removeView(boot));
                    bootView=null;
                    return;
                }
                if(elapsed>15000&&!renderer.bootReady())boot.stage("预热较慢，继续等待引擎");
                handler.postDelayed(this,100);
            }
        }
        handler.postDelayed(new Poll(),80);
    }

    private void setGraphics(int fps,int preset){
        if(frameLimit!=fps){frameLimit=fps;pacer=new RenderOptions.FramePacer(fps);}
        quality=preset;
        resolutionScale=1f;
        resolutionAdjusted=false;
        autoQualityUsed=false;
        lowFrames=belowFrames=0;
        lastSceneSerial=-1;
        adaptiveHoldUntil=System.nanoTime()+2_000_000_000L;
        lastAdaptive=0;
        renderer.setQuality(preset);
        updateBufferSize();
        applyRefreshRate();
        surface.requestRender();
    }
    private int targetFps(){
        if(frameLimit>0)return frameLimit;
        Display display=surface==null?null:surface.getDisplay();
        if(display!=null){
            float hz=display.getRefreshRate();
            if(hz>=30f)return Math.round(hz);
        }
        return 60;
    }

    /**
     * Dynamic resolution/quality governor.
     *
     * - Thresholds derive from the player's target FPS, not a fixed 55.
     * - No decision while booting/introing, outside a raid, during a scene
     *   rebuild, or for a short grace window after either.
     * - A real miss must persist for two 4s samples; a single stutter does nothing.
     * - Resolution is one-shot per quality selection; quality can auto-drop at
     *   most once per selection and only at the resolution floor.
     */
    private void adaptResolution(long now){
        if(!settings.autoResolution||renderer==null||quality<1)return;
        if(bootView!=null||!renderer.bootReady()||!renderer.raiding())return;
        if(now<adaptiveHoldUntil)return;
        int scene=renderer.sceneSerial();
        if(scene!=lastSceneSerial){
            lastSceneSerial=scene;
            adaptiveHoldUntil=now+3_000_000_000L;
            belowFrames=lowFrames=0;
            return;
        }
        if(now-lastAdaptive<4_000_000_000L)return;
        lastAdaptive=now;
        int measured=renderer.measuredFps();
        if(measured<=0)return;
        int target=targetFps();
        int lowTarget=RenderOptions.lowFpsThreshold(target);
        int severeTarget=RenderOptions.severeFpsThreshold(target);
        if(measured>=lowTarget){
            belowFrames=lowFrames=0;
            return;
        }
        if(!resolutionAdjusted){
            if(++belowFrames>=2){
                belowFrames=0;
                resolutionAdjusted=true;
                resolutionScale=.60f;
                renderer.setRenderScale(resolutionScale);
            }
            return;
        }
        belowFrames=0;
        if(autoQualityUsed||quality<=0||measured>=severeTarget){
            lowFrames=0;
            return;
        }
        if(++lowFrames>=2){
            lowFrames=0;
            autoQualityUsed=true;
            quality--;
            renderer.setQuality(quality);
            hud.autoQuality(quality);
            resolutionScale=1f;
            resolutionAdjusted=true;   // keep the new base stable; no further resolution drop
            updateBufferSize();
            adaptiveHoldUntil=now+3_000_000_000L;
            toast("性能不足，已自动切到"+RenderOptions.QUALITY[quality]);
        }
    }
    /** Capture the GL surface, composite the Canvas HUD over it, and write a PNG. */
    private void saveScreenshot(){
        if(surface==null||hud==null){toast("截图不可用");return;}
        int w=bufferWidth>0?bufferWidth:surface.getWidth();
        int h=bufferHeight>0?bufferHeight:surface.getHeight();
        if(w<=0||h<=0){toast("截图不可用");return;}
        final Bitmap bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        try{
            PixelCopy.request(surface.getHolder().getSurface(),bitmap,result->{
                if(result!=PixelCopy.SUCCESS){toast("截图失败（"+result+"）");return;}
                try{
                    Canvas canvas=new Canvas(bitmap);
                    canvas.save();
                    if(hud.getWidth()>0&&hud.getHeight()>0)
                        canvas.scale(bitmap.getWidth()/(float)hud.getWidth(),
                                bitmap.getHeight()/(float)hud.getHeight());
                    hud.draw(canvas);
                    canvas.restore();
                    toast(saveBitmap(bitmap));
                }catch(RuntimeException e){
                    toast("截图处理失败 "+e.getMessage());
                }
            },new Handler(Looper.getMainLooper()));
        }catch(IllegalArgumentException|SecurityException e){
            toast("截图不可用 "+e.getMessage());
        }
    }
    private String saveBitmap(Bitmap bitmap){
        String name="TideLedger-"+System.currentTimeMillis()+".png";
        if(android.os.Build.VERSION.SDK_INT>=29){
            ContentValues values=new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME,name);
            values.put(MediaStore.MediaColumns.MIME_TYPE,"image/png");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_PICTURES+"/TideLedger");
            try{
                Uri uri=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
                if(uri!=null){
                    try(OutputStream out=getContentResolver().openOutputStream(uri)){
                        if(out!=null){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);
                            return "截图已保存到相册/Pictures/TideLedger";}
                    }
                }
            }catch(RuntimeException|IOException ignored){}
        }
        try{
            File dir=new File(getExternalFilesDir(Environment.DIRECTORY_PICTURES),"TideLedger");
            if(!dir.exists()&&!dir.mkdirs())return "截图保存失败";
            File file=new File(dir,name);
            try(FileOutputStream out=new FileOutputStream(file)){
                bitmap.compress(Bitmap.CompressFormat.PNG,100,out);
            }
            return "截图已保存 "+file.getAbsolutePath();
        }catch(IOException e){
            return "截图保存失败 "+e.getMessage();
        }
    }
    private void toast(String text){Toast.makeText(this,text,Toast.LENGTH_LONG).show();}
    private void applyRefreshRate(){
        Display display=surface.getDisplay();
        if(display==null)return;
        Display.Mode active=display.getMode(),best=null;
        if(frameLimit>0){
            for(Display.Mode mode:display.getSupportedModes()){
                if(mode.getPhysicalWidth()!=active.getPhysicalWidth()||mode.getPhysicalHeight()!=active.getPhysicalHeight())continue;
                if(best==null||refreshCost(mode.getRefreshRate())<refreshCost(best.getRefreshRate()))best=mode;
            }
        }
        WindowManager.LayoutParams params=getWindow().getAttributes();
        int preferred=best==null?0:best.getModeId();
        if(params.preferredDisplayModeId!=preferred){
            params.preferredDisplayModeId=preferred;
            getWindow().setAttributes(params);
        }
        Surface buffer=surface.getHolder().getSurface();
        if(android.os.Build.VERSION.SDK_INT>=30&&buffer.isValid())
            buffer.setFrameRate(best==null?0:best.getRefreshRate(),Surface.FRAME_RATE_COMPATIBILITY_DEFAULT);
    }
    private float refreshCost(float rate){
        // A multiple of the cap gives even frame intervals, such as 45 FPS on a 90 Hz display.
        if(rate+.5f<frameLimit)return 1000-rate;
        int multiple=Math.round(rate/frameLimit);
        return rate+(Math.abs(rate-multiple*frameLimit)<.6f?0:200);
    }
    private void immersive() {
        View view=getWindow().getDecorView();
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller=getWindow().getInsetsController();
            if (controller!=null) {
                controller.hide(WindowInsets.Type.systemBars());
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else view.setSystemUiVisibility(5894);
    }
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        lastGyro=0;
        if (focus) immersive();
        else if (hud!=null) hud.clearInput();
    }
    @Override protected void onPause() {
        rendering=false;
        Choreographer.getInstance().removeFrameCallback(frames);
        if (sensors!=null) sensors.unregisterListener(this);
        lastGyro=0;
        if (hud!=null) hud.clearInput();
        if (driver!=null) driver.active(false);
        if (surface!=null) surface.onPause();
        if (sound!=null) sound.pause();
        super.onPause();
    }
    @Override protected void onResume() {
        super.onResume();
        immersive();
        if (surface!=null) {
            surface.onResume();
            pacer=new RenderOptions.FramePacer(frameLimit);
            rendering=true;
            Choreographer.getInstance().postFrameCallback(frames);
            applyRefreshRate();
        }
        if (sound!=null) sound.resume();
        if (driver!=null) driver.active(true);
        if (gyro!=null) sensors.registerListener(this,gyro,SensorManager.SENSOR_DELAY_GAME);
    }

    @Override public void onSensorChanged(SensorEvent event){
        long dt=event.timestamp-lastGyro;
        boolean first=lastGyro==0;
        lastGyro=event.timestamp;
        if (hud==null || !hasWindowFocus() || first) return;
        Display display=surface==null ? null : surface.getDisplay();
        int rotation=display==null ? 0 : display.getRotation();
        if (gyroRotation!=rotation) {
            gyroRotation=rotation;
            hud.resetGyroscopeDelta();
            return;
        }
        hud.gyroscope(event.values[0],event.values[1],rotation,dt*1e-9f);
    }

    @Override public void onAccuracyChanged(Sensor sensor,int accuracy) {}
    @Override public void onBackPressed() {
        if (hud!=null && hud.closeOptions()) return;
        if (hud!=null && hud.isInventory()) hud.action(Core.BAG);
        else if (hud!=null && hud.isRaid()) hud.action(Core.BAG);
        else super.onBackPressed();
    }
    @Override protected void onDestroy() {
        if (updater!=null) updater.unregister();
        if (driver!=null) driver.close();
        if (renderer!=null) renderer.close();
        if (sound!=null) sound.close();
        super.onDestroy();
    }

    // ---- 游戏层：大厅 / 仓库（新 UI，覆盖在旧 HUD 之上） ----

    private void installGameLayer(FrameLayout layers) {
        try {
            itemDb = ItemDb.load(readAsset("data/guns.json"), readAsset("data/ammo.json"),
                    readAsset("data/armor.json"), readAsset("data/loot.json"));
        } catch (Exception e) {
            toast("数据表加载失败: " + e.getMessage());
            return;
        }
        FileIo io = new FileIo(new File(getFilesDir(), "game"));
        List<String> warn = new ArrayList<>();
        try {
            stash = SaveStore.load(io, "stash.json", itemDb, warn);
            if (stash.grid.isEmpty() && stash.money == 0) seedStash();
        } catch (Exception e) {
            stash = new Stash();
            toast("存档读取失败，已新开档: " + e.getMessage());
        }
        if (stash != null && stash.grid.isEmpty() && stash.money == 0) seedStash();
        if (!warn.isEmpty()) toast("存档提示: " + warn.get(0));

        lobby = new LobbyView(this);
        lobby.setListener(new LobbyView.Listener() {
            @Override public void onDeploy() { deploy(); }
            @Override public void onStash() { openStash(); }
            @Override public void onTrader() { lobby.setHint("商人还在施工，先用仓库"); }
        });
        refreshLobby(null);
        layers.addView(lobby, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        stashPanel = new StashPanel(this);
        stashPanel.setVisibility(View.GONE);
        layers.addView(stashPanel, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        stashPanel.bind(stash, itemDb, new StashPanel.Listener() {
            @Override public void onClose() {
                stashPanel.setVisibility(View.GONE);
                lobby.setVisibility(View.VISIBLE);
                refreshLobby(null);
                saveStash();
            }
            @Override public void onSold(ItemDef item, int price) {
                lobby.setState(stash.money, stash.grid.placements().size(), stash.raids, stash.extracts, stash.deaths);
            }
        });
    }

    private void seedStash() {
        stash.money = 150000;
        String[] start = {"w_ak74n", "ar_6b23", "ammo_545_ps", "ammo_545_bs", "l_bolts", "l_wires"};
        for (String id : start) {
            ItemDef def = itemDb.get(id);
            if (def != null) stash.add(def);
        }
        saveStash();
    }

    private void refreshLobby(String hint) {
        if (lobby == null || stash == null) return;
        lobby.setState(stash.money, stash.grid.placements().size(), stash.raids, stash.extracts, stash.deaths);
        if (hint != null) lobby.setHint(hint);
    }

    private void deploy() {
        if (stash == null) return;
        lobby.setVisibility(View.GONE);
        raidEndAt = 0;
        renderer.command(1, 0, 0, 0);   // tide::Deploy
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            RaidDriver.Frame f = driver.latest();
            if (f != null && (int) f.data[0] == 0) renderer.command(1, 0, 0, 0);
        }, 200);
    }

    private void openStash() {
        if (stashPanel == null) return;
        lobby.setVisibility(View.GONE);
        stashPanel.setVisibility(View.VISIBLE);
        stashPanel.flash("");
    }

    /** 每帧检查战局是否结束；结束时回大厅并结算。 */
    private void watchRaid() {
        if (lobby == null || lobby.getVisibility() == View.VISIBLE) return;
        RaidDriver.Frame f = driver.latest();
        if (f == null) return;
        int phase = (int) f.data[0];
        if (phase >= 2) {
            long now = System.nanoTime();
            if (raidEndAt == 0) raidEndAt = now;
            else if (now - raidEndAt > 1_200_000_000L) finishRaid(phase);
        } else {
            raidEndAt = 0;
        }
    }

    private void finishRaid(int phase) {
        raidEndAt = 0;
        stash.raids++;
        if (phase == 2) stash.extracts++; else stash.deaths++;
        saveStash();
        refreshLobby(phase == 2 ? "撤离成功，战利品已入仓" : "行动失败，装备留在图里");
        lobby.setVisibility(View.VISIBLE);
    }

    private void saveStash() {
        if (stash == null) return;
        try {
            SaveStore.save(new FileIo(new File(getFilesDir(), "game")), "stash.json", stash);
        } catch (Exception e) {
            toast("存档写入失败: " + e.getMessage());
        }
    }

    private String readAsset(String name) throws Exception {
        InputStream in = getAssets().open(name);
        try {
            byte[] buf = new byte[(int) Math.max(16, in.available())];
            int n = 0;
            while (n < buf.length) {
                int r = in.read(buf, n, buf.length - n);
                if (r < 0) break;
                n += r;
            }
            return new String(buf, 0, n, "UTF-8");
        } finally {
            in.close();
        }
    }

}
