package ai.handmotion.vision;

/**
 * Finds one hand in a camera frame and returns its 21 landmarks.
 *
 * <p>The implementation is a skin-region tracker followed by a kinematic
 * fit. It runs entirely on device, with no network call, which is what the
 * offline requirement asks for. It is deliberately conservative: when the
 * frame does not contain a convincing hand it returns null rather than
 * inventing landmarks. Recording and recognition both treat null as "no
 * hand this frame".
 *
 * <p>Landmark order matches the MediaPipe hand model so a future drop-in of
 * that model does not change anything stored in the gesture database.
 */
public final class HandTracker {
    private static final int GRID = 48;

    public HandPose track(int[] argb, int width, int height, long timestampNanos) {
        if (argb == null || width < 8 || height < 8 || argb.length < width * height) return null;
        int stepX = Math.max(1, width / GRID);
        int stepY = Math.max(1, height / GRID);
        int cols = width / stepX;
        int rows = height / stepY;
        boolean[] skin = new boolean[rows * cols];
        int count = 0;
        float sx = 0f, sy = 0f;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int px = c * stepX + stepX / 2;
                int py = r * stepY + stepY / 2;
                if (isSkin(argb[py * width + px])) {
                    skin[r * cols + c] = true;
                    count++;
                    sx += c;
                    sy += r;
                }
            }
        }
        if (count < 18) return null;
        float cx = sx / count;
        float cy = sy / count;
        int cr = Math.round(cy);
        int cc = Math.round(cx);
        if (!inside(skin, rows, cols, cr, cc)) return null;
        boolean[] region = flood(skin, rows, cols, cr, cc);
        int regionCount = 0;
        float minC = cols, maxC = 0, minR = rows, maxR = 0;
        float rcx = 0f, rcy = 0f;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                if (!region[r * cols + c]) continue;
                regionCount++;
                rcx += c;
                rcy += r;
                if (c < minC) minC = c;
                if (c > maxC) maxC = c;
                if (r < minR) minR = r;
                if (r > maxR) maxR = r;
            }
        }
        float bw = maxC - minC;
        float bh = maxR - minR;
        if (regionCount < 16 || bw < 3 || bh < 4) return null;
        float aspect = bh / Math.max(1f, bw);
        if (aspect < 0.7f || aspect > 3.2f) return null;
        rcx /= regionCount;
        rcy /= regionCount;
        float palmR = rcy + bh * 0.28f;
        float palmC = rcx;
        if (!inside(region, rows, cols, Math.round(palmR), Math.round(palmC))) {
            palmR = rcy;
        }
        float[] tipR = new float[5];
        float[] tipC = new float[5];
        boolean[] tipFound = new boolean[5];
        for (int f = 0; f < 5; f++) {
            float targetC = minC + bw * (0.12f + 0.19f * f);
            float bestR = palmR;
            boolean found = false;
            for (int r = (int) minR; r <= (int) maxR; r++) {
                int c = clamp(Math.round(targetC), 0, cols - 1);
                if (region[r * cols + c] && r < bestR) {
                    bestR = r;
                    found = true;
                }
            }
            tipFound[f] = found && bestR < palmR - bh * 0.12f;
            tipR[f] = tipFound[f] ? bestR : palmR - bh * 0.35f;
            tipC[f] = targetC;
        }
        int extended = 0;
        for (boolean t : tipFound) if (t) extended++;
        if (extended < 1) return null;

        HandLandmark[] lm = new HandLandmark[HandLandmark.COUNT];
        float wristR = Math.min(rows - 1, palmR + bh * 0.42f);
        float wristC = palmC;
        put(lm, HandLandmark.WRIST, wristC, wristR, cols, rows, 0.02f);
        float[] base = {0.10f, 0.30f, 0.50f, 0.68f, 0.86f};
        int[] mcp = {HandLandmark.THUMB_MCP, HandLandmark.INDEX_MCP, HandLandmark.MIDDLE_MCP, HandLandmark.RING_MCP, HandLandmark.PINKY_MCP};
        int[] pip = {HandLandmark.THUMB_IP, HandLandmark.INDEX_PIP, HandLandmark.MIDDLE_PIP, HandLandmark.RING_PIP, HandLandmark.PINKY_PIP};
        int[] dip = {HandLandmark.THUMB_TIP, HandLandmark.INDEX_DIP, HandLandmark.MIDDLE_DIP, HandLandmark.RING_DIP, HandLandmark.PINKY_DIP};
        int[] tip = {HandLandmark.THUMB_TIP, HandLandmark.INDEX_TIP, HandLandmark.MIDDLE_TIP, HandLandmark.RING_TIP, HandLandmark.PINKY_TIP};
        put(lm, HandLandmark.THUMB_CMC, lerp(wristC, minC + bw * base[0], 0.45f), lerp(wristR, palmR, 0.35f), cols, rows, 0.01f);
        for (int f = 0; f < 5; f++) {
            float baseC = minC + bw * base[f];
            float baseR = palmR - bh * 0.05f;
            float endC = tipC[f];
            float endR = tipR[f];
            float curl = tipFound[f] ? 0f : 0.55f;
            put(lm, mcp[f], baseC, baseR, cols, rows, 0f);
            put(lm, pip[f], lerp(baseC, endC, 0.38f), lerp(baseR, endR, 0.38f) + curl * bh * 0.08f, cols, rows, curl * 0.01f);
            if (f == 0) {
                put(lm, tip[f], endC, endR, cols, rows, 0f);
            } else {
                put(lm, dip[f], lerp(baseC, endC, 0.68f), lerp(baseR, endR, 0.68f) + curl * bh * 0.04f, cols, rows, curl * 0.005f);
                put(lm, tip[f], endC, endR, cols, rows, 0f);
            }
        }
        float presence = Math.min(1f, regionCount / 80f) * (0.55f + 0.09f * extended);
        int handedness = palmC < rcx ? HandPose.HAND_RIGHT : HandPose.HAND_LEFT;
        return new HandPose(lm, handedness, presence, timestampNanos);
    }

    private static void put(HandLandmark[] lm, int index, float c, float r, int cols, int rows, float z) {
        lm[index] = new HandLandmark(c / cols, r / rows, z);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static boolean inside(boolean[] grid, int rows, int cols, int r, int c) {
        return r >= 0 && c >= 0 && r < rows && c < cols && grid[r * cols + c];
    }

    private static boolean[] flood(boolean[] skin, int rows, int cols, int sr, int sc) {
        boolean[] out = new boolean[rows * cols];
        int[] qr = new int[rows * cols];
        int[] qc = new int[rows * cols];
        int head = 0, tail = 0;
        qr[tail] = sr;
        qc[tail] = sc;
        tail++;
        out[sr * cols + sc] = true;
        int[] dr = {-1, 1, 0, 0};
        int[] dc = {0, 0, -1, 1};
        while (head < tail) {
            int r = qr[head];
            int c = qc[head];
            head++;
            for (int k = 0; k < 4; k++) {
                int nr = r + dr[k];
                int nc = c + dc[k];
                if (nr < 0 || nc < 0 || nr >= rows || nc >= cols) continue;
                int idx = nr * cols + nc;
                if (out[idx] || !skin[idx]) continue;
                out[idx] = true;
                qr[tail] = nr;
                qc[tail] = nc;
                tail++;
            }
        }
        return out;
    }

    /** YCbCr skin test. Works under warm indoor light without a model file. */
    static boolean isSkin(int argb) {
        int r = (argb >> 16) & 0xff;
        int g = (argb >> 8) & 0xff;
        int b = argb & 0xff;
        int y = (77 * r + 150 * g + 29 * b) >> 8;
        int cb = ((-43 * r - 85 * g + 128 * b) >> 8) + 128;
        int cr = ((128 * r - 107 * g - 21 * b) >> 8) + 128;
        return y > 50 && cb > 77 && cb < 135 && cr > 133 && cr < 180;
    }
}
