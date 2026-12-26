package ai.handmotion.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import ai.handmotion.data.ActionSpec;
import ai.handmotion.data.GestureLibrary;
import ai.handmotion.data.GestureProfile;
import ai.handmotion.recognition.GestureModel;
import ai.handmotion.recognition.GestureSample;
import ai.handmotion.recognition.LandmarkFrame;
import ai.handmotion.vision.CameraController;
import ai.handmotion.vision.HandPose;
import ai.handmotion.vision.HandTracker;

/**
 * Gesture Recording Studio.
 *
 * <p>Live camera, 21-point skeleton, then a recording of whatever movement
 * the user actually makes. Three to five takes are analyzed into a personal
 * model. The preview scores a fresh attempt against that model, and only
 * then is the gesture saved. Nothing here is a predefined gesture.
 */
public final class StudioActivity extends Activity implements CameraController.FrameCallback {
    private static final int MIN_SAMPLES = 3;
    private static final int MAX_SAMPLES = 5;

    GestureLibrary library;
    GestureProfile profile;
    CameraController camera;
    private final HandTracker tracker = new HandTracker();
    SkeletonView skeleton;
    TextView status;
    TextView sampleCount;
    TextView previewScore;
    Button recordButton;
    boolean recording;
    boolean previewing;
    long recordStartedAt;
    private final List<LandmarkFrame> current = new ArrayList<>();
    GestureModel model;
    int previewHits;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        library = new GestureLibrary(this);
        String id = getIntent().getStringExtra("gestureId");
        profile = id == null ? new GestureProfile() : library.find(id);
        if (profile == null) profile = new GestureProfile();
        if (profile.name == null) profile.name = "";
        rebuildModel();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.PAPER);

        FrameLayout stage = new FrameLayout(this);
        skeleton = new SkeletonView(this, null);
        stage.addView(skeleton, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        status = new TextView(this);
        status.setText("Point the camera at one hand.");
        status.setTextColor(Theme.WHITE);
        status.setTextSize(15);
        status.setTypeface(Theme.text(this));
        status.setBackgroundColor(0x9916130F);
        status.setPadding(Theme.dp(this, 16), Theme.dp(this, 10), Theme.dp(this, 16), Theme.dp(this, 10));
        FrameLayout.LayoutParams statusLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusLp.gravity = android.view.Gravity.BOTTOM;
        stage.addView(status, statusLp);
        root.addView(stage, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        ScrollView scroll = new ScrollView(this);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Theme.dp(this, 20), Theme.dp(this, 16), Theme.dp(this, 20), Theme.dp(this, 24));

        TextView heading = new TextView(this);
        heading.setText(profile.name.isEmpty() ? "New gesture" : profile.name);
        heading.setTextSize(26);
        Theme.title(heading);
        panel.addView(heading);

        sampleCount = meta(sampleLabel());
        panel.addView(sampleCount);
        panel.addView(gap(8));

        recordButton = button("Start recording", true);
        recordButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleRecording(); }
        });
        panel.addView(recordButton);
        panel.addView(gap(8));

        Button redo = button("Discard last sample", false);
        redo.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!profile.samples.isEmpty()) {
                    profile.samples.remove(profile.samples.size() - 1);
                    rebuildModel();
                    refresh();
                }
            }
        });
        panel.addView(redo);

        panel.addView(gap(16));
        panel.addView(section("Name"));
        final EditText name = new EditText(this);
        name.setText(profile.name);
        name.setHint("What do you call this movement?");
        name.setSingleLine(true);
        name.setTypeface(Theme.text(this));
        panel.addView(name);

        panel.addView(gap(12));
        panel.addView(section("What it should do"));
        final TextView actionLabel = meta(profile.action.display());
        panel.addView(actionLabel);
        Button pick = button("Choose an action", false);
        pick.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseAction(actionLabel); }
        });
        panel.addView(pick);

        panel.addView(gap(12));
        panel.addView(section("Required hand"));
        panel.addView(handPicker());

        panel.addView(gap(12));
        panel.addView(section("Confidence to act"));
        final TextView threshold = meta(percent(profile.confidenceThreshold));
        panel.addView(threshold);
        SeekBar seek = new SeekBar(this);
        seek.setMax(40);
        seek.setProgress(Math.round((profile.confidenceThreshold - 0.55f) * 100));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                profile.confidenceThreshold = 0.55f + progress / 100f;
                threshold.setText(percent(profile.confidenceThreshold) + " — higher means fewer accidental triggers, and also more misses.");
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        panel.addView(seek);

        panel.addView(gap(12));
        panel.addView(section("Repetitions before it fires"));
        panel.addView(repetitionPicker());

        panel.addView(gap(16));
        previewScore = meta("Recognition preview starts once you have 3 samples. A high score on a training take is not an accuracy claim.");
        panel.addView(previewScore);
        Button preview = button("Try it now", false);
        preview.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                previewing = !previewing;
                previewHits = 0;
                v.setBackground(Theme.pill(previewing ? Theme.MOSS : Theme.PAPER_DEEP));
                ((Button) v).setTextColor(previewing ? Theme.WHITE : Theme.INK);
                ((Button) v).setText(previewing ? "Stop preview" : "Try it now");
            }
        });
        panel.addView(preview);

        panel.addView(gap(14));
        Button save = button("Save gesture", true);
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { save(name.getText().toString().trim()); }
        });
        panel.addView(save);
        panel.addView(gap(8));
        Button lab = button("Open in the testing lab", false);
        lab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                save(name.getText().toString().trim());
                Intent i = new Intent(StudioActivity.this, LabActivity.class);
                i.putExtra("gestureId", profile.id);
                startActivity(i);
            }
        });
        panel.addView(lab);

        scroll.addView(panel);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.15f));
        setContentView(root);
    }

    private void toggleRecording() {
        if (profile.samples.size() >= MAX_SAMPLES && !recording) {
            status.setText("Five samples is the maximum. Discard one to record again.");
            return;
        }
        recording = !recording;
        if (recording) {
            current.clear();
            recordStartedAt = System.currentTimeMillis();
            recordButton.setText("Stop recording");
            status.setText("Move. The shape, direction, speed, and duration are all recorded.");
        } else {
            finishSample();
        }
    }

    private void finishSample() {
        recordButton.setText("Start recording");
        if (current.size() < 4) {
            status.setText("That take was too short. Hold the movement for a moment.");
            current.clear();
            return;
        }
        try {
            profile.samples.add(GestureSample.analyze(current));
        } catch (IllegalArgumentException ex) {
            status.setText("Could not read that take. Try again with the hand fully in frame.");
            return;
        }
        current.clear();
        rebuildModel();
        refresh();
        int left = MIN_SAMPLES - profile.samples.size();
        status.setText(left > 0
                ? "Saved. " + left + " more take" + (left == 1 ? "" : "s") + " and this gesture can be recognized."
                : "Saved. Record up to " + (MAX_SAMPLES - profile.samples.size()) + " more, or try the preview.");
    }

    private void rebuildModel() {
        model = profile.samples.isEmpty() ? null : new GestureModel(profile.samples);
    }

    private void refresh() {
        sampleCount.setText(sampleLabel());
    }

    private String sampleLabel() {
        return profile.samples.size() + " of " + MIN_SAMPLES + "–" + MAX_SAMPLES + " samples recorded";
    }

    @Override public void onFrame(int[] argb, int width, int height, long timestampNanos) {
        final Bitmap bitmap = Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888);
        final HandPose pose = tracker.track(argb, width, height, timestampNanos);
        runOnUiThread(new Runnable() {
            @Override public void run() {
                skeleton.setFrame(bitmap);
                skeleton.setPose(pose);
                if (pose == null) {
                    if (!recording) status.setText("No hand in frame.");
                    return;
                }
                if (!recording && !previewing) {
                    status.setText("Hand found · " + HandTrackerLabel.hand(pose.handedness)
                            + " · " + Math.round(pose.presence * 100) + "% presence");
                }
                long now = System.currentTimeMillis();
                if (recording) {
                    if (now - recordStartedAt > 4000) {
                        recording = false;
                        finishSample();
                        return;
                    }
                    current.add(LandmarkFrame.fromPose(pose, now - recordStartedAt));
                    status.setText("Recording · " + current.size() + " frames · "
                            + ((now - recordStartedAt) / 100) / 10f + "s");
                } else if (previewing && model != null && profile.samples.size() >= MIN_SAMPLES) {
                    scorePreview(pose, now);
                }
            }
        });
    }

    private final List<LandmarkFrame> previewWindow = new ArrayList<>();

    private void scorePreview(HandPose pose, long now) {
        previewWindow.add(LandmarkFrame.fromPose(pose, now));
        while (!previewWindow.isEmpty() && now - previewWindow.get(0).timeMs > 1400) previewWindow.remove(0);
        if (previewWindow.size() < 6) return;
        GestureSample live = GestureSample.analyze(previewWindow);
        float score = model.score(live).confidence;
        boolean hit = score >= profile.confidenceThreshold && handOk(pose.handedness);
        if (hit) previewHits++;
        previewScore.setText("Live similarity " + percent(score) + " · threshold " + percent(profile.confidenceThreshold)
                + (hit ? " · this looks like your gesture" : " · not yet")
                + "\nThis is a similarity score, not a measured accuracy. Use the testing lab for that.");
    }

    private boolean handOk(int handedness) {
        return RecognitionHands.allowed(profile.requiredHand, handedness);
    }

    private void save(String name) {
        if (name.isEmpty()) {
            status.setText("Give the gesture a name before saving.");
            return;
        }
        if (profile.samples.size() < MIN_SAMPLES) {
            status.setText("Record at least 3 samples first. " + profile.samples.size() + " saved so far.");
            return;
        }
        profile.name = name;
        profile.sampleCount = profile.samples.size();
        library.save(profile);
        status.setText("Saved to your library. It will still be there after a restart.");
    }

    private void chooseAction(final TextView actionLabel) {
        final String[] labels = ActionCatalog.labels();
        new AlertDialog.Builder(this)
                .setTitle("Assign an action")
                .setItems(labels, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface dialog, int which) {
                        ActionSpec spec = ActionCatalog.get(which);
                        if (ActionSpec.LAUNCH_APP.equals(spec.type)) {
                            startActivityForResult(new Intent(StudioActivity.this, AppPickerActivity.class), 9);
                            return;
                        }
                        profile.action = spec;
                        actionLabel.setText(spec.display());
                    }
                })
                .show();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 9 && resultCode == RESULT_OK && data != null) {
            profile.action = ActionSpec.launch(data.getStringExtra("package"), data.getStringExtra("label"));
            status.setText("This gesture will open " + profile.action.label + ".");
        }
    }

    private View handPicker() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        String[] hands = {"any", "left", "right"};
        String[] labels = {"Either", "Left", "Right"};
        for (int i = 0; i < hands.length; i++) {
            final String hand = hands[i];
            Button b = button(labels[i], hand.equals(profile.requiredHand));
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    profile.requiredHand = hand;
                    for (int c = 0; c < row.getChildCount(); c++) {
                        Button child = (Button) row.getChildAt(c);
                        boolean on = child == v;
                        child.setBackground(Theme.pill(on ? Theme.CLAY : Theme.PAPER_DEEP));
                        child.setTextColor(on ? Theme.WHITE : Theme.INK);
                    }
                }
            });
            row.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return row;
    }

    private View repetitionPicker() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int n = 1; n <= 3; n++) {
            final int count = n;
            Button b = button(n == 1 ? "Once" : n + " times", profile.repetitionCount == n);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    profile.repetitionCount = count;
                    for (int c = 0; c < row.getChildCount(); c++) {
                        Button child = (Button) row.getChildAt(c);
                        boolean on = child == v;
                        child.setBackground(Theme.pill(on ? Theme.CLAY : Theme.PAPER_DEEP));
                        child.setTextColor(on ? Theme.WHITE : Theme.INK);
                    }
                }
            });
            row.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return row;
    }

    private Button button(String label, boolean filled) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTypeface(Theme.text(this));
        b.setBackground(Theme.pill(filled ? Theme.CLAY : Theme.PAPER_DEEP));
        b.setTextColor(filled ? Theme.WHITE : Theme.INK);
        return b;
    }

    private TextView section(String text) {
        TextView v = new TextView(this);
        v.setText(text.toUpperCase());
        v.setTextSize(11);
        v.setLetterSpacing(0.12f);
        v.setTextColor(Theme.INK_SOFT);
        v.setTypeface(Theme.text(this));
        return v;
    }

    private TextView meta(String text) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(14);
        v.setTextColor(Theme.INK_SOFT);
        v.setTypeface(Theme.text(this));
        v.setPadding(0, Theme.dp(this, 4), 0, Theme.dp(this, 4));
        return v;
    }

    private View gap(int dp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(this, dp)));
        return v;
    }

    private static String percent(float v) {
        return Math.round(v * 100) + "%";
    }

    @Override public void onError(final String message) {
        runOnUiThread(new Runnable() {
            @Override public void run() { status.setText(message); }
        });
    }

    @Override protected void onResume() {
        super.onResume();
        if (CameraController.hasPermission(this)) {
            camera = new CameraController(this, this);
            camera.start();
        } else {
            status.setText("Camera permission is required to record a gesture.");
        }
    }

    @Override protected void onPause() {
        if (camera != null) camera.stop();
        super.onPause();
    }
}
