package android.graphics;
public class LinearGradient {
    public final float x0, y0, x1, y1; public final int[] colors; public final float[] positions;
    public LinearGradient(float x0, float y0, float x1, float y1, int[] colors, float[] positions, Shader.TileMode mode) {
        this.x0 = x0; this.y0 = y0; this.x1 = x1; this.y1 = y1; this.colors = colors; this.positions = positions;
    }
}
