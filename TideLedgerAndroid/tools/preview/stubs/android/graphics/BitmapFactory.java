package android.graphics;
import java.io.InputStream;
public class BitmapFactory {
    public static Bitmap decodeStream(InputStream in) {
        if (in instanceof android.content.res.AssetStream) {
            String path = ((android.content.res.AssetStream) in).path;
            return new Bitmap(path, 64, 64);
        }
        return null;
    }
}
