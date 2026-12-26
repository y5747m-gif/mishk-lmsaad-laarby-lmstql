package ai.handmotion.action;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.view.accessibility.AccessibilityEvent;

/**
 * The only place HandMotion touches another app. It performs the global
 * actions Android exposes to accessibility services (home, back, recents,
 * notification shade) and a straight scroll gesture. It does not read window
 * content and it does not run unless the user enables it.
 */
public final class HandMotionAccessibilityService extends AccessibilityService {
    public static final int GLOBAL_BACK = GLOBAL_ACTION_BACK;
    public static final int GLOBAL_HOME = GLOBAL_ACTION_HOME;
    public static final int GLOBAL_RECENTS = GLOBAL_ACTION_RECENTS;
    public static final int GLOBAL_NOTIFICATIONS = GLOBAL_ACTION_NOTIFICATIONS;
    public static final int GLOBAL_QUICK_SETTINGS = GLOBAL_ACTION_QUICK_SETTINGS;

    private static HandMotionAccessibilityService instance;

    public static HandMotionAccessibilityService get() {
        return instance;
    }

    @Override public void onServiceConnected() {
        instance = this;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        // Intentionally empty. Recognition does not depend on other apps' content.
    }

    @Override public void onInterrupt() {
    }

    @Override public void onDestroy() {
        if (instance == this) instance = null;
        super.onDestroy();
    }

    public boolean scroll(boolean up) {
        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        float x = width * 0.5f;
        float start = up ? height * 0.72f : height * 0.38f;
        float end = up ? height * 0.38f : height * 0.72f;
        Path path = new Path();
        path.moveTo(x, start);
        path.lineTo(x, end);
        GestureDescription.StrokeDescription stroke = new GestureDescription.StrokeDescription(path, 0, 280);
        GestureDescription gesture = new GestureDescription.Builder().addStroke(stroke).build();
        return dispatchGesture(gesture, null, null);
    }
}
