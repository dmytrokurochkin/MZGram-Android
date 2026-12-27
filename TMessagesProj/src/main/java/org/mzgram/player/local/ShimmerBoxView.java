package org.mzgram.player.local;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import androidx.annotation.NonNull;

/**
 * Lightweight Material 3 diagonal shimmer skeleton view synchronized globally across sibling tiles.
 * Automatically stops animating when hidden or detached.
 */
class ShimmerBoxView extends View {
    private static final long PERIOD_MS = 1250L;

    private final Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sweepPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final RectF rect = new RectF();
    private float radiusPx;
    private int baseColor;
    private int highlightColor;
    private int lastWidth;
    private boolean animating = true;

    ShimmerBoxView(Context context, int baseColor, int highlightColor, float radiusPx) {
        super(context);
        this.baseColor = baseColor;
        this.highlightColor = highlightColor;
        this.radiusPx = radiusPx;
        basePaint.setColor(baseColor);
    }

    void setAnimating(boolean active) {
        if (animating == active) return;
        animating = active;
        if (active && getVisibility() == VISIBLE) {
            postInvalidateOnAnimation();
        }
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && animating) {
            postInvalidateOnAnimation();
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        rect.set(0, 0, w, h);
        canvas.drawRoundRect(rect, radiusPx, radiusPx, basePaint);
        if (!animating) return;

        if (w != lastWidth || sweepPaint.getShader() == null) {
            lastWidth = w;
            float span = Math.max(w * 0.9f, 120f);
            sweepPaint.setShader(new LinearGradient(
                    0f, 0f, span, span * 0.35f,
                    new int[]{0x00000000, highlightColor, 0x00000000},
                    new float[]{0f, 0.5f, 1f},
                    Shader.TileMode.CLAMP));
        }

        float phase = (SystemClock.uptimeMillis() % PERIOD_MS) / (float) PERIOD_MS;
        float travel = w * 2.2f;
        float tx = -w * 0.8f + phase * travel;
        matrix.setTranslate(tx, 0f);
        sweepPaint.getShader().setLocalMatrix(matrix);
        canvas.drawRoundRect(rect, radiusPx, radiusPx, sweepPaint);

        if (getVisibility() == VISIBLE && isAttachedToWindow()) {
            postInvalidateOnAnimation();
        }
    }
}
