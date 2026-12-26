package org.mzgram.player.local;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

/** Smooth Material 3 animated 3-bar equalizer wave shown over the currently playing track. */
final class PlayingWaveView extends View {
    private static final float[] PHASES = {0f, 2.1f, 4.2f};
    private static final float[] SPEEDS = {5.8f, 7.2f, 6.4f};
    private static final float[] PAUSED_HEIGHTS = {0.32f, 0.52f, 0.38f};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bar = new RectF();
    private boolean playing;

    PlayingWaveView(Context context) {
        super(context);
        paint.setColor(0xFFFFFFFF);
    }

    void setBarColor(int color) {
        if (paint.getColor() != color) {
            paint.setColor(color);
            invalidate();
        }
    }

    void setPlaying(boolean isPlaying) {
        if (playing == isPlaying) return;
        playing = isPlaying;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float barW = dp(3.2f);
        float gap = dp(3.0f);
        float totalW = barW * 3 + gap * 2;
        float startX = (w - totalW) * 0.5f;
        float maxH = h * 0.72f;
        float baseY = (h + maxH) * 0.5f;
        float radius = barW * 0.5f;

        float t = SystemClock.uptimeMillis() / 1000f;
        for (int i = 0; i < 3; i++) {
            float fraction;
            if (playing) {
                float wave = (float) (0.5 + 0.5 * Math.sin(t * SPEEDS[i] + PHASES[i]));
                fraction = 0.26f + 0.74f * wave;
            } else {
                fraction = PAUSED_HEIGHTS[i];
            }
            float bh = Math.max(barW, maxH * fraction);
            float left = startX + i * (barW + gap);
            bar.set(left, baseY - bh, left + barW, baseY);
            canvas.drawRoundRect(bar, radius, radius, paint);
        }
        if (playing && getVisibility() == VISIBLE) {
            postInvalidateOnAnimation();
        }
    }
}
