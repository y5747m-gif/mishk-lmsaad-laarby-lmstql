package ai.handmotion.ui;

import ai.handmotion.data.ActionSpec;

/** The actions a user can assign. None of these is a gesture. */
public final class ActionCatalog {
    private static final Entry[] ENTRIES = {
            new Entry("Do nothing yet", ActionSpec.NONE),
            new Entry("Open an installed app", ActionSpec.LAUNCH_APP),
            new Entry("Play or pause music", ActionSpec.PLAY_PAUSE),
            new Entry("Next track", ActionSpec.NEXT),
            new Entry("Previous track", ActionSpec.PREVIOUS),
            new Entry("Volume up", ActionSpec.VOLUME_UP),
            new Entry("Volume down", ActionSpec.VOLUME_DOWN),
            new Entry("Brighter", ActionSpec.BRIGHTNESS_UP),
            new Entry("Dimmer", ActionSpec.BRIGHTNESS_DOWN),
            new Entry("Open the camera", ActionSpec.OPEN_CAMERA),
            new Entry("Home", ActionSpec.HOME),
            new Entry("Back", ActionSpec.BACK),
            new Entry("Recent apps", ActionSpec.RECENTS),
            new Entry("Notification shade", ActionSpec.NOTIFICATIONS),
            new Entry("Quick settings", ActionSpec.QUICK_SETTINGS),
            new Entry("Scroll up", ActionSpec.SCROLL_UP),
            new Entry("Scroll down", ActionSpec.SCROLL_DOWN),
            new Entry("Open Settings", ActionSpec.OPEN_SETTINGS),
            new Entry("Wi-Fi settings", ActionSpec.OPEN_WIFI),
            new Entry("Bluetooth settings", ActionSpec.OPEN_BLUETOOTH),
            new Entry("Accessibility settings", ActionSpec.OPEN_ACCESSIBILITY),
            new Entry("Toggle flashlight", ActionSpec.FLASHLIGHT)
    };

    private ActionCatalog() {}

    public static String[] labels() {
        String[] out = new String[ENTRIES.length];
        for (int i = 0; i < ENTRIES.length; i++) out[i] = ENTRIES[i].label;
        return out;
    }

    public static ActionSpec get(int index) {
        return ActionSpec.of(ENTRIES[index].type);
    }

    private static final class Entry {
        final String label;
        final String type;
        Entry(String label, String type) { this.label = label; this.type = type; }
    }
}
