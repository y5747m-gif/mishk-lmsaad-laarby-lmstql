package ai.handmotion.recognition;

import java.util.ArrayList;
import java.util.List;

/**
 * The personalized classifier for one gesture.
 *
 * <p>It is a prototype model, not a claim of perfect accuracy. Each saved
 * sample becomes a prototype. At recognition time the live window is compared
 * with every prototype on four things the recording studio actually captured:
 * the mean landmark shape, the path the wrist travelled, how long it took,
 * and which hand it was. The score is the best match across prototypes, so a
 * gesture that the user performs in two slightly different ways still matches.
 *
 * <p>Training samples are never reported as a test result. The score returned
 * here is a similarity, and the Testing Lab is what turns held-out samples
 * into an accuracy number.
 */
public final class GestureModel {
    public final List<GestureSample> prototypes;
    public final float durationMeanMs;
    public final float durationSpreadMs;
    public final float pathMean;
    public final int dominantHand;

    public GestureModel(List<GestureSample> prototypes) {
        if (prototypes == null || prototypes.isEmpty()) {
            throw new IllegalArgumentException("a gesture needs at least one sample");
        }
        this.prototypes = new ArrayList<>(prototypes);
        float d = 0f;
        float p = 0f;
        int left = 0, right = 0;
        for (GestureSample s : prototypes) {
            d += s.durationMs;
            p += s.pathLength;
            if (s.frames.get(0).handedness == 1) left++;
            else right++;
        }
        durationMeanMs = d / prototypes.size();
        pathMean = p / prototypes.size();
        float var = 0f;
        for (GestureSample s : prototypes) {
            float diff = s.durationMs - durationMeanMs;
            var += diff * diff;
        }
        durationSpreadMs = (float) Math.sqrt(var / prototypes.size());
        dominantHand = left > right ? 1 : 2;
    }

    public Match score(GestureSample live) {
        float best = 0f;
        int bestIndex = 0;
        for (int i = 0; i < prototypes.size(); i++) {
            float s = compare(prototypes.get(i), live);
            if (s > best) {
                best = s;
                bestIndex = i;
            }
        }
        return new Match(best, bestIndex);
    }

    private float compare(GestureSample proto, GestureSample live) {
        float shape = ai.handmotion.vision.LandmarkGeometry.similarity(proto.meanFeatures, live.meanFeatures);
        float pathDelta = Math.abs(proto.pathLength - live.pathLength);
        float pathScore = (float) Math.exp(-pathDelta / Math.max(0.05f, proto.pathLength));
        float timeDelta = Math.abs(proto.durationMs - live.durationMs);
        float timeScore = (float) Math.exp(-timeDelta / Math.max(250f, proto.durationMs));
        float dirDelta = angleDelta(proto.directionRadians, live.directionRadians);
        float dirScore = proto.pathLength < 0.08f ? 1f : (float) Math.exp(-dirDelta / 1.2f);
        int liveHand = live.frames.get(0).handedness;
        int protoHand = proto.frames.get(0).handedness;
        float handScore = (liveHand == 0 || protoHand == 0 || liveHand == protoHand) ? 1f : 0.72f;
        return 0.46f * shape + 0.22f * pathScore + 0.16f * timeScore + 0.10f * dirScore + 0.06f * handScore;
    }

    private static float angleDelta(float a, float b) {
        float d = Math.abs(a - b) % (float) (Math.PI * 2);
        return Math.min(d, (float) (Math.PI * 2) - d);
    }

    public static final class Match {
        public final float confidence;
        public final int prototypeIndex;

        public Match(float confidence, int prototypeIndex) {
            this.confidence = confidence;
            this.prototypeIndex = prototypeIndex;
        }
    }
}
