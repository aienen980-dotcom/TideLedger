package android.content;
import java.util.HashMap;
import java.util.Map;
public class Context {
    public static final int MODE_PRIVATE = 0;
    public final String assetRoot;
    private final Map<String, SharedPreferences> stores = new HashMap<>();
    public Context(String assetRoot) { this.assetRoot = assetRoot; }
    public SharedPreferences getSharedPreferences(String name, int mode) {
        return stores.computeIfAbsent(name, k -> new SharedPreferences.Memory());
    }
    public android.content.res.AssetManager getAssets() { return new android.content.res.AssetManager(assetRoot); }
    public String getFilesDir() { return "/tmp/preview-files"; }
}
