package com.tideledger.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.Locale;

final class RaidHud extends View {
    // Legacy aliases now point at the design tokens so untouched pages inherit the new palette.
    private static final int INK=UiTokens.SURFACE, PANE=UiTokens.RAISED, CELL=UiTokens.SUNKEN, LINE=UiTokens.BORDER,
            WHITE=UiTokens.TEXT, DIM=UiTokens.TEXT_DIM, TEAL=UiTokens.ACCENT, GOLD=UiTokens.GOLD, RED=UiTokens.DANGER;
    private static final int[] BINDINGS={0,Core.FIRE_DOWN,Core.AIM,Core.LOAD,Core.SEARCH,Core.MED,
            Core.CROUCH,Core.SPRINT,Core.BAG};
    private static final Typeface TECH=Typeface.create("sans-serif-condensed",Typeface.BOLD);
    private static final Typeface TEXT=Typeface.create("sans-serif",Typeface.NORMAL);
    // Preallocated drawing constants: onDraw runs at display rate, so nothing on the
    // hot path may allocate per frame (see review M4).
    private static final int[] FADE_COLORS={0xed0b171d,0x9a101d23,0x0b142129};
    private static final float[] FADE_POSITIONS={0,.57f,1};
    private static final int[] TITLE_COLORS={0x40304f4e,0x00070f13};
    private static final int[] EDITOR_COLORS={0x31142329,0xbd091418};
    private static final int[] VIGNETTE_COLORS={0x00000000,0x00000000,0x3604090c};
    private static final float[] VIGNETTE_POSITIONS={0f,.62f,1f};
    private static final float[] BLACK_POSITIONS={.45f,1f};
    private static final int[] CROSS_OFFSETS={-1,1};
    private static final int[] MAP1_BANDS={45,77,114,148};
    private static final String[] DIFFICULTY_TABS={"低","标准","严酷"};
    private static final String[] AMMO_TABS={"全被甲弹","穿甲弹","空尖弹"};
    private static final String[] WEAPON_ROW_LABELS={"射速","伤害","后坐","散布","换弹","弹匣","耐久"};
    private static final String[] BEARING_TEXT=new String[360];
    static {
        for(int i=0;i<BEARING_TEXT.length;i++) BEARING_TEXT[i]=String.format(Locale.ROOT,"%03d°",i);
    }
    private static int clockCacheSecond=Integer.MIN_VALUE;
    private static String clockCacheText="";

    private final TideRenderer renderer;
    private final ControlLayout layout=new ControlLayout();
    private final ControlPreferences prefs;
    interface GraphicsListener {
        void changed(int fps,int quality);
        void settingsChanged();
        void screenshot();
    }
    private final GraphicsListener graphicsListener;
    private final Settings settings;
    private final Context context;
    private final Bitmap[] icons=new Bitmap[40];
    private int frameLimit, quality;
    private String statsText="";
    private long statsTextAt;
    private final float[] gyroDelta=new float[2];
    private float gyroYaw,gyroPitch,previewYaw,previewPitch;
    private volatile int optionsPage;
    private boolean gyroPresent;
    private int selectedControl=ControlLayout.FIRE, editingControl=-1;
    private float controlDx,controlDy;
    private Zone pressed;
    private boolean editMoved;
    private final float[][] viewRing={new float[Core.SIZE],new float[Core.SIZE],new float[Core.SIZE]};
    private int viewRingAt;
    private volatile State view=new State(viewRing[0],"");
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ArrayList<Zone> zones=new ArrayList<>();
    private final ArrayList<Zone> zonePool=new ArrayList<>();
    private final ArrayList<Grid> grids=new ArrayList<>();
    private final RectF scratchRect=new RectF();
    private LinearGradient fadeGradient; private int fadeGradientW=-1;
    private RadialGradient titleGradient; private int titleGradientW=-1,titleGradientH=-1;
    private RadialGradient editorGradient; private int editorGradientW=-1,editorGradientH=-1;
    private RadialGradient blackGradient; private int blackGradientW=-1,blackGradientH=-1,blackGradientAlpha=-1;
    private int massCacheKey=Integer.MIN_VALUE; private String massText="",massLabelText="";
    private int roundsShown=Integer.MIN_VALUE; private String roundsText="";
    private int holdCacheKey=Integer.MIN_VALUE; private String holdText="";
    private int exposureCacheKey=Integer.MIN_VALUE; private String exposureText="";
    private final String[] itemMassText=new String[Core.ITEM_MASS.length];
    private final String[] weaponRowValues=new String[7]; private int weaponRowsWeapon=-1,weaponConditionShown=Integer.MIN_VALUE;
    private final int[] cycleIds=new int[Core.GEAR_MAX];
    private final float[] mapGateX=new float[5],mapGateY=new float[5],mapSiteX=new float[2],mapSiteY=new float[2];
    private int deathKillerShown=Integer.MIN_VALUE,deathPartShown,deathDistShown,deathDamageShown,deathTakenShown;
    private String deathText="";
    private Canvas canvas;
    private RadialGradient vignette;
    private int vignetteW,vignetteH;
    private float units=1,W=1280,H=720;
    private int move=-1,look=-1,trigger=-1,pointer=-1;
    private float originX,originY,lastLookX,lastLookY,lastFireX,lastFireY;
    private float joyX,joyY,lookX,lookY,pressX,pressY;
    private int selectedId, selectedGrid=-1, slotPage;
    private float gripX,gripY, dragX,dragY;
    private int grabbedId,lastTappedId;
    private long lastTap;
    private boolean rotated,dragging;
    private boolean abortArmed,resetArmed;
    private int lastHitSerial,damageCursor;
    private final float[] damageAge=new float[6],damageValue=new float[6],
            damageX=new float[6],damageY=new float[6];
    private final boolean[] damageKill=new boolean[6];
    private long lastFrameNanos;
    private boolean helpOpen,entered;
    private int lobbyTab,lastHurtSerial,preset,marketTab;
    private int containerFocus=-1,stashTab=0,stashPage=0;
    private float whX,whY,whCell;
    private int whRows;
    private int stashGrabId,stashGripX,stashGripY;
    private boolean stashDragging,stashRot;
    private float stashDownX,stashDownY,stashX,stashY;
    private boolean sprintActive=false;
    private boolean stashValueSort=true;
    private boolean firing;
    private RaidSound sound;
    private int pressedCmd=-1,pressedA,pressedB;
    private long pressedAt,tabAnimAt,optionsAnimAt,noticeAt;
    private String lastNotice="";
    private int lastDrawOption=-9;
    private static final String VERSION="0.42.0-dev.6";
    private static final String[] PRESET_NAMES={"默认","左撇子","大按键"};
    private String inventoryHint="";
    private static final int ROTATE=50,QUICK=51,PAGE=52,OPTIONS=53,EDIT=54,DONE=55,
            RESET=56,SELECT_CONTROL=57,SIZE=58,ALPHA=59,GYRO=60,TOUCH=61,GYRO_GAIN=62,NEXT=63,
            INVERT_GYRO=64,GRAPHICS_TAB=65,FPS=66,QUALITY=67,
            VOL_MASTER=70,VOL_MUSIC=71,VOL_AMBIENT=72,VOL_SFX=73,FOV=74,EXPOSURE=75,HUD_SCALE=76,
            ABORT=68,RESET_SAVE=69,CROSS_STYLE=77,CROSS_COLOR=78,HELP=79,LOBBY_TAB=80,
            PRESET=82,FIRE_MODE=83,MARKET_TAB=84,SPLIT=85,DEADZONE=86,CURVE=87,FIRE_DRAG=88,GYRO_DZ=89,BIND=90,
            INVERT_LOOK=91,SHAKE=92,DAMAGE_NUM=93,HIT_TINT=94,ADVANCED=95,INTERFACE=96,
            CONTAINER=99,STASH_TAB=97,STASH_SORT=98,AUTO_SPRINT=100,SPRINT_THR=101,STASH_PAGE=102,STASH_ROT=103,SWAY=104,
            SCREENSHOT=105,STATS=106,AUTO_RES=107;

