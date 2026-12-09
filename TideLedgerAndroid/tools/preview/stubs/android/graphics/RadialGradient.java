package android.graphics;
public class RadialGradient {
    public final float cx, cy, radius; public final int[] colors; public final float[] positions;
    public RadialGradient(float cx, float cy, float radius, int[] colors, float[] positions, Shader.TileMode mode) {
        this.cx = cx; this.cy = cy; this.radius = radius; this.colors = colors; this.positions = positions;
    }
}
