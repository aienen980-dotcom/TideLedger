package com.tideledger.mobile;

final class ControlLayout {
    static final int MOVE=0, FIRE=1, AIM=2, RELOAD=3, SEARCH=4, MEDICAL=5, CROUCH=6, SPRINT=7, BAG=8, JUMP=9;
    static final int COUNT=10, GYRO_OFF=0, GYRO_AIM=1, GYRO_ON=2;
    static final String[] NAMES={"移动","开火","开镜","装填","交互","医疗","蹲伏","奔跑","背包","跳跃"};

    // Rebindable action palette. Values mirror Core command ids, kept local so host unit tests
    // can load this class without touching the native bridge.
    static final int[] BINDABLE={4,3,6,7,8,9,10,2,35,36};   // ..., AUTO_MED, JUMP
    static final String[] BIND_NAMES={"开火","开镜","装填","交互","医疗","蹲伏","奔跑","背包","自动用药","跳跃"};
    private static final int[] DEFAULT_BIND={0,4,3,6,7,8,9,10,2,36};

    // Anchor distances are specified in a 720-unit safe screen. Edited positions are normalized.
    private static final float[][] DEFAULTS={{132,186,58},{94,266,47},{207,319,39},{188,172,37},
        {93,398,37},{281,130,33},{88,141,36},{251,165,35},{78,105,34},{150,240,38}};
    private final float[] x=new float[COUNT],y=new float[COUNT],size=new float[COUNT],opacity=new float[COUNT];
    private final int[] binding=new int[COUNT];
    float touchGain=1f, gyroGain=.85f, gyroDeadzone=.012f;
    int gyroMode=GYRO_OFF;
    boolean invertGyroX,invertGyroY;
    /** Fire button drag also turns the camera. Off by default: firing must not move the aim. */
    boolean fireAimDrag=false;
    /** Fraction of the screen width that belongs to the movement half. */
    float split=.45f;
    /** Joystick dead zone and response curve (0 linear, 1 ease-in). */
    float deadzone=.08f;
    int curve=0;
    /** Auto sprint: pushing the stick past the threshold sprints without the sprint button. */
    boolean autoSprint=false;
    float sprintThreshold=.82f;

    ControlLayout(){ reset(); }
    void reset(){
        for(int i=0;i<COUNT;i++) {x[i]=-1;y[i]=-1;size[i]=1f;opacity[i]=.83f;binding[i]=DEFAULT_BIND[i];}
        touchGain=1f; gyroGain=.85f; gyroDeadzone=.012f; gyroMode=GYRO_OFF;
        invertGyroX=false; invertGyroY=false; fireAimDrag=false; split=.45f; deadzone=.08f; curve=0;
        autoSprint=false; sprintThreshold=.82f;
    }

    static float clamp(float v,float low,float high){
        if(!Float.isFinite(v)) return low;
        return Math.max(low,Math.min(high,v));
    }
    float radius(int control){return DEFAULTS[control][2]*size[control];}
    float size(int control){return size[control];}
    float opacity(int control){return opacity[control];}
    float savedX(int control){return x[control];}
    float savedY(int control){return y[control];}
    int binding(int control){return binding[control];}
    void setBinding(int control,int value){if(control!=MOVE) binding[control]=value;}
    void cycleBinding(int control,int dir){
        if(control==MOVE) return;
        int at=0;
        for(int i=0;i<BINDABLE.length;i++) if(BINDABLE[i]==binding[control]) {at=i;break;}
        at=(at+(dir>0?1:BINDABLE.length-1))%BINDABLE.length;
        binding[control]=BINDABLE[at];
    }

    float centerX(int control,float width){
        float inset=radius(control)+16;
        float original=control==MOVE||control==SPRINT ? DEFAULTS[control][0] : width-DEFAULTS[control][0];
        return clamp(x[control]<0?original:x[control]*width,inset,width-inset);
    }
    float centerY(int control,float height){
        float inset=radius(control)+13;
        float original=control==BAG?DEFAULTS[control][1]:height-DEFAULTS[control][1];
        return clamp(y[control]<0?original:y[control]*height,inset,height-inset);
    }
    void place(int control,float px,float py,float width,float height){
        if(width<=0||height<=0)return;
        x[control]=clamp(px/width,0,1);
        y[control]=clamp(py/height,0,1);
    }
    void setSize(int control,float value){size[control]=clamp(value,.74f,1.56f);}
    void setOpacity(int control,float value){opacity[control]=clamp(value,.28f,1);}
    void restore(int control,float px,float py,float s,float alpha){
        x[control]=clamp(px,-1,1);y[control]=clamp(py,-1,1);
        setSize(control,s);setOpacity(control,alpha);
    }
    boolean movementZone(float px,float py,float width,float height){
        float cx=centerX(MOVE,width),cy=centerY(MOVE,height);
        if(x[MOVE]<0&&y[MOVE]<0) return px<width*split;
        float reach=Math.max(122f,radius(MOVE)+67f);
        return Math.hypot(px-cx,py-cy)<=reach;
    }

    // Device X points up and device Y points left after the physical quarter-turn for ROTATION_90.
    static void gyroDelta(float wx,float wy,int rotation,float dt,float gain,boolean invertX,boolean invertY,float[] output){
        if(!(dt>0&&dt<=.10f)||!Float.isFinite(wx)||!Float.isFinite(wy)){
            output[0]=output[1]=0;
            return;
        }
        float sx=wx,sy=wy;
        switch(rotation){
            case 1: sx=-wy;sy=wx;break;
            case 2: sx=-wx;sy=-wy;break;
            case 3: sx=wy;sy=-wx;break;
            default: break;
        }
        output[0]=removeDrift(sy)*dt*gain*(invertX?1:-1);
        output[1]=removeDrift(sx)*dt*gain*(invertY?-1:1);
    }
    /** Extra dead zone applied on top of the raw gyro delta. */
    void applyGyroDeadzone(float[] io){
        float dz=clamp(gyroDeadzone,0f,.06f);
        float m=(float)Math.hypot(io[0],io[1]);
        if(m<=dz){io[0]=io[1]=0;return;}
        float scale=(m-dz)/m;
        io[0]*=scale; io[1]*=scale;
    }

    private static float removeDrift(float rate){
        return Math.copySign(Math.max(0,Math.abs(rate)-.012f),rate);
    }
}
