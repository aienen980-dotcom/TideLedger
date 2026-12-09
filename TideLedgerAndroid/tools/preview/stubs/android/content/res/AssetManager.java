package android.content.res;
import java.io.IOException;
import java.io.InputStream;
public class AssetManager {
    public final String root;
    public AssetManager(String root) { this.root = root; }
    public InputStream open(String path) throws IOException { return new AssetStream(root + "/" + path); }
    public android.content.res.AssetFileDescriptor openFd(String path) throws IOException { throw new IOException("not supported"); }
}
