package ai.handmotion.recognition;

import java.util.ArrayList;
import java.util.List;

/**
 * Watches a stream of recognized gestures and decides when a configured
 * sequence has been completed inside its time window.
 */
public final class SequenceMatcher {
    public static final class Step {
        public final String gestureId;
        public final long seenAtMs;

        public Step(String gestureId, long seenAtMs) {
            this.gestureId = gestureId;
            this.seenAtMs = seenAtMs;
        }
    }

    private final List<Step> progress = new ArrayList<>();

    public void reset() {
        progress.clear();
    }

    /**
     * @param expected ordered gesture ids that make up the sequence
     * @param maxGapMs maximum time allowed between consecutive gestures
     * @return true when the sequence just completed
     */
    public boolean offer(String gestureId, long nowMs, List<String> expected, long maxGapMs) {
        if (expected == null || expected.isEmpty() || gestureId == null) return false;
        if (!progress.isEmpty()) {
            long gap = nowMs - progress.get(progress.size() - 1).seenAtMs;
            if (gap > maxGapMs) progress.clear();
        }
        int want = progress.size();
        if (want < expected.size() && expected.get(want).equals(gestureId)) {
            progress.add(new Step(gestureId, nowMs));
            if (progress.size() == expected.size()) {
                progress.clear();
                return true;
            }
            return false;
        }
        progress.clear();
        if (expected.get(0).equals(gestureId)) {
            progress.add(new Step(gestureId, nowMs));
        }
        return false;
    }

    public int progressCount() {
        return progress.size();
    }
}
