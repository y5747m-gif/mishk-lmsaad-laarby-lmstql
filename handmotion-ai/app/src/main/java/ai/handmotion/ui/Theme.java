package ai.handmotion.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;

/** Shared colors and the two bundled typefaces. */
public final class Theme {
    public static final int INK = 0xFF16130F;
    public static final int INK_SOFT = 0xFF6E655C;
    public static final int PAPER = 0xFFF7F1E8;
    public static final int PAPER_DEEP = 0xFFEFE6D8;
    public static final int CARD = 0xFFFFFBF5;
    public static final int LINE = 0xFFE4D9C8;
    public static final int CLAY = 0xFFC4652D;
    public static final int CLAY_DEEP = 0xFF9A4A1C;
    public static final int MOSS = 0xFF3E6B4F;
    public static final int WHITE = 0xFFFFFFFF;

    private static Typeface display;
    private static Typeface text;

    private Theme() {}

    public static Typeface display(Context context) {
        if (display == null) display = Typeface.createFromAsset(context.getAssets(), "fonts/Newsreader.ttf");
        return display;
    }

    public static Typeface text(Context context) {
        if (text == null) text = Typeface.createFromAsset(context.getAssets(), "fonts/Outfit.ttf");
        return text;
    }

    public static void title(TextView view) {
        view.setTypeface(display(view.getContext()));
        view.setTextColor(INK);
    }

    public static void body(TextView view) {
        view.setTypeface(text(view.getContext()));
        view.setTextColor(INK);
    }

    public static int dp(Context context, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics()));
    }

    public static GradientDrawable card() {
        GradientDrawable d = new GradientDrawable();
        d.setColor(CARD);
        d.setCornerRadius(28f);
        d.setStroke(1, LINE);
        return d;
    }

    public static GradientDrawable pill(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(100f);
        return d;
    }

    public static void pad(View view, int h, int v) {
        int hd = dp(view.getContext(), h);
        int vd = dp(view.getContext(), v);
        view.setPadding(hd, vd, hd, vd);
    }
}
