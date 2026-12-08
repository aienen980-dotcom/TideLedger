package com.tideledger.mobile;

import static android.opengl.GLES30.*;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.opengl.GLSurfaceView;
import android.opengl.GLUtils;
import android.opengl.Matrix;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

final class TideRenderer implements GLSurfaceView.Renderer {
    private static final String TAG="TideLedger";
    private static final String[] MATERIAL={"Ground","Concrete","Teal","Oxide","Cargo","Hardware","Weapon",
                "Fabric","Medical","Stripe","Water","Signal","ColdSignal","YardMark","PumpMark","FreightMark",
                "Silt","Shale","SaltGrass","GuardTwill","SalvageCanvas",
                "TreadSteel","Ballast","BayLabel","FirCanopy","RailAsphalt","RailConcrete","RailSheet",
                "RailVerge","RailBrick","RailFloor","YardDrum","YardDolly","YardRack","YardBarrier",
                "YardCrate","RailSign","RailFoliage","FirBark","FirTwig"};
    private static final String[] ASSET={"Cube","Carbine","Bolt","Magazine","Optic","Suppressor","Grip",
                "Sleeve","Medpack","Muzzle","Operator","Helmet","Arm","Leg","Container","Crate","Duffel","Pump",
        "Cabinet","Skid","YardSign","PumpSign","FreightSign","RailYardDressing","ShaleOutcrop","SaltGrass","Windbreak",
        "StationGuardKit","WreckSalvagerKit","BayShutter","PipeSpool","WorkLamp","BayBadge","SalvageHood","YardDrum",
        "YardDolly","YardRack","YardBarrier","YardCrate","RailSign","RailFence","RailFir","Tire","Workbench","YardAmmoStack",
        "SpruceYoung","SpruceMid","SpruceTall","ForestStump","ForestBoulder","MossyBoulder","FirTree01"};
    private static final int SHUTTER=29, SALVAGE_HOOD=33;
    private static final float[][] TINT={{1,1,1},{1,1,1},{1,1,1},{1,1,1},{1,1,1},{1,1,1},{1,1,1},
        {1,1,1},{1,1,1},{1,1,1},{.035f,.095f,.11f},{.66f,.29f,.054f},{.08f,.49f,.38f}};
    private static final float[] NEUTRAL={1,1,1};
    private static final float[][] PREVIEW_CAMERA={{-77.6f,-50.2f,1.61f,.13f,.02f},
            {-77,-52.7f,1.73f,.29f,.018f},{-35,-24,4.6f,1.12f,-.075f}};
    private final Context context;
    private final RaidDriver driver;
    private final Settings settings;
    private final ExecutorService loader=Executors.newSingleThreadExecutor(r->new Thread(r,"Tide visual assets"));
    private volatile AssetData assets;
    private volatile RaidDriver.Scene requested;
    private volatile BakedScene prepared;
    private volatile String loadingError;
    private RaidDriver.Scene loaded;
    RaidHud hud;
    private float[] frame=new float[Snapshot.SIZE];
    private final float[] view=new float[16], projection=new float[16], vp=new float[16],
            inverse=new float[16], model=new float[16], light=new float[16], identity=new float[16];
    private final float[] viewRot=new float[16], glam=new float[16];
    private final float[] frustum=new float[24], lightFrustum=new float[24];
    private Shader world, sky, depth, rain;
    private int photoSky;
    private final Mesh[] props=new Mesh[ASSET.length];
    private ChunkMesh[] chunks=new ChunkMesh[0];
    private TerrainMesh[] terrainChunks=new TerrainMesh[0];
    private final int[][] textures=new int[MATERIAL.length][3];
    private final float[] lightView=new float[16],lightProjection=new float[16];
    private int shadowTexture,shadowFbo,shadowSize,lastMaterial=-1,appliedQuality=-1;
    private long shadowSignature;
    private boolean shadowDirty=true;
    private volatile int width=1,height=1,quality=1,fps;
    private volatile boolean bootReady;
    private int visibleChunkCount;
    private volatile boolean raiding;
    private volatile int sceneSerial;
    private volatile String bootStage="解码引擎资源";
    private volatile String bootError;
    private long lastTime,statsSince,lastShadow;
    private int statsFrames;
    private float ex,ey,ez,yaw,pitch;
    // Viewmodel sway: phases advance with the frame delta so the motion is frame-rate independent.
    private float breathPhase,swayPhase,swaySpeed,swayBreath,frameDt=1f/60f;
    private static final float BREATH_AMPLITUDE=.0025f, BREATH_HZ=1.1f;
    private static final float SWAY_X=.013f, SWAY_Y=.006f, SWAY_HZ=1.6f;
    private static final float ADS_SCALE=.5f;   // aiming holds the breath: amplitude halves
    private final long[] deathAt=new long[64];
    private float anisotropy;
    private String failure;
    // Post-processing: the scene renders into an HDR target, then bloom, tone mapping,
    // grading and FXAA are applied through small full-screen passes.
    private Shader bright,blur,composite,finalPass,easu;
    private int sceneFbo,sceneColor,sceneDepth,ldrFbo,ldrTex,bloomFboA,bloomTexA,bloomFboB,bloomTexB,fsrFbo,fsrTex;
    private int targetW,targetH,bloomW,bloomH;
    private float renderScale=1f;
    private boolean postReady,sceneHdr,postActive,postUnavailable;
    private int postLevel;
    private float frameMs=16.6f;
    private final float[] sunScreen=new float[2];
    private final float[] clipPoint=new float[4];
    private final float[] frameTimes=new float[180];
    private final float[] sortedTimes=new float[180];
    private int frameTimeCount,frameTimeCursor;
    private final float[] sunPoint=new float[4];

    private static final float SUN_X=-.39f,SUN_Y=-.46f,SUN_Z=.795f;

    TideRenderer(Context context,RaidDriver driver,Settings settings) {
        this.context=context.getApplicationContext();
        this.driver=driver;
        this.settings=settings;
        Matrix.setIdentityM(identity,0);
        loader.execute(()->{
            try { assets=prepareAssets(); }
            catch (IOException | RuntimeException e) { loadingError=e.toString(); logFailure("prepareAssets",e); }
        });
    }
    void command(int what,int a,int b,int c){driver.command(what,a,b,c);}
    void close(){loader.shutdownNow();}
    /** Append render/asset failures to app external files so a device report can be read back. */
    private void logFailure(String tag,Throwable e){
        try {
            java.io.File dir=context.getExternalFilesDir(null);
            if(dir==null) return;
            java.io.File f=new java.io.File(dir,"tideledger-error.log");
            java.io.StringWriter sw=new java.io.StringWriter();
            e.printStackTrace(new java.io.PrintWriter(sw));
            try(java.io.FileWriter w=new java.io.FileWriter(f,true)){
                w.write(new java.util.Date().toString()+"  ["+tag+"]\n"+sw.toString()+"\n");
            }
        } catch(Throwable ignored) {}
    }
    void setQuality(int preset){quality=preset;}
    /** Dynamic-resolution factor for the 3D scene; the surface itself stays fixed. */
    void setRenderScale(float scale){
        float s=Math.max(.4f,Math.min(1f,scale));
        if(Math.abs(s-renderScale)>.001f) renderScale=s;
    }
    int measuredFps(){return fps;}
    float measuredFrameMs(){return frameMs;}
    /** 1% low from the last 180 presentation intervals. */
    int onePercentLowFps(){
        int n=Math.min(frameTimeCount,frameTimes.length);
        if(n<12)return fps;
        System.arraycopy(frameTimes,0,sortedTimes,0,n);
        java.util.Arrays.sort(sortedTimes,0,n);
        int index=Math.max(0,n-1-Math.max(1,n/100));
        float ms=Math.max(.05f,sortedTimes[index]);
        return Math.round(1000f/ms);
    }
    boolean bootReady(){return bootReady;}
    String bootStage(){return bootStage;}
    String bootError(){return bootError;}
    boolean raiding(){return raiding;}
    int sceneSerial(){return sceneSerial;}
    int totalChunks(){return chunks.length;}
    int visibleChunks(){return visibleChunkCount;}
    boolean postActive(){return postActive;}
    boolean postFailed(){return postUnavailable;}
    String resolution(){return (targetW>0?targetW:width)+" × "+(targetH>0?targetH:height);}

    @Override public void onSurfaceCreated(GL10 ignored,EGLConfig cfg) {
        failure=null;
        world=sky=depth=rain=null;
        bright=blur=composite=finalPass=easu=null;
        releaseChunks();
        releaseTerrain();
        loaded=null;
        shadowTexture=shadowFbo=0;
        releaseTargets();
        postReady=false;postActive=false;sceneHdr=false;postUnavailable=false;
        appliedQuality=-1;
        lastTime=statsSince=lastShadow=0;
        statsFrames=0;
    }

    @Override public void onSurfaceChanged(GL10 ignored,int w,int h) {
        if(w!=width||h!=height) releaseTargets();
        width=w; height=Math.max(h,1);
    }

    @Override public void onDrawFrame(GL10 ignored) {
        try { drawFrame(ignored); }
        catch (Throwable e) {
            // Keep a render-loop failure on screen instead of killing the app.
            failure=e.toString();
            bootError=failure;
            Log.e(TAG,"Render loop failed",e);
            logFailure("drawFrame",e);
            if(hud!=null) hud.publish(frame,"渲染异常  "+e);
        }
    }

