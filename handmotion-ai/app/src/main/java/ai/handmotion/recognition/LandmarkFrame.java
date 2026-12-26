package ai.handmotion.recognition;

import ai.handmotion.vision.HandLandmark;
import ai.handmotion.vision.HandPose;

/** One recorded frame: 21 landmarks plus when it was captured. */
public final class LandmarkFrame {
    public final float[] xyz;
    public final long timeMs;
    public final int handedness;

    public LandmarkFrame(float[] xyz, long timeMs, int handedness) {
        this.xyz = xyz;
        this.timeMs = timeMs;
        this.handedness = handedness;
    }

    public static LandmarkFrame fromPose(HandPose pose, long timeMs) {
        float[] xyz = new float[HandLandmark.COUNT * 3];
        for (int i = 0; i < HandLandmark.COUNT; i++) {
            xyz[i * 3] = pose.landmarks[i].x;
            xyz[i * 3 + 1] = pose.landmarks[i].y;
            xyz[i * 3 + 2] = pose.landmarks[i].z;
        }
        return new LandmarkFrame(xyz, timeMs, pose.handedness);
    }

    public HandPose toPose() {
        HandLandmark[] lm = new HandLandmark[HandLandmark.COUNT];
        for (int i = 0; i < HandLandmark.COUNT; i++) {
            lm[i] = new HandLandmark(xyz[i * 3], xyz[i * 3 + 1], xyz[i * 3 + 2]);
        }
        return new HandPose(lm, handedness, 1f, timeMs * 1_000_000L);
    }
}
