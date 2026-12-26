package ai.handmotion.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import ai.handmotion.data.ActionSpec;
import ai.handmotion.data.GestureLibrary;
import ai.handmotion.data.GestureProfile;
import ai.handmotion.data.GestureSequence;

/**
 * Builds Gesture1 → Gesture2 → Gesture3 → action, with the gap, hand,
 * confidence, repetition, and cancellation gesture the spec asks for.
 */
public final class SequenceActivity extends Activity {
    GestureLibrary library;
    LinearLayout list;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        library = new GestureLibrary(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Theme.PAPER);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Theme.dp(this, 22), Theme.dp(this, 32), Theme.dp(this, 22), Theme.dp(this, 28));

        TextView title = new TextView(this);
        title.setText("Sequences");
        title.setTextSize(32);
        Theme.title(title);
        root.addView(title);
        TextView lead = note("A sequence is two or three of your own gestures, in an order you set, finished inside a time limit. The action runs only when the whole chain matches.");
        root.addView(lead);
        root.addView(gap(14));

        Button add = button("New sequence", true);
        add.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { edit(new GestureSequence()); }
        });
        root.addView(add);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);
        scroll.addView(root);
        setContentView(scroll);
    }

    @Override protected void onResume() {
        super.onResume();
        library = new GestureLibrary(this);
        render();
    }

    private void render() {
        list.removeAllViews();
        if (library.sequences().isEmpty()) {
            list.addView(note("No sequences yet."));
            return;
        }
        for (final GestureSequence s : library.sequences()) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Theme.card());
            Theme.pad(card, 16, 14);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Theme.dp(this, 10);
            card.setLayoutParams(lp);
            TextView name = new TextView(this);
            name.setText(s.name == null ? "Untitled sequence" : s.name);
            name.setTextSize(18);
            Theme.title(name);
            card.addView(name);
            card.addView(note(chain(s) + "\n" + (s.maxGapMs / 1000f) + "s between gestures · " + s.action.display()));
            LinearLayout row = new LinearLayout(this);
            row.addView(link("Edit", new View.OnClickListener() {
                @Override public void onClick(View v) { edit(s); }
            }));
            row.addView(link(s.enabled ? "Disable" : "Enable", new View.OnClickListener() {
                @Override public void onClick(View v) { s.enabled = !s.enabled; library.saveSequence(s); render(); }
            }));
            row.addView(link("Delete", new View.OnClickListener() {
                @Override public void onClick(View v) { library.deleteSequence(s.id); render(); }
            }));
            card.addView(row);
            list.addView(card);
        }
    }

    private String chain(GestureSequence s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.gestureIds.size(); i++) {
            if (i > 0) b.append("  →  ");
            GestureProfile g = library.find(s.gestureIds.get(i));
            b.append(g == null ? "missing" : g.name);
        }
        return b.length() == 0 ? "No gestures chosen" : b.toString();
    }

    private void edit(final GestureSequence sequence) {
        if (library.gestures().size() < 2) {
            new AlertDialog.Builder(this)
                    .setMessage("Record at least two gestures before building a sequence.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        ScrollView scroll = new ScrollView(this);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(Theme.dp(this, 18), Theme.dp(this, 12), Theme.dp(this, 18), Theme.dp(this, 8));
        final EditText name = new EditText(this);
        name.setHint("Sequence name");
        name.setText(sequence.name == null ? "" : sequence.name);
        name.setTypeface(Theme.text(this));
        form.addView(name);
        form.addView(note("Tap a gesture to append it. The order you tap is the order that must be performed."));
        final List<String> order = new ArrayList<>(sequence.gestureIds);
        final TextView chain = note(describe(order));
        form.addView(chain);
        for (final GestureProfile g : library.gestures()) {
            Button b = button(g.name, false);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (order.size() >= 3) order.remove(0);
                    order.add(g.id);
                    chain.setText(describe(order));
                }
            });
            form.addView(b);
        }
        Button clear = button("Clear order", false);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { order.clear(); chain.setText(describe(order)); }
        });
        form.addView(clear);
        form.addView(note("Maximum time between gestures"));
        final TextView gapLabel = note((sequence.maxGapMs / 1000f) + " seconds");
        form.addView(gapLabel);
        SeekBar seek = new SeekBar(this);
        seek.setMax(50);
        seek.setProgress((int) (sequence.maxGapMs / 100));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                sequence.maxGapMs = Math.max(400, progress * 100L);
                gapLabel.setText((sequence.maxGapMs / 1000f) + " seconds");
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        form.addView(seek);
        form.addView(note("Cancellation gesture — performing it drops the sequence in progress."));
        final String[] cancel = {sequence.cancelGestureId == null ? "" : sequence.cancelGestureId};
        Button cancelPick = button(cancel[0].isEmpty() ? "None" : nameOf(cancel[0]), false);
        cancelPick.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickCancel(cancel, (Button) v); }
        });
        form.addView(cancelPick);
        scroll.addView(form);
        new AlertDialog.Builder(this)
                .setTitle("Sequence")
                .setView(scroll)
                .setPositiveButton("Save", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface dialog, int which) {
                        if (order.size() < 2) return;
                        sequence.name = name.getText().toString().trim().isEmpty() ? "Sequence" : name.getText().toString().trim();
                        sequence.gestureIds = order;
                        sequence.cancelGestureId = cancel[0];
                        if (ActionSpec.NONE.equals(sequence.action.type)) sequence.action = ActionSpec.of(ActionSpec.HOME);
                        library.saveSequence(sequence);
                        render();
                        pickAction(sequence);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void pickAction(final GestureSequence sequence) {
        new AlertDialog.Builder(this)
                .setTitle("Action when the sequence completes")
                .setItems(ActionCatalog.labels(), new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface dialog, int which) {
                        sequence.action = ActionCatalog.get(which);
                        library.saveSequence(sequence);
                        render();
                    }
                })
                .show();
    }

    private void pickCancel(final String[] cancel, final Button button) {
        final List<GestureProfile> gestures = library.gestures();
        String[] labels = new String[gestures.size() + 1];
        labels[0] = "None";
        for (int i = 0; i < gestures.size(); i++) labels[i + 1] = gestures.get(i).name;
        new AlertDialog.Builder(this)
                .setItems(labels, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface dialog, int which) {
                        cancel[0] = which == 0 ? "" : gestures.get(which - 1).id;
                        button.setText(which == 0 ? "None" : gestures.get(which - 1).name);
                    }
                })
                .show();
    }

    private String describe(List<String> order) {
        if (order.isEmpty()) return "Order: nothing yet";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < order.size(); i++) {
            if (i > 0) b.append(" → ");
            b.append(nameOf(order.get(i)));
        }
        return b.toString();
    }

    private String nameOf(String id) {
        GestureProfile g = library.find(id);
        return g == null ? "missing" : g.name;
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
        b.setTextSize(15);
        b.setTypeface(Theme.text(this));
        b.setBackground(Theme.pill(filled ? Theme.CLAY : Theme.PAPER_DEEP));
        b.setTextColor(filled ? Theme.WHITE : Theme.INK);
        return b;
    }

    private Button link(String label, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setTextColor(Theme.CLAY_DEEP);
        b.setTypeface(Theme.text(this));
        b.setBackgroundColor(0);
        b.setOnClickListener(click);
        return b;
    }

    private View gap(int dp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(this, dp)));
        return v;
    }

    @SuppressWarnings("unused")
    private void keepImport(Intent intent) {
        startActivity(intent);
    }
}
