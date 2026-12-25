package org.mzgram.welcome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.os.SystemClock;

import androidx.core.graphics.ColorUtils;

import org.mzgram.appearance.SceneView;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CubicBezierInterpolator;

/**
 * The live pictures of the welcome screen: the mosasaur, a chat that keeps deleted messages, and the
 * plugins. They follow the finger while the pages turn. The page about the look has a view of its own.
 */
public class WelcomePictureView extends SceneView {

    public static final int HELLO = 0, PRIVACY = 1, LOOK = 2, PLUGINS = 3, PAGES = 4;

    /** The pictures need this many units of height; on a lower screen they get smaller. */
    private static final float H = 310;
    private static final int[] AROUND = {R.drawable.arc_ghost, R.drawable.baseline_palette_24,
            R.drawable.baseline_extension_24, R.drawable.input_ai_star};
    private static final int[] TILES = {R.drawable.baseline_extension_24, R.drawable.baseline_videogame_asset_16,
            R.drawable.msg_translate, R.drawable.msg_filled_data_music, R.drawable.baseline_code_24, R.drawable.baseline_palette_24};
    private static final int[] TURN = {0, 2, 4, 1, 5, 3};

    private final Path shape = new Path(), wave = new Path();
    private final long start = SystemClock.uptimeMillis();
    private float page;

    public WelcomePictureView(Context context) {
        super(context);
    }

    /** The open page; between two pages while the finger moves them. */
    public void setPage(float value) {
        page = value;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (getWidth() == 0 || getHeight() == 0) {
            return;
        }
        updateColors();
        s = Math.min(getWidth() / W, getHeight() / H);
        h = getHeight() / s;
        // A still picture shows every scene in the middle of its story.
        final boolean moves = SharedConfig.animationsEnabled();
        final float time = moves ? (SystemClock.uptimeMillis() - start) / 1000f : 3f;
        boolean drawn = false;
        for (int i = 0; i < PAGES; i++) {
            final float away = i - page;
            if (i == LOOK || Math.abs(away) >= 1f) {
                continue;
            }
            drawn = true;
            final int saved;
            if (away == 0) {
                saved = canvas.save();
            } else {
                layer.setAlpha(Math.round(255 * Math.max(0f, 1f - Math.abs(away) * 1.3f)));
                saved = canvas.saveLayer(0, 0, getWidth(), getHeight(), layer);
            }
            canvas.translate((getWidth() - W * s) / 2f + (LocaleController.isRTL ? -away : away) * getWidth() * .6f, 0);
            if (i == HELLO) {
                drawHello(canvas, time);
            } else if (i == PRIVACY) {
                drawPrivacy(canvas, time);
            } else {
                drawPlugins(canvas, time);
            }
            canvas.restoreToCount(saved);
        }
        if (drawn && moves) {
            invalidate();
        }
    }

    private static float sin(double value) {
        return (float) Math.sin(value);
    }

    /** 0 before the moment, 1 after it, smoothly in between. */
    private static float ease(float time, float from, float length) {
        final float t = Math.max(0f, Math.min(1f, (time - from) / length));
        return CubicBezierInterpolator.EASE_BOTH.getInterpolation(t);
    }

    // ---- hello ----

    private void drawHello(Canvas canvas, float time) {
        final float cx = W / 2, cy = h / 2, r = Math.min(112, h / 2 - 44);

        canvas.save();
        canvas.rotate(time * 5 % 360, u(cx), u(cy));
        shape.rewind();
        for (int i = 0; i < 240; i++) {
            final double a = Math.PI * 2 * i / 240;
            final float d = u(r * (1 + .042f * (float) Math.cos(a * 12)));
            final float x = u(cx) + d * (float) Math.cos(a), y = u(cy) + d * (float) Math.sin(a);
            if (i == 0) {
                shape.moveTo(x, y);
            } else {
                shape.lineTo(x, y);
            }
        }
        shape.close();
        fill.setColor(accent);
        canvas.drawPath(shape, fill);
        canvas.clipPath(shape);
        canvas.rotate(-(time * 5 % 360), u(cx), u(cy));
        drawWave(canvas, cx, cy + r * .2f, r, time * 1.1f, .12f);
        canvas.save();
        canvas.translate(0, u(sin(time * 1.3) * 5));
        canvas.rotate(sin(time * 1.3 + .8) * 3, u(cx), u(cy));
        icon(canvas, R.drawable.mzgram_icon_foreground, cx, cy, r * 2.9f, onAccent);
        canvas.restore();
        drawWave(canvas, cx, cy + r * .42f, r, -time * 1.4f + 2, .16f);
        canvas.restore();

        for (int i = 0; i < AROUND.length; i++) {
            final double a = Math.toRadians(new int[]{-142, -36, 144, 38}[i]);
            final float x = cx + (r + 34) * (float) Math.cos(a), y = cy + (r + 16) * (float) Math.sin(a);
            canvas.save();
            canvas.translate(0, u(sin(time * 1.2 + i * 1.7) * 4));
            circle(canvas, x, y, 25, tonal);
            icon(canvas, AROUND[i], x, y, 25, onTonal);
            canvas.restore();
        }
    }

