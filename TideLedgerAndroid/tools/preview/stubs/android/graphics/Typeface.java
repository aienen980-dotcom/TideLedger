package android.graphics;
public class Typeface {
    public static final int NORMAL = 0, BOLD = 1;
    public final String name; public final int style;
    private Typeface(String n, int s) { name = n; style = s; }
    public static Typeface create(String name, int style) { return new Typeface(name, style); }
    public static Typeface DEFAULT = new Typeface("sans-serif", NORMAL);
}
