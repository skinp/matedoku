package com.matedoku.app;

import static com.matedoku.app.Theme.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Help mini-board diagram; extracted v1.22. */
class HelpDiagramView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Bitmap mate;
    private final int[][] region = {
            {0, 1, 2, 3, 4},
            {1, 1, 2, 3, 4},
            {1, 2, 0, 3, 4},
            {1, 2, 3, 3, 4},
            {1, 2, 3, 4, 4},
    };
    HelpDiagramView(android.content.Context ctx) { super(ctx); mate = Assets.loadMatePiece(ctx); }
    @Override protected void onDraw(Canvas canvas) {
        int n = 5, mateR = 2, mateC = 2;
        float size = Math.min(getWidth(), getHeight());
        float ox = (getWidth() - size) / 2f;
        float oy = (getHeight() - size) / 2f;
        float cell = size / n;
        float gap = Math.max(1.5f, cell * 0.045f);
        for (int r = 0; r < n; r++)
            for (int c = 0; c < n; c++) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(REGION_COLORS[region[r][c]]);
                float x = ox + c * cell + gap;
                float y = oy + r * cell + gap;
                canvas.drawRoundRect(new RectF(x, y,
                        x + cell - 2 * gap, y + cell - 2 * gap),
                        cell * 0.18f, cell * 0.18f, paint);
            }
        // faint auto-X: row + column + region + touching squares
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int r = 0; r < n; r++)
            for (int c = 0; c < n; c++) {
                if (r == mateR && c == mateC) continue;
                boolean auto = r == mateR || c == mateC
                        || region[r][c] == region[mateR][mateC]
                        || (Math.abs(r - mateR) <= 1
                                && Math.abs(c - mateC) <= 1);
                if (!auto) continue;
                float cx = ox + (c + 0.5f) * cell;
                float cy = oy + (r + 0.5f) * cell;
                float m = cell * 0.16f;
                paint.setStrokeWidth(Math.max(1.5f, cell * 0.045f));
                paint.setColor(0x80232634);
                canvas.drawLine(cx - m, cy - m, cx + m, cy + m, paint);
                canvas.drawLine(cx - m, cy + m, cx + m, cy - m, paint);
            }
        // bold manual X (bottom-left, not auto-eliminated)
        {
            float cx = ox + 0.5f * cell, cy = oy + 4.5f * cell;
            float m = cell * 0.20f;
            paint.setStrokeWidth(Math.max(2f, cell * 0.07f));
            paint.setColor(0xE6232634);
            canvas.drawLine(cx - m, cy - m, cx + m, cy + m, paint);
            canvas.drawLine(cx - m, cy + m, cx + m, cy - m, paint);
        }
        // draft ghost (bottom-right): translucent Mate
        if (mate != null) {
            Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG
                    | Paint.FILTER_BITMAP_FLAG);
            bp.setAlpha(110);
            float inset = cell * 0.10f;
            canvas.drawBitmap(mate, null, new RectF(
                    ox + 4 * cell + inset, oy + 4 * cell + inset,
                    ox + 5 * cell - inset, oy + 5 * cell - inset), bp);
            bp.setAlpha(255);
            canvas.drawBitmap(mate, null, new RectF(
                    ox + mateC * cell + inset,
                    oy + mateR * cell + inset,
                    ox + (mateC + 1) * cell - inset,
                    oy + (mateR + 1) * cell - inset), bp);
        }
    }
}