    private void drawFrame(GL10 ignored) {
        if(loadingError!=null) failure=loadingError;
        if(failure!=null) {
            bootError=failure;
            if(hud!=null) hud.publish(frame,"图形初始化失败  "+failure);
            return;
        }
        final AssetData ready=assets;
        final RaidDriver.Frame state=driver.latest();
        if(ready==null){bootStage="解码贴图与网格";clearPreview();return;}
        if(state==null){bootStage="等待游戏线程";clearPreview();return;}
        frame=state.data;
        raiding=frame[0]==1f;
        if(world==null){bootStage="编译着色器 / 上传贴图";startGpu(ready);}
        if(loaded!=state.scene){
            bootStage="烘焙默认地图";
            if(requested!=state.scene) prepareScene(state.scene,ready);
            final BakedScene baked=prepared;
            if(baked==null||baked.scene!=state.scene){clearPreview();return;}
            uploadScene(baked);
        }
        long now=System.nanoTime();
        frameDt=lastTime==0?1f/60f:Math.min(.07f,(now-lastTime)*1e-9f);   // Time.deltaTime
        if(statsSince==0||now-lastTime>500_000_000L){statsSince=now;statsFrames=0;}
        else if(++statsFrames>1&&now-statsSince>=750_000_000L){
            fps=Math.round(statsFrames*1e9f/(now-statsSince));
            statsSince=now;statsFrames=0;
        }
        lastTime=now;
        int map=(int)frame[Core.MAP],preset=quality;
        int shadowSize=RenderOptions.SHADOW[preset];
        if(appliedQuality!=preset){
            makeShadow(shadowSize);
            appliedQuality=preset;
        }
        ex=frame[2]; ey=frame[3]; ez=frame[4];
        yaw=frame[5]; pitch=frame[6];
        if(frame[0]==0) {
            // Maps without an authored preview camera fall back to the player's spawn view.
            float[] preview=map<PREVIEW_CAMERA.length?PREVIEW_CAMERA[map]:null;
            if(preview!=null){
                ex=preview[0];ey=preview[1];ez=preview[2];
                yaw=preview[3]+(float)Math.sin(frame[59]*.12f)*.065f;
                pitch=preview[4];
            }
        }
        float speed=frame[43];
        stepSway(frameDt,speed,frame[7]);
        ez+=Math.sin(frame[41]*2.0f)*speed*.018f*(1-.5f*frame[7])+swayBreath;
        // Light camera shake while taking damage, so hits read without extra HUD noise.
        float land=settings.shakeEnabled?frame[Core.LAND_SHAKE]:0f;
        if(land>.002f) pitch-=land*.035f;
        float shake=settings.shakeEnabled?frame[24]:0f;
        if(shake>.002f&&frame[0]==1) {
            float t=frame[59]*41.3f;
            ex+=(float)Math.sin(t*1.7f)*.028f*shake;
            ey+=(float)Math.cos(t*2.3f)*.024f*shake;
            pitch+=(float)Math.sin(t*2.9f)*.009f*shake;
        }
        renderShadow(now,preset);
        float cy=(float)Math.cos(yaw), sy=(float)Math.sin(yaw);
        float cp=(float)Math.cos(pitch), sp=(float)Math.sin(pitch);
        Matrix.setLookAtM(view,0,ex,ey,ez,ex+cy*cp,ey+sy*cp,ez+sp,0,0,1);
        float fov=settings.fov-frame[7]*((((int)frame[33]&1)!=0)?23:12)+speed*1.4f;
        Matrix.perspectiveM(projection,0,fov,width/(float)height,.045f,360);
        Matrix.multiplyMM(vp,0,projection,0,view,0);
        extractFrustum(vp,frustum);
        Matrix.invertM(inverse,0,vp,0);
        postLevel=postReady?RenderOptions.POST[preset]:0;
        boolean hdr=postLevel>0&&ensureTargets();
        if(postLevel>0&&!hdr&&width>=64&&height>=64){
            // Do not retry a broken off-screen path every frame; the inline tone
            // mapping path is visually close and much cheaper to fall back to.
            postReady=false;
            postUnavailable=true;
            Log.w(TAG,"Post-processing targets incomplete; using inline tone mapping");
        }
        postActive=hdr;
        if(hdr){
            glBindFramebuffer(GL_FRAMEBUFFER,sceneFbo);
            glViewport(0,0,targetW,targetH);
        }else{
            glBindFramebuffer(GL_FRAMEBUFFER,0);
            glViewport(0,0,width,height);
        }
        // Project the sun once per frame for the screen-space light shafts.
        sunScreen[0]=sunScreen[1]=-1f;
        sunPoint[0]=ex+SUN_X*900f; sunPoint[1]=ey+SUN_Y*900f; sunPoint[2]=ez+SUN_Z*900f; sunPoint[3]=1f;
        Matrix.multiplyMV(clipPoint,0,vp,0,sunPoint,0);
        if(clipPoint[3]>.0001f){
            sunScreen[0]=clipPoint[0]/clipPoint[3]*.5f+.5f;
            sunScreen[1]=clipPoint[1]/clipPoint[3]*.5f+.5f;
        }
        glClear(GL_DEPTH_BUFFER_BIT);
        glDisable(GL_DEPTH_TEST);
        sky.use();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D,photoSky);
        sky.m("uInverse",inverse); sky.v("uEye",ex,ey,ez);
        sky.f("uDark",frame[28]); sky.f("uStorm",frame[27]); sky.f("uTime",frame[59]);
        sky.f("uExposure",settings.exposure); sky.i("uMap",map);
        sky.f("uHdr",hdr?1f:0f);
        glDrawArrays(GL_TRIANGLES,0,3);
        glEnable(GL_DEPTH_TEST);

        world.use();
        lastMaterial=-1;
        world.m("uViewProjection",vp); world.m("uSunMatrix",light);
        world.v("uEye",ex,ey,ez);
        world.f("uStorm",frame[27]); world.f("uDark",frame[28]); world.f("uViewModel",0); world.f("uTime",frame[59]);
        world.f("uWind",.55f+frame[27]*1.15f);
        world.f("uShadows",shadowTexture!=0 ? 1 : 0);
        world.f("uShadowTexel",shadowSize>0?1f/shadowSize:0);
        world.f("uDetail",RenderOptions.MATERIAL_DETAIL[preset]);
        world.f("uDetailLayer",preset>=2?1f:0f);
        world.f("uExposure",settings.exposure);
        world.f("uHdr",hdr?1f:0f);
        world.f("uSoftShadow",RenderOptions.SOFT_SHADOW[preset]);
        // The muzzle flash is a short warm point light at the barrel tip.
        float flash=frame[40];
        if(flash>.002f&&frame[0]==1){
            world.v("uFlashPos",ex+cy*cp*.62f,ey+sy*cp*.62f,ez+sp*.62f-.035f);
            world.v("uFlashColor",1f,.84f,.56f);
            world.f("uFlashGain",flash*7.2f);
        }else world.f("uFlashGain",0f);
        world.i("uMap",map);
        world.f("uActor",0f);
        world.f("uFacilityOn",((int)frame[Core.FIELD_FLAGS]&1)!=0?1f:0f);
        world.v("uFacility",frame[Core.FIELD_DOOR],frame[Core.FIELD_DOOR+1],frame[Core.FIELD_DOOR+2]+1.65f);
        int sites=Core.FIELD_SITE_BASE, survey=sites+Core.FIELD_SITE_STRIDE;
        world.v("uRelay",frame[sites],frame[sites+1],frame[sites+2]);
        world.v("uSurvey",frame[survey],frame[survey+1],frame[survey+2]);
        glActiveTexture(GL_TEXTURE3); glBindTexture(GL_TEXTURE_2D,shadowTexture);
        bindTerrainLayers(map);
        for(TerrainMesh terrain:terrainChunks){
            if(sphereVisible(frustum,terrain.cx,terrain.cy,terrain.cz,terrain.radius))
                draw(terrain.mesh,identity,false,-1);
        }
        int visibleChunks=0;
        for(ChunkMesh chunk:chunks){
            if(!sphereVisible(frustum,chunk.cx,chunk.cy,chunk.cz,chunk.radius))continue;
            draw(chunk.layers[0],identity,true,-1);
            draw(chunk.layers[1],identity,true,-1);
            visibleChunks++;
        }
        visibleChunkCount=visibleChunks;
        drawDistrict();

