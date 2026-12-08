package com.tideledger.mobile;

final class RenderOptions {
    static final int[] FPS={0,30,45,60,90,120};
    static final String[] QUALITY={"省电","均衡","高清","极高"};
    static final String[] DETAILS={"无后处理 · 简化材质","冷色调+泛光+软阴影 · 标准材质",
            "接触阴影+光束+色差 · 完整材质","全效果+高对比+颗粒 · 高细节"};
    static final int[] MAX_WIDTH={960,1600,1920,1920}, MAX_HEIGHT={540,800,1080,1080};
    static final int[] SHADOW={0,640,1024,1024};
    static final float[] MATERIAL_DETAIL={0,.65f,1,1};
    static final float[] PROP_RANGE={.74f,.91f,1,1.13f};

    // Post chain per quality preset. 0 keeps the inline tone mapping path for the
    // battery-saving preset and for devices where the off-screen targets fail.
    static final int[] POST={0,1,2,3};
    static final int[] SOFT_SHADOW={0,1,2,2};
    static final float[] BLOOM={0f,.72f,1.0f,1.12f};
    static final float[] BLOOM_THRESHOLD={1.2f,.90f,.84f,.80f};
    static final float[] SHARPEN={0f,.18f,.28f,.34f};
    static final float[] VIGNETTE={0f,.24f,.28f,.32f};
    static final float[] GRAIN={0f,.012f,.016f,.020f};
    static final float[] AO_SHADOW={0f,.38f,.75f,.95f};
    static final float[] GODRAY={0f,.30f,.72f,.95f};
    static final float[] SAT={1f,.80f,.76f,.73f};
    static final float[] CONTRAST={1f,1.16f,1.20f,1.24f};
    static final float[] COOL={0f,.62f,.72f,.82f};
    static final float[] LEVEL={1f,.86f,.82f,.78f};
    static final float[] CHROMA={0f,.0018f,.0026f,.0034f};

    static int validFps(int value){
        for(int cap:FPS) if(cap==value) return value;
        return 60;
    }
    /** Sustained FPS below this fraction of the target is a real miss, not jitter. */
    static int lowFpsThreshold(int targetFps){
        int target=Math.max(1,targetFps);
        return Math.max(1,Math.round(target*.92f));
    }
    /** Only severe misses at the resolution floor may drop a quality preset. */
    static int severeFpsThreshold(int targetFps){
        int target=Math.max(1,targetFps);
        return Math.max(10,Math.round(target*.50f));
    }
    static int validQuality(int value){return value>=0&&value<QUALITY.length?value:1;}
    static float renderScale(int quality,int width,int height){
        return Math.min(1f,Math.min(MAX_WIDTH[quality]/(float)width,MAX_HEIGHT[quality]/(float)height));
    }

    // Keep fractional pacing on displays whose refresh rate is not a multiple of the limit.
    static final class FramePacer {
        private final long period;
        private long next=Long.MIN_VALUE;
        FramePacer(int fps){period=fps>0?Math.round(1_000_000_000d/fps):0;}
        boolean due(long now){
            if(period==0) return true;
            if(next==Long.MIN_VALUE) next=now;
            if(now+400_000<next) return false;
            next+=period;
            if(next<now) next=now+period;
            return true;
        }
    }

    private RenderOptions(){}
}
