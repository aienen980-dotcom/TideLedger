package android.graphics;
public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1;
    public enum Style { FILL, STROKE, FILL_AND_STROKE }
    public enum Align { LEFT, CENTER, RIGHT }
    public int color = 0xFF000000;
    public Style style = Style.FILL;
    public float strokeWidth = 0f, textSize = 12f;
    public Align align = Align.LEFT;
    public Typeface typeface;
    public Object shader;
    public Paint() {}
    public Paint(int flags) {}
    public void setColor(int c) { color = c; }
    public int getColor() { return color; }
    public void setStyle(Style s) { style = s; }
    public Style getStyle() { return style; }
    public void setStrokeWidth(float w) { strokeWidth = w; }
    public void setTextSize(float s) { textSize = s; }
    public void setTextAlign(Align a) { align = a; }
    public void setTypeface(Typeface t) { typeface = t; }
    public void setShader(Object s) { shader = s; }
    public void setAntiAlias(boolean b) {}
    public float ascent() { return -textSize * 0.80f; }
    public float descent() { return textSize * 0.22f; }
    public float measureText(String s) { return s == null ? 0 : s.length() * textSize * 0.6f; }
}
