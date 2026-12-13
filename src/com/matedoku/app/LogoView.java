package com.matedoku.app;

import static com.matedoku.app.Theme.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Block-grid logo mark: 3x3 coloured blocks, Mate centre.
 *  Matches the launcher icon; extracted from MainActivity v1.22. */
class LogoView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Bitmap mate;
    LogoView(android.content.Context ctx) { super(ctx); mate = Assets.loadMatePiece(ctx); }
    @Override protected void onDraw(Canvas canvas) {
        float size = Math.min(getWidth(), getHeight());
        float ox = (getWidth() - size) / 2f, oy = (getHeight() - size) / 2f;
        drawLogo(canvas, paint, mate, ox, oy, size);
    }
static final int[][] LOGO_REGIONS = {
        {0, 0, 5},
        {3, 7, 5},
        {3, 2, 2},
};

static void drawLogo(Canvas canvas, Paint paint, Bitmap mate,
                     float ox, float oy, float size) {
    paint.setStyle(Paint.Style.FILL);
    paint.setColor(CRUST);
    RectF bounds = new RectF(ox, oy, ox + size, oy + size);
    canvas.drawRoundRect(bounds, size * 0.16f, size * 0.16f, paint);
    // 3x3 grid centred with generous padding, as on the launcher
    float grid = size * 0.72f;
    float gx = ox + (size - grid) / 2f, gy = oy + (size - grid) / 2f;
    float cell = grid / 3f;
    float gap = Math.max(1f, grid * 0.018f);
    for (int r = 0; r < 3; r++)
        for (int c = 0; c < 3; c++) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(REGION_COLORS[LOGO_REGIONS[r][c]]);
            float x = gx + c * cell + gap, y = gy + r * cell + gap;
            canvas.drawRoundRect(new RectF(x, y, x + cell - 2 * gap,
                    y + cell - 2 * gap), cell * 0.16f, cell * 0.16f,
                    paint);
        }
    // subtle X marks, like a game in progress
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeCap(Paint.Cap.ROUND);
    paint.setStrokeWidth(Math.max(1.5f, grid * 0.016f));
    paint.setColor(0xB3232634);
    int[][] xs = {{0, 2}, {2, 0}};
    for (int[] rc : xs) {
        float cx = gx + (rc[1] + 0.5f) * cell;
        float cy = gy + (rc[0] + 0.5f) * cell;
        float m = cell * 0.17f;
        canvas.drawLine(cx - m, cy - m, cx + m, cy + m, paint);
        canvas.drawLine(cx - m, cy + m, cx + m, cy - m, paint);
    }
    // Mate on the centre block, large enough to read small
    if (mate != null) {
        float inset = cell * 0.07f;
        Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG
                | Paint.FILTER_BITMAP_FLAG);
        canvas.drawBitmap(mate, null, new RectF(
                gx + cell + inset, gy + cell + inset,
                gx + 2 * cell - inset, gy + 2 * cell - inset), bp);
    }
}
}
