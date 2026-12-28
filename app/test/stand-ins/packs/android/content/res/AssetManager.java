package android.content.res;

/** v0.3.6: the two assets Packs reads (engine.cer, engine.txt), in memory, for the JVM FakeFs test. */
public class AssetManager {
    private final java.util.Map<String, byte[]> assets = new java.util.HashMap<>();

    public void put(String name, byte[] data) {
        assets.put(name, data);
    }

    public java.io.InputStream open(String name) throws java.io.IOException {
        final byte[] b = assets.get(name);
        if (b == null) throw new java.io.IOException("asset not found: " + name);
        return new java.io.ByteArrayInputStream(b);
    }
}
