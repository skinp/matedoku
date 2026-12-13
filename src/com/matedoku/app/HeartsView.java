package com.matedoku.app;

import static com.matedoku.app.Theme.*;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Hearts indicator; extracted v1.22. */
class HeartsView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    int hearts = 3;
    boolean zen;
    float scale = 1f;
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private float sdp(float v) { return dp(v * scale); }
    HeartsView(android.content.Context ctx) { super(ctx); }
    @Override protected void onDraw(Canvas canvas) {
        float cy = getHeight() / 2f;
        if (zen) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(SUBTEXT);
            paint.setTextSize(sdp(18));
            paint.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText("∞", getWidth(), cy + sdp(6), paint);
            return;
        }
        int filled = UiSpec.filledHearts(hearts);
        // Right-aligned: last heart flush with board right edge.
        float slot = sdp(22);
        float x0 = getWidth() - slot * 3;
        for (int i = 0; i < 3; i++) {
            float cx = x0 + slot * (i + 0.5f);
            Path heart = heartPath(cx, cy, sdp(8));
            if (i < filled) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFFE78284); // Frappé red
                canvas.drawPath(heart, paint);
            } else {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(sdp(1.6f));
                paint.setColor(SURFACE0);
                canvas.drawPath(heart, paint);
            }
        }
    }
    private Path heartPath(float cx, float cy, float r) {
        Path p = new Path();
        p.moveTo(cx, cy + r * 0.95f);
        p.cubicTo(cx - r * 1.5f, cy - r * 0.1f, cx - r * 0.85f,
                cy - r * 1.15f, cx, cy - r * 0.35f);
        p.cubicTo(cx + r * 0.85f, cy - r * 1.15f, cx + r * 1.5f,
                cy - r * 0.1f, cx, cy + r * 0.95f);
        p.close();
        return p;
    }
}
