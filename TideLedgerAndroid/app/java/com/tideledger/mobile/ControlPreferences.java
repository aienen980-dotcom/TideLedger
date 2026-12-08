package com.tideledger.mobile;

import android.content.Context;
import android.content.SharedPreferences;

final class ControlPreferences {
    private final SharedPreferences prefs;
    ControlPreferences(Context ctx){prefs=ctx.getSharedPreferences("control-layout",Context.MODE_PRIVATE);}
    void load(ControlLayout layout){
        layout.touchGain=ControlLayout.clamp(prefs.getFloat("touch",1f),.35f,2.25f);
        layout.gyroGain=ControlLayout.clamp(prefs.getFloat("gyroGain",.85f),.25f,2.75f);
        layout.gyroDeadzone=ControlLayout.clamp(prefs.getFloat("gyroDeadzone",.012f),0f,.06f);
        layout.gyroMode=Math.max(0,Math.min(2,prefs.getInt("gyroMode",0)));
        layout.invertGyroX=prefs.getBoolean("invertGyroX",false);
        layout.invertGyroY=prefs.getBoolean("invertGyroY",false);
        layout.fireAimDrag=prefs.getBoolean("fireAimDrag",false);
        layout.split=ControlLayout.clamp(prefs.getFloat("split",.45f),.30f,.70f);
        layout.deadzone=ControlLayout.clamp(prefs.getFloat("deadzone",.08f),0f,.25f);
        layout.curve=Math.max(0,Math.min(1,prefs.getInt("curve",0)));
        layout.autoSprint=prefs.getBoolean("autoSprint",false);
        layout.sprintThreshold=ControlLayout.clamp(prefs.getFloat("sprintThreshold",.82f),.55f,.98f);
        for (int i=0;i<ControlLayout.COUNT;i++){
            layout.restore(i,prefs.getFloat("x"+i,-1),prefs.getFloat("y"+i,-1),
                    prefs.getFloat("size"+i,1),prefs.getFloat("opacity"+i,.83f));
            int bind=prefs.getInt("bind"+i,layout.binding(i));
            layout.setBinding(i,bind);
        }
    }
    void save(ControlLayout layout){
        SharedPreferences.Editor edit=prefs.edit().putFloat("touch",layout.touchGain)
                .putFloat("gyroGain",layout.gyroGain).putInt("gyroMode",layout.gyroMode)
                .putFloat("gyroDeadzone",layout.gyroDeadzone)
                .putBoolean("invertGyroX",layout.invertGyroX)
                .putBoolean("invertGyroY",layout.invertGyroY)
                .putBoolean("fireAimDrag",layout.fireAimDrag)
                .putFloat("split",layout.split)
                .putFloat("deadzone",layout.deadzone)
                .putInt("curve",layout.curve)
                .putBoolean("autoSprint",layout.autoSprint)
                .putFloat("sprintThreshold",layout.sprintThreshold);
        for(int i=0;i<ControlLayout.COUNT;i++){
            edit.putFloat("x"+i,layout.savedX(i)).putFloat("y"+i,layout.savedY(i))
                    .putFloat("size"+i,layout.size(i)).putFloat("opacity"+i,layout.opacity(i))
                    .putInt("bind"+i,layout.binding(i));
        }
        edit.apply();
    }
    int fps(){return RenderOptions.validFps(prefs.getInt("fps",60));}
    int quality(){return RenderOptions.validQuality(prefs.getInt("quality",1));}
    void saveGraphics(int fps,int quality){
        prefs.edit().putInt("fps",fps).putInt("quality",quality).apply();
    }
    int visualRevision(){return prefs.getInt("visualRevision",0);}
    void saveVisualRevision(int revision){prefs.edit().putInt("visualRevision",revision).apply();}
}
