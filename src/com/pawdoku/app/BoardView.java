package com.pawdoku.app;

import static com.pawdoku.app.Theme.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/**
 * Board rendering + touch gestures (tap X, double-tap/long-press
 * Mate, drag paint/erase, draft taps, paused veil). Reads game
 * state and reports input through {@link Host}; owns no game
 * rules. Extracted from MainActivity (v1.22 refactor).
 */
class BoardView extends View {
    /** Game-host.state() access + input callbacks supplied by MainActivity. */
    interface Host {
        Puzzle puzzle();
        int[][] state();
        boolean draftMode();
        boolean draftEnabled();
        boolean manualPaused();
        boolean boardDone();
        boolean finishing();
        int hintStep();
        int hintR();
        int hintC();
        boolean[][] hintHighlight();
        boolean[][] hintStep2();
        boolean isAutoX(int r, int c);
        void setManualPaused(boolean paused);
        void draftTap(int r, int c);
        void toggleCat(int r, int c);
        void toggleX(int r, int c);
        void dragApply(int r, int c, int mode);
        void pushUndo();
        void undo();
        void persistGameState();
        void dismissHintOverlay();
        boolean campaignPageSwipe(float dxDp, float dyDp, long dtMs);
    }

    private final Host host;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private float cell, ox, oy;
    private long downTime, lastTapTime;
    private float downX, downY;
    private int downR = -1, downC = -1, lastTapR = -1, lastTapC = -1;
    private boolean longPressed, dragged;
    private int dragMode = DragStroke.NONE;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable longPressTask;
    private final Bitmap matePiece;
    private final RectF pieceRect = new RectF();
    private final Paint piecePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    BoardView(android.content.Context ctx, Host host) {
        super(ctx);
        this.host = host;
        matePiece = Assets.loadMatePiece(ctx); // null -> ⚓ fallback in onDraw
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        int h = MeasureSpec.getSize(heightSpec);
        int side = h > 0 ? Math.min(w, h) : w;
        setMeasuredDimension(w, side); // square, as large as fits
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (host.puzzle() == null) {
            paint.setColor(INK);
            paint.setTextSize(dp(18));
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("Generating…", getWidth() / 2f, getHeight() / 2f, paint);
            return;
        }
        int n = host.puzzle().n;
        float size = Math.min(getWidth(), getHeight());
        cell = size / n;
        ox = (getWidth() - size) / 2f;
        oy = (getHeight() - size) / 2f;

        // region fills
        for (int r = 0; r < n; r++)
            for (int c = 0; c < n; c++) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(REGION_COLORS[host.puzzle().region[r][c] % REGION_COLORS.length]);
                canvas.drawRect(ox + c * cell, oy + r * cell,
                        ox + (c + 1) * cell, oy + (r + 1) * cell, paint);
            }

