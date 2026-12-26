package ai.handmotion.action;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.view.KeyEvent;
import android.widget.Toast;

import ai.handmotion.data.ActionSpec;

/**
 * Performs a saved action. System navigation (home, back, recents,
 * notifications, scroll) is done through the accessibility service when it
 * is running; everything else uses public intents and system services.
 */
public final class ActionExecutor {
    final Context context;
    boolean torchOn;

    public ActionExecutor(Context context) {
        this.context = context.getApplicationContext();
    }

    public Result perform(ActionSpec action) {
        if (action == null || ActionSpec.NONE.equals(action.type)) return Result.skipped("No action assigned");
        if (ActionSpec.SEQUENCE.equals(action.type)) {
            Result last = Result.ok("Sequence");
            for (ActionSpec step : action.steps) last = perform(step);
            return last;
        }
        try {
            String type = action.type;
            if (ActionSpec.LAUNCH_APP.equals(type)) return launch(action.packageName, action.label);
            if (ActionSpec.PLAY_PAUSE.equals(type)) return media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
            if (ActionSpec.NEXT.equals(type)) return media(KeyEvent.KEYCODE_MEDIA_NEXT);
            if (ActionSpec.PREVIOUS.equals(type)) return media(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
            if (ActionSpec.VOLUME_UP.equals(type)) return volume(AudioManager.ADJUST_RAISE);
            if (ActionSpec.VOLUME_DOWN.equals(type)) return volume(AudioManager.ADJUST_LOWER);
            if (ActionSpec.BRIGHTNESS_UP.equals(type)) return brightness(true);
            if (ActionSpec.BRIGHTNESS_DOWN.equals(type)) return brightness(false);
            if (ActionSpec.OPEN_CAMERA.equals(type)) return launch("android.media.action.IMAGE_CAPTURE");
            if (ActionSpec.HOME.equals(type)) return global(HandMotionAccessibilityService.GLOBAL_HOME, "Home");
            if (ActionSpec.BACK.equals(type)) return global(HandMotionAccessibilityService.GLOBAL_BACK, "Back");
            if (ActionSpec.RECENTS.equals(type)) return global(HandMotionAccessibilityService.GLOBAL_RECENTS, "Recents");
            if (ActionSpec.NOTIFICATIONS.equals(type)) return global(HandMotionAccessibilityService.GLOBAL_NOTIFICATIONS, "Notifications");
            if (ActionSpec.QUICK_SETTINGS.equals(type)) return global(HandMotionAccessibilityService.GLOBAL_QUICK_SETTINGS, "Quick settings");
            if (ActionSpec.SCROLL_UP.equals(type)) return scroll(true);
            if (ActionSpec.SCROLL_DOWN.equals(type)) return scroll(false);
            if (ActionSpec.OPEN_SETTINGS.equals(type)) return start(new Intent(Settings.ACTION_SETTINGS), "Settings");
            if (ActionSpec.OPEN_WIFI.equals(type)) return start(new Intent(Settings.ACTION_WIFI_SETTINGS), "Wi-Fi settings");
            if (ActionSpec.OPEN_BLUETOOTH.equals(type)) return start(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS), "Bluetooth settings");
            if (ActionSpec.OPEN_ACCESSIBILITY.equals(type)) return start(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), "Accessibility settings");
            if (ActionSpec.FLASHLIGHT.equals(type)) return flashlight();
            return Result.skipped("Unknown action");
        } catch (RuntimeException ex) {
            return Result.failed(ex.getMessage() == null ? "Action failed" : ex.getMessage());
        }
    }

    private Result launch(String packageName, String label) {
        Intent intent = context.getPackageManager().getLaunchIntentForPackage(packageName);
        if (intent == null) return Result.failed(label + " is not installed");
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
        return Result.ok("Opened " + label);
    }

    private Result launch(String action) {
        Intent intent = new Intent(action);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
        return Result.ok("Camera");
    }

    private Result start(Intent intent, String label) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
        return Result.ok(label);
    }

    private Result media(int key) {
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
        return Result.ok("Media");
    }

    private Result volume(int direction) {
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI);
        return Result.ok(direction == AudioManager.ADJUST_RAISE ? "Volume up" : "Volume down");
    }

    private Result brightness(boolean up) {
        if (!Settings.System.canWrite(context)) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS);
            intent.setData(Uri.parse("package:" + context.getPackageName()));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return Result.needsPermission("Allow HandMotion to change system settings, then try the gesture again.");
        }
        try {
            int current = Settings.System.getInt(context.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
            int next = Math.max(1, Math.min(255, current + (up ? 26 : -26)));
            Settings.System.putInt(context.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            Settings.System.putInt(context.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, next);
            return Result.ok(up ? "Brighter" : "Dimmer");
        } catch (SecurityException ex) {
            return Result.needsPermission("Brightness needs the system-settings permission.");
        }
    }

    private Result global(int action, String label) {
        HandMotionAccessibilityService service = HandMotionAccessibilityService.get();
        if (service == null) {
            return Result.needsPermission("Turn on HandMotion in Accessibility to use " + label.toLowerCase() + ".");
        }
        boolean ok = service.performGlobalAction(action);
        return ok ? Result.ok(label) : Result.failed(label + " was not performed");
    }

    private Result scroll(boolean up) {
        HandMotionAccessibilityService service = HandMotionAccessibilityService.get();
        if (service == null) {
            return Result.needsPermission("Turn on HandMotion in Accessibility to scroll.");
        }
        return service.scroll(up) ? Result.ok(up ? "Scrolled up" : "Scrolled down")
                : Result.failed("Nothing on screen accepted the scroll");
    }

    private Result flashlight() {
        if (Build.VERSION.SDK_INT < 23) return Result.failed("Flashlight needs Android 6 or newer");
        CameraManager cameras = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
        try {
            String id = cameras.getCameraIdList().length == 0 ? null : cameras.getCameraIdList()[0];
            if (id == null) return Result.failed("No camera for the flashlight");
            torchOn = !torchOn;
            cameras.setTorchMode(id, torchOn);
            return Result.ok(torchOn ? "Flashlight on" : "Flashlight off");
        } catch (CameraAccessException ex) {
            return Result.failed("Flashlight is unavailable");
        }
    }

    public void toast(Activity activity, Result result) {
        Toast.makeText(activity, result.message, Toast.LENGTH_SHORT).show();
    }

    public static final class Result {
        public final boolean success;
        public final boolean permissionNeeded;
        public final String message;

        private Result(boolean success, boolean permissionNeeded, String message) {
            this.success = success;
            this.permissionNeeded = permissionNeeded;
            this.message = message;
        }

        static Result ok(String message) { return new Result(true, false, message); }
        static Result failed(String message) { return new Result(false, false, message); }
        static Result skipped(String message) { return new Result(false, false, message); }
        static Result needsPermission(String message) { return new Result(false, true, message); }
    }
}
