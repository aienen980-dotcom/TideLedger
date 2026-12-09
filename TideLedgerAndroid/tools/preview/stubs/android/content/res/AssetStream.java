package android.content.res;
import java.io.ByteArrayInputStream;
public class AssetStream extends ByteArrayInputStream {
    public final String path;
    public AssetStream(String path) { super(new byte[0]); this.path = path; }
}