    RaidHud(Context ctx,TideRenderer renderer,GraphicsListener listener,Settings settings) {
        super(ctx);
        context=ctx;
        this.renderer=renderer;
        this.graphicsListener=listener;
        this.settings=settings;
        prefs=new ControlPreferences(ctx);
        prefs.load(layout);
        frameLimit=prefs.fps();quality=prefs.quality();
        setFocusable(true);
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    void publish(float[] f,String note) {
        // Rotating ring + arraycopy: no 32KB allocation per publish any more.
        float[] dst=viewRing[viewRingAt];
        viewRingAt=(viewRingAt+1)%viewRing.length;
        System.arraycopy(f,0,dst,0,Math.min(f.length,dst.length));
        view=new State(dst,note);
        postInvalidateOnAnimation();
    }
    boolean isInventory(){ return view.f[1]>0; }
    boolean isRaid(){ return view.f[0]==1; }
    int frameLimit(){ return frameLimit; }
    int quality(){ return quality; }
    /** Applied by the frame governor when the current preset cannot hold the budget. */
    void autoQuality(int preset){
        quality=RenderOptions.validQuality(preset);
        prefs.saveGraphics(frameLimit,quality);
        invalidate();
    }
    void action(int what){ action(what,0,0,0); }
    void action(int what,int a,int b,int c) {
        renderer.command(what,a,b,c);
    }
    boolean blocksSimulation(){ return optionsPage!=0; }
    void setGyroscopeAvailable(boolean available){gyroPresent=available;}
    void setSound(RaidSound s){sound=s;}
    /**
     * One-time preset bump when the look changes substantially: players who left the
     * game on the battery-saving preset would otherwise never see the new pipeline.
     */
    boolean applyVisualUpgrade(int minPreset,int revision){
        if(prefs.visualRevision()>=revision) return false;
        prefs.saveVisualRevision(revision);
        if(quality<minPreset){
            quality=minPreset;
            prefs.saveGraphics(frameLimit,quality);
        }
        return true;
    }
    private void ui(int kind){if(sound!=null) sound.ui(kind,.9f);}
    synchronized void resetGyroscopeDelta(){gyroYaw=gyroPitch=previewYaw=previewPitch=0;}
    synchronized void gyroscope(float wx,float wy,int rotation,float dt){
        if(optionsPage==1){
            ControlLayout.gyroDelta(wx,wy,rotation,dt,layout.gyroGain,layout.invertGyroX,layout.invertGyroY,gyroDelta);
            previewYaw=ControlLayout.clamp(previewYaw*.987f+gyroDelta[0]*2.3f,-1,1);
            previewPitch=ControlLayout.clamp(previewPitch*.987f+gyroDelta[1]*2.3f,-1,1);
            postInvalidateOnAnimation();
            return;
        }
        float[] f=view.f;
        if(optionsPage!=0 || f[0]!=1 || f[1]!=0 || layout.gyroMode==ControlLayout.GYRO_OFF ||
                (layout.gyroMode==ControlLayout.GYRO_AIM && f[7]<.37f)) {
            resetGyroscopeDelta();
            return;
        }
        ControlLayout.gyroDelta(wx,wy,rotation,dt,layout.gyroGain,layout.invertGyroX,layout.invertGyroY,gyroDelta);
        gyroYaw+=gyroDelta[0];
        gyroPitch+=gyroDelta[1];
    }
    synchronized void consume(float[] dest) {
        boolean interrupted=optionsPage!=0 || view.f[0]!=1 || view.f[1]!=0;
        dest[0]=interrupted?0:-joyY;
        dest[1]=interrupted?0:joyX;
        dest[2]=interrupted?0:lookX+gyroYaw;
        dest[3]=interrupted?0:lookY+gyroPitch;
        lookX=lookY=gyroYaw=gyroPitch=0;
    }
    synchronized void clearInput() {
        move=look=trigger=pointer=editingControl=-1;
        pressed=null;
        grabbedId=lastTappedId=0;dragging=false;
        firing=false;
        joyX=joyY=lookX=lookY=0;
        resetGyroscopeDelta();
        action(Core.CANCEL);
    }
    synchronized boolean closeHelp() {
        if(!helpOpen) return false;
        helpOpen=false;
        invalidate();
        return true;
    }
    synchronized boolean closeOptions() {
        if(optionsPage==0) return false;
        if(optionsPage==5) setOptions(1);
        else if(optionsPage==6) setOptions(3);
        else if(optionsPage==2) setOptions(1);
        else setOptions(0);
        return true;
    }
    private void setOptions(int page) {
        ui(page==0?3:1);
        clearInput();
        abortArmed=resetArmed=false;
        optionsPage=page;
        prefs.save(layout);
        invalidate();
    }
    private static final class State {
        final float[] f; final String notice;
        State(float[] f,String notice){this.f=f;this.notice=notice;}
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        this.canvas=canvas;
        units=Math.min(getHeight()/720f,getWidth()/1220f)*settings.hudScale;
        // The inventory and options panels are laid out in a 1200 x 690 safe area; never
        // let the virtual screen fall below it, otherwise fixed-size panels are clipped.
        units=Math.min(units,Math.min(getWidth()/1200f,getHeight()/690f));
        if(units<=0) return;
        W=getWidth()/units; H=getHeight()/units;
        canvas.save();
        canvas.scale(units,units);
        // Recycle last frame's zones into the pool instead of dropping them for the GC;
        // the zone a finger is still holding (pressed) keeps its identity and is exempt.
        for(int i=0;i<zones.size();i++){
            Zone z=zones.get(i);
            if(z!=pressed) zonePool.add(z);
        }
        zones.clear(); grids.clear();
        State s=view;
        long now=System.nanoTime();
        if(!s.notice.equals(lastNotice)){lastNotice=s.notice;noticeAt=now;}
        if(!entered) title();
        else if(helpOpen) help();
        else if(optionsPage==1 || optionsPage==3 || optionsPage==4) options();
        else if(optionsPage==2) editor();
        else if(optionsPage==5) moreOptions();
        else if(optionsPage==6) interfaceOptions();
        else if(s.f[1]>0) inventory(s.f);
        else if(s.f[0]==0){
            canvas.save();
            float tt=(now-tabAnimAt)/150e6f;
            tt=tt<0?0:tt>1?1:tt;
            canvas.translate(26f*(1f-tt),0);
            lobby(s.f);
            canvas.restore();
        }
        else if(s.f[0]==1) play(s.f);
        else result(s.f);
        if(optionsPage==0&&!s.notice.isEmpty()){
            float y=s.f[0]==1&&s.f[1]==0?99:10;
            float w=Math.min(W-70,522);
            float a=Math.min(1f,(now-noticeAt)/120e6f);
            panel((W-w)/2,y,w,36,alpha(INK,a));
            centered(W/2,y+18,s.notice,15,alpha(GOLD,a));
        }
        if(settings.showStats) statsOverlay();
        canvas.restore();
        this.canvas=null;
    }

    private void statsOverlay(){
        long now=System.nanoTime();
        if(statsText.isEmpty()||now-statsTextAt>250_000_000L){
            statsTextAt=now;
            statsText=String.format(Locale.ROOT,"%d FPS · %.1f ms · 1%%low %d · %s · %s · 后处理 %s",
                    renderer.measuredFps(),renderer.measuredFrameMs(),renderer.onePercentLowFps(),
                    renderer.resolution(),RenderOptions.QUALITY[Math.max(0,Math.min(3,quality))],
                    renderer.postActive()?"开":"关")+" · 区块 "+renderer.visibleChunks()+"/"+renderer.totalChunks();
        }
        float w=Math.min(W-20,statsText.length()*7.4f+26);
        panel(10,10,w,32,0xc0081114);
        label(22,31,statsText,13,TEAL);
    }

    /** Registers a hit zone, reusing a pooled Zone/RectF pair whenever one is free. */
    private void addZone(float l,float t,float r,float b,int cmd,int a,int bb,boolean round){
        Zone z=zonePool.isEmpty()?new Zone():zonePool.remove(zonePool.size()-1);
        z.set(l,t,r,b,cmd,a,bb,round);
        zones.add(z);
    }
    /** Shared destination rect for drawBitmap calls, which consume it synchronously. */
    private RectF rect(float l,float t,float r,float b){
        scratchRect.set(l,t,r,b);
        return scratchRect;
    }
    private void panel(float x,float y,float w,float h,int color) {
        paint.setStyle(Paint.Style.FILL); paint.setColor(color);
        canvas.drawRoundRect(x,y,x+w,y+h,UiTokens.R_M,UiTokens.R_M,paint);
    }

    // ---- component library -------------------------------------------------
    /** Card: surface + hairline border. */
    private void uiCard(float x,float y,float w,float h){
        panel(x,y,w,h,UiTokens.SURFACE);
        stroke(x+.5f,y+.5f,w-1,h-1,UiTokens.BORDER,1f);
    }
    private void stroke(float x,float y,float w,float h,int color,float width){
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(width);paint.setColor(color);
        canvas.drawRoundRect(x,y,x+w,y+h,UiTokens.R_M,UiTokens.R_M,paint);
        paint.setStyle(Paint.Style.FILL);
    }
    /** Section header with an accent bar and optional subtitle. */
    private void uiSection(float x,float y,float w,String title,String sub){
        band(x,y+4,3,20,UiTokens.ACCENT);
        label(x+12,y+22,title,UiTokens.T_L,UiTokens.TEXT);
        if(sub!=null) label(x+w,22+y,sub,UiTokens.T_XS,UiTokens.TEXT_MUTE);
    }
    /** Button with kind, selection and disabled state; registers its hit zone. */
    private void uiButton(float x,float y,float w,float h,String text,int cmd,int a,int b,int kind,boolean selected,boolean disabled){
        int fill,edge,ink;
        switch(kind){
            case UiTokens.BTN_PRIMARY: fill=disabled?UiTokens.RAISED:UiTokens.GOLD; edge=fill; ink=disabled?UiTokens.TEXT_MUTE:0xff1b1608; break;
            case UiTokens.BTN_ACCENT: fill=selected?UiTokens.ACCENT_DIM:UiTokens.RAISED; edge=selected?UiTokens.ACCENT:UiTokens.BORDER; ink=selected?UiTokens.TEXT:UiTokens.TEXT_DIM; break;
            case UiTokens.BTN_DANGER: fill=UiTokens.RAISED; edge=UiTokens.DANGER; ink=UiTokens.DANGER; break;
            default: fill=UiTokens.RAISED; edge=selected?UiTokens.ACCENT:UiTokens.BORDER; ink=selected?UiTokens.TEXT:UiTokens.TEXT_DIM; break;
        }
        panel(x,y,w,h,fill);
        stroke(x+.5f,y+.5f,w-1,h-1,edge,selected?1.6f:1f);
        if(cmd==pressedCmd&&a==pressedA&&b==pressedB&&System.nanoTime()-pressedAt<160_000_000L){
            paint.setColor(0x33ffffff);
            canvas.drawRoundRect(x,y,x+w,y+h,UiTokens.R_M,UiTokens.R_M,paint);
        }
        centered(x+w*.5f,y+h*.5f,text,Math.min(UiTokens.T_M,Math.max(UiTokens.T_XS,h*.34f)),ink);
        if(!disabled) addZone(x,y,x+w,y+h,cmd,a,b,false);
    }
    /** Segmented tabs of equal width. */
    private void uiTabs(float x,float y,float w,float h,String[] labels,int selected,int cmd){
        float tw=w/labels.length;
        for(int i=0;i<labels.length;i++){
            boolean on=i==selected;
            panel(x+i*tw,y,tw-4,h,on?UiTokens.ACCENT_DIM:UiTokens.RAISED);
            stroke(x+i*tw+.5f,y+.5f,tw-5,h-1,on?UiTokens.ACCENT:UiTokens.BORDER,on?1.6f:1f);
            centered(x+i*tw+(tw-4)*.5f,y+h*.5f,labels[i],UiTokens.T_S,on?UiTokens.TEXT:UiTokens.TEXT_DIM);
            addZone(x+i*tw,y,x+(i+1)*tw,y+h,cmd,i,0,false);
        }
    }
    /** Label/value row with a divider. */
    private void uiRow(float x,float y,float w,String name,String value,int valueColor){
        label(x,y+UiTokens.ROW_H*.5f+5,name,UiTokens.T_S,UiTokens.TEXT_DIM);
        label(x+w,y+UiTokens.ROW_H*.5f+5,value,UiTokens.T_M,valueColor);
        line(x,y+UiTokens.ROW_H,x+w,y+UiTokens.ROW_H,UiTokens.BORDER,1f);
    }
    /** Big number with a caption. */
    private void uiStat(float x,float y,String caption,String value,int valueColor){
        label(x,y,caption,UiTokens.T_XS,UiTokens.TEXT_MUTE);
        label(x,y+30,value,UiTokens.T_XL,valueColor);
    }
    private void uiChip(float x,float y,String text,int color){
        float w=text.length()*UiTokens.T_XS*.95f+16;
        panel(x,y,w,22,UiTokens.RAISED);
        stroke(x+.5f,y+.5f,w-1,21,color,1f);
        centered(x+w*.5f,y+11,text,UiTokens.T_XS,color);
    }
    private void uiEmpty(float x,float y,float w,String text){
        centered(x+w*.5f,y,text,UiTokens.T_S,UiTokens.TEXT_MUTE);
    }
    /** Equipment slot card used by the paper-doll layouts. */
    private void uiSlot(float[] f,float x,float y,float w,float h,int slot,String title){
        panel(x,y,w,h,UiTokens.RAISED);
        stroke(x+.5f,y+.5f,w-1,h-1,UiTokens.BORDER,1f);
        label(x+10,y+20,title,UiTokens.T_XS,UiTokens.TEXT_MUTE);
        int id=equippedId(f,slot), count=(int)f[Core.GEAR_COUNT];
        String name="未装备"; float wear=1f;
        for(int i=0;i<count;i++) if(gearId(f,i)==id){
            name=Core.GEAR_NAMES[Math.max(0,Math.min(Core.GEAR_NAMES.length-1,gearKind(f,i)))];
            wear=slot==1?f[Core.ARMOR_WEAR]:gearWear(f,i);
            break;
        }
        int glyphs=Math.max(3,(int)((w-20)/UiTokens.T_M));
        if(name.length()>glyphs) name=name.substring(0,glyphs-1)+"…";
        label(x+10,y+44,name,UiTokens.T_M,id==0?UiTokens.DANGER:UiTokens.TEXT);
        if(id!=0) label(x+w-10,y+20,Math.round(wear*100)+" %",UiTokens.T_XS,
                wear<.35f?UiTokens.DANGER:wear<.7f?UiTokens.WARN:UiTokens.OK);
        uiButton(x+w-96,y+h-UiTokens.TOUCH-2,UiTokens.TOUCH,UiTokens.TOUCH,"‹",Core.EQUIP_GEAR,slot,cycleGear(f,slot,-1),UiTokens.BTN_GHOST,false,false);
        uiButton(x+w-48,y+h-UiTokens.TOUCH-2,UiTokens.TOUCH,UiTokens.TOUCH,"›",Core.EQUIP_GEAR,slot,cycleGear(f,slot,1),UiTokens.BTN_GHOST,false,false);
    }
    private void band(float x,float y,float w,float h,int color) {
        paint.setStyle(Paint.Style.FILL);paint.setColor(color);canvas.drawRect(x,y,x+w,y+h,paint);
    }
    private void line(float x,float y,float xx,float yy,int color,float width) {
        paint.setColor(color);paint.setStrokeWidth(width);canvas.drawLine(x,y,xx,yy,paint);
    }
    private void label(float x,float baseline,String str,float size,int color) {
        paint.setColor(color);paint.setTextSize(size);paint.setTypeface(TEXT);paint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(str,x,baseline,paint);
    }
    private void headline(float x,float baseline,String str,float size,int color) {
        paint.setColor(color);paint.setTextSize(size);paint.setTypeface(TECH);paint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(str,x,baseline,paint);
    }
    private void centered(float x,float y,String str,float size,int color) {
        paint.setTextAlign(Paint.Align.CENTER);paint.setTypeface(TEXT);paint.setColor(color);paint.setTextSize(size);
        canvas.drawText(str,x,y-(paint.ascent()+paint.descent())*.5f,paint);
    }
    private void ring(float x,float y,float r,int color,float stroke) {
        paint.setColor(color); paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(stroke);
        canvas.drawCircle(x,y,r,paint);paint.setStyle(Paint.Style.FILL);
    }
    private void fade(){
        if(fadeGradient==null||fadeGradientW!=(int)W){
            fadeGradientW=(int)W;
            fadeGradient=new LinearGradient(0,0,W,0,FADE_COLORS,FADE_POSITIONS,Shader.TileMode.CLAMP);
        }
        paint.setShader(fadeGradient);
        canvas.drawRect(0,0,W,H,paint);
        paint.setShader(null);
    }
    private void button(float x,float y,float w,float h,String text,int cmd,int a,int b,boolean on){
        uiButton(x,y,w,h,text,cmd,a,b,UiTokens.BTN_GHOST,on,false);
    }
    private void primary(float x,float y,float w,float h,String text,int cmd) {
        uiButton(x,y,w,h,text,cmd,0,0,UiTokens.BTN_PRIMARY,false,false);
    }
    private static int alpha(int color,float a){
        return (color&0xffffff)|(Math.round(((color>>>24)&255)*ControlLayout.clamp(a,0,1))<<24);
    }
    private void controls(float[] f,boolean edit) {
        for(int id=1;id<ControlLayout.COUNT;id++){
            float x=layout.centerX(id,W),y=layout.centerY(id,H),r=layout.radius(id);
            boolean on=edit ? selectedControl==id :
                id==ControlLayout.FIRE&&(trigger>=0||firing) || id==ControlLayout.AIM&&f[7]>.48f ||
                id==ControlLayout.RELOAD&&(f[8]>.02f||f[16]>0) || id==ControlLayout.MEDICAL&&f[9]>.01f ||
                id==ControlLayout.SEARCH&&(f[35]>0||f[Core.FIELD_NEAR]>0) || id==ControlLayout.CROUCH&&f[42]>.5f ||
                id==ControlLayout.SPRINT&&f[54]>.5f;
            float opacity=edit?Math.max(.74f,layout.opacity(id)):layout.opacity(id);
            if(!edit && id==ControlLayout.SEARCH && f[35]<=0 && f[Core.FIELD_NEAR]<=0) opacity*=.58f;
            paint.setColor(alpha(on?0xeb2c544a:0xc014222b,opacity));
            canvas.drawCircle(x,y,r,paint);
            ring(x,y,r,on?alpha(TEAL,opacity):alpha(0xffb1c1bc,opacity*.7f),on?2.4f:1.1f);
            int ink=alpha(on?TEAL:WHITE,opacity);
            icon(id,x,y-r*.17f,r*.34f,ink);
            String name=!edit&&id==ControlLayout.RELOAD&&f[16]>0?"排障":ControlLayout.NAMES[id];
            centered(x,y+r*.51f,name,Math.max(11,r*.35f),ink);
            addZone(x-r,y-r,x+r,y+r,edit?SELECT_CONTROL:layout.binding(id),id,0,true);
        }
        float r=layout.radius(ControlLayout.MOVE);
        float x=edit||move<0?layout.centerX(ControlLayout.MOVE,W):originX;
        float y=edit||move<0?layout.centerY(ControlLayout.MOVE,H):originY;
        float opacity=layout.opacity(ControlLayout.MOVE);
        if(edit)opacity=Math.max(.74f,opacity);
        paint.setColor(alpha(0x90122027,opacity));
        canvas.drawCircle(x,y,r,paint);
        ring(x,y,r,alpha(edit&&selectedControl==0?TEAL:0xa0a6c2c5,opacity),1.55f);
        ring(x+(edit?0:joyX*r*.84f),y+(edit?0:joyY*r*.84f),r*.33f,alpha(0xe6dce8df,opacity),1.75f);
        if(edit){
            centered(x,y+r*.60f,"移动",13,WHITE);
            addZone(x-r,y-r,x+r,y+r,SELECT_CONTROL,0,0,true);
        }
    }
    private void icon(int type,float x,float y,float r,int color){
        float t=Math.max(1.55f,r*.13f);
        switch(type){
            case ControlLayout.FIRE:
                ring(x,y,r*.72f,color,t);line(x-r,y,x-r*.42f,y,color,t);line(x+r*.42f,y,x+r,y,color,t);
                line(x,y-r,x,y-r*.45f,color,t);line(x,y+r*.45f,x,y+r,color,t);break;
            case ControlLayout.AIM:
                ring(x,y,r*.83f,color,t);ring(x,y,r*.15f,color,t);break;
            case ControlLayout.RELOAD:
                paint.setColor(color);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(t);
                canvas.drawArc(x-r*.87f,y-r*.87f,x+r*.87f,y+r*.87f,40,285,false,paint);
                paint.setStyle(Paint.Style.FILL);
                line(x+r*.90f,y-r*.34f,x+r*.90f,y+r*.25f,color,t);
                line(x+r*.90f,y+r*.25f,x+r*.32f,y+r*.17f,color,t);break;
            case ControlLayout.SEARCH:
                ring(x-r*.16f,y-r*.14f,r*.62f,color,t);
                line(x+r*.30f,y+r*.34f,x+r*.87f,y+r*.86f,color,t);break;
            case ControlLayout.MEDICAL:
                line(x-r*.75f,y,x+r*.75f,y,color,t*1.6f);line(x,y-r*.75f,x,y+r*.75f,color,t*1.6f);break;
            case ControlLayout.CROUCH:
            case ControlLayout.SPRINT:
                symbolPerson(x,y,r,color,type==ControlLayout.CROUCH);break;
            case ControlLayout.JUMP:
                line(x-r*.72f,y+r*.58f,x+r*.72f,y+r*.58f,color,t);
                line(x,y+r*.10f,x-r*.58f,y-r*.42f,color,t);
                line(x,y+r*.10f,x+r*.58f,y-r*.42f,color,t);
                line(x,y-r*.45f,x-r*.58f,y-r*.96f,color,t);
                line(x,y-r*.45f,x+r*.58f,y-r*.96f,color,t);break;
            default:
                paint.setColor(color);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(t);
                canvas.drawRoundRect(x-r*.71f,y-r*.47f,x+r*.71f,y+r*.79f,r*.19f,r*.19f,paint);
                canvas.drawArc(x-r*.34f,y-r*.93f,x+r*.34f,y-r*.20f,180,180,false,paint);
                paint.setStyle(Paint.Style.FILL);line(x-r*.33f,y+r*.18f,x+r*.33f,y+r*.18f,color,t);break;
        }
    }
    private void symbolPerson(float x,float y,float r,int color,boolean crouched){
        ring(x+r*.20f,y-r*.65f,r*.17f,color,1.6f);
        if(crouched) {
            line(x+r*.10f,y-r*.42f,x-r*.53f,y+r*.14f,color,2.4f);
            line(x-r*.53f,y+r*.14f,x+r*.45f,y+r*.31f,color,2.4f);
            line(x+r*.45f,y+r*.31f,x+r*.68f,y+r*.79f,color,2.4f);
            line(x-r*.53f,y+r*.14f,x-r*.83f,y+r*.76f,color,2.4f);
        } else {
            line(x+r*.18f,y-r*.42f,x-r*.22f,y+r*.10f,color,2.5f);
            line(x-r*.22f,y+r*.10f,x+r*.62f,y+r*.35f,color,2.4f);
            line(x+r*.62f,y+r*.35f,x+r*.42f,y+r*.82f,color,2.4f);
            line(x-r*.22f,y+r*.10f,x-r*.83f,y+r*.81f,color,2.4f);
        }
    }
    private void settingsButton(float x,float y){
        button(x,y,76,37,"设置",OPTIONS,0,0,false);
    }
    private void title() {
        band(0,0,W,H,0xff071014);
        if(titleGradient==null||titleGradientW!=(int)W||titleGradientH!=(int)H){
            titleGradientW=(int)W; titleGradientH=(int)H;
            titleGradient=new RadialGradient(W*.5f,H*.44f,Math.max(W,H)*.62f,
                    TITLE_COLORS,null,Shader.TileMode.CLAMP);
        }
        paint.setShader(titleGradient);
        canvas.drawRect(0,0,W,H,paint);
        paint.setShader(null);
        band(W*.5f-33,H*.42f-120,3,86,GOLD);
        centered(W*.5f,H*.42f-46,"潮线封锁",92,WHITE);
        centered(W*.5f,H*.42f+6,"TIDE LEDGER",24,DIM);
        centered(W*.5f,H*.42f+54,"单机撤离射击   ·   版本 "+VERSION,17,GOLD);
        float pulse=(float)((Math.sin(System.nanoTime()*1e-9*2.2)+1)*.5);
        panel(W*.5f-211,H*.68f-2,422,66,alpha(0xff1a2b30,.18f+pulse*.28f));
        centered(W*.5f,H*.68f+38,"点击进入大厅",26,WHITE);
        centered(W*.5f,H*.76f+36,"左半屏移动 · 右半屏转向 · 撤离带走战利品",14,DIM);
        label(34,H-24,"v"+VERSION+"   ·   Tide Ledger Development",12,0xff5a7075);
    }

    private void lobby(float[] f) {
        fade();
        float margin=Math.max(26f,(W-1180)*.5f);
        float top=Math.max(12f,(H-700)*.5f);
        float right=W-margin,bottom=H-top;
        band(margin,top+4,4,40,UiTokens.GOLD);
        headline(margin+20,top+38,"潮线封锁",UiTokens.T_3XL,UiTokens.TEXT);
        label(margin+250,top+26,"TIDE LEDGER",UiTokens.T_M,UiTokens.TEXT_MUTE);
        label(margin+250,top+48,"v"+VERSION+"   ·   后处理 "+
                (renderer.postFailed()?"回退":renderer.postActive()?"开":"关"),UiTokens.T_XS,UiTokens.TEXT_MUTE);
        int rep=(int)f[Core.REPUTATION];
        int level=Math.max(1,Math.min(5,1+rep/2));
        uiStat(right-470,top+18,"仓库余额",(int)f[37]+" CR",UiTokens.GOLD);
        uiStat(right-300,top+18,"联络人信誉","Lv."+level,UiTokens.ACCENT);
        uiButton(right-140,top+4,140,UiTokens.BTN_M,"设置",OPTIONS,0,0,UiTokens.BTN_GHOST,false,false);
        line(margin,top+66,right,top+66,UiTokens.BORDER,1f);
        // Bottom navigation keeps the whole upper area for the three-column page.
        float navH=52, navY=bottom-navH;
        String[] tabs={"⌂ 主页","☰ 人物","▣ 装备","¥ 市场","▤ 仓库","◎ 地图"};
        uiTabs(margin,navY,right-margin,navH-6,tabs,lobbyTab,LOBBY_TAB);
        float cx=margin,cy=top+76,cw=right-margin,ch=navY-cy-10;
        if(lobbyTab==1) lobbyCharacter(f,cx,cy,cw,ch);
        else if(lobbyTab==2) lobbyEquipment(f,cx,cy,cw,ch);
        else if(lobbyTab==3) lobbyMarket(f,cx,cy,cw,ch);
        else if(lobbyTab==5) lobbyMaps(f,cx,cy,cw,ch);
        else lobbyHome(f,cx,cy,cw,ch);
    }

    private void lobbyHome(float[] f,float x,float y,float w,float h){
        float gap=UiTokens.S4;
        float left=w*.28f, mid=w*.42f, rightW=w-left-mid-gap*2;
        float rx=x+left+gap, mx=rx+mid+gap;
        int map=(int)f[Core.MAP];

        // ---- left: theatre and deployment ----
        uiCard(x,y,left,h);
        uiSection(x+UiTokens.S4,y+UiTokens.S4,left-80,"当前战区",null);
        label(x+UiTokens.S4,y+78,Core.MAP_NAMES[map],UiTokens.T_2XL,UiTokens.ACCENT);
        label(x+UiTokens.S4,y+104,Core.MAP_DETAILS[map],UiTokens.T_S,UiTokens.TEXT_DIM);
        float sy=y+h*.30f;
        uiStat(x+UiTokens.S4,sy,"行动时限",Core.MAP_TIMES[map],UiTokens.TEXT);
        uiStat(x+left*.36f,sy,"撤离点","5",UiTokens.TEXT);
        uiStat(x+left*.66f,sy,"物资点","25",UiTokens.TEXT);
        label(x+UiTokens.S4,sy+78,"威胁等级",UiTokens.T_S,UiTokens.TEXT_DIM);
        uiTabs(x+UiTokens.S4,sy+90,left-UiTokens.S4*2,UiTokens.BTN_M,DIFFICULTY_TABS,(int)f[34],Core.DIFFICULTY);
        label(x+UiTokens.S4,sy+158,"撤离点",UiTokens.T_S,UiTokens.TEXT_DIM);
        float gy=sy+172;
        float rowH=Math.max(16f,Math.min(30f,(y+h-124-gy-8)/5f));
        for(int i=0;i<5;i++){
            boolean open=(((int)f[31])&(1<<i))!=0&&(i>1||(int)f[45]==i);
            label(x+UiTokens.S4,gy+12,(i+1)+"  "+Core.gate(f,i),UiTokens.T_XS,open?UiTokens.TEXT:UiTokens.TEXT_MUTE);
            label(x+left-UiTokens.S4,gy+12,open?"开放":"未开放",UiTokens.T_XS,open?UiTokens.OK:UiTokens.TEXT_MUTE);
            gy+=rowH;
        }
        float by=y+h-124;
        uiButton(x+UiTokens.S4,by,left-UiTokens.S4*2,UiTokens.BTN_L,"选择地图出发",LOBBY_TAB,5,0,UiTokens.BTN_PRIMARY,false,false);
        uiButton(x+UiTokens.S4,by+UiTokens.BTN_L+UiTokens.S2,left-UiTokens.S4*2,UiTokens.BTN_M,"操作说明",HELP,0,0,UiTokens.BTN_GHOST,false,false);
        label(x+UiTokens.S4,y+h-14,"出发前确认弹药、药品与负重；阵亡会遗失随身装备。",UiTokens.T_XS,UiTokens.TEXT_MUTE);

        // ---- centre: paper-doll loadout (character in the middle, gear on both sides) ----
        uiCard(rx,y,mid,h);
        uiSection(rx+UiTokens.S4,y+UiTokens.S4,mid-80,"出战配置",null);
        float figureW=Math.min(170f,mid*.26f);
        float slotW=(mid-figureW-UiTokens.S4*4)*.5f;
        float actionH=UiTokens.BTN_M*2+UiTokens.S2;
        float slotTop=y+64;
        float slotH=Math.max(64f,(h-64-actionH-UiTokens.S4*4-14)/3f);
        figure(rx+mid*.5f,slotTop+slotH*1.5f,.62f,f);
        uiSlot(f,rx+UiTokens.S4,slotTop,slotW,slotH,0,"主武器");
        uiSlot(f,rx+UiTokens.S4,slotTop+slotH+UiTokens.S2,slotW,slotH,9,"副武器");
        uiSlot(f,rx+UiTokens.S4,slotTop+(slotH+UiTokens.S2)*2,slotW,slotH,1,"护甲");
        float sx2=rx+mid-UiTokens.S4-slotW;
        uiSlot(f,sx2,slotTop,slotW,slotH,3,"头盔");
        uiSlot(f,sx2,slotTop+slotH+UiTokens.S2,slotW,slotH,4,"耳机");
        uiSlot(f,sx2,slotTop+(slotH+UiTokens.S2)*2,slotW,slotH,2,"背包");
        float ay=y+h-actionH-UiTokens.S4-14;
        float bw=(mid-UiTokens.S4*2-UiTokens.S2*2)/3f;
        float cond=f[Core.WEAPON_CONDITION];
        int weaponRepair=cond<.999f?(int)((1f-cond)*260f)+1:0;
        int armorRepair=f[Core.ARMOR_CEILING]>0&&f[Core.ARMOR_WEAR]<f[Core.ARMOR_CEILING]-.001f
                ?(int)((f[Core.ARMOR_CEILING]-f[Core.ARMOR_WEAR])*Core.ARMOR_TIER[Math.max(0,Math.min(5,(int)f[Core.ARMOR]))]*75f)+1:0;
        uiButton(rx+UiTokens.S4,ay,bw,UiTokens.BTN_M,weaponRepair==0?"武器已保养":("修武器 "+weaponRepair),Core.REPAIR,0,0,UiTokens.BTN_GHOST,weaponRepair==0,false);
        uiButton(rx+UiTokens.S4+bw+UiTokens.S2,ay,bw,UiTokens.BTN_M,armorRepair==0?"护甲已完好":("修护甲 "+armorRepair),Core.REPAIR_ARMOR,0,0,UiTokens.BTN_GHOST,armorRepair==0,false);
        uiButton(rx+UiTokens.S4+(bw+UiTokens.S2)*2,ay,bw,UiTokens.BTN_M,"修头盔",Core.REPAIR_HELMET,0,0,UiTokens.BTN_GHOST,false,false);
        uiButton(rx+UiTokens.S4,ay+UiTokens.BTN_M+UiTokens.S2,bw,UiTokens.BTN_M,"保存配装",Core.SAVE_PRESET,0,0,UiTokens.BTN_GHOST,false,false);
        uiButton(rx+UiTokens.S4+bw+UiTokens.S2,ay+UiTokens.BTN_M+UiTokens.S2,bw,UiTokens.BTN_M,"载入配装",Core.LOAD_PRESET,0,0,UiTokens.BTN_GHOST,false,false);
        uiButton(rx+UiTokens.S4+(bw+UiTokens.S2)*2,ay+UiTokens.BTN_M+UiTokens.S2,bw,UiTokens.BTN_M,"投保装备",Core.INSURE_ALL,0,0,UiTokens.BTN_ACCENT,false,false);
        label(rx+UiTokens.S4,y+h-14,"阵亡丢失身上装备；保险 65% 回保；安全箱与钥匙保留。",UiTokens.T_XS,UiTokens.TEXT_MUTE);

        // ---- right: stash and status ----
        uiCard(mx,y,rightW,h);
        uiSection(mx+UiTokens.S4,y+UiTokens.S4,rightW-80,"仓库与状态",null);
        int used=0;
        for(int i=0;i<(int)f[Core.ITEM_COUNT];i++){
            int o=Core.ITEM_BASE+Core.ITEM_STRIDE*i;
            if(f[o+3]==4) used+=(int)f[o+6]*(int)f[o+7];
        }
        uiStat(mx+UiTokens.S4,y+74,"仓库占用",used+" / "+Core.LOCKER_CELLS+" 格",used>=Core.LOCKER_CELLS?UiTokens.DANGER:UiTokens.TEXT);
        uiStat(mx+rightW*.52f,y+74,"当前负重",massKg(f[25]),f[25]>22?UiTokens.WARN:UiTokens.TEXT);
        label(mx+UiTokens.S4,y+150,"出战弹药",UiTokens.T_S,UiTokens.TEXT_DIM);
        uiTabs(mx+UiTokens.S4,y+162,rightW-UiTokens.S4*2,UiTokens.BTN_M,AMMO_TABS,settings.ammoChoice,Core.AMMO_LOADOUT);
        label(mx+UiTokens.S4,y+238,"快捷入口",UiTokens.T_S,UiTokens.TEXT_DIM);
        uiButton(mx+UiTokens.S4,y+250,rightW-UiTokens.S4*2,UiTokens.BTN_M,"进入仓库",Core.BAG,0,0,UiTokens.BTN_ACCENT,false,false);
        uiButton(mx+UiTokens.S4,y+250+UiTokens.BTN_M+UiTokens.S2,rightW-UiTokens.S4*2,UiTokens.BTN_M,"前往市场",LOBBY_TAB,3,0,UiTokens.BTN_GHOST,false,false);
        uiButton(mx+UiTokens.S4,y+250+(UiTokens.BTN_M+UiTokens.S2)*2,rightW-UiTokens.S4*2,UiTokens.BTN_M,"装备与配件",LOBBY_TAB,2,0,UiTokens.BTN_GHOST,false,false);
        int rec=recommendMed(f);
        label(mx+UiTokens.S4,y+h-58,"药品建议",UiTokens.T_XS,UiTokens.TEXT_MUTE);
        label(mx+UiTokens.S4,y+h-34,rec>=0?REC_NAMES[rec]+" · "+REC_REASONS[rec]:"当前无用药需求",UiTokens.T_M,
                rec>=0?UiTokens.WARN:UiTokens.TEXT_DIM);
    }

    private void lobbyCharacter(float[] f,float x,float y,float w,float h){
        float gap=UiTokens.S4, left=w*.54f, rx=x+left+gap, rw=w-left-gap;
        uiCard(x,y,left,h);
        uiSection(x+UiTokens.S4,y+UiTokens.S4,left-80,"人物状态",null);
        figure(x+118,y+h*.52f,.95f,f);
        float by=y+70, rowH=Math.max(26f,(h-150)/8f);
        for(int i=0;i<7;i++){
            float row=by+i*rowH;
            float q=Math.max(0f,Math.min(1f,f[60+i]));
            label(x+236,row+10,Core.BODY_PARTS[i],UiTokens.T_S,UiTokens.TEXT_DIM);
            progress(x+296,row+14,left-360,q,q<.4f?UiTokens.DANGER:q<.76f?UiTokens.WARN:UiTokens.ACCENT);
            label(x+left-52,row+10,Math.round(q*100)+"%",UiTokens.T_S,UiTokens.TEXT_DIM);
        }
        float sy=by+7*rowH+12;
        String state=f[21]>.04f?"失血":f[22]>.5f?"骨折":"稳定";
        uiChip(x+236,sy,state,(f[21]>.04f||f[22]>.5f)?UiTokens.DANGER:UiTokens.OK);
        uiChip(x+236+90,sy,"辐射 "+Math.round(f[55]),f[55]>20?UiTokens.WARN:UiTokens.TEXT_DIM);
        label(x+236,sy+44,"体力",UiTokens.T_S,UiTokens.TEXT_DIM);
        progress(x+296,sy+38,left-360,f[19],UiTokens.ACCENT);

        uiCard(rx,y,rw,h);
        uiSection(rx+UiTokens.S4,y+UiTokens.S4,rw-80,"防护与负重",null);
        int weapon=(int)f[Core.WEAPON],armor=(int)f[Core.ARMOR],pack=(int)f[Core.PACK];
        float ry=y+62;
        uiRow(rx+UiTokens.S4,ry,rw-UiTokens.S4*2,"护甲",Core.ARMORS[armor],UiTokens.TEXT); ry+=UiTokens.ROW_H;
        uiRow(rx+UiTokens.S4,ry,rw-UiTokens.S4*2,"护甲等级","T"+Core.ARMOR_TIER[armor]+" · 上限 "+Core.ARMOR_DURABILITY[armor],UiTokens.TEXT); ry+=UiTokens.ROW_H;
        uiRow(rx+UiTokens.S4,ry,rw-UiTokens.S4*2,"护甲耐久",Math.round(f[Core.ARMOR_WEAR]*100)+" %",UiTokens.TEXT); ry+=UiTokens.ROW_H;
        uiRow(rx+UiTokens.S4,ry,rw-UiTokens.S4*2,"背包容量",Core.PACK_DIM[pack][0]+" × "+Core.PACK_DIM[pack][1],UiTokens.TEXT); ry+=UiTokens.ROW_H;
        uiRow(rx+UiTokens.S4,ry,rw-UiTokens.S4*2,"当前负重",massKg(f[25]),f[25]>22?UiTokens.WARN:UiTokens.TEXT); ry+=UiTokens.ROW_H;
        uiRow(rx+UiTokens.S4,ry,rw-UiTokens.S4*2,"主武器",Core.WEAPONS[weapon],UiTokens.TEXT); ry+=UiTokens.ROW_H;
        uiRow(rx+UiTokens.S4,ry,rw-UiTokens.S4*2,"武器状态",Math.round(f[Core.WEAPON_CONDITION]*100)+" %",UiTokens.TEXT); ry+=UiTokens.ROW_H;
        label(rx+UiTokens.S4,ry+26,"安全箱（2×2）内物资在阵亡后保留。",UiTokens.T_S,UiTokens.ACCENT);
        label(rx+UiTokens.S4,ry+48,"胸/头伤害局内无法恢复；四肢可用手术包处理。",UiTokens.T_XS,UiTokens.TEXT_MUTE);
    }

    private void figure(float cx,float cy,float s,float[] f){
        int pack=(int)f[Core.PACK];
        paint.setColor(0xff2f4038);
        canvas.drawRoundRect(cx-26*s,cy-82*s,cx+26*s,cy-14*s,8*s,8*s,paint);
        if(pack==2) canvas.drawRoundRect(cx-32*s,cy-92*s,cx+32*s,cy-6*s,10*s,10*s,paint);
        paint.setColor(partColor(0xff2f3d36,f,5));
        canvas.drawRoundRect(cx-22*s,cy,cx-3*s,cy+74*s,5*s,5*s,paint);
        paint.setColor(partColor(0xff2f3d36,f,6));
        canvas.drawRoundRect(cx+3*s,cy,cx+22*s,cy+74*s,5*s,5*s,paint);
        paint.setColor(partColor(0xff3a4a43,f,3));
        canvas.drawRoundRect(cx-45*s,cy-76*s,cx-30*s,cy-8*s,7*s,7*s,paint);
        paint.setColor(partColor(0xff3a4a43,f,4));
        canvas.drawRoundRect(cx+30*s,cy-76*s,cx+45*s,cy-8*s,7*s,7*s,paint);
        paint.setColor(partColor(0xff37453d,f,2));
        canvas.drawRoundRect(cx-24*s,cy-34*s,cx+24*s,cy+2*s,6*s,6*s,paint);
        paint.setColor(partColor(0xff3c4b43,f,1));
        canvas.drawRoundRect(cx-27*s,cy-78*s,cx+27*s,cy-32*s,7*s,7*s,paint);
        paint.setColor(partColor(0xffc39b74,f,0));
        canvas.drawCircle(cx,cy-93*s,13*s,paint);
        paint.setColor(0xff39494a);
        canvas.drawArc(cx-15*s,cy-109*s,cx+15*s,cy-77*s,180,180,true,paint);
        paint.setColor(0xff2b3637);
        canvas.drawRect(cx-16*s,cy-97*s,cx+16*s,cy-93*s,paint);
        int armor=(int)f[Core.ARMOR];
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth((2.2f+armor*1.2f)*s);
        paint.setColor(armor==0?0xff48605a:armor==1?0xff54707a:0xff5d7f8c);
        canvas.drawRoundRect(cx-30*s,cy-82*s,cx+30*s,cy-26*s,9*s,9*s,paint);
        paint.setStyle(Paint.Style.FILL);
        int weapon=(int)f[Core.WEAPON];
        paint.setColor(0xff2b3234);
        paint.setStrokeWidth(6*s);
        functionWeapon(cx,cy,s,weapon);
    }
    private void functionWeapon(float cx,float cy,float s,int weapon){
        float length=weapon==2?58:weapon==1?44:50;
        canvas.drawLine(cx+34*s,cy-26*s,cx+(34+length)*s,cy+8*s,paint);
        if(weapon==2) canvas.drawLine(cx+34*s,cy-26*s,cx+26*s,cy-38*s,paint);
    }
    private static int partColor(int base,float[] f,int part){
        float q=Math.max(0f,Math.min(1f,f[60+part]));
        return blend(base,0xffef8378,(1f-q)*.72f);
    }
    private static int blend(int a,int b,float t){
        t=Math.max(0f,Math.min(1f,t));
        int ar=(a>>16)&255,ag=(a>>8)&255,ab=a&255;
        int br=(b>>16)&255,bg=(b>>8)&255,bb=b&255;
        int r=(int)Math.round(ar+(br-ar)*t),g=(int)Math.round(ag+(bg-ag)*t),bl=(int)Math.round(ab+(bb-ab)*t);
        return 0xff000000|(r<<16)|(g<<8)|bl;
    }
    // ---- owned gear helpers -------------------------------------------------
    private static int gearId(float[] f,int i){return (int)f[Core.GEAR_BASE+i*Core.GEAR_STRIDE];}
    private static int gearKind(float[] f,int i){return (int)f[Core.GEAR_BASE+i*Core.GEAR_STRIDE+1];}
    private static float gearWear(float[] f,int i){return f[Core.GEAR_BASE+i*Core.GEAR_STRIDE+2];}
    private static int equippedId(float[] f,int slot){
        return (int)f[slot==0?Core.EQUIPPED_WEAPON_ID:slot==1?Core.EQUIPPED_ARMOR_ID
                :slot==2?Core.EQUIPPED_PACK_ID:slot==3?Core.EQUIPPED_HELMET_ID:Core.EQUIPPED_HEADSET_ID];
    }
    private static int gearSlotOf(int kind){return kind<3?0:kind<9?1:kind<12?2:kind<14?3:4;}
    private int cycleGear(float[] f,int slot,int dir){
        int count=(int)f[Core.GEAR_COUNT];
        int[] ids=cycleIds; int n=0, current=equippedId(f,slot), at=-1;
        for(int i=0;i<count&&n<Core.GEAR_MAX;i++){
            if(gearSlotOf(gearKind(f,i))!=slot) continue;
            ids[n]=gearId(f,i);
            if(ids[n]==current) at=n;
            n++;
        }
        if(n==0) return 0;
        if(at<0) return ids[0];
        return ids[(at+(dir>0?1:n-1))%n];
    }
    private void slotCard(float[] f,float x,float y,float w,float h,int slot,String title){
        panel(x,y,w,h,CELL);
        label(x+12,y+22,title,13,DIM);
        int id=equippedId(f,slot), count=(int)f[Core.GEAR_COUNT];
        String name="未装备"; float wear=1f;
        for(int i=0;i<count;i++) if(gearId(f,i)==id){
            name=Core.GEAR_NAMES[Math.max(0,Math.min(Core.GEAR_NAMES.length-1,gearKind(f,i)))];
            wear=slot==1?f[Core.ARMOR_WEAR]:gearWear(f,i);
            break;
        }
        label(x+12,y+48,name,15,id==0?RED:WHITE);
        if(id!=0) label(x+12,y+70,Math.round(wear*100)+" %",12,wear<.35f?RED:wear<.7f?GOLD:TEAL);
        button(x+w-92,y+30,40,38,"‹",Core.EQUIP_GEAR,slot,cycleGear(f,slot,-1),false);
        button(x+w-48,y+30,40,38,"›",Core.EQUIP_GEAR,slot,cycleGear(f,slot,1),false);
    }
    private void lobbyEquipment(float[] f,float x,float y,float w,float h){
        float col1=w*.31f, col2=w*.37f, gap=14f;
        // left: gear library (stash side, like Tarkov's right stash but mirrored for thumbs)
        panel(x,y,col1,h,INK);
        headline(x+16,y+30,"装备库",20,WHITE);
        label(x+16,y+50,(int)f[Core.GEAR_COUNT]+" / "+Core.GEAR_MAX+" 件",12,DIM);
        int count=(int)f[Core.GEAR_COUNT], maxRows=Math.max(1,(int)((h-130)/42)), shown=0;
        for(int i=0;i<count&&shown<maxRows;i++){
            int id=gearId(f,i), kind=gearKind(f,i);
            if(kind<0||kind>14) continue;
            float row=y+78+shown*42;
            if(shown%2==0) band(x+8,row-20,col1-16,38,0x141a2026);
            label(x+14,row,Core.GEAR_NAMES[kind],14,WHITE);
            label(x+col1-170,row,Math.round(gearWear(f,i)*100)+"%",13,DIM);
            boolean on=id==equippedId(f,gearSlotOf(kind));
            if(on) label(x+col1-96,row,"已装备",12,TEAL);
            else {
                button(x+col1-176,row-20,78,34,"装备",Core.EQUIP_GEAR,gearSlotOf(kind),id,false);
                button(x+col1-92,row-20,78,34,"出售",Core.SELL_GEAR,id,0,false);
            }
            shown++;
        }
        if(count==0) label(x+16,y+90,"装备库为空，去市场购买",12,DIM);

        // centre: character doll with four loadout slots around it
        float mx=x+col1+gap, mw=col2;
        panel(mx,y,mw,h,0xf00d171c);
        headline(mx+16,y+30,"作战配置",20,WHITE);
        figure(mx+mw*.5f,y+172,.72f,f);
        float sw=(mw-36)/2f, sh=84;
        float rowA=y+h*.40f, rowB=y+h*.58f, repairY=y+h*.745f, presetY=y+h*.845f;
        slotCard(f,mx+12,rowA,sw,sh,0,"主武器");
        slotCard(f,mx+24+sw,rowA,sw,sh,1,"护甲");
        slotCard(f,mx+12,rowB,sw,sh,2,"背包");
        slotCard(f,mx+24+sw,rowB,sw,sh,3,"头盔");
        float cond=f[Core.WEAPON_CONDITION];
        int weaponRepair=cond<.999f?(int)((1f-cond)*260f)+1:0;
        int armorRepair=f[Core.ARMOR_CEILING]>0&&f[Core.ARMOR_WEAR]<f[Core.ARMOR_CEILING]-.001f
                ?(int)((f[Core.ARMOR_CEILING]-f[Core.ARMOR_WEAR])*Core.ARMOR_TIER[Math.max(0,Math.min(5,(int)f[Core.ARMOR]))]*75f)+1:0;
        float rw3=(mw-48)/3f;
        button(mx+12,repairY,rw3,46,weaponRepair==0?"武器已保养":("修武器 "+weaponRepair),Core.REPAIR,0,0,weaponRepair==0);
        button(mx+18+rw3,repairY,rw3,46,armorRepair==0?"护甲已完好":("修护甲 "+armorRepair),Core.REPAIR_ARMOR,0,0,armorRepair==0);
        button(mx+24+rw3*2,repairY,rw3,46,"修头盔",Core.REPAIR_HELMET,0,0,false);
        float third=(mw-48)/3f;
        button(mx+12,presetY,third,46,"保存配装",Core.SAVE_PRESET,0,0,false);
        button(mx+18+third,presetY,third,46,"载入配装",Core.LOAD_PRESET,0,0,false);
        button(mx+24+third*2,presetY,third,46,"投保装备",Core.INSURE_ALL,0,0,false);
        label(mx+12,y+h-18,"阵亡掉装备；保险 65% 回保；安全箱与钥匙保留",11,DIM);

        // right: weapon panel with attachments
        float rx=mx+mw+gap, rw=w-col1-col2-gap*2;
        panel(rx,y,rw,h,INK);
        headline(rx+16,y+30,"武器",20,WHITE);
        int weapon=(int)f[Core.WEAPON];
        label(rx+16,y+54,Core.WEAPONS[Math.max(0,Math.min(2,weapon))],15,TEAL);
        if(weapon!=weaponRowsWeapon){
            weaponRowsWeapon=weapon;
            weaponRowValues[0]=Core.WEAPON_RPM[weapon]+" 发/分";
            weaponRowValues[1]=String.format(Locale.ROOT,"×%.2f",Core.WEAPON_DAMAGE[weapon]);
            weaponRowValues[2]=String.format(Locale.ROOT,"×%.2f",Core.WEAPON_RECOIL[weapon]);
            weaponRowValues[3]=String.format(Locale.ROOT,"×%.2f",Core.WEAPON_SPREAD[weapon]);
            weaponRowValues[4]=String.format(Locale.ROOT,"%.2f s",Core.WEAPON_RELOAD[weapon]);
            weaponRowValues[5]=Core.WEAPON_CAPACITY[weapon]+" / "+Core.WEAPON_EXTENDED[weapon];
        }
        int conditionPct=Math.round(f[Core.WEAPON_CONDITION]*100);
        if(conditionPct!=weaponConditionShown){
            weaponConditionShown=conditionPct;
            weaponRowValues[6]=conditionPct+" %";
        }
        for(int i=0;i<WEAPON_ROW_LABELS.length;i++){
            float row=y+80+i*26;
            label(rx+16,row,WEAPON_ROW_LABELS[i],13,DIM);
            label(rx+108,row,weaponRowValues[i],14,WHITE);
        }
        int bits=(int)f[33];
        line(rx+16,y+262,rx+rw-16,y+262,LINE,1);
        label(rx+16,y+286,"配件",15,WHITE);
        for(int i=0;i<4;i++){
            float row=y+312+i*34;
            boolean installed=(bits&(1<<i))!=0;
            int owned=(int)f[Core.ATTACH_COUNT_BASE+i];
            label(rx+16,row,Core.ATTACH_NAMES[i],14,installed?TEAL:WHITE);
            label(rx+170,row,installed?"已安装":("持有 "+owned),13,DIM);
            button(rx+rw-140,row-18,124,36,installed?"拆卸":"安装",installed?Core.DETACH:Core.ATTACH,i,0,installed);
        }
        int headsetId=equippedId(f,4);
        label(rx+16,y+h-104,"耳机",13,headsetId>0?TEAL:DIM);
        label(rx+108,y+h-104,headsetId>0?"拾音耳机 · 听声 34 m":"未装备（裸耳 14 m）",13,headsetId>0?WHITE:DIM);
        line(rx+16,y+h-88,rx+rw-16,y+h-88,LINE,1);
        label(rx+16,y+h-66,"护甲等级 vs 弹药穿透决定击穿；",11,DIM);
        label(rx+16,y+h-48,"耐久随中弹下降，维修会降低上限。",11,DIM);
    }

    private void lobbyMarket(float[] f,float x,float y,float w,float h){
        panel(x,y,w,h,INK);
        headline(x+24,y+38,"市场",26,WHITE);
        label(x+24,y+76,"仓库余额",13,DIM);
        headline(x+24,y+108,(int)f[37]+" CR",30,GOLD);
        int rep=(int)f[Core.REPUTATION];
        int level=Math.max(1,Math.min(5,1+rep/2));
        label(x+250,y+76,"联络人信誉",13,DIM);
        headline(x+250,y+104,"Lv."+level,26,TEAL);
        label(x+250,y+122,"每次成功撤离 +1 信誉",11,DIM);
        button(x+w-292,y+18,130,34,"联络人",MARKET_TAB,0,0,marketTab==0);
        button(x+w-154,y+18,130,34,"玩家市场",MARKET_TAB,1,0,marketTab==1);
        line(x+24,y+128,x+w-24,y+128,LINE,1);
        if(marketTab==1){
            label(x+24,y+170,"玩家市场（挂单）",16,TEAL);
            label(x+24,y+200,"挂单价 = 估价 × 120%，上架费 3%，成交税 5%。",13,DIM);
            label(x+24,y+226,"在「仓库与交易」里选中物品点「挂单」即可上架。",13,DIM);
            label(x+24,y+252,"联络人直卖：估价 × 70% − 5% 税，即时到账。",13,DIM);
            label(x+24,y+292,"市场行情：高价值物资价格稳定，消耗品随战局波动。",12,DIM);
            label(x+24,y+330,"提示：阵亡会丢失身上装备，安全箱内物资始终保留。",12,GOLD);
            label(x+24,y+h-64,"仓库已独立为底部导航「仓库」页",14,DIM);
            return;
        }
        float halfX=x+24, halfW=(w-72)*.5f, rightX=x+48+halfW;
        label(halfX,y+156,"补给购买",14,WHITE);
        float bw=(halfW-16)/3f;
        for(int i=0;i<Core.SHOP_ITEMS.length;i++){
            int[] it=Core.SHOP_ITEMS[i];
            String name=Core.LABELS[it[0]].split(" ")[0]+(it[1]>1?"×"+it[1]:"");
            int need=Core.SHOP_MIN_LEVEL[it[0]];
            int left=Core.SHOP_RATION[it[0]]-(int)f[Core.RATION_BASE+it[0]];
            boolean locked=level<need||left<it[1];
            String text=level<need?("需信誉 Lv."+need):(left<it[1]?"配给已用完":name+"  "+it[2]+" CR");
            button(halfX+(i%3)*(bw+8),y+166+(i/3)*44,bw,38,text,Core.SHOP,it[0],2,false&&!locked);
        }
        label(halfX,y+320,"配件购买",14,WHITE);
        for(int i=0;i<4;i++)
            button(halfX+(i%2)*(bw+8),y+330+(i/2)*40,bw,36,
                    Core.ATTACH_NAMES[i]+"  "+Core.ATTACH_PRICES[i]+" CR",Core.SHOP,Core.ATTACH_KINDS[i],2,false);
        line(halfX,y+424,halfX+halfW,y+424,LINE,1);
        label(halfX,y+448,"购买即写入存档；阵亡丢失身上装备。",12,DIM);

        label(rightX,y+156,"装备购买",14,WHITE);
        float gw=(halfW-24)/4f;
        for(int i=0;i<Core.GEAR_NAMES.length;i++){
            int need=Core.GEAR_MIN_LEVEL[i];
            boolean locked=level<need||(int)f[Core.GEAR_RATION_BASE+i]>=2;
            String text=level<need?("需信誉 Lv."+need):(locked?"配给已用完":Core.GEAR_NAMES[i].split(" ")[0]+" "+Core.GEAR_PRICES[i]+" CR");
            button(rightX+(i%4)*(gw+8),y+166+(i/4)*42,gw,36,text,Core.BUY_GEAR,i,0,false&&!locked);
        }
        label(rightX,y+346,"装备库（点选出售）",14,WHITE);
        int count=(int)f[Core.GEAR_COUNT], shown=0;
        for(int i=0;i<count&&shown<5;i++){
            int id=gearId(f,i),kind=gearKind(f,i),slot=gearSlotOf(kind);
            float row=y+370+shown*34;
            label(rightX,row,Core.GEAR_NAMES[Math.max(0,Math.min(Core.GEAR_NAMES.length-1,kind))],12,WHITE);
            label(rightX+150,row,Math.round(gearWear(f,i)*100)+"%",11,DIM);
            boolean on=id==equippedId(f,slot);
            if(on) label(rightX+220,row,"已装备",11,TEAL);
            else button(rightX+halfW-90,row-14,86,26,"出售 "+(Core.GEAR_PRICES[Math.max(0,Math.min(Core.GEAR_PRICES.length-1,kind))]*7/10),Core.SELL_GEAR,id,0,false);
            shown++;
        }
        if(shown==0) label(rightX,y+370,"装备库为空",12,DIM);
        label(x+24,y+h-64,"仓库已独立为底部导航「仓库」页；市场只负责买卖。",14,DIM);
    }

    private void lobbyMaps(float[] f,float x,float y,float w,float h){
        int map=(int)f[Core.MAP];
        float cardH=(h-86)/4f;
        for(int i=0;i<Core.MAP_NAMES.length;i++){
            float row=y+i*(cardH+8);
            boolean active=map==i;
            panel(x,row,w,cardH,active?0xee2a4747:PANE);
            band(x,row+10,4,cardH-20,active?TEAL:LINE);
            label(x+22,row+34,Core.MAP_NAMES[i],24,active?TEAL:WHITE);
            label(x+22,row+64,Core.MAP_DETAILS[i],15,DIM);
            label(x+22,row+94,"行动时限 "+Core.MAP_TIMES[i]+"    ·    撤离点 5     ·    物资点 25",13,DIM);
            button(x+w-150,row+cardH*.5f-22,118,44,active?"已选择":"选择",Core.SELECT_MAP,i,0,active);
        }
        primary(x+22,y+h-64,260,52,"确认地图 · 进入战局",Core.DEPLOY);
    }

    private void applyPreset(int mode){
        preset=mode;
        layout.reset();
        if(mode==1){
            for(int i=0;i<ControlLayout.COUNT;i++){
                float cx=layout.centerX(i,W),cy=layout.centerY(i,H);
                layout.place(i,W-cx,cy,W,H);
            }
        } else if(mode==2){
            for(int i=0;i<ControlLayout.COUNT;i++){
                layout.setSize(i,1.3f);
                layout.setOpacity(i,.92f);
            }
        }
        prefs.save(layout);
        invalidate();
    }
    private void pair(float x,float y,String key,String value){
        label(x,y,key,13,DIM);
        label(x+104,y,value,15,WHITE);
    }

    private void help() {
        band(0,0,W,H,0xe6081217);
        float height=Math.min(640f,H-16f);
        float x=(W-980)*.5f,y=(H-height)*.5f;
        panel(x,y,980,height,INK);
        band(x+24,y+20,3,40,GOLD);
        headline(x+40,y+52,"操作说明",34,WHITE);
        String[][] rows={
            {"移动","左半屏拖动是移动摇杆，拖动幅度决定速度；奔跑键按住加速。"},
            {"转向","右半屏拖动转向，按住开火键射击时也能同时调整视角；陀螺仪在设置→操作里开启。"},
            {"射击","按住开火键连续射击；开镜键进入瞄准，光学瞄具会降低后坐与散布。"},
            {"装填/排障","点装填键换弹；武器卡壳时再点一次装填完成排障。"},
            {"搜索/背包","靠近箱子并对准后点搜索；背包里拖动物品放置，双击快速转移，旋转键调整方向。"},
            {"撤离","打开背包查看 1–4 号撤离点；开放后站在撤离点坚持一段时间即可撤出。"},
            {"设置","右上角设置可暂停战局，调整键位、画质、音量、视野、准星；操作页可放弃战局或重置存档。"},
            {"提示","阵亡会丢失身上装备与随身物资；超时/放弃只丢随身物资。安全箱内物资始终保留。"},
            {"伤势","胸/头伤害局内无法恢复；四肢骨折用夹板，失血用绷带，手术包处理四肢重伤。"},
        };
        float step=(height-200f)/rows.length;
        for(int i=0;i<rows.length;i++){
            float row=y+96+i*step;
            headline(x+28,row+18,rows[i][0],18,TEAL);
            label(x+132,row+18,rows[i][1],15,WHITE);
        }
        button(x+742,y+height-68,200,54,"关闭",HELP,0,0,true);
    }

    private static String clock(float remaining) {
        int n=Math.max(0,(int)Math.ceil(remaining));
        if(n!=clockCacheSecond){
            clockCacheSecond=n;
            clockCacheText=String.format(Locale.ROOT,"%02d:%02d",n/60,n%60);
        }
        return clockCacheText;
    }
    /** Carry-weight label, reformatted only when the displayed value changes. */
    private String massKg(float mass) {
        int key=Math.round(mass*10f);
        if(key!=massCacheKey){
            massCacheKey=key;
            massText=String.format(Locale.ROOT,"%.1f KG",mass);
            massLabelText="负重 "+massText;
        }
        return massText;
    }
    private String massLabel(float mass) {
        massKg(mass);
        return massLabelText;
    }
    private void atmosphere() {
        if(vignette==null||vignetteW!=(int)W||vignetteH!=(int)H) {
            vignetteW=(int)W;
            vignetteH=(int)H;
            vignette=new RadialGradient(W*.5f,H*.5f,Math.max(W,H)*.68f,
                    VIGNETTE_COLORS,VIGNETTE_POSITIONS,Shader.TileMode.CLAMP);
        }
        paint.setShader(vignette);
        canvas.drawRect(0,0,W,H,paint);
        paint.setShader(null);
    }
    private void play(float[] f) {
        float x=W/2;
        long now=System.nanoTime();
        float dt=lastFrameNanos==0?.04f:Math.min(.1f,(now-lastFrameNanos)*1e-9f);
        lastFrameNanos=now;
        int serial=(int)f[Core.HIT_SERIAL];
        if(lastHitSerial==0) lastHitSerial=serial;
        else if(serial!=lastHitSerial){
            lastHitSerial=serial;
            int slot=damageCursor++%damageAge.length;
            damageValue[slot]=f[Core.HIT_DAMAGE];
            damageKill[slot]=f[Core.HIT_KILLED]>.5f;
            damageAge[slot]=.8f;
            damageX[slot]=((slot%3)-1)*38f;
            damageY[slot]=(slot/3)*24f;
        }
        atmosphere();
        float black=Math.min(.6f,f[23]*.05f+(1f-Math.min(1f,f[20]))*.22f);
        if(black>.02f){
            int alphaByte=Math.round(black*255);
            if(blackGradient==null||blackGradientW!=(int)W||blackGradientH!=(int)H
                    ||blackGradientAlpha!=alphaByte){
                blackGradientW=(int)W; blackGradientH=(int)H; blackGradientAlpha=alphaByte;
                blackGradient=new RadialGradient(x,H*.5f,Math.max(W,H)*.55f,
                        new int[]{0x00000000,alphaByte<<24},BLACK_POSITIONS,Shader.TileMode.CLAMP);
            }
            paint.setShader(blackGradient);
            canvas.drawRect(0,0,W,H,paint);
            paint.setShader(null);
        }
        float rad=f[55];
        if(rad>6f){
            float dx=f[Core.HAZARD_X]-f[2],dy=f[Core.HAZARD_Y]-f[3];
            float dist=(float)Math.hypot(dx,dy);
            float ang=(float)(Math.atan2(dy,dx)-f[5]);
            int tint=alpha(0xffff9a70,Math.min(1f,rad/40f+.35f));
            ring(x+(float)Math.sin(ang)*74,H*.5f-(float)Math.cos(ang)*74,7,tint,2f);
            panel(x-150,146,300,30,0xd41d1410);
            centered(x,164,"辐射 "+Math.round(rad)+" / 100   距危险区 "+Math.round(dist)+" m",13,tint);
        }
        float bruise=settings.hitTint?Math.min(.42f,f[23]*.046f+f[24]*.31f):0f;
        if(bruise>.012f){
            int col=Color.argb((int)(bruise*255),f[24]>.01f?101:3,9,14);
            band(0,0,W,24+bruise*53,col);
            band(0,H-27-bruise*52,W,27+bruise*52,col);
            band(0,0,bruise*101,H,col);
            band(W-bruise*101,0,bruise*101,H,col);
        }
        float hurtTimer=f[Core.HURT_TIMER];
        if(hurtTimer>0){
            float alpha=Math.min(1f,hurtTimer/1.8f);
            float angle=f[5]-f[Core.HURT_ANGLE];
            float radius=88;
            float cx=x+(float)Math.sin(angle)*radius;
            float cy=H*.5f-(float)Math.cos(angle)*radius;
            float inX=x+(float)Math.sin(angle)*(radius-13);
            float inY=H*.5f-(float)Math.cos(angle)*(radius-13);
            float wx=(float)Math.sin(angle+Math.PI/2)*9;
            float wy=-(float)Math.cos(angle+Math.PI/2)*9;
            int tint=alpha(0xffff7a5f,alpha);
            line(cx-wx,cy-wy,inX,inY,tint,2.8f);
            line(cx+wx,cy+wy,inX,inY,tint,2.8f);
            centered(x,H*.5f-84,"受击 -"+Math.round(f[Core.HURT_DAMAGE]),16,alpha(0xffff8a72,alpha));
        }
        for(int i=0;i<damageAge.length;i++){
            if(damageAge[i]<=0) continue;
            if(!settings.damageNumbers) continue;
            damageAge[i]-=dt;
            float alpha=Math.min(1f,damageAge[i]/.8f*1.7f);
            String text=damageKill[i]?"击杀":Integer.toString(Math.round(damageValue[i]));
            float dy=(.8f-damageAge[i])*26f;
            centered(x+damageX[i],H*.5f-42-damageY[i]-dy,text,damageKill[i]?20:17,
                    alpha(damageKill[i]?0xffff937f:0xffeff1e8,alpha));
        }
        int bearing=(90-Math.round((float)Math.toDegrees(f[5]))+360)%360;
        panel(x-179,18,358,70,0xd4111e24);
        for(int i=-5;i<=5;i++) {
            float tick=x+i*28;
            line(tick,30,tick,i%2==0?42:37,i==0?GOLD:0x9ca7babb,i==0?2f:1f);
        }
        centered(x,61,BEARING_TEXT[bearing],17,WHITE);
        int preferred=(int)f[45];
        boolean open=(((int)f[31])&(1<<preferred))!=0;
        label(x-162,69,Core.gate(f,preferred)+(open?"  已开放":"  未开放"),13,open?TEAL:DIM);
        headline(x+91,71,clock(f[26]),26,f[26]<60?RED:WHITE);
        interactionBar(f);
        quickBelt(f);
        noiseRadar(f);
        health(f,32,H-222);
        float r=W-235;
        panel(r,H-103,205,77,0xdd101d23);
        band(r+13,H-92,24,2,f[16]>0?RED:GOLD);
        int rounds=(int)f[11];
        if(rounds!=roundsShown){
            roundsShown=rounds;
            roundsText=String.format(Locale.ROOT,"%02d",rounds);
        }
        headline(r+13,H-49,roundsText,44,f[16]>0?RED:WHITE);
        label(r+76,H-66,"/ "+(int)f[15]+"  "+(f[18]>0?"自动":"单发"),14,DIM);
        label(r+76,H-44,Core.LABELS[(int)f[13]].substring(0,Math.min(Core.LABELS[(int)f[13]].length(),4))+
                "  ·  "+(int)f[12]+" 备用",13,TEAL);
        progress(r+13,H-34,179,f[17],f[17]<.45?GOLD:TEAL);
        if(f[16]>0) label(r+12,H-111,"卡壳  /  装填键排障",14,GOLD);
        if(f[29]>0){
            int gate=(int)f[29]-1;
            boolean ready=(((int)f[31])&(1<<gate))!=0;
            panel(x-155,158,310,64,INK);
            label(x-141,185,Core.gate(f,gate)+(ready?"  ·  正在撤离":"  ·  条件未满足"),17,ready?TEAL:GOLD);
            float need=Snapshot.gateSeconds(gate);
            progress(x-142,204,284,ready?f[30]/need:0,TEAL);
        }
        if(f[53]>0) {
            for(int dx:CROSS_OFFSETS) for(int dy:CROSS_OFFSETS)
                line(x+dx*8,H*.5f+dy*8,x+dx*16,H*.5f+dy*16,TEAL,1.9f);
        }
        if(f[53]>.005f) {
            float a=Math.min(1f,f[53]/.22f);
            for(int dx:CROSS_OFFSETS) for(int dy:CROSS_OFFSETS)
                line(x+dx*9,H*.5f+dy*9,x+dx*17,H*.5f+dy*17,alpha(0xffffd2a0,a),2.1f);
        }
        int working=(int)f[Core.FIELD_OPERATING]-1, device=(int)f[Core.FIELD_NEAR]-1;
        int fieldState=(int)f[Core.FIELD_FLAGS];
        float pct=working>=0?f[Core.FIELD_PROGRESS]:f[9]>0?f[9]:f[10]>0?f[10]:f[8];
        if(pct>.002f || f[35]>0 || device>=0 || working>=0){
            panel(x-139,H-211,278,44,INK);
            String tag;
            if(working>=0) tag=working==0?"正在恢复供电":"正在校准信标";
            else if(device>=0) tag=(fieldState&(1<<device))!=0?Core.FIELD_SITES[device]+"  ·  已启用":
                device==1&&(fieldState&1)==0?"勘测信标  ·  缺电":"交互  /  "+Core.FIELD_SITES[device];
            else tag=f[9]>0?"正在使用 "+Core.LABELS[(int)f[36]]:f[10]>0?"搜索中":f[8]>0?"装填与排障":
                "搜索  /  "+Core.cache(f,(int)f[35]-1);
            label(x-124,H-188,tag,15,WHITE);
            if(pct>.002f) progress(x-123,H-176,246,pct,TEAL);
        }
        settingsButton(W-121,25);
        controls(f,false);
        if(f[7]<.86f || ((((int)f[33])&1)==0)) {
            int[] palette={0xffeff1e8,0xff9de6d2,0xfff3bd7e,0xffef8378};
            int tint=palette[settings.crosshairColor];
            float mv=f[43];
            if(settings.crosshairStyle==0){
                paint.setColor(alpha(tint,.95f));
                canvas.drawCircle(x,H*.5f,1.9f,paint);
            } else if(settings.crosshairStyle==1){
                float gap=5f+mv*3f;
                line(x-gap,H*.5f,x-gap-7,H*.5f,alpha(tint,.9f),2f);
                line(x+gap,H*.5f,x+gap+7,H*.5f,alpha(tint,.9f),2f);
                line(x,H*.5f-gap,x,H*.5f-gap-7,alpha(tint,.9f),2f);
                line(x,H*.5f+gap,x,H*.5f+gap+7,alpha(tint,.9f),2f);
            } else if(settings.crosshairStyle==2){
                ring(x,H*.5f,10,alpha(tint,.9f),1.8f);
                paint.setColor(alpha(tint,.95f));
                canvas.drawCircle(x,H*.5f,1.4f,paint);
            }
        }
        if(f[7]>.86f && ((((int)f[33])&1)!=0) && f[8]<.01f) {
            paint.setColor(0x7fe95c51);canvas.drawCircle(x,H*.5f,3.4f,paint);
            paint.setColor(0xfffa8d6f);canvas.drawCircle(x,H*.5f,1.35f,paint);
        }
    }

    private int medCountOf(float[] f,int kind){
        if(kind==Core.IFAK_KIND) return (int)f[Core.IFAK_COUNT];
        if(kind>=3&&kind<=7) return (int)f[70+kind-3];
        return 0;
    }
    private static String medShortName(int kind){
        switch(kind){
            case 3: return "绷带";
            case 4: return "夹板";
            case 5: return "止痛";
            case 6: return "手术";
            case 7: return "肾上腺";
            case Core.IFAK_KIND: return "急救";
            default: return "空";
        }
    }
    // Quick belt: four one-tap medicine slots on the raid HUD (original take on "pockets").
    private void quickBelt(float[] f){
        float w=92,h=46,gap=8,x=W*.5f-(w*4+gap*3)*.5f,y=H-72;
        int rec=recommendMed(f);
        for(int i=0;i<4;i++){
            int kind=(int)f[Core.QUICK_BASE+i];
            boolean on=kind>=0;
            String text=on?medShortName(kind)+" "+medCountOf(f,kind):"空";
            boolean hot=on&&rec>=0&&Core.MED_KINDS[rec]==kind;
            button(x+i*(w+gap),y,w,h,hot?"★"+text:text,Core.QUICK_USE,i,0,hot);
        }
        label(x,y-8,"快取栏",11,DIM);
    }
    // Noise radar: with the pickup headset you hear enemy movement further out.
    private void noiseRadar(float[] f){
        float range=f[Core.HEADSET_RANGE];
        int count=(int)f[Core.NOISE_COUNT];
        float cx=W-118,cy=118,r=44;
        panel(cx-r-16,cy-r-24,r*2+32,r*2+44,0x660a1218);
        centered(cx,cy-r-10,"听声 "+Math.round(range)+" m",11,range>20?TEAL:DIM);
        ring(cx,cy,r,0x44ffffff,1.2f);
        ring(cx,cy,r*.5f,0x22ffffff,1f);
        for(int i=0;i<count;i++){
            int o=Core.NOISE_BASE+i*Core.NOISE_STRIDE;
            float ang=f[o],dist=f[o+1],alert=f[o+2];
            float rr=r*(.35f+.65f*Math.min(1f,dist/Math.max(1f,range)));
            float bx=cx+(float)Math.sin(ang)*rr, by=cy-(float)Math.cos(ang)*rr;
            int tint=alert>.5f?0xffff7a5f:0xff8fd6c4;
            ring(bx,by,4.5f,tint,2f);
        }
    }
    private void interactionBar(float[] f){
        float progress=f[Core.FIELD_PROGRESS];
        if(progress<=0f||f[Core.FIELD_OPERATING]<0f) return;
        float w=300, h=10, x=W*.5f-w*.5f, y=H*.66f;
        panel(x-14,y-32,w+28,60,0xdd0a1218);
        centered(W*.5f,y-12,"操作中  "+Math.round(progress*100)+"%",14,GOLD);
        panel(x,y,w,h,0x33000000);
        progress(x,y,w,progress,GOLD);
        float pulse=(float)(.5f+.5f*Math.sin(System.nanoTime()*.0000006));
        ring(W*.5f,y+22,4+pulse*2,alpha(GOLD,.6f),1.4f);
    }

    private void health(float[] f,float x,float y) {
        panel(x,y,250,196,0xdd101d23);
        int armor=(int)f[Core.ARMOR];
        int tier=armor>=0&&armor<Core.ARMOR_TIER.length?Core.ARMOR_TIER[armor]:0;
        float aw=f[Core.ARMOR_WEAR];
        label(x+10,y+18,"状态",13,WHITE);
        label(x+64,y+18,"护甲 T"+tier+"  "+Math.round(aw*100)+"%",12,aw<.35f?RED:aw<.7f?GOLD:TEAL);
        String[] names={"头","胸","腹","左臂","右臂","左腿","右腿"};
        for(int i=0;i<7;i++){
            float row=y+30+i*16;
            float q=Math.max(0,Math.min(1,f[60+i]));
            label(x+10,row+6,names[i],11,DIM);
            band(x+44,row+2,126,4,LINE);
            band(x+44,row+2,126*q,4,q<.4f?RED:q<.76f?GOLD:TEAL);
            label(x+178,row+7,Math.round(q*100)+"%",10,q<.4f?RED:WHITE);
        }
        String flag=f[21]>.04f?"失血":f[22]>.5f?"骨折":f[55]>20?"辐射":"稳定";
        int flagColor=f[21]>.04f?RED:f[55]>20?GOLD:TEAL;
        label(x+10,y+152,flag,11,flagColor);
        label(x+64,y+152,"体力",11,DIM);
        progress(x+96,y+148,140,f[19],TEAL);
        float adren=f[Core.ADRENALINE_BUFF], pain=f[Core.PAIN_MASK_BUFF];
        if(adren>.1f) label(x+10,y+168,"肾上腺 "+Math.round(adren)+"s",10,TEAL);
        if(pain>.1f) label(x+120,y+168,"止痛 "+Math.round(pain)+"s",10,GOLD);
        int rec=recommendMed(f);
        if(rec>=0) label(x+10,y+186,"建议 "+REC_NAMES[rec]+" · "+REC_REASONS[rec],11,GOLD);
    }

    private void progress(float x,float y,float width,float pct,int color) {
        band(x,y,width,3,LINE);
        band(x,y,width*Math.max(0,Math.min(1,pct)),3,color);
    }

    private void inventory(float[] f) {
        band(0,0,W,H,0xe8111c21);
        float l=(W-1160)*.5f,t=(H-670)*.5f;
        boolean market=f[1]==3, looting=f[1]==2;
        panel(l,t,1160,670,INK);
        band(l+24,t+65,64,2,GOLD);
        headline(l+24,t+47,market?"仓库与交易":"物资与装备",29,WHITE);
        label(l+283,t+45,massLabel(f[25]),16,TEAL);
        if(!market&&f[Core.EQUIPPED_WEAPON2ID]>0)
            button(l+620,t+17,130,47,"切枪",Core.SWITCH_WEAPON,(int)f[Core.ACTIVE_WEAPON_SLOT]==0?1:0,0,false);
        button(l+939,t+17,84,47,"设置",OPTIONS,0,0,false);
        button(l+1036,t+17,104,47,"返回",Core.BAG,0,0,false);
        line(l+24,t+81,l+1138,t+81,LINE,1);
        // 容器标签：聚焦一个容器放大格子，方便手机上精确拖放
        if(!market){
            String[] tabNames={"装备","全部","胸挂","背包","安全箱","物资箱"};
            for(int i=0;i<tabNames.length;i++){
                if(i==5&&!looting) continue;
                int focus=i==0?-2:i-1;
                button(l+27+i*84,t+80,80,30,tabNames[i],CONTAINER,focus,0,containerFocus==focus);
            }
        }
        int packCols=Math.max(1,(int)f[Core.PACK_COLS]),packRows=Math.max(1,(int)f[Core.PACK_ROWS]);
        int cacheCols=Math.max(1,(int)f[Core.CACHE_COLS]),cacheRows=Math.max(1,(int)f[Core.CACHE_ROWS]);
        if(containerFocus==3&&!looting) containerFocus=-1;
        if(market){
            warehouse(f,l,t);
        } else if(containerFocus==-2){
            drawRaidEquipment(f,l+300,t+140);
        } else if(!market&&containerFocus>=0){
            int cols=5,rows=3;
            String title="胸挂 "+gridCount(f,0)+"/15";
            if(containerFocus==1){cols=packCols;rows=packRows;title=Core.PACKS[(int)f[Core.PACK]]+" "+gridCount(f,1)+"/"+(packCols*packRows);}
            else if(containerFocus==2){cols=2;rows=2;title="安全箱 "+gridCount(f,2)+"/4";}
            else if(containerFocus==3){cols=cacheCols;rows=cacheRows;title=f[56]>0?Core.cache(f,(int)f[56]-1):"搜刮物资";}
            if(!market) drawWeaponStrip(f,l+300,t+118);
            float cell=Math.min(72f,Math.min(820f/cols,170f/rows));
            grid(containerFocus,l+300,t+178,cell,cols,rows,title);
        } else if(!market){
            grid(0,l+27,t+145,46,5,3,"胸挂 "+gridCount(f,0)+"/15");
            grid(1,l+282,t+145,Math.min(51,Math.min(407f/packCols,276f/packRows)),
                    packCols,packRows,Core.PACKS[(int)f[Core.PACK]]+" "+gridCount(f,1)+"/"+(packCols*packRows));
            grid(2,l+27,t+358,46,2,2,"安全箱 "+gridCount(f,2)+"/4");
            if(looting) grid(3,l+738,t+145,Math.min(50,Math.min(393f/cacheCols,310f/cacheRows)),cacheCols,cacheRows,
                f[56]>0?Core.cache(f,(int)f[56]-1):"搜刮物资");
        }
        if(f[Core.ACTIVE_GATE]>0&&f[Core.HOLD]>0&&!market){
            int gate=(int)f[Core.ACTIVE_GATE]-1;
            float need=Snapshot.gateSeconds(gate);
            panel(l+282,t+564,330,22,INK);
            int holdKey=Math.round(f[Core.HOLD]*10f)*100+(int)need;
            if(holdKey!=holdCacheKey){
                holdCacheKey=holdKey;
                holdText=String.format(Locale.ROOT,"%.1f / %.0f s",f[Core.HOLD],need);
            }
            label(l+294,t+580,"撤离读条  "+holdText,12,TEAL);
        }
        if(!looting && !market) map(f,l+735,t+190);

        int n=(int)f[Core.ITEM_COUNT];
        for(int i=0;i<n;i++){
            int o=Core.ITEM_BASE+Core.ITEM_STRIDE*i,g=(int)f[o+3];
            if(g==4) continue;
            if(g==4&&stashTab>0){
                int kind=Math.max(0,Math.min(Core.ITEM_CATEGORY.length-1,(int)f[o+1]));
                if(Core.ITEM_CATEGORY[kind]!=stashTab-1) continue;
            }
            Grid grid=byIndex(g);
            if(grid==null) continue;
            float x=grid.x+f[o+4]*grid.cell,y=grid.y+f[o+5]*grid.cell;
            float w=f[o+6]*grid.cell,h=f[o+7]*grid.cell;
            int id=(int)f[o], item=(int)f[o+1];
            int tint=item<=2?0xed433e31:item<=7?0xed493639:item==8||item==11?0xed304841:0xed314653;
            if(dragging&&grabbedId==id)tint=alpha(tint,.53f);
            panel(x+2,y+2,w-4,h-4,tint);
            band(x+3,y+3,w-6,2,id==selectedId?TEAL:alpha(item<=2?GOLD:item<=7?RED:TEAL,.49f));
            String name=Core.LABELS[item].split(" ")[0];
            float nameSize=h>=70?UiTokens.T_XS:9f;
            int glyphs=Math.max(2,(int)((w-8)/nameSize));
            if(name.length()>glyphs) name=name.substring(0,glyphs-1)+"…";
            Bitmap icon=itemIcon(item);
            if(icon!=null){
                // Icon sits above the name strip so the two never cover each other.
                float iw=Math.min(w*.72f,(h-nameSize-10)*.86f);
                float iy=y+4+(h-nameSize-10)*.5f-iw*.5f;
                canvas.drawBitmap(icon,null,rect(x+w*.5f-iw*.5f,iy,x+w*.5f+iw*.5f,iy+iw),null);
            }
            label(x+4,y+h-5,name,nameSize,UiTokens.TEXT);
            if(f[o+2]>1) label(x+w-4,y+13,"×"+(int)f[o+2],9f,UiTokens.TEXT_DIM);
            else if(InventoryPlacement.loaned(f,o)) label(x+w-4,y+13,"借",9f,UiTokens.TEXT_DIM);
        }
        if(dragging) drawDrop(f);
        boolean picked=InventoryPlacement.find(f,selectedId,selectedGrid)>=0;
        if(!market&&containerFocus>=0){
            int selKind=selectedId==0?0:itemKind(f,selectedId,selectedGrid);
            boolean weaponItem=selKind==14||(selKind>=23&&selKind<=25);
            boolean lootGear=selKind>=26&&selKind<=30;
            boolean attachItem=selKind>=18&&selKind<=21;
            float bx=l+300;
            if(weaponItem){ button(bx,t+368,170,42,"装备此枪",Core.EQUIP_WEAPON,selectedGrid,selectedId,true); bx+=186; }
            else if(lootGear){ button(bx,t+368,170,42,"穿上装备",Core.EQUIP_LOOT_GEAR,selectedGrid,selectedId,true); bx+=186; }
            else if(attachItem){ button(bx,t+368,170,42,"安装配件",Core.INSTALL_ATTACH,selKind-18,0,true); bx+=186; }
            if(picked&&selectedGrid>=0&&selectedGrid<3){ button(bx,t+368,164,42,"丢弃选中",Core.DROP_ITEM,selectedGrid,selectedId,false); bx+=180; }
            if(selKind>=3&&selKind<=7||selKind==Core.IFAK_KIND){
                for(int q=0;q<4;q++) button(bx+q*58,t+420,54,36,"快"+(q+1),Core.QUICK_SET,q,selKind,false);
            }
            button(bx,t+368,140,42,"旋转物品",ROTATE,0,0,picked&&rotated); bx+=156;
            button(bx,t+368,140,42,"快速移动",QUICK,0,0,false); bx+=156;
            button(bx,t+368,150,42,"一键叠加",Core.MERGE_STACKS,containerFocus>=0&&containerFocus<=2?containerFocus:0,0,false);
            if(looting) button(l+300,t+420,160,38,"全部拾取",Core.TAKE_ALL,0,0,false);
            drawItemDetail(f,l+300,t+468);
            label(l+300,t+570,inventoryHint.isEmpty()?"点选物品查看详情；拖动可移动":inventoryHint,13,inventoryHint.isEmpty()?DIM:GOLD);
        } else if(!market) {
            int selKind=selectedId==0?0:itemKind(f,selectedId,selectedGrid);
            boolean weaponItem=selKind==14||(selKind>=23&&selKind<=25);
            boolean lootGear=selKind>=26&&selKind<=30;
            if(weaponItem) button(l+27,t+438,150,43,"装备此枪",Core.EQUIP_WEAPON,selectedGrid,selectedId,true);
            else if(lootGear) button(l+27,t+438,150,43,"穿上装备",Core.EQUIP_LOOT_GEAR,selectedGrid,selectedId,true);
            button(l+282,t+438,130,43,"旋转物品",ROTATE,0,0,picked&&rotated);
            button(l+420,t+438,150,43,"快速移动",QUICK,0,0,false);
            button(l+578,t+438,150,43,"一键叠加",Core.MERGE_STACKS,9,0,false);
            label(l+282,t+503,inventoryHint.isEmpty()?"点物资可直接装备；拖放或双击转移；一键叠加只合并子弹/药品":inventoryHint,13,inventoryHint.isEmpty()?DIM:GOLD);
        }
        if(!market){
            button(l+282,t+520,148,43,"待装 "+Core.LABELS[(int)f[14]].split(" ")[1],Core.AMMO,0,0,false);
            if(f[Core.HAS_AUTO]>0) button(l+444,t+520,161,43,f[18]>0?"改为单发":"改为自动",Core.MODE,0,0,false);
            String[] medNames={"绷带","夹板","止痛药","手术包","肾上腺素","急救包"};
            int[] medKinds={3,4,5,6,7,Core.IFAK_KIND};
            int[] medCounts={(int)f[70],(int)f[71],(int)f[72],(int)f[73],(int)f[74],(int)f[Core.IFAK_COUNT]};
            int rec=recommendMed(f);
            for(int i=0;i<medNames.length;i++)
                button(l+27+i*118,t+590,110,46,(i==rec?"★":"")+medNames[i]+" "+medCounts[i],Core.SELECT_MED,medKinds[i],0,(int)f[36]==medKinds[i]);
            if(rec>=0) label(l+27,t+570,"药品推荐："+REC_NAMES[rec]+"（"+REC_REASONS[rec]+"）",12,GOLD);
            button(l+737,t+590,118,46,"应急处理",Core.AUTO_MED,0,0,false);
            label(l+27,t+648,"急救包回血最多（胸部也能回），绷带止血+小回血；应急处理自动选对症药品",11,DIM);
        }
    }

    private void setSprint(boolean on){
        if(on==sprintActive) return;
        sprintActive=on;
        action(Core.SPRINT,on?1:0,0,0);
    }
    // Medicine recommendation (index into REC_* arrays) based on the live snapshot.
    private static final String[] REC_NAMES={"绷带","夹板","止痛药","手术包","肾上腺素","急救包"};
    private static final int[] REC_KINDS={3,4,5,6,7,Core.IFAK_KIND};
    private static final String[] REC_REASONS={"止血","固定骨折","缓解疼痛/震荡","处理重伤部位","补充体力","恢复生命值"};
    private int medCount(float[] f,int idx){
        if(idx==5) return (int)f[Core.IFAK_COUNT];
        return (int)f[70+idx];
    }
    private int recommendMed(float[] f){
        boolean deep=false, hurt=false;
        for(int i=2;i<7;i++) if(f[60+i]<.68f) deep=true;
        for(int i=1;i<7;i++) if(f[60+i]<.999f) hurt=true;
        if(f[21]>.04f&&medCount(f,0)>0) return 0;                    // bleeding -> bandage
        if(f[22]>.5f&&medCount(f,1)>0) return 1;                    // fracture -> splint
        if(deep&&medCount(f,3)>0) return 3;                         // severe limb -> surgery
        if(f[23]>.5f&&medCount(f,2)>0) return 2;                    // concussion -> painkiller
        if(hurt&&medCount(f,5)>0) return 5;                         // damaged -> IFAK
        if(deep) return 5;
        if(f[19]<.25f&&medCount(f,4)>0) return 4;                   // winded -> adrenaline
        return -1;
    }

    private int itemKind(float[] f,int id,int group){
        for(int i=0;i<(int)f[Core.ITEM_COUNT];i++){
            int o=Core.ITEM_BASE+Core.ITEM_STRIDE*i;
            if((int)f[o]==id&&(int)f[o+3]==group) return (int)f[o+1];
        }
        return 0;
    }

    private void drawRaidEquipment(float[] f,float x,float y){
        String[] titles={"头部","护甲","主武器","副武器","背包","耳机"};
        int px=(int)f[Core.PACK];
        for(int i=0;i<6;i++){
            float cy=y+i*70;
            panel(x,cy,470,62,CELL);
            label(x+12,cy+20,titles[i],12,DIM);
            String value="—";
            int color=WHITE;
            if(i==0){
                int tier=(int)f[Core.HELMET_TIER];
                value=tier==0?"未装备":("T"+tier+"  耐久 "+Math.round(f[Core.HELMET_WEAR]*100)+"%");
                color=tier==0?DIM:TEAL;
            } else if(i==1){
                int tier=(int)f[Core.ARMOR];
                boolean has=f[Core.EQUIPPED_ARMOR_ID]>0;
                value=has?Core.GEAR_NAMES[Math.max(0,Math.min(Core.GEAR_NAMES.length-1,3+tier))]+"  耐久 "+Math.round(f[Core.ARMOR_WEAR]*100)+"%":"未装备";
                color=has?TEAL:DIM;
            } else if(i==2){
                value=Core.WEAPONS[Math.max(0,Math.min(2,(int)f[Core.WEAPON]))]+"  "+(int)f[11]+"/"+(int)f[15]+"  耐久 "+Math.round(f[17]*100)+"%";
                color=TEAL;
            } else if(i==3){
                int kind=(int)f[Core.SECONDARY_KIND];
                boolean has=f[Core.EQUIPPED_WEAPON2ID]>0;
                value=has?Core.WEAPONS[Math.max(0,Math.min(2,kind))]+"  "+(int)f[Core.SECONDARY_ROUNDS]+"/"+(int)f[Core.SECONDARY_CAPACITY]:"空槽（拾取枪械会自动放入）";
                color=has?TEAL:DIM;
            } else if(i==4){
                value=Core.PACKS[Math.max(0,Math.min(2,px))];
                color=TEAL;
            } else {
                boolean has=f[Core.EQUIPPED_HEADSET_ID]>0;
                value=has?"拾音耳机 · 听声 "+Math.round(f[Core.HEADSET_RANGE])+" m":"未装备（裸耳 14 m）";
                color=has?TEAL:DIM;
            }
            label(x+12,cy+44,value,14,color);
            if(i>=2&&i<=3){
                int target=i==2?0:1;
                boolean has=i==3?f[Core.EQUIPPED_WEAPON2ID]>0:true;
                if(has) button(x+360,cy+14,96,38,"切换",Core.SWITCH_WEAPON,target,0,((int)f[Core.ACTIVE_WEAPON_SLOT])==target);
            }
        }
        label(x,y+6*70+6,"点「切换」换主/副武器；拾取枪械先进副武器槽；护甲/头盔/背包在「全部」里选中后穿上",12,DIM);
    }

    private void drawWeaponStrip(float[] f,float x,float y){
        int kind=Math.max(0,Math.min(Core.GEAR_NAMES.length-1,(int)f[Core.WEAPON]));
        int bits=(int)f[33];
        label(x,y+14,"当前武器  "+Core.GEAR_NAMES[kind]+"   耐久 "+Math.round(f[17]*100)+"%   弹药 "+(int)f[11]+"/"+(int)f[15],13,TEAL);
        String[] names={"瞄具","消音","握把","弹匣"};
        for(int i=0;i<4;i++){
            boolean on=((bits>>i)&1)!=0;
            button(x+330+i*124,y,116,34,(on?"拆 ":"")+names[i],Core.STRIP_ATTACH,i,0,on);
        }
    }

    private Bitmap itemIcon(int kind){
        if(kind<0||kind>=icons.length) return null;
        if(icons[kind]==null){
            try(java.io.InputStream in=context.getAssets().open("icons/"+kind+".png")){
                icons[kind]=BitmapFactory.decodeStream(in);
            }catch(Exception ignored){}
        }
        return icons[kind];
    }

    private void drawItemDetail(float[] f,float x,float y){
        int item=InventoryPlacement.find(f,selectedId,selectedGrid);
        if(item<0||selectedId==0){ label(x,y+20,"点选物品查看详情",12,DIM); return; }
        int kind=(int)f[item+1];
        if(kind<0||kind>=Core.ITEM_W.length) return;
        panel(x,y,470,96,CELL);
        Bitmap icon=itemIcon(kind);
        if(icon!=null) canvas.drawBitmap(icon,null,rect(x+386,y+14,x+456,y+84),null);
        label(x+12,y+22,Core.LABELS[kind],14,WHITE);
        if(itemMassText[kind]==null)
            itemMassText[kind]=String.format(Locale.ROOT,"%.2f KG",Core.ITEM_MASS[kind]);
        label(x+12,y+44,"尺寸 "+Core.ITEM_W[kind]+"×"+Core.ITEM_H[kind]
                +"   ·   重量 "+itemMassText[kind],12,DIM);
        label(x+12,y+66,"单价 "+Core.ITEM_PRICE[kind]+" CR   ·   堆叠 "+(int)f[item+2],12,DIM);
        label(x+320,y+22,"估值 "+((int)f[item+2]*Core.ITEM_PRICE[kind])+" CR",13,GOLD);
    }

    private void drawDrop(float[] f){
        int item=InventoryPlacement.find(f,grabbedId,selectedGrid);
        Grid grid=hitGrid(dragX,dragY);
        if(item<0)return;
        if(grid==null){
            panel(dragX-61,dragY-49,122,31,INK);
            centered(dragX,dragY-33,Core.LABELS[(int)f[item+1]].split(" ")[0],13,TEAL);
            return;
        }
        InventoryPlacement.Drop drop=preview(f,item,grid,dragX,dragY,true);
        float x=grid.x+drop.col*grid.cell,y=grid.y+drop.row*grid.cell;
        float w=drop.width*grid.cell,h=drop.height*grid.cell;
        int tint=drop.fits?TEAL:RED;
        canvas.save();
        canvas.clipRect(grid.x,grid.y,grid.x+grid.cols*grid.cell,grid.y+grid.rows*grid.cell);
        panel(x+1,y+1,w-2,h-2,alpha(tint,.44f));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);
        paint.setColor(tint);
        canvas.drawRect(x+2,y+2,x+w-2,y+h-2,paint);
        paint.setStyle(Paint.Style.FILL);
        label(x+6,y+18,drop.fits?"放置":"放不下",12,WHITE);
        canvas.restore();
    }

