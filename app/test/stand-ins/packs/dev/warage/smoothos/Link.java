package dev.warage.smoothos;

import android.content.SharedPreferences;

/**
 * v0.3.6: the handful of Link members Packs touches (preferences, the two resync calls, the choice prefix), for the
 * JVM FakeFs test. The real Link lives in app/src and is not compiled on a PC (it needs Android).
 */
final class Link {
    static final String CHOICE = "choice.";
    static SharedPreferences prefs;
    static int engineCalls, sendCalls;

    static void engine() {
        ++engineCalls;
    }

    static void send() {
        ++sendCalls;
    }

    private Link() {
    }
}
