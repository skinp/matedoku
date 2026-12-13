package com.matedoku.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

/** Bundled artwork loading (Mate piece), extracted v1.22 refactor. */
final class Assets {
    private Assets() { }

static Bitmap loadMatePiece(android.content.Context ctx) {
    try {
        int id = ctx.getResources().getIdentifier(
                "mate_piece", "drawable", ctx.getPackageName());
        if (id != 0)
            return BitmapFactory.decodeResource(ctx.getResources(), id);
    } catch (Exception ignored) { }
    return null;
}
}
