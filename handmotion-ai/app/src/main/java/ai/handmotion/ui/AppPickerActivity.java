package ai.handmotion.ui;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Every app this phone can launch, so a gesture can open one of them. */
public final class AppPickerActivity extends Activity {
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Theme.PAPER);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Theme.dp(this, 20), Theme.dp(this, 28), Theme.dp(this, 20), Theme.dp(this, 28));

        TextView title = new TextView(this);
        title.setText("Open which app?");
        title.setTextSize(28);
        Theme.title(title);
        root.addView(title);
        TextView lead = new TextView(this);
        lead.setText("The gesture will launch whatever you pick here. Uninstalling that app later makes the action report that it is missing, and leaves the gesture itself intact.");
        lead.setTextSize(14);
        lead.setTextColor(Theme.INK_SOFT);
        lead.setTypeface(Theme.text(this));
        lead.setPadding(0, Theme.dp(this, 6), 0, Theme.dp(this, 16));
        root.addView(lead);

        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = getPackageManager().queryIntentActivities(launcher, PackageManager.MATCH_ALL);
        Collections.sort(apps, new Comparator<ResolveInfo>() {
            @Override public int compare(ResolveInfo a, ResolveInfo b) {
                return a.loadLabel(getPackageManager()).toString()
                        .compareToIgnoreCase(b.loadLabel(getPackageManager()).toString());
            }
        });
        for (final ResolveInfo info : apps) {
            final String pkg = info.activityInfo.packageName;
            final String label = info.loadLabel(getPackageManager()).toString();
            TextView row = new TextView(this);
            row.setText(label);
            row.setTextSize(17);
            Theme.body(row);
            row.setBackground(Theme.card());
            Theme.pad(row, 16, 14);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Theme.dp(this, 8);
            row.setLayoutParams(lp);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Intent back = new Intent();
                    back.putExtra("package", pkg);
                    back.putExtra("label", label);
                    setResult(RESULT_OK, back);
                    finish();
                }
            });
            root.addView(row);
        }
        scroll.addView(root);
        setContentView(scroll);
    }
}
