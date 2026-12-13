package com.matedoku.app;

import static com.matedoku.app.Theme.*;

import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/**
 * Drawn icon button, one consistent Lucide-style outline set
 * (24-unit grid, same stroke weight and ink colour family;
 * only game-pill blocks, hint badge and hearts carry colour).
 * Trophy is ink, never gold. Bulb has round glass, filament
 * and screw base so it reads at small size.
 * Extracted from MainActivity (v1.22 refactor).
 */
class IconView extends View {
    static final int GAME = 0, HELP = 1, STATS = 2, SETTINGS = 3,
            UNDO = 4, HINT = 5, DRAFT = 6, CLEAR = 7, FLAME = 8,
            PLUS = 9, RESTART = 10, PAUSE = 11, PLAY = 12,
            SHARE = 13, LOCK = 14, CLOSE = 15, TRASH = 16,
            TAP = 17, DRAG = 18, HEART = 19, CLOCK = 20,
            CHECK = 21, FLAG = 22, TARGET = 23;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int type;
    private final String label;
    float scale = 1f;
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private float sdp(float v) { return dp(v * scale); }
    boolean active;    // draft on: highlighted pill behind icon
    boolean dimmed;    // undo with empty stack
    int tint;          // 0 = default ink (status/history icons)
    String badge;      // hint: credits left; draft: "count/limit"
    int badgeColor = 0xFFE78284; // hint red; draft mauve/red-at-cap
    String modeText;   // game pill: Daily / Endless
    IconView(android.content.Context ctx, int type, String label) {
        super(ctx);
        this.type = type;
        this.label = label;
    }
    // Lucide 24-grid -> view coords around (cx, cy).
    private float gx(float cx, float v) { return cx + (v - 12) * sdp(1.18f); }
    private float gy(float cy, float v) { return cy + (v - 12) * sdp(1.18f); }
    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        float cx = w / 2f;
        float cy = label == null ? h / 2f : h * 0.40f;
        int ink = tint != 0 ? tint : active ? 0xFFF4B8E4 : INK;
        if (dimmed) ink = SURFACE0;
        if (active) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF6E5A8E); // mauve-tinted, Draft-on
            canvas.drawRoundRect(new RectF(cx - sdp(26), cy - sdp(17),
                    cx + sdp(26), cy + sdp(17)), sdp(12), sdp(12), paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(sdp(1.9f));
        paint.setColor(ink);
        switch (type) {
            case GAME: { // pill: blocks + mode text + chevron
                // Pill sizes to its text (v1.35): fixed width let
                // "Campaign" collide with the chevron and spill
                // the level digit outside the pill. v1.37: the
                // width budget must cover the real text start
                // (30dp) plus a clear gap before the chevron —
                // the old 24+26 budget left only ~6dp and the
                // view-width cap ate even that on device.
                String mode = modeText != null ? modeText : "Daily";
                paint.setTextSize(sdp(13));
                paint.setTypeface(Typeface.DEFAULT_BOLD);
                float textW = paint.measureText(mode);
                float pillW = Math.min(w - sdp(4),
                        sdp(30) + textW + sdp(12) + sdp(14));
                float pillL = sdp(2), pillR = pillL + pillW;
                paint.setStyle(Paint.Style.STROKE);
                canvas.drawRoundRect(new RectF(pillL, cy - sdp(15),
                        pillR, cy + sdp(15)), sdp(11), sdp(11), paint);
                float cell = sdp(9);
                float x0 = pillL + sdp(6), y0 = cy - cell;
                int[] cols = {0, 5, 3, 7};
                paint.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 4; i++) {
                    paint.setColor(dimmed ? SURFACE0
                            : REGION_COLORS[cols[i]]);
                    float x = x0 + (i % 2) * cell;
                    float y = y0 + (i / 2) * cell;
                    canvas.drawRoundRect(new RectF(x + sdp(0.8f),
                            y + sdp(0.8f), x + cell - sdp(0.8f),
                            y + cell - sdp(0.8f)), sdp(2), sdp(2), paint);
                }
                paint.setColor(ink);
                paint.setTextSize(sdp(13));
                paint.setTypeface(Typeface.DEFAULT_BOLD);
                paint.setTextAlign(Paint.Align.LEFT);
                canvas.drawText(mode, pillL + sdp(30),
                        cy + sdp(4.5f), paint);
                paint.setTypeface(Typeface.DEFAULT);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(sdp(2.2f));
                Path chev = new Path();
                chev.moveTo(pillR - sdp(14), cy - sdp(5));
                chev.lineTo(pillR - sdp(9), cy);
                chev.lineTo(pillR - sdp(14), cy + sdp(5));
                canvas.drawPath(chev, paint);
                break;
            }
            case HELP: { // circle-help
                canvas.drawCircle(cx, cy, sdp(13.5f), paint);
                Path q = new Path();
                q.moveTo(gx(cx, 9.1f), gy(cy, 9));
                q.arcTo(new RectF(gx(cx, 9), gy(cy, 5.8f),
                        gx(cx, 15), gy(cy, 11.8f)), 180, 190, false);
                q.cubicTo(gx(cx, 14), gy(cy, 12.6f), gx(cx, 12),
                        gy(cy, 13), gx(cx, 12), gy(cy, 15));
                canvas.drawPath(q, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(gx(cx, 12), gy(cy, 17.2f),
                        sdp(1.5f), paint);
                break;
            }
            case STATS: { // trophy, outline, ink (never gold)
                Path cup = new Path();
                cup.moveTo(gx(cx, 6), gy(cy, 3));
                cup.lineTo(gx(cx, 18), gy(cy, 3));
                cup.lineTo(gx(cx, 18), gy(cy, 9));
                cup.arcTo(new RectF(gx(cx, 6), gy(cy, 3),
                        gx(cx, 18), gy(cy, 15)), 0, 180, false);
                cup.close();
                canvas.drawPath(cup, paint);
                // handles
                Path lh = new Path();
                lh.moveTo(gx(cx, 6), gy(cy, 5));
                lh.lineTo(gx(cx, 4.5f), gy(cy, 5));
                lh.arcTo(new RectF(gx(cx, 2), gy(cy, 5),
                        gx(cx, 7), gy(cy, 10)), -90, -180, false);
                lh.lineTo(gx(cx, 6.4f), gy(cy, 10));
                canvas.drawPath(lh, paint);
                Path rh = new Path();
                rh.moveTo(gx(cx, 18), gy(cy, 5));
                rh.lineTo(gx(cx, 19.5f), gy(cy, 5));
                rh.arcTo(new RectF(gx(cx, 17), gy(cy, 5),
                        gx(cx, 22), gy(cy, 10)), -90, 180, false);
                rh.lineTo(gx(cx, 17.6f), gy(cy, 10));
                canvas.drawPath(rh, paint);
                // stem flaring to base + base line
                Path stem = new Path();
                stem.moveTo(gx(cx, 10.2f), gy(cy, 14.4f));
                stem.lineTo(gx(cx, 10.2f), gy(cy, 17));
                stem.cubicTo(gx(cx, 10.2f), gy(cy, 18.4f),
                        gx(cx, 8.2f), gy(cy, 19.4f),
                        gx(cx, 8), gy(cy, 21));
                stem.moveTo(gx(cx, 13.8f), gy(cy, 14.4f));
                stem.lineTo(gx(cx, 13.8f), gy(cy, 17));
                stem.cubicTo(gx(cx, 13.8f), gy(cy, 18.4f),
                        gx(cx, 15.8f), gy(cy, 19.4f),
                        gx(cx, 16), gy(cy, 21));
                canvas.drawPath(stem, paint);
                canvas.drawLine(gx(cx, 5), gy(cy, 21),
                        gx(cx, 19), gy(cy, 21), paint);
                break;
            }
            case SETTINGS: { // cog outline + centre circle
                Path gear = new Path();
                int teeth = 8;
                float rOut = sdp(13.5f), rIn = sdp(10.2f);
                for (int i = 0; i < teeth; i++) {
                    double a = i * 2 * Math.PI / teeth - Math.PI / 2;
                    double step = 2 * Math.PI / teeth;
                    double[] angs = {a, a + step * 0.22,
                            a + step * 0.48, a + step * 0.70};
                    float[] rads = {rIn, rOut, rOut, rIn};
                    for (int k = 0; k < 4; k++) {
                        float x = cx + (float) Math.cos(angs[k]) * rads[k];
                        float y = cy + (float) Math.sin(angs[k]) * rads[k];
                        if (i == 0 && k == 0) gear.moveTo(x, y);
                        else gear.lineTo(x, y);
                    }
                }
                gear.close();
                canvas.drawPath(gear, paint);
                canvas.drawCircle(cx, cy, sdp(4.6f), paint);
                break;
            }
            case UNDO: { // undo-2 bent arrow
                Path head = new Path();
                head.moveTo(gx(cx, 9), gy(cy, 14));
                head.lineTo(gx(cx, 4), gy(cy, 9));
                head.lineTo(gx(cx, 9), gy(cy, 4));
                canvas.drawPath(head, paint);
                Path shaft = new Path();
                shaft.moveTo(gx(cx, 4), gy(cy, 9));
                shaft.lineTo(gx(cx, 14.5f), gy(cy, 9));
                shaft.arcTo(new RectF(gx(cx, 9), gy(cy, 9),
                        gx(cx, 20), gy(cy, 20)), -90, 180, false);
                shaft.lineTo(gx(cx, 14.5f), gy(cy, 20));
                canvas.drawPath(shaft, paint);
                break;
            }
            case HINT: { // light bulb: glass, filament, base
                Path glass = new Path();
                glass.moveTo(gx(cx, 9), gy(cy, 17.5f));
                glass.cubicTo(gx(cx, 9.2f), gy(cy, 16),
                        gx(cx, 8), gy(cy, 15.2f),
                        gx(cx, 7.4f), gy(cy, 14));
                glass.cubicTo(gx(cx, 6.4f), gy(cy, 12.6f),
                        gx(cx, 6), gy(cy, 10.6f),
                        gx(cx, 6), gy(cy, 9));
                glass.arcTo(new RectF(gx(cx, 6), gy(cy, 3),
                        gx(cx, 18), gy(cy, 15)), 180, 180, false);
                glass.cubicTo(gx(cx, 18), gy(cy, 10.6f),
                        gx(cx, 17.6f), gy(cy, 12.6f),
                        gx(cx, 16.6f), gy(cy, 14));
                glass.cubicTo(gx(cx, 16), gy(cy, 15.2f),
                        gx(cx, 14.8f), gy(cy, 16),
                        gx(cx, 15), gy(cy, 17.5f));
                canvas.drawPath(glass, paint);
                // filament: posts + W, visible inside glass
                paint.setStrokeWidth(sdp(1.6f));
                Path fil = new Path();
                fil.moveTo(gx(cx, 10), gy(cy, 17.5f));
                fil.lineTo(gx(cx, 10), gy(cy, 13));
                fil.lineTo(gx(cx, 11), gy(cy, 11));
                fil.lineTo(gx(cx, 12), gy(cy, 13));
                fil.lineTo(gx(cx, 13), gy(cy, 11));
                fil.lineTo(gx(cx, 14), gy(cy, 13));
                fil.lineTo(gx(cx, 14), gy(cy, 17.5f));
                canvas.drawPath(fil, paint);
                // screw base: two ridges + contact
                paint.setStrokeWidth(sdp(1.9f));
                canvas.drawLine(gx(cx, 9.5f), gy(cy, 19.5f),
                        gx(cx, 14.5f), gy(cy, 19.5f), paint);
                canvas.drawLine(gx(cx, 10.2f), gy(cy, 21.8f),
                        gx(cx, 13.8f), gy(cy, 21.8f), paint);
                break;
            }
            case DRAFT: { // pencil
                Path pencil = new Path();
                pencil.moveTo(gx(cx, 16.5f), gy(cy, 3.5f));
                pencil.lineTo(gx(cx, 20.5f), gy(cy, 7.5f));
                pencil.lineTo(gx(cx, 8), gy(cy, 20));
                pencil.lineTo(gx(cx, 3.5f), gy(cy, 21));
                pencil.lineTo(gx(cx, 4.5f), gy(cy, 16.5f));
                pencil.close();
                canvas.drawPath(pencil, paint);
                canvas.drawLine(gx(cx, 14.5f), gy(cy, 5.5f),
                        gx(cx, 18.5f), gy(cy, 9.5f), paint);
                canvas.drawLine(gx(cx, 4.5f), gy(cy, 16.5f),
                        gx(cx, 8), gy(cy, 20), paint);
                break;
            }
            case FLAME: { // Lucide flame outline, ink like other icons
                Path flame = new Path();
                flame.moveTo(gx(cx, 8.5f), gy(cy, 14.5f));
                flame.arcTo(new RectF(gx(cx, 6), gy(cy, 9.5f),
                        gx(cx, 11), gy(cy, 14.5f)), 90, -90, false);
                flame.cubicTo(gx(cx, 11), gy(cy, 10.62f),
                        gx(cx, 10.5f), gy(cy, 10),
                        gx(cx, 10), gy(cy, 9));
                flame.cubicTo(gx(cx, 8.93f), gy(cy, 6.86f),
                        gx(cx, 9.78f), gy(cy, 4.95f),
                        gx(cx, 12), gy(cy, 3));
                flame.cubicTo(gx(cx, 12.5f), gy(cy, 5.5f),
                        gx(cx, 14), gy(cy, 7.9f),
                        gx(cx, 16), gy(cy, 9.5f));
                flame.cubicTo(gx(cx, 18), gy(cy, 11.1f),
                        gx(cx, 19), gy(cy, 13),
                        gx(cx, 19), gy(cy, 15));
                flame.arcTo(new RectF(gx(cx, 5), gy(cy, 8),
                        gx(cx, 19), gy(cy, 22)), 0, 180, false);
                flame.cubicTo(gx(cx, 5), gy(cy, 13.85f),
                        gx(cx, 5.43f), gy(cy, 12.71f),
                        gx(cx, 6), gy(cy, 12));
                flame.arcTo(new RectF(gx(cx, 3.5f), gy(cy, 12),
                        gx(cx, 8.5f), gy(cy, 17)), -90, 90, false);
                flame.close();
                canvas.drawPath(flame, paint);
                break;
            }
            case PLUS: { // plus in a circle: new puzzle
                canvas.drawCircle(cx, cy, sdp(12), paint);
                canvas.drawLine(cx - sdp(6), cy, cx + sdp(6), cy, paint);
                canvas.drawLine(cx, cy - sdp(6), cx, cy + sdp(6), paint);
                break;
            }
            case RESTART: { // rotate-ccw
                Path arc = new Path();
                arc.arcTo(new RectF(gx(cx, 4), gy(cy, 4),
                        gx(cx, 20), gy(cy, 20)), -60, -300, false);
                canvas.drawPath(arc, paint);
                Path head = new Path();
                head.moveTo(gx(cx, 3), gy(cy, 4));
                head.lineTo(gx(cx, 3), gy(cy, 9));
                head.lineTo(gx(cx, 8), gy(cy, 9));
                canvas.drawPath(head, paint);
                break;
            }
            case PAUSE: { // two bars
                paint.setStrokeWidth(sdp(3.4f));
                canvas.drawLine(gx(cx, 9), gy(cy, 5),
                        gx(cx, 9), gy(cy, 19), paint);
                canvas.drawLine(gx(cx, 15), gy(cy, 5),
                        gx(cx, 15), gy(cy, 19), paint);
                break;
            }
            case PLAY: { // triangle
                Path tri = new Path();
                tri.moveTo(gx(cx, 7), gy(cy, 4));
                tri.lineTo(gx(cx, 19), gy(cy, 12));
                tri.lineTo(gx(cx, 7), gy(cy, 20));
                tri.close();
                canvas.drawPath(tri, paint);
                break;
            }
            case SHARE: { // share-2: nodes + links
                canvas.drawLine(gx(cx, 8.6f), gy(cy, 10.8f),
                        gx(cx, 15.4f), gy(cy, 6.2f), paint);
                canvas.drawLine(gx(cx, 8.6f), gy(cy, 13.2f),
                        gx(cx, 15.4f), gy(cy, 17.8f), paint);
                canvas.drawCircle(gx(cx, 6), gy(cy, 12), sdp(3.4f), paint);
                canvas.drawCircle(gx(cx, 18), gy(cy, 5), sdp(3.4f), paint);
                canvas.drawCircle(gx(cx, 18), gy(cy, 19), sdp(3.4f), paint);
                break;
            }
            case LOCK: { // padlock
                canvas.drawRoundRect(new RectF(gx(cx, 5), gy(cy, 11),
                        gx(cx, 19), gy(cy, 21)), sdp(2.5f), sdp(2.5f),
                        paint);
                Path shackle = new Path();
                shackle.arcTo(new RectF(gx(cx, 8), gy(cy, 3),
                        gx(cx, 16), gy(cy, 13)), 180, 180, false);
                canvas.drawPath(shackle, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, gy(cy, 16), sdp(1.8f), paint);
                break;
            }
            case CLOSE: { // x
                float m = sdp(7);
                canvas.drawLine(cx - m, cy - m, cx + m, cy + m, paint);
                canvas.drawLine(cx - m, cy + m, cx + m, cy - m, paint);
                break;
            }
            case TRASH: { // trash-2
                canvas.drawLine(gx(cx, 4), gy(cy, 6),
                        gx(cx, 20), gy(cy, 6), paint);
                Path can = new Path();
                can.moveTo(gx(cx, 6), gy(cy, 6));
                can.lineTo(gx(cx, 7), gy(cy, 20));
                can.lineTo(gx(cx, 17), gy(cy, 20));
                can.lineTo(gx(cx, 18), gy(cy, 6));
                canvas.drawPath(can, paint);
                canvas.drawLine(gx(cx, 9.5f), gy(cy, 6),
                        gx(cx, 9.5f), gy(cy, 3.5f), paint);
                canvas.drawLine(gx(cx, 9.5f), gy(cy, 3.5f),
                        gx(cx, 14.5f), gy(cy, 3.5f), paint);
                canvas.drawLine(gx(cx, 14.5f), gy(cy, 3.5f),
                        gx(cx, 14.5f), gy(cy, 6), paint);
                canvas.drawLine(gx(cx, 10), gy(cy, 10),
                        gx(cx, 10), gy(cy, 16), paint);
                canvas.drawLine(gx(cx, 14), gy(cy, 10),
                        gx(cx, 14), gy(cy, 16), paint);
                break;
            }
            case TAP: { // tap target: rings + dot
                canvas.drawCircle(cx, cy, sdp(11), paint);
                canvas.drawCircle(cx, cy, sdp(6), paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, cy, sdp(2.2f), paint);
                break;
            }
            case DRAG: { // move arrows
                canvas.drawLine(gx(cx, 12), gy(cy, 3),
                        gx(cx, 12), gy(cy, 21), paint);
                canvas.drawLine(gx(cx, 3), gy(cy, 12),
                        gx(cx, 21), gy(cy, 12), paint);
                Path heads = new Path();
                heads.moveTo(gx(cx, 8), gy(cy, 6.5f));
                heads.lineTo(gx(cx, 12), gy(cy, 3));
                heads.lineTo(gx(cx, 16), gy(cy, 6.5f));
                heads.moveTo(gx(cx, 8), gy(cy, 17.5f));
                heads.lineTo(gx(cx, 12), gy(cy, 21));
                heads.lineTo(gx(cx, 16), gy(cy, 17.5f));
                heads.moveTo(gx(cx, 6.5f), gy(cy, 8));
                heads.lineTo(gx(cx, 3), gy(cy, 12));
                heads.lineTo(gx(cx, 6.5f), gy(cy, 16));
                heads.moveTo(gx(cx, 17.5f), gy(cy, 8));
                heads.lineTo(gx(cx, 21), gy(cy, 12));
                heads.lineTo(gx(cx, 17.5f), gy(cy, 16));
                canvas.drawPath(heads, paint);
                break;
            }
            case HEART: { // heart outline
                Path heart = new Path();
                heart.moveTo(cx, gy(cy, 20));
                heart.cubicTo(gx(cx, 5), gy(cy, 15),
                        gx(cx, 3.5f), gy(cy, 11),
                        gx(cx, 3.5f), gy(cy, 8));
                heart.arcTo(new RectF(gx(cx, 3.5f), gy(cy, 4.5f),
                        gx(cx, 12), gy(cy, 12)), 180, 180, false);
                heart.arcTo(new RectF(gx(cx, 12), gy(cy, 4.5f),
                        gx(cx, 20.5f), gy(cy, 12)), 180, 180, false);
                heart.cubicTo(gx(cx, 20.5f), gy(cy, 11),
                        gx(cx, 19), gy(cy, 15), cx, gy(cy, 20));
                canvas.drawPath(heart, paint);
                break;
            }
            case CLOCK: { // clock
                canvas.drawCircle(cx, cy, sdp(12), paint);
                canvas.drawLine(cx, cy, cx, gy(cy, 6), paint);
                canvas.drawLine(cx, cy, gx(cx, 16), gy(cy, 14), paint);
                break;
            }
            case CHECK: { // check in a circle
                canvas.drawCircle(cx, cy, sdp(12), paint);
                Path tick = new Path();
                tick.moveTo(gx(cx, 7.5f), gy(cy, 12.5f));
                tick.lineTo(gx(cx, 10.5f), gy(cy, 15.5f));
                tick.lineTo(gx(cx, 16.5f), gy(cy, 8.5f));
                canvas.drawPath(tick, paint);
                break;
            }
            case FLAG: { // flag: abandoned
                canvas.drawLine(gx(cx, 5), gy(cy, 21),
                        gx(cx, 5), gy(cy, 3), paint);
                Path flag = new Path();
                flag.moveTo(gx(cx, 5), gy(cy, 4));
                flag.lineTo(gx(cx, 19), gy(cy, 7.5f));
                flag.lineTo(gx(cx, 5), gy(cy, 12));
                canvas.drawPath(flag, paint);
                break;
            }
            case TARGET: { // accuracy target
                canvas.drawCircle(cx, cy, sdp(12), paint);
                canvas.drawCircle(cx, cy, sdp(7), paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, cy, sdp(2.4f), paint);
                break;
            }
            case CLEAR: { // dashed circle + x
                paint.setPathEffect(new DashPathEffect(
                        new float[]{sdp(4), sdp(3)}, 0));
                canvas.drawCircle(cx, cy, sdp(11.5f), paint);
                paint.setPathEffect(null);
                float m = sdp(4.5f);
                canvas.drawLine(cx - m, cy - m, cx + m, cy + m, paint);
                canvas.drawLine(cx - m, cy + m, cx + m, cy - m, paint);
                break;
            }
        }
        if (badge != null) {
            // Pill sized to the text: "3" (hint) stays a circle,
            // "2/3" (draft count/limit) gets room to read.
            paint.setTextSize(sdp(11));
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            float tw = paint.measureText(badge);
            float bw = Math.max(sdp(16), tw + sdp(9));
            float bx = cx + sdp(14), by = cy - sdp(13);
            // Keep a wide "2/3" pill inside narrow buttons.
            bx = Math.max(bw / 2f + 2,
                    Math.min(bx, w - bw / 2f - 2));
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(badgeColor);
            canvas.drawRoundRect(new RectF(bx - bw / 2f, by - sdp(8),
                    bx + bw / 2f, by + sdp(8)), sdp(8), sdp(8), paint);
            paint.setColor(CRUST);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(badge, bx, by + sdp(4), paint);
            paint.setTypeface(Typeface.DEFAULT);
        }
        if (label != null) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(active ? 0xFFBABBF1 : SUBTEXT);
            if (dimmed) paint.setColor(SURFACE0);
            paint.setTextSize(sdp(11));
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(label, cx, h - sdp(7), paint);
        }
    }
}
