package android.view;
import android.content.Context;
import android.graphics.Canvas;
public class View {
    public static final int IMPORTANT_FOR_ACCESSIBILITY_NO = 4;
    protected final Context context;
    private int width = 2560, height = 1170;
    public View(Context context) { this.context = context; }
    public Context getContext() { return context; }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public void setSize(int w, int h) { width = w; height = h; }
    public void invalidate() {}
    public void postInvalidateOnAnimation() {}
    public void setFocusable(boolean b) {}
    public void setImportantForAccessibility(int mode) {}
    protected void onDraw(Canvas canvas) {}
    public boolean onTouchEvent(MotionEvent event) { return true; }
}