        for(int i=0;i<(int)frame[51];i++){
            int offset=Core.CACHE_BASE+i*Core.CACHE_STRIDE;
            float x=frame[offset], y=frame[offset+1], z=frame[offset+2];
            if(!visible(x,y,44*RenderOptions.PROP_RANGE[preset])) continue;
            put(model,x,y,z,((i*29)%180)-90,0,0,1f,1f,1f);
            draw(props[frame[offset+4]>.5f?16:15],model,false,-1);
        }
        world.f("uActor",1f);
        for(int i=0;i<(int)frame[52];i++) {
            int o=80+i*8;
            if(visible(frame[o],frame[o+1],62)) drawEnemy(o,false);
        }
        world.f("uActor",0f);
        int tracers=Math.min(Core.TRACER_LIMIT,(int)frame[Core.TRACER_COUNT]);
        for(int i=0;i<tracers;i++) {
            int o=Core.TRACER_BASE+i*Core.TRACER_STRIDE;
            float bx=frame[o],by=frame[o+1],bz=frame[o+2];
            if(!visible(bx,by,130)) continue;
            float dx=frame[o+3],dy=frame[o+4],dz=frame[o+5];
            float yawT=(float)Math.atan2(dy,dx);
            float pitchT=(float)Math.asin(Math.max(-1f,Math.min(1f,dz)));
            put(model,bx-dx*.25f,by-dy*.25f,bz-dz*.25f,deg(yawT),deg(pitchT),0,.5f,.018f,.018f);
            draw(props[0],model,false,frame[o+6]>.5f?11:12);
        }
        if(frame[0]==1){
            drawGates();
            if(frame[1]==0) drawWeapon();
            if(preset>0 && frame[27]>.53f && frame[Core.SHELTERED]<.5f) drawRain();
        }
        if(hdr) postProcess(preset);
        frameMs=frameMs*.9f+frameDt*1000f*.1f;
        frameTimes[frameTimeCursor]=Math.min(200f,frameDt*1000f);
        frameTimeCursor=(frameTimeCursor+1)%frameTimes.length;
        if(frameTimeCount<frameTimes.length)frameTimeCount++;
        bootStage="准备完成";
        bootReady=true;
    }

    private void clearPreview(){
        glViewport(0,0,width,height);
        glClearColor(.052f,.075f,.085f,1f);
        glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);
    }

    // ---- post-processing ---------------------------------------------------
    // The scene target keeps values above 1.0 when the device exposes half-float
    // colour attachments; otherwise the same chain runs on RGBA8 with a lower
    // bloom threshold. Any incomplete FBO drops the renderer back to the inline
    // tone mapping path instead of failing the frame.
    private boolean ensureTargets(){
        if(!postReady||width<2||height<2) return false;
        int wantW=Math.max(2,Math.round(width*renderScale));
        int wantH=Math.max(2,Math.round(height*renderScale));
        if(sceneFbo!=0&&targetW==wantW&&targetH==wantH) return true;
        releaseTargets();
        targetW=wantW;targetH=wantH;
        bloomW=Math.max(1,targetW/2);bloomH=Math.max(1,targetH/2);
        sceneColor=makeTexture(GL_RGBA16F,GL_RGBA,GL_HALF_FLOAT,targetW,targetH);
        nearestParams(sceneColor);
        sceneDepth=makeTexture(GL_DEPTH_COMPONENT24,GL_DEPTH_COMPONENT,GL_UNSIGNED_INT,targetW,targetH);
        depthParams(sceneDepth);
        sceneFbo=makeFbo(sceneColor,sceneDepth,true);
        sceneHdr=sceneFbo!=0;
        if(sceneFbo==0){
            // Half-float attachments are optional on GLES3; rebuild the scene target as RGBA8.
            glDeleteTextures(1,new int[]{sceneColor},0);
            glDeleteTextures(1,new int[]{sceneDepth},0);
            sceneColor=makeTexture(GL_RGBA8,GL_RGBA,GL_UNSIGNED_BYTE,targetW,targetH);
            nearestParams(sceneColor);
            sceneDepth=makeTexture(GL_DEPTH_COMPONENT24,GL_DEPTH_COMPONENT,GL_UNSIGNED_INT,targetW,targetH);
            depthParams(sceneDepth);
            sceneFbo=makeFbo(sceneColor,sceneDepth,true);
        }
        if(sceneFbo==0){ releaseTargets(); return false; }
        ldrTex=makeTexture(GL_RGBA8,GL_RGBA,GL_UNSIGNED_BYTE,targetW,targetH);
        ldrFbo=makeFbo(ldrTex,0,false);
        bloomTexA=makeTexture(GL_RGBA8,GL_RGBA,GL_UNSIGNED_BYTE,bloomW,bloomH);
        bloomFboA=makeFbo(bloomTexA,0,false);
        bloomTexB=makeTexture(GL_RGBA8,GL_RGBA,GL_UNSIGNED_BYTE,bloomW,bloomH);
        bloomFboB=makeFbo(bloomTexB,0,false);
        fsrTex=makeTexture(GL_RGBA8,GL_RGBA,GL_UNSIGNED_BYTE,width,height);
        fsrFbo=makeFbo(fsrTex,0,false);
        if(ldrFbo==0||bloomFboA==0||bloomFboB==0||fsrFbo==0){ releaseTargets(); return false; }
        return true;
    }

    private int makeTexture(int internal,int format,int type,int w,int h){
        int[] id=new int[1];
        glGenTextures(1,id,0);
        glBindTexture(GL_TEXTURE_2D,id[0]);
        glTexImage2D(GL_TEXTURE_2D,0,internal,w,h,0,format,type,null);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
        glBindTexture(GL_TEXTURE_2D,0);
        return id[0];
    }

    private void nearestParams(int texture){
        glBindTexture(GL_TEXTURE_2D,texture);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
        glBindTexture(GL_TEXTURE_2D,0);
    }

    private void depthParams(int texture){
        glBindTexture(GL_TEXTURE_2D,texture);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
        glBindTexture(GL_TEXTURE_2D,0);
    }

    private int makeFbo(int color,int depthAttachment,boolean withDepth){
        int[] id=new int[1];
        glGenFramebuffers(1,id,0);
        glBindFramebuffer(GL_FRAMEBUFFER,id[0]);
        if(color!=0) glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,color,0);
        if(withDepth&&depthAttachment!=0)
            glFramebufferTexture2D(GL_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_TEXTURE_2D,depthAttachment,0);
        int status=glCheckFramebufferStatus(GL_FRAMEBUFFER);
        glBindFramebuffer(GL_FRAMEBUFFER,0);
        if(status!=GL_FRAMEBUFFER_COMPLETE){
            glDeleteFramebuffers(1,id,0);
            return 0;
        }
        return id[0];
    }

    private void releaseTargets(){
        int[] fbos={sceneFbo,ldrFbo,bloomFboA,bloomFboB,fsrFbo};
        for(int f:fbos) if(f!=0) glDeleteFramebuffers(1,new int[]{f},0);
        int[] textures={sceneColor,sceneDepth,ldrTex,bloomTexA,bloomTexB,fsrTex};
        for(int t:textures) if(t!=0) glDeleteTextures(1,new int[]{t},0);
        sceneFbo=ldrFbo=bloomFboA=bloomFboB=fsrFbo=0;
        sceneColor=sceneDepth=ldrTex=bloomTexA=bloomTexB=fsrTex=0;
        targetW=targetH=bloomW=bloomH=0;
        postActive=false;
    }

    private void postProcess(int preset){
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_BLEND);
        float bloom=RenderOptions.BLOOM[preset];
        if(bloom>0f){
            float threshold=sceneHdr?RenderOptions.BLOOM_THRESHOLD[preset]
                    :Math.min(.62f,RenderOptions.BLOOM_THRESHOLD[preset]);
            glBindFramebuffer(GL_FRAMEBUFFER,bloomFboA);
            glViewport(0,0,bloomW,bloomH);
            bright.use();
            bindTex(0,sceneColor); bright.i("uScene",0);
            bright.v2("uTexel",1f/targetW,1f/targetH);
            bright.f("uThreshold",threshold); bright.f("uKnee",threshold*.5f+.10f);
            drawFullscreen();
            blur.use(); blur.i("uSource",0);
            glBindFramebuffer(GL_FRAMEBUFFER,bloomFboB);
            glViewport(0,0,bloomW,bloomH);
            bindTex(0,bloomTexA); blur.v2("uDirection",1f/bloomW,0f);
            drawFullscreen();
            glBindFramebuffer(GL_FRAMEBUFFER,bloomFboA);
            bindTex(0,bloomTexB); blur.v2("uDirection",0f,1f/bloomH);
            drawFullscreen();
        }
        glBindFramebuffer(GL_FRAMEBUFFER,ldrFbo);
        glViewport(0,0,targetW,targetH);
        composite.use();
        bindTex(0,sceneColor);bindTex(1,bloomTexA);bindTex(2,sceneDepth);
        composite.i("uScene",0);composite.i("uBloom",1);composite.i("uDepth",2);
        composite.v2("uTexel",1f/targetW,1f/targetH);
        composite.v2("uSunScreen",sunScreen[0],sunScreen[1]);
        composite.f("uBloomStrength",bloom);
        composite.f("uVignette",RenderOptions.VIGNETTE[preset]);
        composite.f("uGrain",RenderOptions.GRAIN[preset]);
        composite.f("uTime",frame[59]);
        composite.f("uAO",RenderOptions.AO_SHADOW[preset]);
        composite.f("uGodRay",RenderOptions.GODRAY[preset]);
        composite.f("uSat",RenderOptions.SAT[preset]);
        composite.f("uContrast",RenderOptions.CONTRAST[preset]);
        composite.f("uCool",RenderOptions.COOL[preset]);
        composite.f("uLevel",RenderOptions.LEVEL[preset]);
        composite.f("uWeather",frame[27]);
        drawFullscreen();
        glBindFramebuffer(GL_FRAMEBUFFER,0);
        glViewport(0,0,width,height);
        if(fsrFbo!=0&&easu!=null&&targetW<width*.85f){
            glBindFramebuffer(GL_FRAMEBUFFER,fsrFbo);
            glViewport(0,0,width,height);
            easu.use();
            bindTex(0,ldrTex); easu.i("uLdr",0);
            easu.v2("uInputResolution",targetW,targetH);
            easu.v2("uOutputResolution",width,height);
            drawFullscreen();
            glBindFramebuffer(GL_FRAMEBUFFER,0);
            glViewport(0,0,width,height);
            finalPass.use();
            bindTex(0,fsrTex); finalPass.i("uLdr",0);
            finalPass.v2("uResolution",width,height);
            finalPass.f("uSharpness",Math.max(.12f,RenderOptions.SHARPEN[preset]*1.5f));
            finalPass.f("uChroma",RenderOptions.CHROMA[preset]);
            drawFullscreen();
        }else{
            finalPass.use();
            bindTex(0,ldrTex); finalPass.i("uLdr",0);
            finalPass.v2("uResolution",width,height);
            finalPass.f("uSharpness",Math.max(.12f,RenderOptions.SHARPEN[preset]*1.5f));
            finalPass.f("uChroma",RenderOptions.CHROMA[preset]);
            drawFullscreen();
        }
        glEnable(GL_DEPTH_TEST);
    }

    private void bindTex(int unit,int texture){
        glActiveTexture(GL_TEXTURE0+unit);
        glBindTexture(GL_TEXTURE_2D,texture);
    }

    private void drawFullscreen(){ glDrawArrays(GL_TRIANGLES,0,3); }

    private void drawRain(){
        glDisable(GL_DEPTH_TEST);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA);
        rain.use();
        rain.f("uStorm",frame[27]);
        rain.f("uTime",frame[59]);
        rain.f("uAspect",width/(float)height);
        glDrawArrays(GL_TRIANGLES,0,3);
        glDisable(GL_BLEND);
        glEnable(GL_DEPTH_TEST);
    }

    private static void plane(float[] out,int index,float a,float b,float c,float d){
        float n=(float)Math.sqrt(a*a+b*b+c*c);
        if(n<1e-6f){out[index*4]=0f;out[index*4+1]=0f;out[index*4+2]=0f;out[index*4+3]=1f;return;}
        out[index*4]=a/n;out[index*4+1]=b/n;out[index*4+2]=c/n;out[index*4+3]=d/n;
    }
    private static void extractFrustum(float[] m,float[] planes){
        plane(planes,0,m[3]+m[0],m[7]+m[4],m[11]+m[8],m[15]+m[12]);   // left
        plane(planes,1,m[3]-m[0],m[7]-m[4],m[11]-m[8],m[15]-m[12]);   // right
        plane(planes,2,m[3]+m[1],m[7]+m[5],m[11]+m[9],m[15]+m[13]);   // bottom
        plane(planes,3,m[3]-m[1],m[7]-m[5],m[11]-m[9],m[15]-m[13]);   // top
        plane(planes,4,m[3]+m[2],m[7]+m[6],m[11]+m[10],m[15]+m[14]);  // near
        plane(planes,5,m[3]-m[2],m[7]-m[6],m[11]-m[10],m[15]-m[14]);  // far
    }
    private static boolean sphereVisible(float[] planes,float x,float y,float z,float radius){
        for(int i=0;i<6;i++){
            float d=planes[i*4]*x+planes[i*4+1]*y+planes[i*4+2]*z+planes[i*4+3];
            if(d<-radius)return false;
        }
        return true;
    }

    private boolean visible(float x,float y,float range) {
        float dx=x-ex,dy=y-ey;
        return dx*dx+dy*dy<range*range && dx*Math.cos(yaw)+dy*Math.sin(yaw)>-3;
    }

    private static float lerp(float a,float b,float t){return a+(b-a)*t;}

    private void drawEnemy(int o,boolean shadows) {
        float x=frame[o],y=frame[o+1],z=frame[o+2],a=deg(frame[o+3]);
        boolean dead=frame[o+5]>.5f, guard=frame[o+4]>.5f;
        float gait=(float)Math.sin(frame[o+6]), raise=Math.min(1f,frame[o+7]*.24f);
        int idx=(o-80)/8;
        float fall=1f;
        if(dead){
            if(idx>=0&&idx<deathAt.length){
                if(deathAt[idx]==0) deathAt[idx]=System.nanoTime();
                float t=Math.min(1f,(System.nanoTime()-deathAt[idx])/700_000_000f);
                fall=t*t*(3-2*t);
            }
        } else if(idx>=0&&idx<deathAt.length) deathAt[idx]=0;
        float bob=dead?0f:Math.abs(gait)*.023f;
        float bodyZ=dead?lerp(1.02f,.18f,fall):1.02f+bob;
        float headZ=dead?lerp(1.51f,.13f,fall):1.51f+bob;
        float legZ=dead?lerp(.40f,.16f,fall):.40f;
        float armZ=dead?lerp(1.19f,.14f,fall):1.19f+bob+.04f*raise;
        float bodyPitch=dead?88f*fall:0f;
        int uniform=guard?19:20;
        put(model,x,y,z+bodyZ,a,bodyPitch,dead?0:2.4f*gait,1,1,1);
        enemyPart(10,uniform,shadows);
        enemyPart(guard?27:28,-1,shadows);
        at(model,x,y,z+headZ,a,0,0,0,dead?82f*fall:0,0,1,1,1);
        enemyPart(guard?11:SALVAGE_HOOD,uniform,shadows);
        for(int sign=-1;sign<=1;sign+=2){
            at(model,x,y,z+legZ,a,0,sign*.13f,0,dead?85f*fall:sign*gait*20,0,1,1,1);
            enemyPart(13,uniform,shadows);
            at(model,x,y,z+armZ,a,.13f,sign*.23f,0,
                    dead?83f*fall:-18+raise*14+sign*gait*2,sign*19,1,1,1);
            enemyPart(12,uniform,shadows);
        }
        if(!shadows && !dead && (x-ex)*(x-ex)+(y-ey)*(y-ey)<950) {
            at(model,x,y,z+1.19f+bob+raise*.09f,a,-.05f,.15f,0,-15+raise*13,0,.78f,.78f,.78f);
            enemyPart(1,-1,false);
        }
    }

    private void enemyPart(int index,int material,boolean shadows){
        if(shadows) depthMesh(props[index]);
        else draw(props[index],model,false,material);
    }

    private void drawGates() {
        int eligible=(int)frame[31];
        for(int i=0;i<5;i++){
            int o=Core.gateOffset(i);
            if(!visible(frame[o],frame[o+1],84)) continue;
            for(int side=-1;side<=1;side+=2){
                put(model,frame[o],frame[o+1]+side*2.32f,frame[o+2]+2.83f,0,0,0,.61f,.61f,.13f);
                draw(props[0],model,false,(eligible&(1<<i))!=0?12:11);
            }
        }
    }

    private void drawDistrict(){
        int flags=(int)frame[Core.FIELD_FLAGS];
        int door=Core.FIELD_DOOR;
        if(visible(frame[door],frame[door+1],108)){
            shutterPose();
            draw(props[SHUTTER],model,true,-1);
        }
        for(int i=0;i<2;i++){
            int o=Core.FIELD_SITE_BASE+i*Core.FIELD_SITE_STRIDE;
            if(!visible(frame[o],frame[o+1],95)) continue;
            put(model,frame[o],frame[o+1],frame[o+2]+.91f,0,0,0,.19f,.21f,.10f);
            draw(props[0],model,false,(flags&(1<<i))!=0?12:11);
        }
    }

    private void shutterPose(){
        int o=Core.FIELD_DOOR;
        boolean open=((int)frame[Core.FIELD_FLAGS]&1)!=0;
        put(model,frame[o],frame[o+1],frame[o+2]+(open?1.26f:0f),deg(frame[o+3]),0,0,
                .22f,3.52f,open?.22f:2.74f);
    }

    /**
     * Idle breathing (camera + weapon) and a figure-8 move sway: the horizontal term runs at one
     * frequency and the vertical term at twice that, which traces a lemniscate. Aiming halves both.
     */
    private void stepSway(float dt,float speed,float aim){
        float amp=(1f-ADS_SCALE*aim)*settings.sway;
        swaySpeed+=(Math.min(1f,Math.max(0f,speed))-swaySpeed)*(1f-(float)Math.exp(-10f*dt));
        breathPhase+=dt*BREATH_HZ*2f*(float)Math.PI;
        swayPhase+=dt*SWAY_HZ*2f*(float)Math.PI*(.6f+.4f*swaySpeed);
        if(breathPhase>1000f) breathPhase-=1000f;
        if(swayPhase>1000f) swayPhase-=1000f;
        swayBreath=(float)Math.sin(breathPhase)*BREATH_AMPLITUDE*amp;
    }

    private void drawWeapon() {
        glClear(GL_DEPTH_BUFFER_BIT);
        world.f("uViewModel",1);
        float aim=frame[7], progress=frame[8], med=frame[9], run=frame[54];
        int parts=(int)frame[33],weapon=(int)frame[Core.WEAPON];
        float reload=(float)Math.sin(Math.PI*progress);
        float phase=frame[41], speed=frame[43];
        float amp=(1f-ADS_SCALE*aim)*settings.sway;
        float swayX=(float)Math.sin(swayPhase)*SWAY_X*swaySpeed*amp;
        float swayY=(float)Math.sin(swayPhase*2f)*SWAY_Y*swaySpeed*amp+swayBreath;
        float side=-.169f*(1-aim)+swayX;
        float up=-(.145f*(1-aim)+((parts&1)!=0?.098f:.073f)*aim)+swayY-reload*.06f-run*.086f;
        // Treating: holster the weapon out of view so it cannot overlap the medicine model.
        float treat=med>0f?Math.min(1f,Math.min(med*6f,(1f-med)*6f)):0f;
        up-=.34f*treat;
        side-=.12f*treat;
        float forward=.265f-run*.08f-frame[50]*.95f;
        float op=frame[Core.FIELD_PROGRESS];
        boolean operating=op>0f&&frame[Core.FIELD_OPERATING]>=0f;
        if(operating){
            float reach=(float)Math.sin(Math.PI*Math.min(1f,op));
            up-=.10f*reach;
            forward+=.05f*reach;
            side+=.03f*reach;
        }
        Matrix.setIdentityM(viewRot,0);
        Matrix.translateM(viewRot,0,ex,ey,ez);
        Matrix.rotateM(viewRot,0,deg(yaw),0,0,1);
        Matrix.rotateM(viewRot,0,-deg(pitch),0,1,0);
        Matrix.translateM(viewRot,0,forward,side,up);
        Matrix.rotateM(viewRot,0,14*reload+24*run-deg(frame[50])*1.55f+30f*treat,0,1,0);
        Matrix.rotateM(viewRot,0,9*reload,0,0,1);
        Matrix.rotateM(viewRot,0,-18*reload,1,0,0);
        if(weapon==1)Matrix.scaleM(viewRot,0,.77f,1,1);
        else if(weapon==2)Matrix.scaleM(viewRot,0,1.21f,.92f,1);
        draw(props[1],viewRot,false,-1);
        part(2,.17f,.031f,.025f,0,1,1,1);
        float travel=progress<.43f ? Math.min(1,progress*2.9f) : Math.max(0,1-(progress-.43f)*4);
        float magazine=weapon==1?1.14f:weapon==2?.76f:1f;
        part(3,.16f-travel*.04f,-travel*.052f,-.04f-travel*.23f,travel*25,1,1,magazine*((parts&8)!=0?1.34f:1f));
        if(weapon==1) part(0,.105f,0,.036f,0,.13f,.041f,.016f);
        if(weapon==2) part(0,.327f,0,.032f,0,.19f,.044f,.024f);
        if((parts&1)!=0) part(4,.11f,0,.038f,0,1,1,1);
        if((parts&2)!=0) part(5,.51f,0,.0265f,0,1,1,1);
        if((parts&4)!=0) part(6,.34f,0,-.0275f,0,1,1,1);
        part(7,.048f,-.024f,-.051f,0,1,1,1);
        part(7,.326f-.17f*reload,.041f,-.065f-reload*.067f,20*reload,1,1,1);
        // First-person arms framing the weapon (approximated with the arm/sleeve kits).
        float armReach=operating?(float)Math.sin(Math.PI*Math.min(1f,op)):0f;
        part(12,.20f-treat*.02f,-.085f+armReach*.03f+treat*.05f,-.095f-.04f*armReach+treat*.05f,0,.95f,.42f,.42f);
        part(12,.30f-treat*.02f,.075f-armReach*.03f-treat*.05f,-.055f-.02f*armReach+treat*.04f,0,.95f,.42f,.42f);
        if(treat>0f){
            // Medicine is held in the centre, raised while the treatment progresses.
            float lift=(float)Math.sin(Math.PI*Math.min(1f,med));
            part(8,.30f,-.01f,.01f+lift*.035f,med*40f,1.25f*treat,1.25f*treat,1.25f*treat);
        }
        if(frame[40]>.001f) part(9,.55f,0,.0265f,0,1.7f,1.3f,1.3f);
        world.f("uViewModel",0);
    }

    private void part(int index,float x,float y,float z,float angle,float sx,float sy,float sz) {
        System.arraycopy(viewRot,0,glam,0,16);
        Matrix.translateM(glam,0,x,y,z);
        Matrix.rotateM(glam,0,angle,0,1,0);
        Matrix.scaleM(glam,0,sx,sy,sz);
        draw(props[index],glam,false,index==7||index==12?19:-1);
    }

    private static float deg(float x) { return (float)(x*180/Math.PI); }

    private static void put(float[] m,float x,float y,float z,float yaw,float pitch,float roll,float sx,float sy,float sz) {
        Matrix.setIdentityM(m,0);
        Matrix.translateM(m,0,x,y,z);
        Matrix.rotateM(m,0,yaw,0,0,1);
        Matrix.rotateM(m,0,-pitch,0,1,0);
        Matrix.rotateM(m,0,roll,1,0,0);
        Matrix.scaleM(m,0,sx,sy,sz);
    }
    private static void at(float[] m,float x,float y,float z,float yaw,float dx,float dy,float dz,
                   float pitch,float roll,float sx,float sy,float sz) {
        float a=(float)Math.toRadians(yaw);
        put(m,x+dx*(float)Math.cos(a)-dy*(float)Math.sin(a),y+dy*(float)Math.cos(a)+dx*(float)Math.sin(a),
            z+dz,yaw,pitch,roll,sx,sy,sz);
    }

    private void draw(Mesh mesh,float[] transform,boolean projected,int override) {
        if(mesh==null) return;
        world.m("uModel",transform);
        for(int i=0;i<mesh.groups.size();i++){
            Part piece=mesh.groups.get(i);
            int mat=override>=0 && i==0 ? override : piece.material;
            bindMaterial(mat);
            world.f("uWorldUV",projected&&usesWorldUv(mat)?1:0);
            piece.draw();
        }
    }

    private static boolean usesWorldUv(int material) {
        return (material>=0&&material<=3) || material==5 || material==9 ||
                material==17 || material==21 || material==22 || (material>=25&&material<=30);
    }

    private void bindTerrainLayers(int map) {
        final int pavement=map==1 ? 25 : 0;
        for(int layer=0;layer<3;layer++){
            glActiveTexture(GL_TEXTURE4+layer);
            glBindTexture(GL_TEXTURE_2D,textures[pavement][layer]);
            glActiveTexture(GL_TEXTURE7+layer);
            glBindTexture(GL_TEXTURE_2D,textures[16][layer]);
        }
    }

    private void bindMaterial(int index) {
        if(index==lastMaterial) return;
        lastMaterial=index;
        for(int slot=0;slot<3;slot++){
            glActiveTexture(GL_TEXTURE0+slot);
            glBindTexture(GL_TEXTURE_2D,textures[index][slot]);
        }
        float[] t=index<TINT.length?TINT[index]:NEUTRAL;
        world.i("uMaterial",index);
        world.v("uTint",t[0],t[1],t[2]);
        world.f("uTexture",textures[index][0]==0?0:1);
        world.f("uEmission",index==11||index==12?1.85f:0);
        world.f("uRough",index==10?.25f:.51f);
        world.f("uMetal",index==10?.23f:.06f);
        world.f("uVegetation",index==18||index==24||index==37?1f:0f);
    }

    private void makeShadow(int size) {
        lastShadow=0;
        shadowSignature=0;
        shadowDirty=true;
        if(shadowTexture!=0){
            glDeleteTextures(1,new int[]{shadowTexture},0);
            shadowTexture=0;
        }
        if(shadowFbo!=0){ glDeleteFramebuffers(1,new int[]{shadowFbo},0); shadowFbo=0; }
        if(size==0)return;
        shadowSize=size;
        int[] handle=new int[1];
        glGenTextures(1,handle,0);
        shadowTexture=handle[0];
        glBindTexture(GL_TEXTURE_2D,shadowTexture);
        glTexImage2D(GL_TEXTURE_2D,0,GL_DEPTH_COMPONENT24,size,size,0,GL_DEPTH_COMPONENT,GL_UNSIGNED_INT,null);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
        glGenFramebuffers(1,handle,0);
        shadowFbo=handle[0];
        glBindFramebuffer(GL_FRAMEBUFFER,shadowFbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_TEXTURE_2D,shadowTexture,0);
        glDrawBuffers(1,new int[]{GL_NONE},0);
        glReadBuffer(GL_NONE);
        if(glCheckFramebufferStatus(GL_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE){
            glDeleteTextures(1,new int[]{shadowTexture},0);
            glDeleteFramebuffers(1,new int[]{shadowFbo},0);
            shadowTexture=0;shadowFbo=0;
        }
        glBindFramebuffer(GL_FRAMEBUFFER,0);
    }

    private static long quant(float value,float scale) {
        return Math.round(value*scale);
    }

    // Update a local sun volume independently of the presentation frame rate.
    // When the camera, nearby enemies and shutter state are unchanged the depth
    // map is still valid; freezing it removes a whole scene submission while the
    // player is holding an angle.
    private void renderShadow(long now,int preset) {
        if(shadowTexture==0||shadowFbo==0) return;
        long sig=1469598103934665603L;
        sig=sig*1099511628211L+quant(ex,40f);
        sig=sig*1099511628211L+quant(ey,40f);
        sig=sig*1099511628211L+quant(ez,40f);
        sig=sig*1099511628211L+quant(yaw,500f);
        sig=sig*1099511628211L+quant(pitch,500f);
        sig=sig*1099511628211L+(int)frame[Core.FIELD_FLAGS];
        int enemies=(int)frame[52];
        boolean falling=false;
        for(int i=0;i<enemies;i++){
            int o=80+i*8;
            sig=sig*1099511628211L+quant(frame[o],20f);
            sig=sig*1099511628211L+quant(frame[o+1],20f);
            sig=sig*1099511628211L+quant(frame[o+2],20f);
            sig=sig*1099511628211L+quant(frame[o+3],200f);
            sig=sig*1099511628211L+(frame[o+5]>.5f?1:0);
            if(frame[o+5]>.5f) falling=true;
        }
        if(falling) sig=sig*1099511628211L+(long)(frame[59]*2f);
        if(!shadowDirty&&sig==shadowSignature) return;
        if(now-lastShadow<(preset>=2?120_000_000L:150_000_000L)) return;
        lastShadow=now;
        shadowSignature=sig;
        shadowDirty=false;
        float cy=(float)Math.cos(yaw), sy=(float)Math.sin(yaw);
        float cp=(float)Math.cos(pitch), sp=(float)Math.sin(pitch);
        float fx=ex+8f*cy*cp, fy=ey+8f*sy*cp, fz=ez+8f*sp;
        float span=preset>=2?34f:29f, texel=2*span/shadowSize;
        fx=Math.round(fx/texel)*texel;
        fy=Math.round(fy/texel)*texel;
        Matrix.setLookAtM(lightView,0,fx-42.9f,fy-50.6f,fz+87.45f,fx,fy,fz,0,0,1);
        Matrix.orthoM(lightProjection,0,-span,span,-span,span,1,231);
        Matrix.multiplyMM(light,0,lightProjection,0,lightView,0);
        extractFrustum(light,lightFrustum);
        glBindFramebuffer(GL_FRAMEBUFFER,shadowFbo);
        glViewport(0,0,shadowSize,shadowSize);
        glClear(GL_DEPTH_BUFFER_BIT);
        depth.use();
        depth.m("uSun",light);
        depth.m("uModel",identity);
        for(TerrainMesh terrain:terrainChunks){
            if(sphereVisible(lightFrustum,terrain.cx,terrain.cy,terrain.cz,terrain.radius))
                depthMesh(terrain.mesh);
        }
        for(ChunkMesh chunk:chunks){
            if(!sphereVisible(lightFrustum,chunk.cx,chunk.cy,chunk.cz,chunk.radius))continue;
            for(Mesh batch:chunk.layers) for(Part part:batch.groups) {
                int mat=part.material;
                // Foliage uses alpha cards; the depth pass has no alpha test, so
                // drawing it would cast solid rectangular shadows and waste fill.
                if(mat==18||mat==24||mat==37||mat==39) continue;
                if((mat<10||mat>=16)&&mat!=23) part.draw();
            }
        }
        shutterPose();
        depthMesh(props[SHUTTER]);
        for(int i=0;i<(int)frame[52];i++){
            int o=80+i*8;
            float dx=frame[o]-ex,dy=frame[o+1]-ey;
            if(dx*dx+dy*dy<54f*54f) drawEnemy(o,true);
        }
        glBindFramebuffer(GL_FRAMEBUFFER,0);
        glViewport(0,0,width,height);
    }

    private void depthMesh(Mesh mesh) {
        if(mesh==null) return;
        depth.m("uModel",model);
        for(Part part:mesh.groups) part.draw();
    }

    private static final class PartData {
        final int material;
        final float[] vertices;
        final FloatBuffer upload;
        PartData(int material,float[] vertices){
            this.material=material;
            this.vertices=vertices;
            upload=ByteBuffer.allocateDirect(vertices.length*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
            upload.put(vertices).flip();
        }
    }
    private static final class AssetData {
        final PartData[][] models=new PartData[ASSET.length][];
        final Bitmap[][] bitmaps=new Bitmap[MATERIAL.length][3];
        final HashMap<String,String> shaders=new HashMap<>();
        Bitmap sky;
        Bitmap detail;
    }
    private static final class BakedChunk {
        final PartData[][] layers;
        final float cx,cy,cz,radius;
        BakedChunk(PartData[][] layers,float minX,float minY,float minZ,float maxX,float maxY,float maxZ){
            this.layers=layers;
            cx=(minX+maxX)*.5f; cy=(minY+maxY)*.5f; cz=(minZ+maxZ)*.5f;
            float dx=maxX-minX,dy=maxY-minY,dz=maxZ-minZ;
            radius=(float)Math.sqrt(dx*dx+dy*dy+dz*dz)*.5f+.01f;
        }
    }
    private static final class ChunkMesh {
        final Mesh[] layers=new Mesh[2];
        final float cx,cy,cz,radius;
        ChunkMesh(BakedChunk chunk){
            cx=chunk.cx;cy=chunk.cy;cz=chunk.cz;radius=chunk.radius;
            for(int layer=0;layer<2;layer++){
                layers[layer]=new Mesh();
                for(int i=0;i<MATERIAL.length;i++) if(chunk.layers[layer][i]!=null)
                    layers[layer].groups.add(new Part(chunk.layers[layer][i]));
            }
        }
        void release(){
            for(Mesh mesh:layers) if(mesh!=null) mesh.release();
        }
    }
    private static final class TerrainPart {
        final PartData data;
        final float cx,cy,cz,radius;
        TerrainPart(PartData data,float minX,float minY,float minZ,float maxX,float maxY,float maxZ){
            this.data=data;
            cx=(minX+maxX)*.5f;cy=(minY+maxY)*.5f;cz=(minZ+maxZ)*.5f;
            float dx=maxX-minX,dy=maxY-minY,dz=maxZ-minZ;
            radius=(float)Math.sqrt(dx*dx+dy*dy+dz*dz)*.5f+.01f;
        }
    }
    private static final class TerrainMesh {
        final Mesh mesh; final float cx,cy,cz,radius;
        TerrainMesh(TerrainPart part){
            cx=part.cx;cy=part.cy;cz=part.cz;radius=part.radius;
            mesh=new Mesh();
            mesh.groups.add(new Part(part.data));
        }
        void release(){mesh.release();}
    }
    private static final class BakedScene {
        final RaidDriver.Scene scene;
        final TerrainPart[] ground;
        final BakedChunk[] chunks;
        BakedScene(RaidDriver.Scene scene,TerrainPart[] ground,BakedChunk[] chunks){
            this.scene=scene;this.ground=ground;this.chunks=chunks;
        }
    }

    private static Bitmap placeholderBitmap(){
        Bitmap b=Bitmap.createBitmap(1,1,Bitmap.Config.ARGB_8888);
        b.setPixel(0,0,0xff3a6ea5);
        return b;
    }

    private AssetData prepareAssets() throws IOException {
        AssetData data=new AssetData();
        String[] shaders={"world.vert","world.frag","sky.vert","sky.frag","shadow.vert","shadow.frag",
                "rain.vert","rain.frag","post.vert","bright.frag","blur.frag","composite.frag","easu.frag","final.frag"};
        for(String name:shaders)
            data.shaders.put(name,new String(read("shaders/"+name),StandardCharsets.UTF_8));
        data.models[0]=readMesh("Cube");
        for(int i=1;i<ASSET.length;i++) data.models[i]=readMesh(ASSET[i]);
        String[] layers={"Base","Packed","Normal"};
        for(int i=0;i<MATERIAL.length;i++){
            if(i>=10&&i<=12) continue;
            for(int j=0;j<layers.length;j++){
                String texture="tex/"+MATERIAL[i]+"_"+layers[j]+".png";
                try(InputStream stream=context.getAssets().open(texture)){
                    BitmapFactory.Options options=null;
                    if((i==37||i==39)&&j==0){
                        options=new BitmapFactory.Options();
                        options.inPremultiplied=false;
                    }
                    Bitmap bitmap=BitmapFactory.decodeStream(stream,null,options);
                    if(bitmap==null) throw new IOException("Texture "+MATERIAL[i]+"/"+layers[j]);
                    data.bitmaps[i][j]=bitmap;
                }catch(IOException missing){
                    // A missing texture must never block boot: log it and use a flat
                    // placeholder so the rest of the renderer can still start.
                    Log.w("TideLedger","missing "+texture+", using placeholder");
                    data.bitmaps[i][j]=placeholderBitmap();
                }
            }
        }
        try(InputStream stream=context.getAssets().open("tex/RailSky.png")){
            data.sky=BitmapFactory.decodeStream(stream);
        }
        if(data.sky==null) throw new IOException("RailSky.png");
        try(InputStream stream=context.getAssets().open("tex/Detail_Normal.png")){
            data.detail=BitmapFactory.decodeStream(stream);
        }
        if(data.detail==null) throw new IOException("Detail_Normal.png");
        return data;
    }

    private void startGpu(AssetData ready){
        world=program(ready,"world.vert","world.frag");
        sky=program(ready,"sky.vert","sky.frag");
        depth=program(ready,"shadow.vert","shadow.frag");
        rain=program(ready,"rain.vert","rain.frag");
        try{
            bright=program(ready,"post.vert","bright.frag");
            blur=program(ready,"post.vert","blur.frag");
            composite=program(ready,"post.vert","composite.frag");
            easu=program(ready,"post.vert","easu.frag");
        finalPass=program(ready,"post.vert","final.frag");
            postReady=true;
        }catch(RuntimeException e){
            // Keep the game playable with the inline tone mapping path.
            Log.w(TAG,"Post-processing shaders unavailable",e);
            postReady=false;
            postUnavailable=true;
        }
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        glDisable(GL_CULL_FACE);
        for(int i=0;i<props.length;i++){
            props[i]=new Mesh();
            for(PartData part:ready.models[i]) props[i].groups.add(new Part(part));
        }
        String extensions=glGetString(GL_EXTENSIONS);
        anisotropy=extensions!=null&&extensions.contains("GL_EXT_texture_filter_anisotropic")?2f:0f;
        for(int i=0;i<MATERIAL.length;i++){
            if(i>=10&&i<=12) continue;
            glGenTextures(3,textures[i],0);
            for(int j=0;j<3;j++){
                glBindTexture(GL_TEXTURE_2D,textures[i][j]);
                GLUtils.texImage2D(GL_TEXTURE_2D,0,ready.bitmaps[i][j],0);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR_MIPMAP_LINEAR);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
                // Keep authored photo UV islands from sampling the opposite
                // edge of the image when the far mips become very small.
                int wrap=(i>=13&&i<=15)||i==23||i>=31?GL_CLAMP_TO_EDGE:GL_REPEAT;
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,wrap);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,wrap);
                if(anisotropy>0) glTexParameterf(GL_TEXTURE_2D,0x84FE,anisotropy);
                glGenerateMipmap(GL_TEXTURE_2D);
            }
        }
        int[] skyName=new int[1];
        glGenTextures(1,skyName,0);
        photoSky=skyName[0];
        glBindTexture(GL_TEXTURE_2D,photoSky);
        GLUtils.texImage2D(GL_TEXTURE_2D,0,ready.sky,0);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_REPEAT);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
        int[] detailName=new int[1];
        glGenTextures(1,detailName,0);
        glBindTexture(GL_TEXTURE_2D,detailName[0]);
        GLUtils.texImage2D(GL_TEXTURE_2D,0,ready.detail,0);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR_MIPMAP_LINEAR);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_REPEAT);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_REPEAT);
        glGenerateMipmap(GL_TEXTURE_2D);
        if(anisotropy>0) glTexParameterf(GL_TEXTURE_2D,0x84FE,anisotropy);
        glActiveTexture(GL_TEXTURE12);
        glBindTexture(GL_TEXTURE_2D,detailName[0]);
        sky.use();
        sky.i("uPhotoSky",0);
        world.use();
        world.i("uColor",0);world.i("uMask",1);world.i("uBump",2);world.i("uDepth",3);
        world.i("uAsphalt",4);world.i("uAsphaltMask",5);world.i("uAsphaltBump",6);
        world.i("uSoil",7);world.i("uSoilMask",8);world.i("uSoilBump",9);
        // Unit 10 is the reflection probe for wet ground.
        world.i("uPhotoSky",10);
        glActiveTexture(GL_TEXTURE10);
        glBindTexture(GL_TEXTURE_2D,photoSky);
        world.i("uDetailTex",12);
        Log.i(TAG,"GLES "+glGetString(GL_VERSION)+" renderer ready");
    }

    private byte[] read(String path) throws IOException {
        try(InputStream input=context.getAssets().open(path);ByteArrayOutputStream output=new ByteArrayOutputStream()){
            byte[] buffer=new byte[16*1024];
            for(int n;(n=input.read(buffer))!=-1;) output.write(buffer,0,n);
            return output.toByteArray();
        }
    }

    private Shader program(AssetData ready,String vertex,String fragment){
        return new Shader(new String[]{ready.shaders.get(vertex),ready.shaders.get(fragment)});
    }

    private PartData[] readMesh(String name) throws IOException {
        ByteBuffer in=ByteBuffer.wrap(read("meshes/"+name+".mesh")).order(ByteOrder.LITTLE_ENDIAN);
        int count=in.getInt();
        if(count<1||count>MATERIAL.length) throw new IOException("Mesh groups "+name);
        PartData[] model=new PartData[count];
        for(int i=0;i<count;i++){
            int material=in.getInt(),vertices=in.getInt();
            if(material<0||material>=MATERIAL.length||vertices<=0||vertices%3!=0||vertices>in.remaining()/32)
                throw new IOException("Mesh buffer "+name);
            float[] data=new float[vertices*8];
            for(int n=0;n<data.length;n++) data[n]=in.getFloat();
            model[i]=new PartData(material,data);
        }
        if(in.hasRemaining()) throw new IOException("Mesh trailing data "+name);
        return model;
    }

    private void prepareScene(RaidDriver.Scene scene,AssetData ready){
        requested=scene;
        loader.execute(()->{
            try {
                if(requested!=scene) return;
                BakedScene result=new BakedScene(scene,bakeTerrain(scene.terrain),bakeScene(scene,ready.models,new PartData(5,cubeVertices())));
                if(requested==scene) prepared=result;
            } catch (RuntimeException e) {
                loadingError=e.toString();
                logFailure("prepareScene",e);
            }
        });
    }

    private static final float CHUNK_SIZE=96f;
    private static int chunkCoord(float value){return (int)Math.floor(value/CHUNK_SIZE);}
    private static long chunkKey(int x,int y){return ((long)x<<32)^(y&0xffffffffL);}

    private static final class ChunkBuilder {
        final Floats[][] slots=new Floats[2][MATERIAL.length];
        float minX=Float.MAX_VALUE,minY=Float.MAX_VALUE,minZ=Float.MAX_VALUE;
        float maxX=-Float.MAX_VALUE,maxY=-Float.MAX_VALUE,maxZ=-Float.MAX_VALUE;
        Floats slot(int layer,int material){
            if(slots[layer][material]==null)slots[layer][material]=new Floats();
            return slots[layer][material];
        }
        void include(float x,float y,float z){
            if(x<minX)minX=x; if(y<minY)minY=y; if(z<minZ)minZ=z;
            if(x>maxX)maxX=x; if(y>maxY)maxY=y; if(z>maxZ)maxZ=z;
        }
    }

    private static final class TerrainBuilder {
        final Floats verts=new Floats();
        float minX=Float.MAX_VALUE,minY=Float.MAX_VALUE,minZ=Float.MAX_VALUE;
        float maxX=-Float.MAX_VALUE,maxY=-Float.MAX_VALUE,maxZ=-Float.MAX_VALUE;
        void add(float x,float y,float z,float[] src,int offset){
            verts.add(src[offset],src[offset+1],src[offset+2],src[offset+3],src[offset+4],src[offset+5],src[offset+6],src[offset+7]);
            if(x<minX)minX=x; if(y<minY)minY=y; if(z<minZ)minZ=z;
            if(x>maxX)maxX=x; if(y>maxY)maxY=y; if(z>maxZ)maxZ=z;
        }
    }

    private static TerrainPart[] bakeTerrain(float[] terrain){
        java.util.HashMap<Long,TerrainBuilder> builders=new java.util.HashMap<>();
        for(int i=0;i+23<terrain.length;i+=24){
            float cx=(terrain[i]+terrain[i+8]+terrain[i+16])/3f;
            float cy=(terrain[i+1]+terrain[i+9]+terrain[i+17])/3f;
            int gx=chunkCoord(cx),gy=chunkCoord(cy);
            TerrainBuilder builder=builders.computeIfAbsent(chunkKey(gx,gy),k->new TerrainBuilder());
            for(int k=0;k<24;k+=8)
                builder.add(terrain[i+k],terrain[i+k+1],terrain[i+k+2],terrain,i+k);
        }
        TerrainPart[] out=new TerrainPart[builders.size()];
        int index=0;
        for(TerrainBuilder b:builders.values())
            out[index++]=new TerrainPart(new PartData(16,b.verts.trim()),b.minX,b.minY,b.minZ,b.maxX,b.maxY,b.maxZ);
        return out;
    }

    private static BakedChunk[] bakeScene(RaidDriver.Scene scene,PartData[][] models,PartData simpleCube) {
        java.util.HashMap<Long,ChunkBuilder> builders=new java.util.HashMap<>();
        java.util.function.BiFunction<Float,Float,ChunkBuilder> at=(x,y)->{
            int gx=chunkCoord(x),gy=chunkCoord(y);
            long key=chunkKey(gx,gy);
            return builders.computeIfAbsent(key,k->new ChunkBuilder());
        };
        float[] transform=new float[16];
        float[] layout=scene.layout;
        for(int i=0;i+9<layout.length;i+=10){
            int material=(int)layout[i+8],mesh=(int)layout[i+9],layer=mesh==0?0:1;
            float sx=layout[i+3],sy=layout[i+4],sz=layout[i+5];
            if(mesh<0||mesh>=models.length||models[mesh]==null) continue; // defensive: skip unresolved mesh
            PartData[] sourceModel=(mesh==0&&Math.max(sx,Math.max(sy,sz))>2.5f)
                    ? new PartData[]{simpleCube} : models[mesh];
            put(transform,layout[i],layout[i+1],layout[i+2],deg(layout[i+6]),deg(layout[i+7]),0,sx,sy,sz);
            float ix=1f/(sx*sx),iy=1f/(sy*sy),iz=1f/(sz*sz);
            ChunkBuilder chunk=at.apply(layout[i],layout[i+1]);
            for(int section=0;section<sourceModel.length;section++){
                PartData source=sourceModel[section];
                int choice=section==0?material:source.material;
                Floats target=chunk.slot(layer,choice);
                float[] v=source.vertices;
                for(int q=0;q<v.length;q+=8){
                    float x=v[q],y=v[q+1],z=v[q+2],nx=v[q+3]*ix,ny=v[q+4]*iy,nz=v[q+5]*iz;
                    float wx=transform[0]*x+transform[4]*y+transform[8]*z+transform[12];
                    float wy=transform[1]*x+transform[5]*y+transform[9]*z+transform[13];
                    float wz=transform[2]*x+transform[6]*y+transform[10]*z+transform[14];
                    target.add(wx,wy,wz,
                        transform[0]*nx+transform[4]*ny+transform[8]*nz,
                        transform[1]*nx+transform[5]*ny+transform[9]*nz,
                        transform[2]*nx+transform[6]*ny+transform[10]*nz,v[q+6],v[q+7]);
                    chunk.include(wx,wy,wz);
                }
            }
        }
        // Surface strips: split per triangle so a long dressing strip does not
        // keep a whole chunk alive when only one end is visible.
        float[] dressing=scene.dressing;
        for(int offset=0;offset<dressing.length;){
            int material=(int)dressing[offset++], length=(int)dressing[offset++];
            if(material<0||material>=MATERIAL.length||length<=0||length%24!=0||length>dressing.length-offset)
                throw new IllegalArgumentException("Invalid dressing batch");
            int end=offset+length;
            while(offset<end){
                float cx=(dressing[offset]+dressing[offset+8]+dressing[offset+16])/3f;
                float cy=(dressing[offset+1]+dressing[offset+9]+dressing[offset+17])/3f;
                ChunkBuilder chunk=at.apply(cx,cy);
                Floats target=chunk.slot(0,material);
                for(int k=0;k<24;k+=8){
                    target.add(dressing[offset+k],dressing[offset+k+1],dressing[offset+k+2],
                        dressing[offset+k+3],dressing[offset+k+4],dressing[offset+k+5],
                        dressing[offset+k+6],dressing[offset+k+7]);
                    chunk.include(dressing[offset+k],dressing[offset+k+1],dressing[offset+k+2]);
                }
                offset+=24;
            }
        }
        if(scene.map==1){
            for(PartData source:models[23]){
                int material=source.material;
                float[] v=source.vertices;
                for(int q=0;q<v.length;q+=24){
                    if(Math.max(v[q],Math.max(v[q+8],v[q+16]))>=87f) continue;
                    float cx=(v[q]+v[q+8]+v[q+16])/3f,cy=(v[q+1]+v[q+9]+v[q+17])/3f;
                    ChunkBuilder chunk=at.apply(cx,cy);
                    Floats target=chunk.slot(1,material);
                    for(int k=0;k<24;k+=8){
                        target.add(v[q+k],v[q+k+1],v[q+k+2],v[q+k+3],v[q+k+4],v[q+k+5],v[q+k+6],v[q+k+7]);
                        chunk.include(v[q+k],v[q+k+1],v[q+k+2]);
                    }
                }
            }
        }
        BakedChunk[] out=new BakedChunk[builders.size()];
        int index=0;
        for(ChunkBuilder builder:builders.values()){
            PartData[][] baked=new PartData[2][MATERIAL.length];
            for(int layer=0;layer<2;layer++) for(int i=0;i<MATERIAL.length;i++)
                if(builder.slots[layer][i]!=null&&builder.slots[layer][i].count>0)
                    baked[layer][i]=new PartData(i,builder.slots[layer][i].trim());
            out[index++]=new BakedChunk(baked,builder.minX,builder.minY,builder.minZ,builder.maxX,builder.maxY,builder.maxZ);
        }
        return out;
    }

    private void releaseChunks(){
        for(ChunkMesh chunk:chunks) if(chunk!=null) chunk.release();
        chunks=new ChunkMesh[0];
    }

    private void releaseTerrain(){
        for(TerrainMesh terrain:terrainChunks) if(terrain!=null) terrain.release();
        terrainChunks=new TerrainMesh[0];
    }

    private void uploadScene(BakedScene ready){
        releaseChunks();
        releaseTerrain();
        terrainChunks=new TerrainMesh[ready.ground.length];
        for(int i=0;i<ready.ground.length;i++) terrainChunks[i]=new TerrainMesh(ready.ground[i]);
        chunks=new ChunkMesh[ready.chunks.length];
        for(int i=0;i<ready.chunks.length;i++) chunks[i]=new ChunkMesh(ready.chunks[i]);
        loaded=ready.scene;
        sceneSerial++;
        lastShadow=0;
        shadowDirty=true;
    }

    private static float[] cubeVertices() {
        float[][] n={{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
        Floats mesh=new Floats();
        int[] tris={0,1,2,0,2,3};
        for(float[] face:n) for(int k:tris){
            float u=(k==1||k==2)?1:0, v=k>=2?1:0;
            float a=u-.5f,b=v-.5f;
            float x=face[0]!=0?face[0]*.5f:a;
            float y=face[1]!=0?face[1]*.5f:(face[0]!=0?a:b);
            float z=face[2]!=0?face[2]*.5f:b;
            mesh.add(x,y,z,face[0],face[1],face[2],u,v);
        }
        return mesh.trim();
    }

    private static final class Mesh {
        final ArrayList<Part> groups=new ArrayList<>();
        void release(){for(Part p:groups)glDeleteBuffers(1,new int[]{p.buffer},0);}
    }
    private static final class Floats {
        float[] values=new float[4096]; int count;
        void add(float x,float y,float z,float nx,float ny,float nz,float u,float v){
            if(count+8>values.length) values=Arrays.copyOf(values,values.length*2);
            values[count++]=x; values[count++]=y; values[count++]=z;
            values[count++]=nx; values[count++]=ny; values[count++]=nz;
            values[count++]=u; values[count++]=v;
        }
        float[] trim(){ return Arrays.copyOf(values,count); }
    }
    private static final class Part {
        final int material, count, buffer;
        private final int[] vao=new int[1];
        Part(PartData data){
            material=data.material; count=data.vertices.length/8;
            int[] id=new int[1]; glGenBuffers(1,id,0); buffer=id[0];
            glBindBuffer(GL_ARRAY_BUFFER,buffer);
            glBufferData(GL_ARRAY_BUFFER,data.vertices.length*4,data.upload,GL_STATIC_DRAW);
            // VAO keeps the attribute layout on the GPU; draw() then submits one bind
            // instead of four redundant state calls per part, per frame.
            glGenVertexArrays(1,vao,0);
            glBindVertexArray(vao[0]);
            glBindBuffer(GL_ARRAY_BUFFER,buffer);
            glEnableVertexAttribArray(0); glVertexAttribPointer(0,3,GL_FLOAT,false,32,0);
            glEnableVertexAttribArray(1); glVertexAttribPointer(1,3,GL_FLOAT,false,32,12);
            glEnableVertexAttribArray(2); glVertexAttribPointer(2,2,GL_FLOAT,false,32,24);
            glBindVertexArray(0);
            glBindBuffer(GL_ARRAY_BUFFER,0);
        }
        void draw(){
            glBindVertexArray(vao[0]);
            glDrawArrays(GL_TRIANGLES,0,count);
        }
    }
    private final class Shader {
        final int id;
        final HashMap<String,Integer> uniforms=new HashMap<>();
        Shader(String[] sources) {
            int vertex=compile(GL_VERTEX_SHADER,sources[0]);
            int fragment=compile(GL_FRAGMENT_SHADER,sources[1]);
            id=glCreateProgram(); glAttachShader(id,vertex); glAttachShader(id,fragment);
            glLinkProgram(id);
            int[] status=new int[1]; glGetProgramiv(id,GL_LINK_STATUS,status,0);
            if(status[0]==0) throw new IllegalStateException(glGetProgramInfoLog(id));
            glDeleteShader(vertex); glDeleteShader(fragment);
        }
        int compile(int type,String code){
            int shader=glCreateShader(type); glShaderSource(shader,code); glCompileShader(shader);
            int[] status=new int[1]; glGetShaderiv(shader,GL_COMPILE_STATUS,status,0);
            if(status[0]==0) throw new IllegalStateException(glGetShaderInfoLog(shader));
            return shader;
        }
        int uniform(String name){
            Integer index=uniforms.get(name);
            if(index==null){ index=glGetUniformLocation(id,name); uniforms.put(name,index); }
            return index;
        }
        void use(){glUseProgram(id);}
        void f(String n,float f){glUniform1f(uniform(n),f);}
        void i(String n,int i){glUniform1i(uniform(n),i);}
        void v(String n,float x,float y,float z){glUniform3f(uniform(n),x,y,z);}
        void v2(String n,float x,float y){glUniform2f(uniform(n),x,y);}
        void m(String n,float[] m){glUniformMatrix4fv(uniform(n),1,false,m,0);}
    }
}