    private void grid(int g,float x,float y,float cell,int columns,int rows,String title) {
        label(x,y-13,title,17,TEAL);
        for(int i=0;i<columns;i++) for(int j=0;j<rows;j++)
            panel(x+i*cell+1,y+j*cell+1,cell-2,cell-2,CELL);
        grids.add(new Grid(g,x,y,cell,columns,rows));
    }
    private int gridCount(float[] f,int group){
        int n=0, count=(int)f[Core.ITEM_COUNT];
        for(int i=0;i<count;i++) if((int)f[Core.ITEM_BASE+i*Core.ITEM_STRIDE+3]==group) n++;
        return n;
    }
    private Grid byIndex(int g){ for(Grid grid:grids) if(grid.index==g) return grid; return null; }

    private void warehouse(float[] f,float l,float t){
        int used=0;
        for(int i=0;i<(int)f[Core.ITEM_COUNT];i++){
            int o=Core.ITEM_BASE+Core.ITEM_STRIDE*i;
            if(f[o+3]==4) used+=(int)f[o+6]*(int)f[o+7];
        }
        final int rowsPerPage=8;
        final int pages=Math.max(1,(Core.LOCKER_ROWS+rowsPerPage-1)/rowsPerPage);
        if(stashPage<0) stashPage=0;
        if(stashPage>=pages) stashPage=pages-1;
        final int offset=stashPage*rowsPerPage;
        final int rows=Math.min(rowsPerPage,Core.LOCKER_ROWS-offset);
        float cell=Math.min(48f,Math.min(760f/Core.LOCKER_COLS,430f/rowsPerPage));
        float gx=l+24, gy=t+195;
        float rx=gx+Core.LOCKER_COLS*cell+18, ry=t+100, rw=l+1136-rx;
        panel(rx,ry,rw,t+640-ry,CELL);
        label(l+24,t+100,"仓库余额 "+(int)f[37]+" CR",18,GOLD);
        label(l+240,t+100,"占用 "+used+"/"+Core.LOCKER_CELLS+" 格",13,used>=Core.LOCKER_CELLS?RED:TEAL);
        for(int i=0;i<Core.CAT_NAMES.length;i++)
            button(l+24+i*104,t+112,96,34,Core.CAT_NAMES[i],STASH_TAB,i,0,stashTab==i);
        button(rx+18,ry+18,rw-36,40,"一键叠加",Core.MERGE_STACKS,4,0,false);
        grid(4,gx,gy,cell,Core.LOCKER_COLS,rows,"仓库网格 · 第 "+(stashPage+1)+"/"+pages+" 页");
        whX=gx;whY=gy;whCell=cell;whRows=rows;
        for(int i=0;i<(int)f[Core.ITEM_COUNT];i++){
            int o=Core.ITEM_BASE+Core.ITEM_STRIDE*i;
            if(f[o+3]!=4) continue;
            int row=(int)f[o+5];
            if(row<offset||row>=offset+rows) continue;
            int kind=(int)f[o+1];
            if(stashTab>0){
                int cat=Math.max(0,Math.min(Core.ITEM_CATEGORY.length-1,kind));
                if(Core.ITEM_CATEGORY[cat]!=stashTab-1) continue;
            }
            float x=gx+f[o+4]*cell,y=gy+(row-offset)*cell;
            float w=f[o+6]*cell,h=f[o+7]*cell;
            int tint=kind<=2?0xed433e31:kind<=7?0xed493639:0xed314653;
            panel(x+2,y+2,w-4,h-4,tint);
            band(x+3,y+3,w-6,2,((int)f[o])==selectedId?TEAL:alpha(kind<=2?GOLD:TEAL,.49f));
            Bitmap icon=itemIcon(kind);
            if(icon!=null){
                float iw=Math.min(w,h)*.62f;
                canvas.drawBitmap(icon,null,rect(x+w*.5f-iw*.5f,y+h*.5f-iw*.5f,
                        x+w*.5f+iw*.5f,y+h*.5f+iw*.5f),null);
            }
            label(x+5,y+h-7,(int)f[o+2]>1?"×"+(int)f[o+2]:"",11,WHITE);
        }
        if(stashDragging&&stashGrabId!=0){
            int cx=(int)Math.floor((stashX-whX)/cell)-stashGripX;
            int cy=(int)Math.floor((stashY-whY)/cell)-stashGripY;
            cx=Math.max(0,Math.min(Core.LOCKER_COLS-1,cx));
            cy=Math.max(0,Math.min(whRows-1,cy));
            boolean fits=warehouseFits(f,stashGrabId,cx,cy);
            panel(gx+cx*cell+2,gy+cy*cell+2,cell-4,cell-4,fits?0x6640c8a0:0x66d05050);
            label(gx+cx*cell+5,gy+cy*cell+16,fits?"放置":"放不下",11,WHITE);
        }
        if(pages>1){
            button(gx,t+580,120,38,"上一页",STASH_PAGE,-1,0,stashPage==0);
            centered(gx+Core.LOCKER_COLS*cell*.5f,t+604,"第 "+(stashPage+1)+" / "+pages+" 页",13,DIM);
            button(gx+Core.LOCKER_COLS*cell-120,t+580,120,38,"下一页",STASH_PAGE,1,0,stashPage==pages-1);
        }
        if(selectedGrid==4&&selectedId!=0){
            int kind=itemKind(f,selectedId,4);
            boolean reserved=false;
            for(int j=0;j<(int)f[Core.ITEM_COUNT];j++){
                int k=Core.ITEM_BASE+Core.ITEM_STRIDE*j;
                if((int)f[k]==selectedId&&f[k+3]<4){reserved=true;break;}
            }
            Bitmap icon=itemIcon(kind);
            if(icon!=null) canvas.drawBitmap(icon,null,rect(rx+18,ry+78,rx+98,ry+158),null);
            label(rx+112,ry+86,kind<Core.LABELS.length?Core.LABELS[kind]:"物品",16,WHITE);
            int price=kind<Core.ITEM_PRICE.length?Core.ITEM_PRICE[kind]:0;
            label(rx+112,ry+110,"单价 "+price+" CR · 总价 "+price*(int)itemCount(f,selectedId,4)+" CR",12,DIM);
            label(rx+112,ry+134,reserved?"已预留出战":"未预留",12,reserved?TEAL:DIM);
            button(rx+18,ry+180,rw-36,44,reserved?"取消预留":"预留出战",Core.SHOP,selectedId,0,reserved);
            button(rx+18,ry+340,rw-36,40,stashRot?"拖拽：已旋转":"拖拽：原方向",STASH_ROT,0,0,stashRot);
            if(!reserved){
                button(rx+18,ry+236,(rw-44)/2f,44,"联络人直卖",Core.SHOP,selectedId,1,false);
                button(rx+26+(rw-44)/2f,ry+236,(rw-44)/2f,44,"玩家市场挂单",Core.MARKET_SELL,selectedId,0,false);
            }
            label(rx+18,ry+304,"直卖：估价×70%−5% 税",11,DIM);
            label(rx+18,ry+322,"挂单：估价×120%−3%−5%",11,DIM);
        } else {
            label(rx+18,ry+86,"点选仓库物品",14,DIM);
            label(rx+18,ry+112,"可预留 / 直卖 / 挂单",12,DIM);
            label(rx+18,ry+138,"一键叠加只合并可堆叠物品",12,DIM);
        }
        label(rx+18,ry+380,"容量按格子计算：武器 4×2，",11,DIM);
        label(rx+18,ry+398,"弹匣 1×1，护甲/背包 2×2…",11,DIM);
        label(rx+18,ry+430,"超出容量自动折算 70% CR",11,GOLD);
    }

