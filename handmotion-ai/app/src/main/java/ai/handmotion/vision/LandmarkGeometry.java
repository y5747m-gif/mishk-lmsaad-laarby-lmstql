package ai.handmotion.vision;

/**
 * Turns a raw 21-point pose into numbers a gesture can be compared against:
 * finger curl angles, pairwise distances, palm orientation, and openness.
 * Everything is relative to the palm so the same gesture works at different
 * distances and positions in the frame.
 */
public final class LandmarkGeometry {
    public static final int FEATURE_COUNT = 42;

    private LandmarkGeometry() {}

    public static float[] features(HandPose pose) {
        HandLandmark[] l = pose.landmarks;
        float scale = pose.palmScale();
        float[] f = new float[FEATURE_COUNT];
        int n = 0;
        n = writeCurl(f, n, l, HandLandmark.THUMB_CMC, HandLandmark.THUMB_MCP, HandLandmark.THUMB_IP, HandLandmark.THUMB_TIP);
        n = writeCurl(f, n, l, HandLandmark.INDEX_MCP, HandLandmark.INDEX_PIP, HandLandmark.INDEX_DIP, HandLandmark.INDEX_TIP);
        n = writeCurl(f, n, l, HandLandmark.MIDDLE_MCP, HandLandmark.MIDDLE_PIP, HandLandmark.MIDDLE_DIP, HandLandmark.MIDDLE_TIP);
        n = writeCurl(f, n, l, HandLandmark.RING_MCP, HandLandmark.RING_PIP, HandLandmark.RING_DIP, HandLandmark.RING_TIP);
        n = writeCurl(f, n, l, HandLandmark.PINKY_MCP, HandLandmark.PINKY_PIP, HandLandmark.PINKY_DIP, HandLandmark.PINKY_TIP);
        int[] tips = {4, 8, 12, 16, 20};
        for (int i = 0; i < tips.length; i++) {
            for (int j = i + 1; j < tips.length; j++) {
                f[n++] = HandLandmark.dist(l[tips[i]], l[tips[j]]) / scale;
            }
        }
        for (int tip : tips) {
            f[n++] = HandLandmark.dist(l[HandLandmark.WRIST], l[tip]) / scale;
        }
        float dx = l[HandLandmark.MIDDLE_MCP].x - l[HandLandmark.WRIST].x;
        float dy = l[HandLandmark.MIDDLE_MCP].y - l[HandLandmark.WRIST].y;
        f[n++] = (float) Math.atan2(dy, dx);
        float spread = 0f;
        for (int tip : tips) spread += HandLandmark.dist(l[HandLandmark.MIDDLE_MCP], l[tip]);
        f[n++] = spread / (tips.length * scale);
        f[n++] = l[HandLandmark.THUMB_TIP].z - l[HandLandmark.INDEX_TIP].z;
        f[n++] = l[HandLandmark.INDEX_TIP].z - l[HandLandmark.MIDDLE_TIP].z;
        f[n++] = pose.handedness == HandPose.HAND_LEFT ? -1f : 1f;
        if (n != FEATURE_COUNT) {
            throw new IllegalStateException("feature count drifted: " + n);
        }
        return f;
    }

    private static int writeCurl(float[] f, int n, HandLandmark[] l, int a, int b, int c, int d) {
        f[n++] = HandLandmark.angle(l[a], l[b], l[c]) / 180f;
        f[n++] = HandLandmark.angle(l[b], l[c], l[d]) / 180f;
        return n;
    }

    /** Mean squared distance between two feature vectors. */
    public static float distance(float[] a, float[] b) {
        float s = 0f;
        int n = Math.min(a.length, b.length);
        for (int i = 0; i < n; i++) {
            float d = a[i] - b[i];
            s += d * d;
        }
        return s / n;
    }

    /**
     * How well two poses match, 0..1. A distance of about 0.08 is a clear
     * mismatch for these normalized features; 0 is identical.
     */
    public static float similarity(float[] a, float[] b) {
        float d = distance(a, b);
        return (float) Math.exp(-d / 0.02);
    }
}
