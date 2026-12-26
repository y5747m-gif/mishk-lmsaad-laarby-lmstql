package ai.handmotion.ui;

import ai.handmotion.vision.HandPose;

final class RecognitionHands {
    private RecognitionHands() {}

    static boolean allowed(String required, int handedness) {
        if (required == null || "any".equals(required)) return true;
        if ("left".equals(required)) return handedness == HandPose.HAND_LEFT;
        if ("right".equals(required)) return handedness == HandPose.HAND_RIGHT;
        return true;
    }
}

final class HandTrackerLabel {
    private HandTrackerLabel() {}

    static String hand(int handedness) {
        if (handedness == HandPose.HAND_LEFT) return "left hand";
        if (handedness == HandPose.HAND_RIGHT) return "right hand";
        return "hand";
    }
}