    private boolean warehouseFits(float[] f,int id,int cx,int cy){
        int w=1,h=1;
        for(int i=0;i<(int)f[Core.ITEM_COUNT];i++){
            int o=Core.ITEM_BASE+Core.ITEM_STRIDE*i;
            if((int)f[o]==id&&f[o+3]==4){w=(int)f[o+6];h=(int)f[o+7];break;}
        }
        if(cx+w>Core.LOCKER_COLS||cy+h>whRows) return false;
        for(int i=0;i<(int)f[Core.ITEM_COUNT];i++){
            int o=Core.ITEM_BASE+Core.ITEM_STRIDE*i;
            if(f[o+3]!=4||(int)f[o]==id) continue;
            int x=(int)f[o+4],y=(int)f[o+5]-(stashPage*8),iw=(int)f[o+6],ih=(int)f[o+7];
            if(y+ih<=0||y>=whRows) continue;
            if(cx<x+iw&&cx+w>x&&cy<y+ih&&cy+h>y) return false;
        }
        return true;
    }
    private int warehouseHit(float[] f,float px,float py){
        if(whRows<=0) return 0;
        float right=whX+Core.LOCKER_COLS*whCell, bottom=whY+whRows*whCell;
        if(px<whX||py<whY||px>=right||py>=bottom) return 0;
        int cx=(int)((px-whX)/whCell);
        int cy=(int)((py-whY)/whCell)+stashPage*8;
        for(int i=0;i<(int)f[Core.ITEM_COUNT];i++){
            int o=Core.ITEM_BASE+Core.ITEM_STRIDE*i;
            if(f[o+3]!=4) continue;
            if(cx>=(int)f[o+4]&&cx<(int)f[o+4]+(int)f[o+6]&&
               cy>=(int)f[o+5]&&cy<(int)f[o+5]+(int)f[o+7]){
                stashGripX=cx-(int)f[o+4];
                stashGripY=cy-(int)f[o+5];
                return (int)f[o];
            }
        }
        return 0;
    }
    private void warehouseDrop(float[] f,float px,float py){
        if(stashGrabId==0) return;
        int cx=(int)Math.floor((px-whX)/whCell)-stashGripX;
        int cy=(int)Math.floor((py-whY)/whCell)-stashGripY+stashPage*8;
        cx=Math.max(0,Math.min(Core.LOCKER_COLS-1,cx));
        cy=Math.max(0,Math.min(Core.LOCKER_ROWS-1,cy));
        action(Core.MOVE_ITEM,0x80|(stashRot?64:0),stashGrabId,cx|(cy<<8));
        inventoryHint="";
    }

