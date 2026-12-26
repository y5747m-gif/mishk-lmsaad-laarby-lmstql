package ai.handmotion.ui;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import ai.handmotion.data.GestureLibrary;
import ai.handmotion.data.GestureProfile;
import ai.handmotion.recognition.GestureModel;
import ai.handmotion.recognition.GestureSample;
import ai.handmotion.recognition.LandmarkFrame;
import ai.handmotion.vision.CameraController;
import ai.handmotion.vision.HandPose;
import ai.handmotion.vision.HandTracker;

/**
 * Testing lab. A gesture is scored against held-out attempts, never graded
 * 100% because its own training samples look like themselves.
 */
public final class LabActivity extends Activity implements CameraController.FrameCallback {
    GestureLibrary library;
    GestureProfile selected;
    CameraController camera;
    private final HandTracker tracker = new HandTracker();
    SkeletonView skeleton;
    TextView readout;
    TextView report;
    boolean capturing;
    private final List<LandmarkFrame> window = new ArrayList<>();
    private final List<Trial> trials = new ArrayList<>();
    int falsePositives;
    int frames;
    long firstFrameAt;
    Long detectionAt;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        library = new GestureLibrary(this);
        String id = getIntent().getStringExtra("gestureId");
        if (id != null) selected = library.find(id);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.PAPER);
        FrameHolder stage = new FrameHolder(this);
        skeleton = new SkeletonView(this, null);
        stage.add(skeleton);
        root.addView(stage.frame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(this, 240)));

        ScrollView scroll = new ScrollView(this);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Theme.dp(this, 20), Theme.dp(this, 16), Theme.dp(this, 20), Theme.dp(this, 24));

        TextView title = new TextView(this);
        title.setText("Testing lab");
        title.setTextSize(28);
        Theme.title(title);
        panel.addView(title);
        panel.addView(note("Pick the gesture you expect, then perform it. The number below is from these attempts only. Training samples are not counted as successes."));

        if (library.gestures().isEmpty()) {
            panel.addView(note("Record a gesture before testing one."));
        }
        for (final GestureProfile g : library.gestures()) {
            Button b = button(g.name + (g == selected ? "  ·  expected" : ""), g == selected);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    selected = g;
                    trials.clear();
                    falsePositives = 0;
                    recreate();
                }
            });
            panel.addView(b);
        }

        readout = note("Waiting for a hand.");
        readout.setTextColor(Theme.INK);
        readout.setTextSize(16);
        panel.addView(readout);
        report = note(reportText());
        panel.addView(report);

        Button mark = button("Mark this attempt as the expected gesture", true);
        mark.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { beginTrial(true); }
        });
        panel.addView(mark);
        Button other = button("Mark this attempt as a different movement", false);
        other.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { beginTrial(false); }
        });
        panel.addView(other);
        Button reset = button("Reset this session", false);
        reset.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                trials.clear();
                falsePositives = 0;
                report.setText(reportText());
            }
        });
        panel.addView(reset);
        scroll.addView(panel);
        root.addView(scroll);
        setContentView(root);
    }

    private void beginTrial(boolean expectMatch) {
        if (selected == null || selected.samples.isEmpty()) {
            readout.setText("Choose a saved gesture first.");
            return;
        }
        capturing = true;
        window.clear();
        frames = 0;
        firstFrameAt = 0;
        detectionAt = null;
        readout.setText(expectMatch ? "Perform the gesture." : "Perform something else.");
        trialExpectMatch = expectMatch;
    }

    boolean trialExpectMatch;

    @Override public void onFrame(int[] argb, int width, int height, long timestampNanos) {
        final Bitmap bitmap = Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888);
        final HandPose pose = tracker.track(argb, width, height, timestampNanos);
        runOnUiThread(new Runnable() {
            @Override public void run() {
                skeleton.setFrame(bitmap);
                skeleton.setPose(pose);
                if (!capturing || selected == null || pose == null) return;
                long now = System.currentTimeMillis();
                if (firstFrameAt == 0) firstFrameAt = now;
                frames++;
                window.add(LandmarkFrame.fromPose(pose, now));
                while (window.size() > 2 && now - window.get(0).timeMs > 1500) window.remove(0);
                if (window.size() < 6) return;
                GestureModel model = new GestureModel(selected.samples);
                float score = model.score(GestureSample.analyze(window)).confidence;
                boolean detected = score >= selected.confidenceThreshold;
                if (detected && detectionAt == null) detectionAt = now;
                readout.setText("Similarity " + Math.round(score * 100) + "% · threshold "
                        + Math.round(selected.confidenceThreshold * 100) + "% · "
                        + (detected ? "detected" : "not detected"));
                if (now - firstFrameAt > 1800) finishTrial(detected, score, now);
            }
        });
    }

    private void finishTrial(boolean detected, float score, long now) {
        capturing = false;
        boolean success = trialExpectMatch == detected;
        if (!trialExpectMatch && detected) falsePositives++;
        long latency = detectionAt == null ? -1 : detectionAt - firstFrameAt;
        trials.add(new Trial(trialExpectMatch, detected, score, latency));
        report.setText(reportText());
        readout.setText(success ? "That attempt matched the expectation." : "That attempt did not match the expectation.");
    }

    private String reportText() {
        if (trials.isEmpty()) {
            return "No test attempts yet. Accuracy is reported only after you run attempts here.";
        }
        int correct = 0;
        long latencySum = 0;
        int latencyN = 0;
        int expected = 0;
        int expectedHit = 0;
        for (Trial t : trials) {
            if (t.expect == t.detected) correct++;
            if (t.expect) {
                expected++;
                if (t.detected) expectedHit++;
            }
            if (t.latencyMs >= 0) { latencySum += t.latencyMs; latencyN++; }
        }
        int accuracy = Math.round(100f * correct / trials.size());
        String latency = latencyN == 0 ? "no detection yet" : (latencySum / latencyN) + " ms average to first detection";
        return trials.size() + " attempts · " + accuracy + "% matched the expectation\n"
                + expectedHit + " of " + expected + " expected gestures were detected\n"
                + falsePositives + " false detection" + (falsePositives == 1 ? "" : "s") + " on other movements\n"
                + latency + "\n"
                + "This is not 100%, and it is not computed from the training samples.";
    }

    @Override public void onError(final String message) {
        runOnUiThread(new Runnable() {
            @Override public void run() { readout.setText(message); }
        });
    }

    @Override protected void onResume() {
        super.onResume();
        if (CameraController.hasPermission(this)) {
            camera = new CameraController(this, this);
            camera.start();
        }
    }

    @Override protected void onPause() {
        if (camera != null) camera.stop();
        super.onPause();
    }

    private TextView note(String text) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(14);
        v.setTextColor(Theme.INK_SOFT);
        v.setTypeface(Theme.text(this));
        v.setPadding(0, Theme.dp(this, 6), 0, Theme.dp(this, 6));
        return v;
    }

    private Button button(String label, boolean filled) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTypeface(Theme.text(this));
        b.setBackground(Theme.pill(filled ? Theme.CLAY : Theme.PAPER_DEEP));
        b.setTextColor(filled ? Theme.WHITE : Theme.INK);
        return b;
    }

    private static final class Trial {
        final boolean expect;
        final boolean detected;
        final float score;
        final long latencyMs;
        Trial(boolean expect, boolean detected, float score, long latencyMs) {
            this.expect = expect;
            this.detected = detected;
            this.score = score;
            this.latencyMs = latencyMs;
        }
    }

    /** Small holder so the studio and the lab share one way to build the stage. */
    static final class FrameHolder {
        final android.widget.FrameLayout frame;
        FrameHolder(Activity activity) {
            frame = new android.widget.FrameLayout(activity);
        }
        void add(View child) {
            frame.addView(child, new android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }
}
