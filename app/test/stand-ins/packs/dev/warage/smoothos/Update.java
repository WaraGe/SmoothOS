package dev.warage.smoothos;

import java.io.IOException;
import java.net.HttpURLConnection;

/**
 * v0.3.6: the Update members Packs mentions (news, follow, RELEASES), for the JVM FakeFs test. No network is used
 * there; follow() only has to exist and compile.
 */
final class Update {
    static final String RELEASES = "https://api.github.com/repos/WaraGe/SmoothOS/releases/";

    static News news() {
        return null;
    }

    static HttpURLConnection follow(String url, int timeout) throws IOException {
        throw new IOException("offline: " + url);
    }

    /** v0.4.4: Packs.fetch downloads the engine through this (never called by the fake-disk test). */
    static UpdateFeed.Engine fetchEngine(String tag) {
        final UpdateFeed.Engine e = new UpdateFeed.Engine();
        e.why = "offline";
        return e;
    }

    private Update() {
    }
}