    private int itemCount(float[] f,int id,int group){
        for(int i=0;i<(int)f[Core.ITEM_COUNT];i++){
            int o=Core.ITEM_BASE+Core.ITEM_STRIDE*i;
            if((int)f[o]==id&&(int)f[o+3]==group) return (int)f[o+2];
        }
        return 1;
    }

    private void map(float[] f,float x,float y) {
        int map=(int)f[Core.MAP];
        label(x,y,Core.MAP_NAMES[map]+"  /  撤离",17,TEAL);
        String[] rules={"90 秒后开放，结束前 30 秒关闭","携带钥匙  /  剩余 "+clock(f[Core.DURATION]*.75f)+" 以内",
                "剩余守卫 "+(int)f[46]+" 名  /  最后 "+clock(f[Core.DURATION]/3),
                (int)f[Core.FIELD_FLAGS]==3?"信标已上线  /  撤离读条 7 秒":"启动供电箱，再校准勘测信标"};
        for(int i=0;i<4;i++){
            float row=y+12+i*46;
            int gate=i==0?(int)f[45]:i+1;
            panel(x,row,392,42,PANE);
            label(x+12,row+18,(gate+1)+"   "+Core.gate(f,gate),14,(((int)f[31])&(1<<gate))!=0?TEAL:WHITE);
            label(x+12,row+34,rules[i],11,DIM);
        }
        float cy=y+209;
        band(x,cy,392,192,CELL);
        float minX=f[Core.MAP_MIN_X],maxX=f[Core.MAP_MAX_X],minY=f[Core.MAP_MIN_Y],maxY=f[Core.MAP_MAX_Y];
        float spanX=Math.max(1f,maxX-minX), spanY=Math.max(1f,maxY-minY);
        drawElevation(f,x,cy);
        float[] gateX=mapGateX,gateY=mapGateY;
        for(int i=0;i<5;i++){
            int point=Core.gateOffset(i);
            gateX[i]=x+(f[point]-minX)/spanX*392;
            gateY[i]=cy+(maxY-f[point+1])/spanY*192;
        }
        drawMapZones(f,map,x,cy,gateX,gateY);
        for(int i=0;i<5;i++){
            float mx=gateX[i],my=gateY[i];
            panel(mx-8,my-8,16,16,INK);
            centered(mx,my,Integer.toString(i+1),10,(((int)f[31])&(1<<i))!=0?TEAL:GOLD);
        }
        int fieldFlags=(int)f[Core.FIELD_FLAGS];
        float[] siteX=mapSiteX,siteY=mapSiteY;
        for(int i=0;i<2;i++){
            int p=Core.FIELD_SITE_BASE+i*Core.FIELD_SITE_STRIDE;
            float sx=x+(f[p]-minX)/spanX*392,sy=cy+(maxY-f[p+1])/spanY*192;
            // Nudge device markers so they never sit on top of a gate number or each other.
            for(int pass=0;pass<3;pass++){
                boolean moved=false;
                for(int g=0;g<5;g++) if(Math.hypot(sx-gateX[g],sy-gateY[g])<22f){sy-=22f;moved=true;}
                for(int j=0;j<i;j++) if(Math.hypot(sx-siteX[j],sy-siteY[j])<22f){sx+=22f;moved=true;}
                if(!moved) break;
            }
            sx=Math.max(x+10,Math.min(x+382,sx));
            sy=Math.max(cy+10,Math.min(cy+182,sy));
            for(int j=0;j<i;j++) if(Math.hypot(sx-siteX[j],sy-siteY[j])<22f){
                // Clamping can push two markers together: separate them along the free axis.
                if(siteX[j]+22f<=x+382) sx=siteX[j]+22f; else sy=siteY[j]+22f<=cy+182?siteY[j]+22f:siteY[j]-22f;
            }
            siteX[i]=sx;siteY[i]=sy;
            panel(sx-8,sy-8,16,16,INK);
            centered(sx,sy,i==0?"电":"测",10,(fieldFlags&(1<<i))!=0?TEAL:GOLD);
        }
        float hx=x+(f[Core.HAZARD_X]-minX)/spanX*392, hy=cy+(maxY-f[Core.HAZARD_Y])/spanY*192;
        ring(hx,hy,7,0xccff9a70,1.6f);
        label(hx+10,hy+4,"辐射",10,0xccffb08f);
        float px=x+(f[2]-minX)/spanX*392,py=cy+(maxY-f[3])/spanY*192;
        ring(px,py,4,WHITE,2);
        line(px,py,px+(float)Math.cos(f[5])*14,py-(float)Math.sin(f[5])*14,WHITE,2);
    }

