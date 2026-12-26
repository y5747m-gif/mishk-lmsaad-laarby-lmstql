package ai.handmotion.action;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import java.util.HashMap;
import java.util.Map;

import ai.handmotion.R;
import ai.handmotion.data.ActionSpec;
import ai.handmotion.data.GestureLibrary;
import ai.handmotion.data.GestureProfile;
import ai.handmotion.data.GestureSequence;
import ai.handmotion.recognition.GestureModel;
import ai.handmotion.recognition.GestureSample;
import ai.handmotion.recognition.SequenceMatcher;
import ai.handmotion.ui.HomeActivity;
import ai.handmotion.vision.CameraController;
import ai.handmotion.vision.HandPose;
import ai.handmotion.vision.HandTracker;

/**
 * Keeps recognition running while the user is in another app. The camera
 * frames stay on device. A gesture only fires its action after it has been
 * seen the number of times the profile asks for, above the saved threshold.
 */
public final class RecognitionService extends Service implements CameraController.FrameCallback {
    public static final String ACTION_START = "ai.handmotion.START";
    public static final String ACTION_STOP = "ai.handmotion.STOP";
    private static final int NOTIFICATION_ID = 7;
    private static final String CHANNEL = "recognition";

    CameraController camera;
    private final HandTracker tracker = new HandTracker();
    private final ActionExecutor executor = new ActionExecutor(this);
    GestureLibrary library;
    private final Map<String, GestureModel> models = new HashMap<>();
    private final Map<String, SequenceMatcher> matchers = new HashMap<>();
    private final Map<String, Integer> repeats = new HashMap<>();
    private final java.util.List<ai.handmotion.recognition.LandmarkFrame> window = new java.util.ArrayList<>();
    String lastFiredId = "";
    long lastFiredAt;

    @Override public void onCreate() {
        super.onCreate();
        library = new GestureLibrary(this);
        rebuild();
        camera = new CameraController(this, this);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stop();
            return START_NOT_STICKY;
        }
        startInForeground();
        if (CameraController.hasPermission(this)) camera.start();
        return START_STICKY;
    }

    private void startInForeground() {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "Recognition", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Shown while HandMotion is watching for your gestures.");
            manager.createNotificationChannel(channel);
        }
        Intent open = new Intent(this, HomeActivity.class);
        PendingIntent pending = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        Notification notification = builder
                .setContentTitle("HandMotion is listening")
                .setContentText("Your gestures stay on this phone.")
                .setSmallIcon(R.drawable.ic_stat)
                .setContentIntent(pending)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    public void rebuild() {
        models.clear();
        if (library == null) library = new GestureLibrary(this);
        for (GestureProfile g : library.gestures()) {
            if (g.enabled && g.samples.size() >= 1) models.put(g.id, new GestureModel(g.samples));
        }
    }

    private void stop() {
        if (camera != null) camera.stop();
        stopForeground(true);
        stopSelf();
    }

    @Override public void onFrame(int[] argb, int width, int height, long timestampNanos) {
        HandPose pose = tracker.track(argb, width, height, timestampNanos);
        if (pose == null || pose.presence < 0.45f) return;
        long now = System.currentTimeMillis();
        window.add(ai.handmotion.recognition.LandmarkFrame.fromPose(pose, now));
        while (!window.isEmpty() && now - window.get(0).timeMs > 1600) window.remove(0);
        if (window.size() < 6) return;
        GestureSample live;
        try {
            live = GestureSample.analyze(window);
        } catch (IllegalArgumentException ex) {
            return;
        }
        String bestId = null;
        float best = 0f;
        for (GestureProfile g : library.gestures()) {
            if (!g.enabled) continue;
            GestureModel model = models.get(g.id);
            if (model == null) continue;
            if (!handAllowed(g.requiredHand, pose.handedness)) continue;
            float score = model.score(live).confidence;
            if (score >= g.confidenceThreshold && score > best) {
                best = score;
                bestId = g.id;
            }
        }
        if (bestId == null) return;
        if (bestId.equals(lastFiredId) && now - lastFiredAt < 900) return;
        GestureProfile profile = library.find(bestId);
        if (profile == null) return;
        int seen = repeats.containsKey(bestId) ? repeats.get(bestId) + 1 : 1;
        repeats.put(bestId, seen);
        if (seen < Math.max(1, profile.repetitionCount)) return;
        repeats.put(bestId, 0);
        lastFiredId = bestId;
        lastFiredAt = now;
        fire(profile, now);
    }

    private void fire(GestureProfile profile, long now) {
        if (profile.action != null && !ActionSpec.NONE.equals(profile.action.type)) {
            executor.perform(profile.action);
        }
        for (GestureSequence sequence : library.sequences()) {
            if (!sequence.enabled || sequence.gestureIds.isEmpty()) continue;
            if (profile.id.equals(sequence.cancelGestureId)) {
                matcher(sequence).reset();
                continue;
            }
            SequenceMatcher matcher = matcher(sequence);
            if (matcher.offer(profile.id, now, sequence.gestureIds, sequence.maxGapMs)) {
                executor.perform(sequence.action);
            }
        }
    }

    private SequenceMatcher matcher(GestureSequence sequence) {
        SequenceMatcher matcher = matchers.get(sequence.id);
        if (matcher == null) {
            matcher = new SequenceMatcher();
            matchers.put(sequence.id, matcher);
        }
        return matcher;
    }

    static boolean handAllowed(String required, int handedness) {
        if (required == null || "any".equals(required)) return true;
        if ("left".equals(required)) return handedness == ai.handmotion.vision.HandPose.HAND_LEFT;
        if ("right".equals(required)) return handedness == ai.handmotion.vision.HandPose.HAND_RIGHT;
        return true;
    }

    @Override public void onError(String message) {
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    @Override public void onDestroy() {
        if (camera != null) camera.stop();
        super.onDestroy();
    }
}
