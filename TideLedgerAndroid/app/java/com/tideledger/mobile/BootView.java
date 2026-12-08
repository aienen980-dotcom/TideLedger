package com.tideledger.mobile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

/**
 * Opaque cold-start overlay. It stays in front of the GLSurfaceView until the
 * renderer has decoded assets, compiled programs, uploaded meshes/textures and
 * baked the default scene; the displayed stage is real readiness, not a timer.
 */
final class BootView extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bar=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface titleFace=Typeface.create("sans-serif-condensed",Typeface.BOLD);
    private final Typeface textFace=Typeface.create("sans-serif",Typeface.NORMAL);
    private String stage="正在启动引擎";
    private String error;
    private boolean ready;
    private boolean intro;
    private boolean finishing;
    private long started=SystemClock.uptimeMillis();
    private long introStart;
    private Runnable done;

    BootView(Context context){
        super(context);
        setClickable(true);
        setFocusable(true);
        paint.setColor(Color.WHITE);
        bar.setStyle(Paint.Style.STROKE);
        bar.setStrokeWidth(2f);
    }

    void stage(String value){
        if(value==null||value.equals(stage))return;
        stage=value;
        postInvalidateOnAnimation();
    }

    void error(String value){
        if(value==null||value.equals(error))return;
        error=value;
        postInvalidateOnAnimation();
    }

    /** Called only after the renderer reports a real ready frame. */
    void playIntro(Runnable after){
        if(finishing)return;
        ready=true;
        intro=true;
        introStart=SystemClock.uptimeMillis();
        done=after;
        postInvalidateOnAnimation();
        postDelayed(this::finish, 1500);
    }

    void finish(){
        if(finishing)return;
        finishing=true;
        animate().alpha(0f).setDuration(260).withEndAction(done).start();
    }

    @Override public boolean onTouchEvent(android.view.MotionEvent event){
        if(event.getActionMasked()==android.view.MotionEvent.ACTION_DOWN&&intro)finish();
        return true;
    }

    @Override protected void onDraw(Canvas canvas){
        int w=getWidth(),h=getHeight();
        canvas.drawColor(0xff081216);
        float cx=w*.5f,cy=h*.5f;
        float pulse=.72f+.28f*(float)(.5+.5*Math.sin((SystemClock.uptimeMillis()-started)/420.0));
        paint.setTypeface(titleFace);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(Math.min(w*.072f,46f));
        if(intro){
            float t=Math.min(1f,(SystemClock.uptimeMillis()-introStart)/900f);
            float ease=t*t*(3f-2f*t);
            float titleAlpha=.25f+.75f*ease;
            paint.setColor(0xffe6f1ed);
            paint.setAlpha((int)(255*titleAlpha));
            paint.setTextSize(Math.min(w*.078f,50f));
            canvas.drawText("TIDELEDGER",cx,cy-26f,paint);
            paint.setAlpha(255);
            paint.setTypeface(textFace);
            paint.setTextSize(Math.min(w*.028f,18f));
            paint.setColor(0xff78d7c4);
            canvas.drawText("潮线封锁",cx,cy+6f,paint);
            // Rail-yard sweep: a few horizontal lines and moving sleepers.
            paint.setColor(0x552f5a57);
            float lineY=cy+82f;
            for(int i=0;i<3;i++)canvas.drawLine(cx-w*.28f,lineY+i*6f,cx+w*.28f,lineY+i*6f,paint);
            paint.setColor(0xbb59c7b4);
            float sweep=cx-w*.28f+ease*w*.56f;
            canvas.drawLine(cx-w*.28f,lineY,cx+w*.28f,lineY,paint);
            for(int i=0;i<9;i++){
                float x=cx-w*.28f+(i/8f)*w*.56f;
                float a=.18f+.32f*Math.max(0f,1f-Math.abs(x-sweep)/(w*.22f));
                paint.setColor(((int)(255*a)<<24)|0x59c7b4);
                canvas.drawRect(x-1.5f,lineY-4f,x+1.5f,lineY+9f,paint);
            }
            paint.setColor(0xaebfccc8);
            paint.setTextSize(Math.min(w*.020f,14f));
            canvas.drawText("准备完成 · 进入战区   (点击跳过)",cx,lineY+36f,paint);
            if(!finishing)postInvalidateOnAnimation();
            return;
        }
        paint.setColor(0xffe6f1ed);
        paint.setAlpha(255);
        canvas.drawText("TIDELEDGER",cx,cy-26f,paint);
        paint.setTypeface(textFace);
        paint.setTextSize(Math.min(w*.027f,17f));
        paint.setColor(0xb8cdd9d5);
        canvas.drawText("潮线封锁  //  引擎预热",cx,cy+6f,paint);
        if(error!=null){
            paint.setTextSize(Math.min(w*.024f,15f));
            paint.setColor(0xffff8c7a);
            canvas.drawText("初始化失败",cx,cy+58f,paint);
            paint.setTextSize(Math.min(w*.020f,13f));
            paint.setColor(0xccd6e2de);
            canvas.drawText(error,cx,cy+82f,paint);
            return;
        }
        float bw=Math.min(w*.34f,260f),bh=3f;
        float left=cx-bw*.5f,top=cy+40f;
        bar.setColor(0x33d7e6e1);
        canvas.drawRoundRect(new RectF(left,top,left+bw,top+bh),bh*.5f,bh*.5f,bar);
        bar.setColor(0xff59c7b4);
        bar.setAlpha((int)(255*pulse));
        canvas.drawRoundRect(new RectF(left,top,left+bw*(ready?1f:.72f),top+bh),bh*.5f,bh*.5f,bar);
        paint.setTextSize(Math.min(w*.020f,14f));
        paint.setColor(0xaebfccc8);
        canvas.drawText(stage,cx,top+30f,paint);
        if(!ready)postInvalidateOnAnimation();
    }
}
