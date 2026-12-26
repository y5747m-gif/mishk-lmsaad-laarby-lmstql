package ai.handmotion.ui;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;

import ai.handmotion.action.HandMotionAccessibilityService;
import ai.handmotion.action.RecognitionService;
import ai.handmotion.data.GestureLibrary;

/** Permissions, background listening, and library export or import. */
public final class SettingsActivity extends Activity {
    private static final int EXPORT = 31;
    private static final int IMPORT = 32;
    private static final int NOTIFY = 33;
    GestureLibrary library;
    TextView status;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        library = new GestureLibrary(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Theme.PAPER);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Theme.dp(this, 22), Theme.dp(this, 32), Theme.dp(this, 22), Theme.dp(this, 28));

        TextView title = new TextView(this);
        title.setText("Listening");
        title.setTextSize(32);
        Theme.title(title);
        root.addView(title);
        root.addView(note("Recognition runs on this phone. Nothing you record is uploaded. The library is stored in the app's private files, so it survives a restart and an update signed with the same key."));

        status = note("");
        status.setTextColor(Theme.INK);
        root.addView(status);

        root.addView(button("Start listening in the background", true, new View.OnClickListener() {
            @Override public void onClick(View v) { startListening(); }
        }));
        root.addView(button("Stop listening", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                startService(new Intent(SettingsActivity.this, RecognitionService.class).setAction(RecognitionService.ACTION_STOP));
                refresh();
            }
        }));
        root.addView(gap());
        root.addView(button("Enable accessibility actions", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
        }));
        root.addView(note("Home, back, recents, the notification shade, and scrolling need the HandMotion accessibility service. It does not read what is on screen."));
        root.addView(button("Allow brightness changes", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent intent = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS);
                intent.setData(Uri.parse("package:" + getPackageName()));
                startActivity(intent);
            }
        }));
        root.addView(gap());
        root.addView(button("Export library", false, new View.OnClickListener() {
            @Override public void onClick(View v) { exportLibrary(); }
        }));
        root.addView(button("Import library", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("application/json");
                startActivityForResult(intent, IMPORT);
            }
        }));
        root.addView(note("An export is the whole library: names, landmark sequences, thresholds, and assigned actions. Import merges by id, so a gesture you already have is updated rather than duplicated."));
        scroll.addView(root);
        setContentView(scroll);
        refresh();
    }

    private void startListening() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFY);
        }
        Intent intent = new Intent(this, RecognitionService.class).setAction(RecognitionService.ACTION_START);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent);
        else startService(intent);
        refresh();
    }

    private void refresh() {
        boolean accessibility = HandMotionAccessibilityService.get() != null;
        status.setText(library.gestures().size() + " gestures · " + library.sequences().size() + " sequences\n"
                + (accessibility ? "Accessibility service is on." : "Accessibility service is off. Navigation gestures will ask you to enable it.")
                + "\nCamera " + (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED ? "allowed." : "not allowed."));
    }

    private void exportLibrary() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, "handmotion-library.json");
        startActivityForResult(intent, EXPORT);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            if (requestCode == EXPORT) {
                OutputStream out = getContentResolver().openOutputStream(uri);
                out.write(library.exportJson().getBytes("UTF-8"));
                out.close();
                status.setText("Library exported.");
            } else if (requestCode == IMPORT) {
                InputStream in = getContentResolver().openInputStream(uri);
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, "UTF-8"));
                StringBuilder b = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) b.append(line);
                reader.close();
                int n = library.importJson(b.toString());
                status.setText("Imported " + n + " entries. They are saved on this phone.");
            }
        } catch (Exception ex) {
            status.setText("Could not read that file. Export from HandMotion and try the same file again.");
        }
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
    }

    private TextView note(String text) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(14);
        v.setTextColor(Theme.INK_SOFT);
        v.setTypeface(Theme.text(this));
        v.setPadding(0, Theme.dp(this, 8), 0, Theme.dp(this, 8));
        return v;
    }

    private Button button(String label, boolean filled, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTypeface(Theme.text(this));
        b.setBackground(Theme.pill(filled ? Theme.CLAY : Theme.PAPER_DEEP));
        b.setTextColor(filled ? Theme.WHITE : Theme.INK);
        b.setOnClickListener(click);
        return b;
    }

    private View gap() {
        View v = new View(this);
        v.setMinimumHeight(Theme.dp(this, 12));
        return v;
    }
}