    /** Zone caption that steps aside when a gate marker would sit on top of it. */
    private void zoneLabel(float x,float y,String text,int size,int color,float[] markX,float[] markY){
        float px=x,py=y;
        for(int pass=0;pass<3;pass++){
            boolean moved=false;
            for(int i=0;i<markX.length;i++)
                if(Math.abs(px+text.length()*size*.5f-markX[i])<text.length()*size*.5f+10f && Math.abs(py-size*.4f-markY[i])<size+8f){
                    py-=size+10f;moved=true;
                }
            if(!moved) break;
        }
        label(px,py,text,size,color);
    }

    private void drawElevation(float[] f,float x,float y){
        float dx=392f/Core.MAP_TOPO_COLS,dy=192f/Core.MAP_TOPO_ROWS;
        for(int row=0;row<Core.MAP_TOPO_ROWS;row++) for(int col=0;col<Core.MAP_TOPO_COLS;col++){
            float z=f[Core.MAP_TOPOGRAPHY+row*Core.MAP_TOPO_COLS+col];
            if(z<-.20f) band(x+col*dx,y+row*dy,dx+.25f,dy+.25f,0xff25404c);
            else if(z>.45f){
                int t=Math.min(4,(int)(z*.40f));
                band(x+col*dx,y+row*dy,dx+.25f,dy+.25f,
                        Color.rgb(36+t*8,51+t*7,51+t*3));
            }
        }
    }

