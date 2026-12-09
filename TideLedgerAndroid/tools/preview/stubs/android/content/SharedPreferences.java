package android.content;
import java.util.HashMap;
import java.util.Map;
public interface SharedPreferences {
    float getFloat(String key, float def);
    int getInt(String key, int def);
    boolean getBoolean(String key, boolean def);
    String getString(String key, String def);
    Editor edit();
    interface Editor {
        Editor putFloat(String key, float value);
        Editor putInt(String key, int value);
        Editor putBoolean(String key, boolean value);
        Editor putString(String key, String value);
        Editor remove(String key);
        Editor clear();
        void apply();
        boolean commit();
    }
    class Memory implements SharedPreferences {
        public final Map<String, Object> values = new HashMap<>();
        public float getFloat(String key, float def) { Object v = values.get(key); return v instanceof Float ? (Float) v : def; }
        public int getInt(String key, int def) { Object v = values.get(key); return v instanceof Integer ? (Integer) v : def; }
        public boolean getBoolean(String key, boolean def) { Object v = values.get(key); return v instanceof Boolean ? (Boolean) v : def; }
        public String getString(String key, String def) { Object v = values.get(key); return v instanceof String ? (String) v : def; }
        public Editor edit() {
            return new Editor() {
                public Editor putFloat(String k, float v) { values.put(k, v); return this; }
                public Editor putInt(String k, int v) { values.put(k, v); return this; }
                public Editor putBoolean(String k, boolean v) { values.put(k, v); return this; }
                public Editor putString(String k, String v) { values.put(k, v); return this; }
                public Editor remove(String k) { values.remove(k); return this; }
                public Editor clear() { values.clear(); return this; }
                public void apply() {}
                public boolean commit() { return true; }
            };
        }
    }
}
