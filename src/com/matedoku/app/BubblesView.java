package com.matedoku.app;

import static com.matedoku.app.Theme.*;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Placed-Mate progress bubbles; extracted v1.22. */
class BubblesView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    int total = 7, filled = 0;
    float scale = 1f;
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private float sdp(float v) { return dp(v * scale); }
    BubblesView(android.content.Context ctx) { super(ctx); }
    @Override protected void onDraw(Canvas canvas) {
        if (total <= 0) return;
        // Left-aligned: first bubble flush with board left edge.
        float slot = Math.min((float) getWidth() / total, sdp(15));
        float r = Math.min(sdp(4.5f), slot * 0.36f);
        float cy = getHeight() / 2f;
        int done = UiSpec.filledBubbles(filled, total);
        for (int i = 0; i < total; i++) {
            float cx = r + 1 + slot * i;
            if (i < done) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFFCA9EE6); // mauve
                canvas.drawCircle(cx, cy, r, paint);
            } else {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(sdp(1.4f));
                paint.setColor(SURFACE0);
                canvas.drawCircle(cx, cy, r, paint);
            }
        }
    }
}
