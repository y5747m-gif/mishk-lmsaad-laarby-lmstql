package ai.handmotion.recognition;

import java.util.ArrayList;
import java.util.List;

/**
 * One take of a gesture: the landmark sequence across frames, plus the motion
 * summary derived from it (direction, speed, duration, path length).
 */
public final class GestureSample {
    public final List<LandmarkFrame> frames;
    public final long durationMs;
    public final float pathLength;
    public final float meanSpeed;
    public final float directionRadians;
    public final float[] meanFeatures;

    public GestureSample(List<LandmarkFrame> frames, long durationMs, float pathLength,
                         float meanSpeed, float directionRadians, float[] meanFeatures) {
        this.frames = frames;
        this.durationMs = durationMs;
        this.pathLength = pathLength;
        this.meanSpeed = meanSpeed;
        this.directionRadians = directionRadians;
        this.meanFeatures = meanFeatures;
    }

    public static GestureSample analyze(List<LandmarkFrame> frames) {
        if (frames == null || frames.size() < 2) {
            throw new IllegalArgumentException("a sample needs at least two frames");
        }
        long duration = Math.max(1L, frames.get(frames.size() - 1).timeMs - frames.get(0).timeMs);
        float path = 0f;
        float[] sum = null;
        for (int i = 0; i < frames.size(); i++) {
            float[] feat = ai.handmotion.vision.LandmarkGeometry.features(frames.get(i).toPose());
            if (sum == null) sum = new float[feat.length];
            for (int k = 0; k < feat.length; k++) sum[k] += feat[k];
            if (i > 0) {
                float dx = frames.get(i).xyz[0] - frames.get(i - 1).xyz[0];
                float dy = frames.get(i).xyz[1] - frames.get(i - 1).xyz[1];
                path += (float) Math.sqrt(dx * dx + dy * dy);
            }
        }
        for (int k = 0; k < sum.length; k++) sum[k] /= frames.size();
        float dx = frames.get(frames.size() - 1).xyz[0] - frames.get(0).xyz[0];
        float dy = frames.get(frames.size() - 1).xyz[1] - frames.get(0).xyz[1];
        float direction = (float) Math.atan2(dy, dx);
        float speed = path / (duration / 1000f);
        return new GestureSample(new ArrayList<>(frames), duration, path, speed, direction, sum);
    }
}
