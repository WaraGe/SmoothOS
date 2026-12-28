package android.content;

/**
 * v0.3.6: the tiny stand-in of Android's Context that PacksFsTest needs — a files directory and the assets only.
 * It lives under app/test/stand-ins so app/build.py (which compiles app/test against the real android.jar and does
 * not descend into subfolders) never sees it; tools/test.sh compiles it with the real Packs.java on a PC.
 */
public class Context {
    public static final int MODE_PRIVATE = 0;
    private final java.io.File filesDir;
    private final android.content.res.AssetManager assets;

    public Context(java.io.File filesDir, android.content.res.AssetManager assets) {
        this.filesDir = filesDir;
        this.assets = assets;
    }

    public java.io.File getFilesDir() {
        return filesDir;
    }

    public Context getApplicationContext() {
        return this;
    }

    public android.content.res.AssetManager getAssets() {
        return assets;
    }
}
