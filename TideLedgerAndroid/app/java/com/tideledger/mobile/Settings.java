package com.tideledger.mobile;

import android.content.Context;
import android.content.SharedPreferences;

/** User-tunable audio/video/interface settings, persisted separately from the control layout. */
final class Settings {
    static final float FOV_MIN=55f, FOV_MAX=80f;
    static final float EXPOSURE_MIN=.65f, EXPOSURE_MAX=1.55f;
    static final float HUD_MIN=.85f, HUD_MAX=1.15f;

    private final SharedPreferences prefs;
    float master=1f, music=1f, ambient=1f, sfx=1f;
    float fov=63f, exposure=1f, hudScale=1f;
    int crosshairStyle=1, crosshairColor=0;
    int fireMode=0;   // 0 = hold to fire, 1 = tap to toggle
    // Interface / feedback toggles (0.14.0)
    boolean invertLookY=false;      // drag up looks down
    boolean shakeEnabled=true;      // camera shake on hits/landing
    boolean damageNumbers=true;     // floating damage numbers
    boolean hitTint=true;           // red screen edges on damage
    int ammoChoice=0;               // pre-raid ammo: 0 FMJ / 1 AP / 2 HP
    float sway=1f;                  // weapon/camera sway strength, 0 = off, 1 = default
    boolean showStats=false;        // small FPS/resolution overlay for screenshots
    boolean autoResolution=true;    // lower the render scale when the frame budget is missed

    Settings(Context context) {
        prefs=context.getSharedPreferences("settings",Context.MODE_PRIVATE);
        master=clamp(prefs.getFloat("master",master),0,1);
        music=clamp(prefs.getFloat("music",music),0,1);
        ambient=clamp(prefs.getFloat("ambient",ambient),0,1);
        sfx=clamp(prefs.getFloat("sfx",sfx),0,1);
        fov=clamp(prefs.getFloat("fov",fov),FOV_MIN,FOV_MAX);
        exposure=clamp(prefs.getFloat("exposure",exposure),EXPOSURE_MIN,EXPOSURE_MAX);
        hudScale=clamp(prefs.getFloat("hudScale",hudScale),HUD_MIN,HUD_MAX);
        crosshairStyle=Math.max(0,Math.min(3,prefs.getInt("crosshairStyle",crosshairStyle)));
        crosshairColor=Math.max(0,Math.min(3,prefs.getInt("crosshairColor",crosshairColor)));
        fireMode=Math.max(0,Math.min(1,prefs.getInt("fireMode",fireMode)));
        invertLookY=prefs.getBoolean("invertLookY",invertLookY);
        shakeEnabled=prefs.getBoolean("shakeEnabled",shakeEnabled);
        damageNumbers=prefs.getBoolean("damageNumbers",damageNumbers);
        hitTint=prefs.getBoolean("hitTint",hitTint);
        ammoChoice=Math.max(0,Math.min(2,prefs.getInt("ammoChoice",0)));
        sway=clamp(prefs.getFloat("sway",sway),0f,1.5f);
        showStats=prefs.getBoolean("showStats",showStats);
        autoResolution=prefs.getBoolean("autoResolution",autoResolution);
    }

    void save() {
        prefs.edit().putFloat("master",master).putFloat("music",music).putFloat("ambient",ambient)
                .putFloat("sfx",sfx).putFloat("fov",fov).putFloat("exposure",exposure)
                .putFloat("hudScale",hudScale).putInt("crosshairStyle",crosshairStyle)
                .putInt("crosshairColor",crosshairColor).putInt("fireMode",fireMode)
                .putBoolean("invertLookY",invertLookY).putBoolean("shakeEnabled",shakeEnabled)
                .putBoolean("damageNumbers",damageNumbers).putBoolean("hitTint",hitTint)
                .putInt("ammoChoice",ammoChoice).putFloat("sway",sway)
                .putBoolean("showStats",showStats).putBoolean("autoResolution",autoResolution).apply();
    }

    static float clamp(float value,float low,float high) {
        if(!Float.isFinite(value)) return (low+high)*.5f;
        return Math.max(low,Math.min(high,value));
    }
}
