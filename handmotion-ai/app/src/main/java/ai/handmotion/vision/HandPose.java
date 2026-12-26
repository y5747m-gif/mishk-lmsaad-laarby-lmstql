package ai.handmotion.vision;

/**
 * One observed hand at one moment: 21 landmarks, which hand it is, and how
 * confident the tracker is that a hand is really there.
 */
public final class HandPose {
    public static final int HAND_UNKNOWN = 0;
    public static final int HAND_LEFT = 1;
    public static final int HAND_RIGHT = 2;

    public final HandLandmark[] landmarks;
    public final int handedness;
    public final float presence;
    public final long timestampNanos;

    public HandPose(HandLandmark[] landmarks, int handedness, float presence, long timestampNanos) {
        if (landmarks == null || landmarks.length != HandLandmark.COUNT) {
            throw new IllegalArgumentException("a hand pose needs exactly 21 landmarks");
        }
        this.landmarks = landmarks;
        this.handedness = handedness;
        this.presence = presence;
        this.timestampNanos = timestampNanos;
    }

    public HandLandmark get(int index) {
        return landmarks[index];
    }

    /** Palm size, used to make every other distance scale-invariant. */
    public float palmScale() {
        float a = HandLandmark.dist(landmarks[HandLandmark.WRIST], landmarks[HandLandmark.INDEX_MCP]);
        float b = HandLandmark.dist(landmarks[HandLandmark.WRIST], landmarks[HandLandmark.PINKY_MCP]);
        float c = HandLandmark.dist(landmarks[HandLandmark.INDEX_MCP], landmarks[HandLandmark.PINKY_MCP]);
        return Math.max(0.02f, (a + b + c) / 3f);
    }

    public float centerX() {
        float s = 0f;
        for (HandLandmark l : landmarks) s += l.x;
        return s / landmarks.length;
    }

    public float centerY() {
        float s = 0f;
        for (HandLandmark l : landmarks) s += l.y;
        return s / landmarks.length;
    }
}
