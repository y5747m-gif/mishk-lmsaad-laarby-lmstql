package ai.handmotion.vision;

/**
 * One of the 21 hand landmarks, in the MediaPipe order.
 * x and y are image-normalized (0..1, origin top-left of the analysis frame).
 * z is a relative depth, smaller meaning closer to the camera.
 */
public final class HandLandmark {
    public static final int WRIST = 0;
    public static final int THUMB_CMC = 1;
    public static final int THUMB_MCP = 2;
    public static final int THUMB_IP = 3;
    public static final int THUMB_TIP = 4;
    public static final int INDEX_MCP = 5;
    public static final int INDEX_PIP = 6;
    public static final int INDEX_DIP = 7;
    public static final int INDEX_TIP = 8;
    public static final int MIDDLE_MCP = 9;
    public static final int MIDDLE_PIP = 10;
    public static final int MIDDLE_DIP = 11;
    public static final int MIDDLE_TIP = 12;
    public static final int RING_MCP = 13;
    public static final int RING_PIP = 14;
    public static final int RING_DIP = 15;
    public static final int RING_TIP = 16;
    public static final int PINKY_MCP = 17;
    public static final int PINKY_PIP = 18;
    public static final int PINKY_DIP = 19;
    public static final int PINKY_TIP = 20;
    public static final int COUNT = 21;

    public static final String[] NAMES = {
            "wrist",
            "thumb_cmc", "thumb_mcp", "thumb_ip", "thumb_tip",
            "index_mcp", "index_pip", "index_dip", "index_tip",
            "middle_mcp", "middle_pip", "middle_dip", "middle_tip",
            "ring_mcp", "ring_pip", "ring_dip", "ring_tip",
            "pinky_mcp", "pinky_pip", "pinky_dip", "pinky_tip"
    };

    /** Bone connections used by the skeleton overlay. */
    public static final int[][] BONES = {
            {0, 1}, {1, 2}, {2, 3}, {3, 4},
            {0, 5}, {5, 6}, {6, 7}, {7, 8},
            {0, 9}, {9, 10}, {10, 11}, {11, 12},
            {0, 13}, {13, 14}, {14, 15}, {15, 16},
            {0, 17}, {17, 18}, {18, 19}, {19, 20},
            {5, 9}, {9, 13}, {13, 17}
    };

    public final float x;
    public final float y;
    public final float z;

    public HandLandmark(float x, float y, float z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public static float dist(HandLandmark a, HandLandmark b) {
        float dx = a.x - b.x;
        float dy = a.y - b.y;
        float dz = a.z - b.z;
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public static float angle(HandLandmark a, HandLandmark b, HandLandmark c) {
        float bax = a.x - b.x;
        float bay = a.y - b.y;
        float bcx = c.x - b.x;
        float bcy = c.y - b.y;
        float dot = bax * bcx + bay * bcy;
        float na = (float) Math.sqrt(bax * bax + bay * bay);
        float nc = (float) Math.sqrt(bcx * bcx + bcy * bcy);
        if (na < 1e-6f || nc < 1e-6f) return 0f;
        float cos = Math.max(-1f, Math.min(1f, dot / (na * nc)));
        return (float) Math.toDegrees(Math.acos(cos));
    }
}