        // hint ladder step 1/2: highlighted unit/cells, then
        // step-2 ringed forced-X squares (step 3 glow below)
        if (host.hintStep() >= 1 && host.hintStep() <= 2
                && host.hintHighlight() != null
                && host.hintHighlight().length == n) {
            for (int r = 0; r < n; r++)
                for (int c = 0; c < n; c++) {
                    if (!host.hintHighlight()[r][c]) continue;
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0x40E5C890);
                    canvas.drawRect(ox + c * cell, oy + r * cell,
                            ox + (c + 1) * cell,
                            oy + (r + 1) * cell, paint);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(dp(2));
                    paint.setColor(YELLOW);
                    canvas.drawRect(ox + c * cell + 1.5f,
                            oy + r * cell + 1.5f,
                            ox + (c + 1) * cell - 1.5f,
                            oy + (r + 1) * cell - 1.5f, paint);
                }
        }
        if (host.hintStep() == 2 && host.hintStep2() != null
                && host.hintStep2().length == n) {
            for (int r = 0; r < n; r++)
                for (int c = 0; c < n; c++) {
                    if (!host.hintStep2()[r][c]) continue;
                    float cx = ox + (c + 0.5f) * cell;
                    float cy = oy + (r + 0.5f) * cell;
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    paint.setStrokeWidth(dp(2.6f));
                    paint.setColor(0xFFEF9F76); // peach ring + X
                    canvas.drawCircle(cx, cy, cell * 0.40f, paint);
                    float m = cell * 0.20f;
                    canvas.drawLine(cx - m, cy - m, cx + m,
                            cy + m, paint);
                    canvas.drawLine(cx - m, cy + m, cx + m,
                            cy - m, paint);
                }
        }

        // hint glow (ladder step 3 reveal)
        if (host.hintR() >= 0) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x66E5C890); // yellow glow
            canvas.drawRect(ox + host.hintC() * cell, oy + host.hintR() * cell,
                    ox + (host.hintC() + 1) * cell, oy + (host.hintR() + 1) * cell, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(3));
            paint.setColor(YELLOW);
            canvas.drawRect(ox + host.hintC() * cell + 2, oy + host.hintR() * cell + 2,
                    ox + (host.hintC() + 1) * cell - 2, oy + (host.hintR() + 1) * cell - 2, paint);
        }

        // derived auto-X from placed Mates (row/col/region/touching);
        // recomputed every draw, never stored in host.state()
        boolean[][] autoX = Eliminations.autoX(host.puzzle().region, host.state());

        // draft preview eliminations: faint dim + small lavender draft-X
        // on empty cells a ghost Mate would eliminate (row/col/region/
        // touching). Distinct from real X marks; vanishes with drafts.
        boolean[][] draftPreview =
                Eliminations.draftPreview(host.puzzle().region, host.state());
        for (int r = 0; r < n; r++)
            for (int c = 0; c < n; c++) {
                if (!draftPreview[r][c]) continue;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0x2E232634);
                canvas.drawRect(ox + c * cell, oy + r * cell,
                        ox + (c + 1) * cell, oy + (r + 1) * cell, paint);
                float cx = ox + (c + 0.5f) * cell, cy = oy + (r + 0.5f) * cell;
                float m = cell * 0.13f;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeWidth(dp(1.6f));
                paint.setColor(0xCCBABBF1); // Frappé lavender, translucent
                canvas.drawLine(cx - m, cy - m, cx + m, cy + m, paint);
                canvas.drawLine(cx - m, cy + m, cx + m, cy - m, paint);
            }

        // marks
        paint.setTextAlign(Paint.Align.CENTER);
        for (int r = 0; r < n; r++)
            for (int c = 0; c < n; c++) {
                float cx = ox + (c + 0.5f) * cell, cy = oy + (r + 0.5f) * cell;
                int s = host.state()[r][c];
                if (s == Eliminations.MATE) {
                    if (matePiece != null) {
                        float inset = cell * 0.04f;
                        pieceRect.set(ox + c * cell + inset, oy + r * cell + inset,
                                ox + (c + 1) * cell - inset, oy + (r + 1) * cell - inset);
                        canvas.drawBitmap(matePiece, null, pieceRect, piecePaint);
                    } else {
                        paint.setStyle(Paint.Style.FILL);
                        paint.setColor(CRUST);
                        paint.setTextSize(cell * 0.72f);
                        canvas.drawText("⚓", cx, cy + cell * 0.26f, paint);
                    }
                } else if (s == Eliminations.DRAFT) {
                    // draft ghost: translucent avatar + dashed lavender ring
                    if (matePiece != null) {
                        float inset = cell * 0.08f;
                        pieceRect.set(ox + c * cell + inset, oy + r * cell + inset,
                                ox + (c + 1) * cell - inset, oy + (r + 1) * cell - inset);
                        piecePaint.setAlpha(115);
                        canvas.drawBitmap(matePiece, null, pieceRect, piecePaint);
                        piecePaint.setAlpha(255);
                    } else {
                        paint.setStyle(Paint.Style.FILL);
                        paint.setColor(0x8C232634);
                        paint.setTextSize(cell * 0.66f);
                        canvas.drawText("⚓", cx, cy + cell * 0.24f, paint);
                    }
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(dp(2.2f));
                    paint.setColor(0xFFBABBF1); // Frappé lavender
                    paint.setPathEffect(new DashPathEffect(
                            new float[]{dp(5), dp(4)}, 0));
                    canvas.drawCircle(cx, cy, cell * 0.44f, paint);
                    paint.setPathEffect(null);
                } else if (s == Eliminations.MANUAL_X || s == Eliminations.WRONG_X || autoX[r][c]) {
                    // manual X and derived auto-X share the clear
                    // crust X; wrong guesses stay red. Draft
                    // preview above remains faint lavender.
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    paint.setStrokeWidth(dp(2.5f));
                    paint.setColor(s == Eliminations.WRONG_X ? WRONG_X : CRUST);
                    float m = cell * 0.22f;
                    canvas.drawLine(cx - m, cy - m, cx + m, cy + m, paint);
                    canvas.drawLine(cx - m, cy + m, cx + m, cy - m, paint);
                }
            }

        // grid: thin subtle lines only — no bold black region bars;
        // regions read by colour, boundary gets a slightly deeper tint
        for (int r = 0; r <= n; r++)
            for (int c = 0; c < n; c++) {
                boolean border = r == 0 || r == n
                        || host.puzzle().region[r - 1][c] != host.puzzle().region[r][c];
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(border ? 0xCC232634 : 0x33232634);
                paint.setStrokeWidth(border ? dp(1.8f) : dp(0.7f));
                canvas.drawLine(ox + c * cell, oy + r * cell,
                        ox + (c + 1) * cell, oy + r * cell, paint);
            }
        for (int c = 0; c <= n; c++)
            for (int r = 0; r < n; r++) {
                boolean border = c == 0 || c == n
                        || host.puzzle().region[r][c - 1] != host.puzzle().region[r][c];
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(border ? 0xCC232634 : 0x33232634);
                paint.setStrokeWidth(border ? dp(1.8f) : dp(0.7f));
                canvas.drawLine(ox + c * cell, oy + r * cell,
                        ox + c * cell, oy + (r + 1) * cell, paint);
            }
        // Draft signalling (v1.12): lavender dashed frame around
        // the whole board while Draft is on — obvious at a
        // glance, colours underneath untouched.
        if (host.draftMode() && host.draftEnabled() && !host.manualPaused()) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(3.5f));
            paint.setColor(0xFFCA9EE6); // Frappé mauve
            paint.setPathEffect(new DashPathEffect(
                    new float[]{dp(12), dp(8)}, 0));
            float inset = dp(2.5f);
            canvas.drawRoundRect(new RectF(ox + inset, oy + inset,
                    ox + size - inset, oy + size - inset),
                    dp(10), dp(10), paint);
            paint.setPathEffect(null);
        }
        if (host.manualPaused()) drawPausedVeil(canvas);
    }

    private void drawPausedVeil(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xD9232634); // crust, mostly opaque: no peeking
        canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        paint.setColor(INK);
        canvas.drawRect(cx - dp(16), cy - dp(34), cx - dp(5),
                cy + dp(2), paint);
        canvas.drawRect(cx + dp(5), cy - dp(34), cx + dp(16),
                cy + dp(2), paint);
        paint.setTextSize(dp(17));
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("Paused — tap to resume", cx, cy + dp(34), paint);
    }

    private int[] cellAt(float x, float y) {
        if (host.puzzle() == null || cell == 0) return null;
        int c = (int) ((x - ox) / cell), r = (int) ((y - oy) / cell);
        if (r < 0 || c < 0 || r >= host.puzzle().n || c >= host.puzzle().n) return null;
        return new int[]{r, c};
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        // Hint overlay (no timeout): next board interaction dismisses
        // it, and the interaction itself proceeds normally.
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN
                || (host.draftMode() && host.draftEnabled()
                        && e.getActionMasked() == MotionEvent.ACTION_UP))
            host.dismissHintOverlay();
        if (host.manualPaused()) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP)
                host.setManualPaused(false);
            return true; // tap only resumes; never marks a cell
        }
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX(); downY = e.getY();
            downTime = System.currentTimeMillis();
        }
        if (host.puzzle() == null || host.boardDone() || host.finishing()) return true;
        int[] rc = cellAt(e.getX(), e.getY());
        if (host.draftMode() && host.draftEnabled()) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP && rc != null) {
                if (!tryPageSwipe(e)) host.draftTap(rc[0], rc[1]);
            }
            return true;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                if (rc == null) return true;
                downR = rc[0]; downC = rc[1];
                downTime = System.currentTimeMillis();
                longPressed = false; dragged = false;
                // Stroke mode fixed by the starting cell: manual
                // X erases, empty paints, anything else no stroke.
                dragMode = DragStroke.modeFor(host.state()[downR][downC],
                        host.isAutoX(downR, downC));
                final int r = downR, c = downC;
                longPressTask = () -> {
                    longPressed = true;
                    host.toggleCat(r, c);
                };
                handler.postDelayed(longPressTask,
                        ViewConfiguration.getLongPressTimeout());
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (rc == null || longPressed) return true;
                if (rc[0] != downR || rc[1] != downC) {
                    if (!dragged) {
                        dragged = true;
                        handler.removeCallbacks(longPressTask);
                        // One undo snapshot for the whole stroke.
                        if (dragMode != DragStroke.NONE) {
                            host.pushUndo();
                            host.dragApply(downR, downC, dragMode);
                        }
                    }
                    host.dragApply(rc[0], rc[1], dragMode);
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                handler.removeCallbacks(longPressTask);
                if (!longPressed && tryPageSwipe(e)) {
                    // Roll back any X paint from this stroke: the
                    // pre-stroke undo snapshot restores exact cells.
                    if (dragged && dragMode != DragStroke.NONE) host.undo();
                    dragged = false; dragMode = DragStroke.NONE;
                    return true;
                }
                if (dragged && dragMode != DragStroke.NONE)
                    host.persistGameState();
                if (longPressed || dragged || rc == null) return true;
                long now = System.currentTimeMillis();
                boolean doubleTap = rc[0] == lastTapR && rc[1] == lastTapC
                        && now - lastTapTime < 350;
                if (doubleTap) {
                    // first tap already toggled an X; undo that, place cat
                    host.undo();
                    host.toggleCat(rc[0], rc[1]);
                    lastTapR = lastTapC = -1;
                } else {
                    host.toggleX(rc[0], rc[1]);
                    lastTapR = rc[0]; lastTapC = rc[1]; lastTapTime = now;
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(longPressTask);
                if (dragged && dragMode != DragStroke.NONE)
                    host.persistGameState();
                return true;
        }
        return true;
    }
    private boolean tryPageSwipe(MotionEvent e) {
        float density = getResources().getDisplayMetrics().density;
        return host.campaignPageSwipe((e.getX() - downX) / density,
                (e.getY() - downY) / density,
                System.currentTimeMillis() - downTime);
    }
}
