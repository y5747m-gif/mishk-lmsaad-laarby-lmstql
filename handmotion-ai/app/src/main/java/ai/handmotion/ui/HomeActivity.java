package ai.handmotion.ui;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import ai.handmotion.action.RecognitionService;
import ai.handmotion.data.GestureLibrary;
import ai.handmotion.data.GestureProfile;

/**
 * The front door. It does not offer a menu of ready-made gestures. The first
 * thing it asks for is a gesture the user wants to teach.
 */
public final class HomeActivity extends Activity {
    private static final int CAMERA_REQUEST = 21;
    GestureLibrary library;
    LinearLayout list;
    TextView empty;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        library = new GestureLibrary(this);
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA_REQUEST);
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Theme.PAPER);
        LinearLayout root = column();
        root.setPadding(Theme.dp(this, 24), Theme.dp(this, 36), Theme.dp(this, 24), Theme.dp(this, 32));

        TextView kicker = label("HANDMOTION");
        kicker.setTextColor(Theme.CLAY);
        kicker.setLetterSpacing(0.18f);
        root.addView(kicker);

        TextView title = new TextView(this);
        title.setText("Teach it the gesture you already make.");
        title.setTextSize(34);
        title.setLineSpacing(0, 0.95f);
        Theme.title(title);
        title.setPadding(0, Theme.dp(this, 10), 0, Theme.dp(this, 8));
        root.addView(title);

        TextView lead = paragraph("HandMotion does not come with a gesture vocabulary. Record a movement three to five times, assign what it should do, and the phone starts answering to you.");
        root.addView(lead);

        root.addView(gap(18));
        root.addView(primary("Create a new gesture", new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(HomeActivity.this, StudioActivity.class)); }
        }));
        root.addView(gap(10));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(secondary("Sequences", new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(HomeActivity.this, SequenceActivity.class)); }
        }), weight());
        row.addView(gapH(10));
        row.addView(secondary("Testing lab", new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(HomeActivity.this, LabActivity.class)); }
        }), weight());
        root.addView(row);

        TextView libraryTitle = new TextView(this);
        libraryTitle.setText("Your library");
        libraryTitle.setTextSize(22);
        Theme.title(libraryTitle);
        libraryTitle.setPadding(0, Theme.dp(this, 28), 0, Theme.dp(this, 4));
        root.addView(libraryTitle);

        empty = paragraph("Nothing saved yet. A gesture you record shows up here, and it stays after you close the app.");
        root.addView(empty);

        list = column();
        root.addView(list);

        root.addView(gap(8));
        root.addView(secondary("Listening, permissions, and export", new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(HomeActivity.this, SettingsActivity.class)); }
        }));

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
        boolean any = !library.gestures().isEmpty();
        empty.setVisibility(any ? View.GONE : View.VISIBLE);
        for (final GestureProfile g : library.gestures()) {
            list.addView(gap(10));
            list.addView(gestureCard(g));
        }
    }

    private View gestureCard(final GestureProfile g) {
        LinearLayout card = column();
        card.setBackground(Theme.card());
        Theme.pad(card, 18, 16);
        TextView name = new TextView(this);
        name.setText(g.name);
        name.setTextSize(20);
        Theme.title(name);
        card.addView(name);
        String hand = "any".equals(g.requiredHand) ? "either hand" : g.requiredHand + " hand";
        TextView meta = paragraph(g.sampleCount + " samples · " + hand + " · " + g.action.display());
        meta.setTextColor(Theme.INK_SOFT);
        card.addView(meta);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Theme.dp(this, 8), 0, 0);
        row.addView(textButton(g.enabled ? "On" : "Off", new View.OnClickListener() {
            @Override public void onClick(View v) {
                g.enabled = !g.enabled;
                library.save(g);
                render();
            }
        }));
        row.addView(textButton("Edit", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent i = new Intent(HomeActivity.this, StudioActivity.class);
                i.putExtra("gestureId", g.id);
                startActivity(i);
            }
        }));
        row.addView(textButton("Duplicate", new View.OnClickListener() {
            @Override public void onClick(View v) { library.duplicate(g.id); render(); }
        }));
        row.addView(textButton("Delete", new View.OnClickListener() {
            @Override public void onClick(View v) { library.delete(g.id); render(); }
        }));
        card.addView(row);
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent i = new Intent(HomeActivity.this, LabActivity.class);
                i.putExtra("gestureId", g.id);
                startActivity(i);
            }
        });
        return card;
    }

    private Button primary(String label, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Theme.WHITE);
        b.setTextSize(16);
        b.setTypeface(Theme.text(this));
        b.setBackground(Theme.pill(Theme.CLAY));
        b.setOnClickListener(click);
        return b;
    }

    private Button secondary(String label, View.OnClickListener click) {
        Button b = primary(label, click);
        b.setTextColor(Theme.INK);
        b.setBackground(Theme.pill(Theme.PAPER_DEEP));
        return b;
    }

    private Button textButton(String label, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setTextColor(Theme.CLAY_DEEP);
        b.setTypeface(Theme.text(this));
        b.setBackgroundColor(0x00000000);
        b.setPadding(Theme.dp(this, 2), 0, Theme.dp(this, 12), 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setOnClickListener(click);
        return b;
    }

    private TextView label(String text) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(12);
        v.setTypeface(Theme.text(this));
        return v;
    }

    private TextView paragraph(String text) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(15);
        v.setLineSpacing(Theme.dp(this, 3), 1f);
        Theme.body(v);
        return v;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private View gap(int dp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(this, dp)));
        return v;
    }

    private View gapH(int dp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(Theme.dp(this, dp), 1));
        return v;
    }

    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
    }

    @SuppressWarnings("unused")
    private void unusedServiceReference() {
        startService(new Intent(this, RecognitionService.class));
    }
}
