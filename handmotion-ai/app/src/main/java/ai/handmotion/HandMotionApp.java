package ai.handmotion;

import android.app.Application;

import ai.handmotion.data.GestureLibrary;

/**
 * Opens the library once at process start so a restart reloads every saved
 * gesture, sequence, and assigned action before any screen asks for them.
 */
public final class HandMotionApp extends Application {
    private static GestureLibrary library;

    @Override public void onCreate() {
        super.onCreate();
        library = new GestureLibrary(this);
    }

    public static GestureLibrary library() {
        return library;
    }
}
