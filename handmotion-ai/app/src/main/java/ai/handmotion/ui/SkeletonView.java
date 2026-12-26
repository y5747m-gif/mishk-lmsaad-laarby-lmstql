package ai.handmotion.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

import ai.handmotion.vision.HandLandmark;
import ai.handmotion.vision.HandPose;

/** Live camera frame with the 21-point skeleton drawn on top. */
public final class SkeletonView extends View {
    Bitmap frame;
    HandPose pose;
    private final Paint imagePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint bonePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint jointPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tipPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path bone = new Path();

    public SkeletonView(Context context, AttributeSet attrs) {
        super(context, attrs);
        bonePaint.setColor(0xFFF4EFE6);
        bonePaint.setStrokeWidth(dp(2.5f));
        bonePaint.setStyle(Paint.Style.STROKE);
        bonePaint.setStrokeCap(Paint.Cap.ROUND);
        jointPaint.setColor(0xFFE7A04E);
        tipPaint.setColor(0xFFF4EFE6);
    }

    public void setFrame(Bitmap bitmap) {
        this.frame = bitmap;
        invalidate();
    }

    public void setPose(HandPose pose) {
        this.pose = pose;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(0xFF16130F);
        if (frame != null) {
            float scale = Math.max(getWidth() / (float) frame.getWidth(), getHeight() / (float) frame.getHeight());
            float dw = frame.getWidth() * scale;
            float dh = frame.getHeight() * scale;
            float dx = (getWidth() - dw) / 2f;
            float dy = (getHeight() - dh) / 2f;
            canvas.save();
            canvas.translate(dx, dy);
            canvas.scale(scale, scale);
            canvas.drawBitmap(frame, 0, 0, imagePaint);
            canvas.restore();
            if (pose != null) drawSkeleton(canvas, dx, dy, dw, dh);
        }
    }

    private void drawSkeleton(Canvas canvas, float dx, float dy, float dw, float dh) {
        bone.reset();
        for (int[] edge : HandLandmark.BONES) {
            HandLandmark a = pose.get(edge[0]);
            HandLandmark b = pose.get(edge[1]);
            bone.moveTo(dx + a.x * dw, dy + a.y * dh);
            bone.lineTo(dx + b.x * dw, dy + b.y * dh);
        }
        canvas.drawPath(bone, bonePaint);
        float joint = dp(4.5f);
        for (int i = 0; i < HandLandmark.COUNT; i++) {
            HandLandmark l = pose.get(i);
            float x = dx + l.x * dw;
            float y = dy + l.y * dh;
            boolean tip = i == 4 || i == 8 || i == 12 || i == 16 || i == 20;
            canvas.drawCircle(x, y, tip ? joint * 1.35f : joint, tip ? tipPaint : jointPaint);
        }
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }
}