    private void drawMapZones(float[] f,int map,float x,float y,float[] markX,float[] markY){
        // Normalised helper: world meters -> schematic px, using the live map bounds.
        final float minX=f[Core.MAP_MIN_X],maxX=f[Core.MAP_MAX_X],minY=f[Core.MAP_MIN_Y],maxY=f[Core.MAP_MAX_Y];
        final float spanX=Math.max(1f,maxX-minX), spanY=Math.max(1f,maxY-minY);
        java.util.function.Function<Float,Float> sx=v->x+(v-minX)/spanX*392f;
        java.util.function.Function<Float,Float> sy=v->y+(maxY-v)/spanY*192f;
        // 0.9.0 extensions are shaded so the schematic always matches the playable bounds.
        if(map==0) panel(sx.apply(-87f),sy.apply(-66f),sx.apply(87f)-sx.apply(-87f),sy.apply(-96.2f)-sy.apply(-66f),0xff263236);
        else if(map==1) panel(sx.apply(87f),sy.apply(-66f),sx.apply(121.2f)-sx.apply(87f),sy.apply(-64.8f)-sy.apply(-66f),0xff263236);
        else panel(sx.apply(-121.2f),sy.apply(64.8f),sx.apply(-87f)-sx.apply(-121.2f),sy.apply(-64.8f)-sy.apply(64.8f),0xff263236);
        canvas.save();
        canvas.translate(sx.apply(-87f),sy.apply(66f));
        canvas.scale((sx.apply(87f)-sx.apply(-87f))/392f,(sy.apply(-66f)-sy.apply(66f))/192f);
        canvas.translate(-x,-y);
        if(map==0){
            panel(x+7,y+37,136,87,PANE);
            panel(x+154,y+69,111,53,PANE);
            panel(x+272,y+25,101,99,PANE);
            zoneLabel(x+22,y+63,"装卸场",13,DIM,markX,markY);
            zoneLabel(x+169,y+100,"泵房",13,DIM,markX,markY);
            zoneLabel(x+282,y+53,"货运区",13,DIM,markX,markY);
        } else if(map==1){
            for(int offset:MAP1_BANDS) band(x+22,y+offset,351,4,LINE);
            panel(x+287,y+135,66,37,0xff534943);
            zoneLabel(x+139,y+70,"编组股道",13,DIM,markX,markY);
            zoneLabel(x+292,y+157,"维修库",11,WHITE,markX,markY);
        } else {
            panel(x+76,y+49,241,30,0xff315968);
            panel(x+76,y+92,241,31,0xff315968);
            panel(x+320,y+72,53,41,0xff4d564d);
            zoneLabel(x+196,y+64,"北池",12,WHITE,markX,markY);
            zoneLabel(x+196,y+106,"南池",12,WHITE,markX,markY);
            zoneLabel(x+333,y+104,"机房",10,WHITE,markX,markY);
        }
        canvas.restore();
    }

    private void result(float[] f) {
        fade();
        float x=(W-560)*.5f,y=(H-392)*.5f;
        int color=f[0]==2?TEAL:f[0]==5?GOLD:RED;
        panel(x,y,560,392,INK);
        band(x,y,560,3,color);
        label(x+26,y+44,Core.MAP_NAMES[(int)f[Core.MAP]]+"  /  "+(int)f[32],15,DIM);
        headline(x+26,y+120,f[0]==2?"撤离成功":f[0]==3?"行动失败":f[0]==5?"已放弃行动":"错过撤离",46,color);
        label(x+28,y+172,f[0]==2?"入库 "+(int)f[38]+" 件   ·   估价 "+(int)f[39]+" CR"
                :f[0]==3?"身上装备与随身物资已遗失":"随身物资已遗失（装备保留）",18,WHITE);
        label(x+28,y+204,"击杀 "+(int)f[Core.KILLS]+"   ·   搜刮 "+(int)f[Core.SEARCHED]+" 处   ·   用时 "+clock(f[Core.ELAPSED]),14,DIM);
        if(f[0]==3){
            int killer=(int)f[Core.DEATH_KILLER];
            String who=killer==2?"守卫":killer==1?"拾荒者":"环境伤害";
            int part=(int)f[Core.DEATH_PART];
            label(x+28,y+234,"被击杀报告",15,WHITE);
            int dist10=Math.round(f[Core.DEATH_DISTANCE]*10f);
            if(killer!=deathKillerShown||part!=deathPartShown||dist10!=deathDistShown){
                deathKillerShown=killer; deathPartShown=part; deathDistShown=dist10;
                deathText="击杀者 "+who+"   ·   距离 "+String.format(Locale.ROOT,"%.1f m",f[Core.DEATH_DISTANCE])
                    +"   ·   "+(part<0?"死因 失血 / 辐射":"命中 "+Core.BODY_PARTS[Math.max(0,Math.min(6,part))]);
            }
            label(x+28,y+258,deathText,13,DIM);
            label(x+28,y+280,(part<0?"":"致命伤害 "+Math.round(f[Core.DEATH_DAMAGE])+"   ·   ")
                    +"本局累计受伤 "+Math.round(f[Core.DAMAGE_TAKEN]),13,DIM);
        }
        label(x+28,y+300,"回到准备区后调整物资、换图再战，或退出游戏",12,DIM);
        button(x+28,y+314,504,52,"返回准备区",Core.DEPLOY,0,0,true);
    }

    private void options() {
        band(0,0,W,H,0xb0061016);
        float height=optionsPage==4?600:582;
        float x=W/2-356,y=H/2-height*.5f;
        panel(x,y,712,height,INK);
        band(x+25,y+22,3,38,GOLD);
        headline(x+40,y+54,"设置",35,WHITE);
        button(x+250,y+23,110,42,"操作",GRAPHICS_TAB,1,0,optionsPage==1);
        button(x+366,y+23,110,42,"画面",GRAPHICS_TAB,3,0,optionsPage==3);
        button(x+482,y+23,110,42,"视听",GRAPHICS_TAB,4,0,optionsPage==4);
        button(x+598,y+23,88,42,"返回",DONE,0,0,false);
        line(x+26,y+79,x+686,y+79,LINE,1);
        if(optionsPage==4){mediaOptions(x,y);return;}
        if(optionsPage==3){graphicsOptions(x,y);return;}
        label(x+27,y+116,"键位与 HUD",19,WHITE);
        label(x+27,y+142,"拖动按键和摇杆，调整大小与透明度。",15,DIM);
        button(x+330,y+99,168,48,"高级操作",ADVANCED,0,0,false);
        button(x+508,y+99,177,48,"编辑布局",EDIT,0,0,true);
        line(x+26,y+173,x+686,y+173,LINE,1);
        tuning(x+27,y+198,"滑屏灵敏度",layout.touchGain,TOUCH);
        line(x+26,y+271,x+686,y+271,LINE,1);
        label(x+27,y+308,"陀螺仪",19,WHITE);
        if(gyroPresent) {
            String[] modes={"关闭","开镜时","始终开启"};
            for(int i=0;i<modes.length;i++) button(x+294+i*130,y+282,118,45,modes[i],GYRO,i,0,layout.gyroMode==i);
            tuning(x+27,y+344,"陀螺仪灵敏度",layout.gyroGain,GYRO_GAIN);
            button(x+27,y+403,179,43,"水平反转",INVERT_GYRO,0,0,layout.invertGyroX);
            button(x+220,y+403,179,43,"垂直反转",INVERT_GYRO,1,0,layout.invertGyroY);
            float gx=x+613,gy=y+392;
            panel(gx-70,gy-52,140,110,CELL);
            line(gx-47,gy,gx+47,gy,LINE,1);
            line(gx,gy-34,gx,gy+34,LINE,1);
            paint.setColor(TEAL);
            canvas.drawCircle(gx+previewYaw*43,gy-previewPitch*30,4.8f,paint);
            centered(gx,gy+43,"转动手机预览",12,DIM);
        } else label(x+295,y+308,"当前设备无陀螺仪读数",15,DIM);
        line(x+26,y+482,x+686,y+482,LINE,1);
        if(view.f[0]==1){
            button(x+27,y+501,185,58,abortArmed?"再点一次确认":"放弃战局",ABORT,0,0,abortArmed);
            label(x+232,y+535,"放弃后本局携带物资全部遗失",14,abortArmed?RED:DIM);
        } else {
            button(x+27,y+501,185,58,resetArmed?"再点一次确认":"重置存档",RESET_SAVE,0,0,resetArmed);
            label(x+232,y+535,"清空仓库、现金与预留装备",14,resetArmed?RED:DIM);
        }
        primary(x+500,y+501,185,58,"完成",DONE);
    }
    private void mediaOptions(float x,float y){
        slider(x+27,y+88,"主音量",Math.round(settings.master*100)+"%",VOL_MASTER);
        slider(x+27,y+134,"音乐",Math.round(settings.music*100)+"%",VOL_MUSIC);
        slider(x+27,y+180,"环境音",Math.round(settings.ambient*100)+"%",VOL_AMBIENT);
        slider(x+27,y+226,"音效",Math.round(settings.sfx*100)+"%",VOL_SFX);
        line(x+26,y+280,x+686,y+280,LINE,1);
        slider(x+27,y+290,"视野 FOV",Math.round(settings.fov)+"°",FOV);
        int exposureKey=Math.round(settings.exposure*100f);
        if(exposureKey!=exposureCacheKey){
            exposureCacheKey=exposureKey;
            exposureText=String.format(Locale.ROOT,"%.2f×",settings.exposure);
        }
        slider(x+27,y+336,"曝光",exposureText,EXPOSURE);
        slider(x+27,y+382,"HUD 缩放",Math.round(settings.hudScale*100)+"%",HUD_SCALE);
        crosshair(x+27,y+428);
        line(x+26,y+484,x+686,y+484,LINE,1);
        label(x+27,y+506,"音量、视野、曝光、HUD 与准星设置即时生效并自动保存。",13,DIM);
        primary(x+500,y+512,185,58,"完成",DONE);
    }
    private void crosshair(float x,float y){
        label(x,y+30,"准星",17,WHITE);
        String[] styles={"点","十字","环","无"};
        for(int i=0;i<styles.length;i++)
            button(x+203+i*76,y,72,46,styles[i],CROSS_STYLE,i,0,settings.crosshairStyle==i);
        String[] colors={"白","青","金","红"};
        button(x+520,y,120,46,"颜色 · "+colors[settings.crosshairColor],CROSS_COLOR,0,0,false);
    }
    private void slider(float x,float y,String name,String value,int command){
        label(x,y+30,name,17,WHITE);
        button(x+367,y,55,46,"−",command,-1,0,false);
        panel(x+434,y,109,46,CELL);
        centered(x+488.5f,y+23,value,16,TEAL);
        button(x+545,y,55,46,"+",command,1,0,false);
    }
    private void graphicsOptions(float x,float y){
        label(x+27,y+118,"帧率上限",20,WHITE);
        label(x+466,y+118,"当前 "+renderer.measuredFps()+" FPS",15,TEAL);
        for(int i=0;i<RenderOptions.FPS.length;i++){
            int fps=RenderOptions.FPS[i];
            button(x+27+i*111,y+133,102,46,fps==0?"自动":fps+" 帧",FPS,fps,0,frameLimit==fps);
        }
        label(x+27,y+207,"可达帧率取决于屏幕刷新率、设备性能和系统设置。",14,DIM);
        line(x+26,y+230,x+686,y+230,LINE,1);
        label(x+27,y+267,"画质",20,WHITE);
        for(int i=0;i<RenderOptions.QUALITY.length;i++){
            float xx=x+27+i*167;
            button(xx,y+283,155,50,RenderOptions.QUALITY[i],QUALITY,i,0,quality==i);
            centered(xx+77,y+353,RenderOptions.MAX_WIDTH[i]+" × "+RenderOptions.MAX_HEIGHT[i],14,DIM);
        }
        label(x+27,y+382,RenderOptions.DETAILS[quality],16,TEAL);
        label(x+27,y+408,"实际渲染  "+renderer.resolution()+"  ·  "+
                (renderer.postFailed()?"后处理 回退":renderer.postActive()?"后处理 开":"后处理 关"),14,DIM);
        line(x+26,y+430,x+686,y+430,LINE,1);
        button(x+27,y+444,210,44,"保存截图",SCREENSHOT,0,0,false);
        button(x+249,y+444,210,44,"帧率显示 "+(settings.showStats?"已开":"已关"),STATS,0,0,settings.showStats);
        button(x+471,y+444,215,44,"动态分辨率 "+(settings.autoResolution?"已开":"已关"),AUTO_RES,0,0,settings.autoResolution);
        button(x+27,y+500,250,44,"界面与反馈",INTERFACE,0,0,false);
        label(x+293,y+528,"修改即时应用并保存",13,DIM);
        primary(x+500,y+501,185,58,"完成",DONE);
    }
    private void tuning(float x,float y,String name,float gain,int command){
        label(x,y+30,name,17,WHITE);
        button(x+267,y,55,46,"−",command,-1,0,false);
        panel(x+334,y,99,46,CELL);
        centered(x+383.5f,y+23,Math.round(gain*100)+"%",17,TEAL);
        button(x+445,y,55,46,"+",command,1,0,false);
    }
    private void editor(){
        if(editorGradient==null||editorGradientW!=(int)W||editorGradientH!=(int)H){
            editorGradientW=(int)W; editorGradientH=(int)H;
            editorGradient=new RadialGradient(W*.46f,H*.45f,W*.68f,EDITOR_COLORS,
                    null,Shader.TileMode.CLAMP);
        }
        paint.setShader(editorGradient);
        canvas.drawRect(0,0,W,H,paint);
        paint.setShader(null);
        for(float x=W/2%48;x<W;x+=48) line(x,0,x,H,0x24406267,1);
        for(float y=H/2%48;y<H;y+=48) line(0,y,W,y,0x24406267,1);
        controls(view.f,true);
        float cx=W/2;
        panel(cx-296,10,592,86,INK);
        label(cx-279,34,"编辑键位",19,WHITE);
        button(cx-279,42,150,38,"预设："+PRESET_NAMES[preset],PRESET,0,0,false);
        button(cx-121,42,130,38,settings.fireMode==0?"开火：长按":"开火：点击",FIRE_MODE,0,0,false);
        button(cx+17,42,88,38,"恢复默认",RESET,0,0,false);
        button(cx+113,42,80,38,"保存",DONE,0,0,true);
        float x=cx-288,y=H-72;
        panel(x-8,y-7,592,59,INK);
        button(x,y,42,45,"‹",NEXT,-1,0,false);
        centered(x+90,y+23,ControlLayout.NAMES[selectedControl],16,TEAL);
        button(x+137,y,42,45,"›",NEXT,1,0,false);
        button(x+191,y,49,45,"−",SIZE,-1,0,false);
        centered(x+282,y+23,"大小 "+Math.round(layout.size(selectedControl)*100)+"%",13,WHITE);
        button(x+325,y,49,45,"+",SIZE,1,0,false);
        button(x+384,y,45,45,"−",ALPHA,-1,0,false);
        centered(x+478,y+23,"透明 "+Math.round(layout.opacity(selectedControl)*100)+"%",13,WHITE);
        button(x+528,y,45,45,"+",ALPHA,1,0,false);
    }

    private void toggleRow(float x,float y,float w,String label,String hint,int cmd,boolean on){
        label(x,y+20,label,16,WHITE);
        if(hint!=null) label(x,y+40,hint,11,DIM);
        button(x+w-150,y,140,42,on?"已开启":"已关闭",cmd,0,0,on);
    }
    private void moreOptions(){
        band(0,0,W,H,0xdd061016);
        float x=W/2-360,y=H/2-280;
        panel(x,y,720,560,INK);
        band(x+24,y+20,3,38,GOLD);
        headline(x+40,y+52,"高级操作",32,WHITE);
        button(x+592,y+22,100,40,"返回",DONE,0,0,false);
        line(x+24,y+78,x+696,y+78,LINE,1);
        toggleRow(x+24,y+94,672,"开火键拖动转向","开启：按住开火拖动会同时转向；关闭：开火键完全不影响瞄准（独立开关）",FIRE_DRAG,layout.fireAimDrag);
        line(x+24,y+158,x+696,y+158,LINE,1);
        label(x+24,y+188,"左右分区线",16,WHITE);
        button(x+300,y+170,54,40,"−",SPLIT,-1,0,false);
        panel(x+362,y+170,128,40,CELL);
        centered(x+426,y+190,Math.round(layout.split*100)+" %",15,TEAL);
        button(x+498,y+170,54,40,"+",SPLIT,1,0,false);
        label(x+568,y+194,"左侧为移动区",11,DIM);
        label(x+24,y+240,"摇杆死区",16,WHITE);
        button(x+300,y+222,54,40,"−",DEADZONE,-1,0,false);
        panel(x+362,y+222,128,40,CELL);
        centered(x+426,y+242,Math.round(layout.deadzone*100)+" %",15,TEAL);
        button(x+498,y+222,54,40,"+",DEADZONE,1,0,false);
        label(x+568,y+246,"越小越灵敏",11,DIM);
        label(x+24,y+292,"摇杆曲线",16,WHITE);
        button(x+300,y+270,140,44,layout.curve==0?"线性":"缓入",CURVE,0,0,layout.curve==1);
        label(x+452,y+296,"缓入更易微调方向",11,DIM);
        label(x+24,y+344,"自动疾跑",16,WHITE);
        button(x+300,y+326,150,40,layout.autoSprint?"已开启":"已关闭",AUTO_SPRINT,0,0,layout.autoSprint);
        label(x+462,y+350,"摇杆推过阈值自动疾跑",11,DIM);
        label(x+24,y+384,"疾跑阈值",15,WHITE);
        button(x+300,y+368,54,36,"−",SPRINT_THR,-1,0,false);
        panel(x+362,y+368,118,36,CELL);
        centered(x+421,y+386,Math.round(layout.sprintThreshold*100)+" %",14,TEAL);
        button(x+488,y+368,54,36,"+",SPRINT_THR,1,0,false);
        line(x+24,y+420,x+696,y+420,LINE,1);
        label(x+24,y+450,"陀螺仪死区",16,WHITE);
        button(x+300,y+432,54,40,"−",GYRO_DZ,-1,0,false);
        panel(x+362,y+432,128,40,CELL);
        centered(x+426,y+452,Math.round(layout.gyroDeadzone*1000)+" ‰",15,TEAL);
        button(x+498,y+432,54,40,"+",GYRO_DZ,1,0,false);
        line(x+24,y+480,x+696,y+480,LINE,1);
        label(x+24,y+505,"按钮功能绑定",15,WHITE);
        label(x+24,y+528,"当前："+ControlLayout.NAMES[selectedControl]+" → "+ControlLayout.BIND_NAMES[bindIndex(layout.binding(selectedControl))],13,TEAL);
        button(x+430,y+495,54,36,"‹",BIND,-1,0,false);
        button(x+494,y+495,54,36,"›",BIND,1,0,false);
        label(x+24,y+552,"提示：自动疾跑与阈值独立保存，不影响手动疾跑键",11,DIM);
    }
    private void interfaceOptions(){
        band(0,0,W,H,0xdd061016);
        float x=W/2-340,y=H/2-220;
        panel(x,y,680,440,INK);
        band(x+24,y+20,3,38,GOLD);
        headline(x+40,y+52,"界面与反馈",32,WHITE);
        button(x+556,y+22,100,40,"返回",DONE,0,0,false);
        line(x+24,y+78,x+656,y+78,LINE,1);
        toggleRow(x+24,y+94,632,"触屏上下反转","拖动上下反向（不影响陀螺仪）",INVERT_LOOK,settings.invertLookY);
        toggleRow(x+24,y+154,632,"镜头震动","受击与落地时的画面震动",SHAKE,settings.shakeEnabled);
        toggleRow(x+24,y+214,632,"伤害数字","命中时显示浮动伤害数字",DAMAGE_NUM,settings.damageNumbers);
        toggleRow(x+24,y+274,632,"受击红边","受伤时屏幕边缘泛红",HIT_TINT,settings.hitTint);
        label(x+24,y+352,"枪模晃动强度",16,WHITE);
        label(x+24,y+372,"静止呼吸浮动 + 移动 8 字晃动；开镜时幅度减半",11,DIM);
        button(x+300,y+334,54,40,"−",SWAY,-1,0,false);
        panel(x+362,y+334,128,40,CELL);
        centered(x+426,y+354,Math.round(settings.sway*100)+" %",15,TEAL);
        button(x+498,y+334,54,40,"+",SWAY,1,0,false);
        label(x+568,y+358,"0 = 关闭",11,DIM);
        label(x+24,y+400,"以上设置独立生效并自动保存；准星与 HUD 缩放在「画面」页。",12,DIM);
    }
    private static int bindIndex(int cmd){
        for(int i=0;i<ControlLayout.BINDABLE.length;i++) if(ControlLayout.BINDABLE[i]==cmd) return i;
        return 0;
    }