    private void drawWave(Canvas canvas, float cx, float level, float r, float time, float part) {
        wave.rewind();
        final float left = cx - r * 1.1f, right = cx + r * 1.1f;
        wave.moveTo(u(left), u(level + r * 2));
        for (float x = left; x <= right; x += 6) {
            wave.lineTo(u(x), u(level + sin(x * .045 + time) * 5));
        }
        wave.lineTo(u(right), u(level + r * 2));
        wave.close();
        fill.setColor(tint(onAccent, part));
        canvas.drawPath(wave, fill);
    }

    // ---- privacy ----

    private void drawPrivacy(Canvas canvas, float time) {
        final float top = (h - 276) / 2 + 12, t = time % 7;
        final float end = 1f - ease(t, 6.5f, .4f);
        final float deleted = ease(t, 1f, .35f) * end, saved = ease(t, 2.4f, .35f) * end;
        final int red = Theme.getColor(Theme.key_text_RedBold) | 0xFF000000;
        final int bubble = bg;

        fillRect(canvas, 36, top, 324, top + 276, 28, panel);
        circle(canvas, 66, top + 32, 17, avatarColor(0));
        bar(canvas, 94, top + 20, 92, 9, tint(onBg, .85f));
        bar(canvas, 94, top + 37, 58, 7, tint(sub, .6f));

        // The other side deletes this message, and it stays.
        float y = top + 66;
        fillRect(canvas, 52, y, 258, y + 56, 18, ColorUtils.blendARGB(bubble, red, .16f * deleted));
        bar(canvas, 68, y + 15, 172, 8, tint(onBg, lerp(.72f, .42f, deleted)));
        bar(canvas, 68, y + 33, 112, 8, tint(onBg, lerp(.72f, .42f, deleted)));
        badge(canvas, 258, y + 52, deleted, R.drawable.baseline_delete_24, red, 0xFFFFFFFF);

        y += 66;
        fillRect(canvas, 178, y, 308, y + 38, 18, tonal);
        bar(canvas, 194, y + 15, 98, 8, tint(onTonal, .8f));

        // A view-once photo goes to the gallery.
        y += 48;
        fillRect(canvas, 52, y, 180, y + 82, 18, avatarColor(4));
        icon(canvas, R.drawable.msg_filled_data_photos, 116, y + 41, 42, 0xFFFFFFFF);
        badge(canvas, 180, y + 78, saved, R.drawable.msg_download, accent, onAccent);

        canvas.save();
        canvas.translate(0, u(sin(time * 1.4) * 5));
        circle(canvas, 296, top + 18, 35, accent);
        icon(canvas, R.drawable.arc_ghost, 296, top + 18, 38, onAccent);
        canvas.restore();
    }

    private void badge(Canvas canvas, float cx, float cy, float part, int res, int color, int onColor) {
        if (part <= 0) {
            return;
        }
        canvas.save();
        canvas.scale(part, part, u(cx), u(cy));
        circle(canvas, cx, cy, 20, panel);
        circle(canvas, cx, cy, 17, color);
        icon(canvas, res, cx, cy, 20, onColor);
        canvas.restore();
    }

    // ---- plugins ----

    private void drawPlugins(Canvas canvas, float time) {
        final float top = (h - 256) / 2, size = 84, gap = 14;
        final float step = time / 1.3f;
        final int now = (int) step % TILES.length, before = (now + TILES.length - 1) % TILES.length;
        final float turn = ease(step % 1f, 0, .3f);
        for (int i = 0; i < TILES.length; i++) {
            final float on = TURN[now] == i ? turn : TURN[before] == i ? 1f - turn : 0f;
            final float l = 40 + i % 3 * (size + gap), t = top + i / 3 * (size + gap), cx = l + size / 2, cy = t + size / 2;
            canvas.save();
            canvas.scale(1f + .05f * on, 1f + .05f * on, u(cx), u(cy));
            // The chosen tile is rounder, as the Material buttons are.
            fillRect(canvas, l, t, l + size, t + size, lerp(24f, 38f, on), ColorUtils.blendARGB(tonal, accent, on));
            icon(canvas, TILES[i], cx, cy, 36, ColorUtils.blendARGB(onTonal, onAccent, on));
            canvas.restore();
        }

        // Ask AI: the question is typed in.
        final float y = top + 2 * (size + gap), t = time % 5.2f, typed = ease(t, .4f, 2.4f) * (1f - ease(t, 4.7f, .4f));
        fillRect(canvas, 40, y, 320, y + 60, 30, panel);
        circle(canvas, 70, y + 30, 21, accent);
        icon(canvas, R.drawable.input_ai_star, 70, y + 30, 24, onAccent);
        bar(canvas, 104, y + 25, Math.max(10, 184 * typed), 10, tint(onBg, .72f));
    }

    private static float lerp(float a, float b, float part) {
        return a + (b - a) * part;
    }
}
