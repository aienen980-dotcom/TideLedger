package android.graphics;
import java.io.PrintWriter;
import java.util.ArrayDeque;
import java.util.Deque;

/** Recording canvas: every draw call becomes one JSON line for the Python rasteriser. */
public class Canvas {
    public final PrintWriter out;
    private float sx = 1f, sy = 1f, tx = 0f, ty = 0f;
    private float clipL = -1e9f, clipT = -1e9f, clipR = 1e9f, clipB = 1e9f;
    private final Deque<float[]> stack = new ArrayDeque<>();

    public Canvas(PrintWriter out) { this.out = out; }

    private void emit(String json) {
        out.printf("{\"sx\":%.4f,\"sy\":%.4f,\"tx\":%.3f,\"ty\":%.3f,\"cl\":%.1f,\"ct\":%.1f,\"cr\":%.1f,\"cb\":%.1f,%s}%n",
                sx, sy, tx, ty, clipL, clipT, clipR, clipB, json);
    }
    private static String color(int c) { return String.format("\"color\":%d", c); }
    private static String shader(Paint p) {
        if (p.shader instanceof LinearGradient) {
            LinearGradient g = (LinearGradient) p.shader;
            StringBuilder c = new StringBuilder();
            for (int i = 0; i < g.colors.length; ++i) c.append(i > 0 ? "," : "").append(g.colors[i]);
            StringBuilder pos = new StringBuilder();
            if (g.positions != null) for (int i = 0; i < g.positions.length; ++i) pos.append(i > 0 ? "," : "").append(g.positions[i]);
            return String.format(",\"shader\":{\"kind\":\"linear\",\"x0\":%.1f,\"y0\":%.1f,\"x1\":%.1f,\"y1\":%.1f,\"colors\":[%s],\"pos\":[%s]}",
                    g.x0, g.y0, g.x1, g.y1, c, pos);
        }
        if (p.shader instanceof RadialGradient) {
            RadialGradient g = (RadialGradient) p.shader;
            StringBuilder c = new StringBuilder();
            for (int i = 0; i < g.colors.length; ++i) c.append(i > 0 ? "," : "").append(g.colors[i]);
            StringBuilder pos = new StringBuilder();
            if (g.positions != null) for (int i = 0; i < g.positions.length; ++i) pos.append(i > 0 ? "," : "").append(g.positions[i]);
            return String.format(",\"shader\":{\"kind\":\"radial\",\"cx\":%.1f,\"cy\":%.1f,\"rad\":%.1f,\"colors\":[%s],\"pos\":[%s]}",
                    g.cx, g.cy, g.radius, c, pos);
        }
        return "";
    }
    private static String paint(Paint p) {
        return String.format("\"color\":%d,\"stroke\":%b,\"sw\":%.2f,\"size\":%.2f,\"align\":\"%s\",\"bold\":%b%s",
                p.color, p.style != Paint.Style.FILL, p.strokeWidth, p.textSize, p.align.name(),
                p.typeface != null && p.typeface.style == Typeface.BOLD, shader(p));
    }
    private static String esc(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                default: b.append(c);
            }
        }
        return b.toString();
    }

    public void save() { stack.push(new float[]{sx, sy, tx, ty, clipL, clipT, clipR, clipB}); }
    public void restore() {
        float[] s = stack.pop();
        sx = s[0]; sy = s[1]; tx = s[2]; ty = s[3]; clipL = s[4]; clipT = s[5]; clipR = s[6]; clipB = s[7];
    }
    public void translate(float dx, float dy) { tx += dx * sx; ty += dy * sy; }
    public void scale(float x, float y) { sx *= x; sy *= y; }
    public void clipRect(float l, float t, float r, float b) {
        clipL = Math.max(clipL, l * sx + tx); clipT = Math.max(clipT, t * sy + ty);
        clipR = Math.min(clipR, r * sx + tx); clipB = Math.min(clipB, b * sy + ty);
    }
    public void drawRect(float l, float t, float r, float b, Paint p) {
        emit(String.format("\"op\":\"rect\",\"l\":%.2f,\"t\":%.2f,\"r\":%.2f,\"b\":%.2f,%s", l, t, r, b, paint(p)));
    }
    public void drawRoundRect(float l, float t, float r, float b, float rx, float ry, Paint p) {
        emit(String.format("\"op\":\"rrect\",\"l\":%.2f,\"t\":%.2f,\"r\":%.2f,\"b\":%.2f,\"rx\":%.2f,\"ry\":%.2f,%s",
                l, t, r, b, rx, ry, paint(p)));
    }
    public void drawCircle(float cx, float cy, float radius, Paint p) {
        emit(String.format("\"op\":\"circle\",\"cx\":%.2f,\"cy\":%.2f,\"rad\":%.2f,%s", cx, cy, radius, paint(p)));
    }
    public void drawLine(float x1, float y1, float x2, float y2, Paint p) {
        emit(String.format("\"op\":\"line\",\"x1\":%.2f,\"y1\":%.2f,\"x2\":%.2f,\"y2\":%.2f,%s", x1, y1, x2, y2, paint(p)));
    }
    public void drawArc(float l, float t, float r, float b, float start, float sweep, boolean useCenter, Paint p) {
        emit(String.format("\"op\":\"arc\",\"l\":%.2f,\"t\":%.2f,\"r\":%.2f,\"b\":%.2f,\"start\":%.1f,\"sweep\":%.1f,\"center\":%b,%s",
                l, t, r, b, start, sweep, useCenter, paint(p)));
    }
    public void drawText(String text, float x, float y, Paint p) {
        emit(String.format("\"op\":\"text\",\"x\":%.2f,\"y\":%.2f,\"text\":\"%s\",%s", x, y, esc(text), paint(p)));
    }
    public void drawBitmap(Bitmap bm, Rect src, RectF dst, Paint p) {
        if (bm == null || dst == null) return;
        emit(String.format("\"op\":\"bitmap\",\"src\":\"%s\",\"l\":%.2f,\"t\":%.2f,\"r\":%.2f,\"b\":%.2f",
                esc(bm.source), dst.left, dst.top, dst.right, dst.bottom));
    }
    public void drawPath(Object path, Paint p) { emit("\"op\":\"path\""); }
}