    private static final class Zone {
        final RectF area=new RectF();int cmd,a,b;boolean round;
        void set(float l,float t,float r,float b,int cmd,int a,int bb,boolean round){
            area.set(l,t,r,b);this.cmd=cmd;this.a=a;this.b=bb;this.round=round;
        }
        boolean hit(float x,float y){
            if(!area.contains(x,y))return false;
            return !round||Math.hypot(x-area.centerX(),y-area.centerY())<=area.width()*.5f;
        }
        boolean matches(Zone other){return other!=null&&cmd==other.cmd&&a==other.a&&b==other.b;}
    }
    private static final class Grid {
        final int index,cols,rows;final float x,y,cell;
        Grid(int i,float x,float y,float c,int w,int h){index=i;this.x=x;this.y=y;cell=c;cols=w;rows=h;}
        boolean contains(float px,float py){return px>=x&&py>=y&&px<x+cols*cell&&py<y+rows*cell;}
    }
    private int hit(float x,float y){
        for(int i=zones.size()-1;i>=0;i--) if(zones.get(i).hit(x,y)) return i;
        return -1;
    }
    private Grid hitGrid(float x,float y){
        for(Grid g:grids) if(g.contains(x,y)) return g;
        return null;
    }
    private InventoryPlacement.Drop preview(float[] f,int item,Grid grid,float x,float y,boolean drag){
        return InventoryPlacement.preview(f,item,grid.index,grid.cols,grid.rows,(x-grid.x)/grid.cell,
                (y-grid.y)/grid.cell,gripX,gripY,rotated,drag);
    }
    private void moveSelection(Grid grid,InventoryPlacement.Drop drop){
        action(Core.MOVE_ITEM,selectedGrid|(grid.index<<3)|(rotated?64:0),selectedId,drop.cell());
    }
    private void dropSelection(float[] f,float x,float y,boolean drag){
        if(selectedGrid==4){inventoryHint="仓库物品不能拖进背包，请先预留";return;}
        int item=InventoryPlacement.find(f,selectedId,selectedGrid);
        if(item<0){selectedId=0;return;}
        Grid grid=hitGrid(x,y);
        if(grid==null){inventoryHint="把物品放到一个容器内";return;}
        InventoryPlacement.Drop drop=preview(f,item,grid,x,y,drag);
        if(!drop.fits){inventoryHint="该位置放不下";return;}
        moveSelection(grid,drop);
        selectedId=0;
        inventoryHint="";
    }
    private void quickTransfer(float[] f){
        if(selectedGrid==4)return;
        if(InventoryPlacement.find(f,selectedId,selectedGrid)<0)return;
        action(Core.QUICK,selectedGrid,selectedId,0);
        selectedId=lastTappedId=0;
        inventoryHint="";
    }
    private void perform(Zone z) {
        // Only deliberate transitions (options open/close, etc.) make a sound;
        // empty/disabled taps and every inventory tick stay silent.
        if(z.cmd==ROTATE){
            float[] f=view.f;
            int item=InventoryPlacement.find(f,selectedId,selectedGrid);
            Grid grid=byIndex(selectedGrid);
            if(item>=0 && grid!=null){
                rotated=!rotated;
                InventoryPlacement.Drop drop=InventoryPlacement.preview(f,item,grid.index,grid.cols,grid.rows,
                        f[item+4],f[item+5],0,0,rotated,false);
                if(drop.fits){moveSelection(grid,drop);inventoryHint="";}
                else inventoryHint="已旋转预览，拖到合适的位置";
                lastTappedId=0;
                invalidate();
            }
            return;
        }
        if(z.cmd==QUICK){quickTransfer(view.f);invalidate();return;}
        if(z.cmd==PAGE){slotPage=Math.max(0,slotPage+z.a);return;}
        if(z.cmd==RESET_SAVE){
            if(resetArmed){resetArmed=false;action(Core.RESET_SAVE);setOptions(0);}
            else{resetArmed=true;invalidate();}
            return;
        }
        if(z.cmd==ABORT){
            if(abortArmed){abortArmed=false;action(Core.ABORT);setOptions(0);}
            else{abortArmed=true;invalidate();}
            return;
        }
        if(z.cmd==OPTIONS){setOptions(1);return;}
        if(z.cmd==EDIT){setOptions(2);return;}
        if(z.cmd==DONE){closeOptions();return;}
        if(z.cmd==GRAPHICS_TAB){setOptions(z.a);return;}
        if(z.cmd==FPS||z.cmd==QUALITY){
            if(z.cmd==FPS)frameLimit=RenderOptions.validFps(z.a);
            else quality=RenderOptions.validQuality(z.a);
            prefs.saveGraphics(frameLimit,quality);
            graphicsListener.changed(frameLimit,quality);
            invalidate();
            return;
        }
        if(z.cmd==PRESET){applyPreset((preset+1)%3);return;}
        if(z.cmd==FIRE_MODE){
            settings.fireMode=(settings.fireMode+1)&1;
            settings.save();
            invalidate();
            return;
        }
        if(z.cmd==RESET){layout.reset();preset=0;prefs.save(layout);invalidate();return;}
        if(z.cmd==NEXT){selectedControl=(selectedControl+z.a+ControlLayout.COUNT)%ControlLayout.COUNT;invalidate();return;}
        if(z.cmd==SIZE)layout.setSize(selectedControl,layout.size(selectedControl)+.10f*z.a);
        if(z.cmd==ALPHA)layout.setOpacity(selectedControl,layout.opacity(selectedControl)+.10f*z.a);
        if(z.cmd==GYRO&&gyroPresent){layout.gyroMode=z.a;resetGyroscopeDelta();}
        if(z.cmd==INVERT_GYRO){
            if(z.a==0)layout.invertGyroX=!layout.invertGyroX;
            else layout.invertGyroY=!layout.invertGyroY;
            resetGyroscopeDelta();
        }
        if(z.cmd==TOUCH)layout.touchGain=ControlLayout.clamp(layout.touchGain+.10f*z.a,.35f,2.25f);
        if(z.cmd==GYRO_GAIN)layout.gyroGain=ControlLayout.clamp(layout.gyroGain+.10f*z.a,.25f,2.75f);
        if(z.cmd==LOBBY_TAB){
            if(z.a==4){ action(Core.BAG,0,0,0); return; }
            lobbyTab=z.a;tabAnimAt=System.nanoTime();invalidate();return;
        }
        if(z.cmd==Core.INSURE_ALL){action(Core.INSURE_ALL,0,0,0);invalidate();return;}
        if(z.cmd==ADVANCED){setOptions(5);return;}
        if(z.cmd==INTERFACE){setOptions(6);return;}
        if(z.cmd==SCREENSHOT){graphicsListener.screenshot();return;}
        if(z.cmd==STATS){settings.showStats=!settings.showStats;settings.save();invalidate();return;}
        if(z.cmd==AUTO_RES){settings.autoResolution=!settings.autoResolution;settings.save();invalidate();return;}
        if(z.cmd==FIRE_DRAG){layout.fireAimDrag=!layout.fireAimDrag;prefs.save(layout);invalidate();return;}
        if(z.cmd==SPLIT){layout.split=ControlLayout.clamp(layout.split+.03f*z.a,.30f,.70f);prefs.save(layout);invalidate();return;}
        if(z.cmd==DEADZONE){layout.deadzone=ControlLayout.clamp(layout.deadzone+.02f*z.a,0f,.25f);prefs.save(layout);invalidate();return;}
        if(z.cmd==CURVE){layout.curve=layout.curve==0?1:0;prefs.save(layout);invalidate();return;}
        if(z.cmd==GYRO_DZ){layout.gyroDeadzone=ControlLayout.clamp(layout.gyroDeadzone+.006f*z.a,0f,.06f);prefs.save(layout);invalidate();return;}
        if(z.cmd==BIND){layout.cycleBinding(selectedControl,z.a);prefs.save(layout);invalidate();return;}
        if(z.cmd==INVERT_LOOK){settings.invertLookY=!settings.invertLookY;settings.save();invalidate();return;}
        if(z.cmd==SHAKE){settings.shakeEnabled=!settings.shakeEnabled;settings.save();invalidate();return;}
        if(z.cmd==DAMAGE_NUM){settings.damageNumbers=!settings.damageNumbers;settings.save();invalidate();return;}
        if(z.cmd==HIT_TINT){settings.hitTint=!settings.hitTint;settings.save();invalidate();return;}
        if(z.cmd==SWAY){settings.sway=Settings.clamp(settings.sway+.1f*z.a,0f,1.5f);settings.save();invalidate();return;}
        if(z.cmd==MARKET_TAB){marketTab=z.a;invalidate();return;}
        if(z.cmd==CONTAINER){containerFocus=z.a;invalidate();return;}
        if(z.cmd==STASH_TAB){stashTab=z.a;slotPage=0;invalidate();return;}
        if(z.cmd==STASH_SORT){stashValueSort=!stashValueSort;slotPage=0;invalidate();return;}
        if(z.cmd==STASH_PAGE){stashPage=Math.max(0,Math.min(1,stashPage+z.a));selectedId=0;invalidate();return;}
        if(z.cmd==STASH_ROT){stashRot=!stashRot;invalidate();return;}
        if(z.cmd==Core.MERGE_STACKS){
            if(z.a==9){ action(Core.MERGE_STACKS,0,0,0); action(Core.MERGE_STACKS,1,0,0); action(Core.MERGE_STACKS,2,0,0); }
            else action(Core.MERGE_STACKS,z.a,z.b,0);
            invalidate();
            return;
        }
        if(z.cmd==AUTO_SPRINT){layout.autoSprint=!layout.autoSprint;if(!layout.autoSprint)setSprint(false);prefs.save(layout);invalidate();return;}
        if(z.cmd==SPRINT_THR){layout.sprintThreshold=ControlLayout.clamp(layout.sprintThreshold+.03f*z.a,.55f,.98f);prefs.save(layout);invalidate();return;}
        if(z.cmd==HELP){helpOpen=!helpOpen;invalidate();return;}
        if(z.cmd==CROSS_STYLE){
            settings.crosshairStyle=Math.max(0,Math.min(3,z.a));
            settings.save();
            graphicsListener.settingsChanged();
            invalidate();
            return;
        }
        if(z.cmd==CROSS_COLOR){
            settings.crosshairColor=(settings.crosshairColor+1)&3;
            settings.save();
            graphicsListener.settingsChanged();
            invalidate();
            return;
        }
        if(z.cmd>=VOL_MASTER&&z.cmd<=HUD_SCALE){
            final float d=z.a;
            if(z.cmd==VOL_MASTER)settings.master=Settings.clamp(settings.master+.10f*d,0,1);
            else if(z.cmd==VOL_MUSIC)settings.music=Settings.clamp(settings.music+.10f*d,0,1);
            else if(z.cmd==VOL_AMBIENT)settings.ambient=Settings.clamp(settings.ambient+.10f*d,0,1);
            else if(z.cmd==VOL_SFX)settings.sfx=Settings.clamp(settings.sfx+.10f*d,0,1);
            else if(z.cmd==FOV)settings.fov=Settings.clamp(settings.fov+2.5f*d,Settings.FOV_MIN,Settings.FOV_MAX);
            else if(z.cmd==EXPOSURE)settings.exposure=Settings.clamp(settings.exposure+.05f*d,Settings.EXPOSURE_MIN,Settings.EXPOSURE_MAX);
            else settings.hudScale=Settings.clamp(settings.hudScale+.05f*d,Settings.HUD_MIN,Settings.HUD_MAX);
            settings.save();
            graphicsListener.settingsChanged();
            invalidate();
            return;
        }
        if(z.cmd>=SIZE){prefs.save(layout);invalidate();return;}
        if(z.cmd==Core.SPRINT){ setSprint(!sprintActive); return; }
        if(z.cmd==Core.AMMO_LOADOUT){
            settings.ammoChoice=Math.max(0,Math.min(2,z.a));
            settings.save();
            action(Core.AMMO_LOADOUT,settings.ammoChoice,0,0);
            invalidate();
            return;
        }
        if(z.cmd<ROTATE){
            if(z.cmd==Core.DEPLOY) action(Core.AMMO_LOADOUT,settings.ammoChoice,0,0);
            action(z.cmd,z.a,z.b,0);
            if(z.cmd==Core.AIM||z.cmd==Core.LOAD||z.cmd==Core.SEARCH||z.cmd==Core.MED||z.cmd==Core.BAG)
                sprintActive=false;
            if(z.cmd==Core.DEPLOY) sprintActive=false;
            return;
        }
        if(z.cmd==Core.BAG||z.cmd==Core.DEPLOY){
            selectedId=lastTappedId=0;
            inventoryHint="";
            joyX=joyY=0;move=look=trigger=-1;
        }
    }

    @Override public synchronized boolean onTouchEvent(MotionEvent e){
        int kind=e.getActionMasked(), i=e.getActionIndex(), id=e.getPointerId(i);
        if(!entered){
            if(kind==MotionEvent.ACTION_DOWN){entered=true;invalidate();}
            return true;
        }
        float px=e.getX(i)/units,py=e.getY(i)/units;
        float[] f=view.f;
        boolean menu=optionsPage!=0||f[0]!=1||f[1]>0;
        if(kind==MotionEvent.ACTION_CANCEL){ clearInput(); return true; }
        if(kind==MotionEvent.ACTION_DOWN||kind==MotionEvent.ACTION_POINTER_DOWN){
            int control=hit(px,py);
            if(menu){
                if(pointer!=-1) return true;
                pointer=id;
                pressed=control<0?null:zones.get(control);
                if(pressed!=null){pressedCmd=pressed.cmd;pressedA=pressed.a;pressedB=pressed.b;pressedAt=System.nanoTime();}
                pressX=dragX=px;
                pressY=dragY=py;
                grabbedId=0;dragging=false;
                if(optionsPage==2 && pressed!=null && pressed.cmd==SELECT_CONTROL){
                    selectedControl=editingControl=pressed.a;
                    editMoved=false;
                    controlDx=px-layout.centerX(editingControl,W);
                    controlDy=py-layout.centerY(editingControl,H);
                    invalidate();
                }
                if(optionsPage==0 && f[1]==3 && control<0){
                    stashDownX=px;stashDownY=py;stashDragging=false;stashX=px;stashY=py;
                    int hit=warehouseHit(f,px,py);
                    stashGrabId=hit;
                    if(hit!=0){selectedId=hit;selectedGrid=4;inventoryHint="";}
                    else selectedId=0;
                    invalidate();
                }
                if(optionsPage==0 && f[1]>0 && f[1]!=3 && control<0){
                    Grid g=hitGrid(px,py);
                    if(g!=null){
                        float x=(px-g.x)/g.cell,y=(py-g.y)/g.cell;
                        int o=InventoryPlacement.hit(f,g.index,x,y);
                        if(o>=0){
                            grabbedId=(int)f[o];
                            if(selectedId!=grabbedId||selectedGrid!=g.index){
                                rotated=InventoryPlacement.rotated(f,o);
                                inventoryHint="";
                            }
                            selectedId=grabbedId;selectedGrid=g.index;
                            gripX=x-f[o+4];gripY=y-f[o+5];
                        }
                    }
                    invalidate();
                }
            } else if(control>=0) {
                Zone z=zones.get(control);
                pressedCmd=z.cmd;pressedA=z.a;pressedB=z.b;pressedAt=System.nanoTime();
                if(z.cmd==Core.FIRE_DOWN){
                    setSprint(false);
                    boolean automatic=f[18]>.5f;   // current fire mode, not the weapon catalogue
                    if(settings.fireMode==1&&automatic){
                        firing=!firing;
                        action(firing?Core.FIRE_DOWN:Core.FIRE_UP);
                    } else if(settings.fireMode==1){
                        // Semi autos stay single-shot: every tap sends one complete trigger pull.
                        firing=true;
                        action(Core.FIRE_DOWN);
                        action(Core.FIRE_UP);
                        firing=false;
                    } else if(trigger==-1){trigger=id;lastFireX=px;lastFireY=py;action(Core.FIRE_DOWN);}
                } else perform(z);
            } else if(layout.movementZone(px,py,W,H) && move==-1) {
                move=id;originX=px;originY=py;
            } else if(look==-1) {
                look=id;lastLookX=px;lastLookY=py;
            }
            return true;
        }
        if(kind==MotionEvent.ACTION_MOVE) {
            for(int j=0;j<e.getPointerCount();j++){
                int finger=e.getPointerId(j);
                float x=e.getX(j)/units,y=e.getY(j)/units;
                if(finger==move) {
                    float size=layout.radius(ControlLayout.MOVE)*1.08f;
                    float dx=(x-originX)/size,dy=(y-originY)/size;
                    float len=(float)Math.hypot(dx,dy);
                    float mag=Math.max(0f,Math.min(1f,(len-layout.deadzone)/Math.max(.001f,1f-layout.deadzone)));
                    if(layout.curve==1) mag*=mag;
                    if(len>.0001f){joyX=dx/len*mag;joyY=dy/len*mag;}
                    else {joyX=joyY=0;}
                    if(layout.autoSprint){
                        if(!sprintActive&&mag>=layout.sprintThreshold) setSprint(true);
                        else if(sprintActive&&mag<Math.max(.2f,layout.sprintThreshold-.07f)) setSprint(false);
                    }
                } else if(finger==look){
                    addTouchLook(x-lastLookX,y-lastLookY);
                    lastLookX=x;lastLookY=y;
                } else if(finger==trigger){
                    if(look<0&&layout.fireAimDrag)addTouchLook(x-lastFireX,y-lastFireY);
                    lastFireX=x;lastFireY=y;
                } else if(finger==pointer){
                    dragX=x;dragY=y;
                    if(stashGrabId!=0&&Math.hypot(x-stashDownX,y-stashDownY)>9){
                        stashDragging=true;stashX=x;stashY=y;
                    }
                    if(grabbedId!=0&&Math.hypot(x-pressX,y-pressY)>7)dragging=true;
                    if(editingControl>=0 && (editMoved||Math.hypot(x-pressX,y-pressY)>4)){
                        layout.place(editingControl,x-controlDx,y-controlDy,W,H);
                        editMoved=true;
                    }
                    invalidate();
                }
            }
            return true;
        }
        if(kind==MotionEvent.ACTION_UP||kind==MotionEvent.ACTION_POINTER_UP){
            if(stashGrabId!=0){
                if(stashDragging) warehouseDrop(f,e.getX(i)/units,e.getY(i)/units);
                stashGrabId=0;stashDragging=false;
                invalidate();
            }
            if(id==move){move=-1;joyX=joyY=0;if(layout.autoSprint)setSprint(false);}
            if(id==look)look=-1;
            if(id==trigger){trigger=-1;if(settings.fireMode==0)action(Core.FIRE_UP);}
            if(id==pointer){
                pointer=-1;
                if(editingControl>=0){
                    editingControl=-1;
                    if(editMoved)prefs.save(layout);
                    pressed=null;
                    invalidate();
                    return true;
                }
                int control=hit(px,py);
                Zone released=control>=0?zones.get(control):null;
                Zone initial=pressed;
                pressed=null;
                if(initial!=null&&initial.matches(released)){perform(released);pressedCmd=-1;return true;}
                if(optionsPage!=0)return true;
                if(f[1]>0&&initial==null){
                    boolean drag=dragging||Math.hypot(px-pressX,py-pressY)>7;
                    if(grabbedId!=0){
                        if(drag){lastTappedId=0;dropSelection(f,px,py,true);}
                        else if(lastTappedId==grabbedId&&e.getEventTime()-lastTap<=330)quickTransfer(f);
                        else {lastTappedId=grabbedId;lastTap=e.getEventTime();}
                    } else if(!drag&&selectedId!=0){
                        lastTappedId=0;
                        if(hitGrid(px,py)!=null)dropSelection(f,px,py,false);
                        else if(released==null){selectedId=0;inventoryHint="";}
                    }
                }
                grabbedId=0;dragging=false;
                invalidate();
            }
            return true;
        }
        return true;
    }

    private void addTouchLook(float dx,float dy){
        lookX+=dx*.0034f*layout.touchGain;
        lookY-=dy*.00315f*layout.touchGain*(settings.invertLookY?-1f:1f);
    }

}
