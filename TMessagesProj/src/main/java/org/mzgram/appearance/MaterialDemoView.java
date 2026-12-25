package org.mzgram.appearance;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.os.SystemClock;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;

/**
 * The live picture of the look window: the chat list, a chat and the player, drawn in the colours of
 * the current theme. Picking the other look turns every part into its counterpart in place. The scenes
 * change by themselves; a tap shows the next one.
 */
public class MaterialDemoView extends SceneView {

    private static final int MIN_HEIGHT_DP = 268;
    private static final int DOTS_DP = 20;
    private static final int SCENES = 3;
    private static final long SCENE_MS = 3000, SHOWCASE_MS = 1800, SLIDE_MS = 420;

    private static final float[] NAMES = {104, 78, 126, 92, 112, 84, 98};
    private static final float[] MESSAGES = {190, 214, 158, 202, 176, 208, 164};
    private static final float[] OUT = {0, 1, 1, 0, 0, 1};
    private static final float[] BUBBLES = {168, 132, 196, 214, 144, 176};

    private final AnimatedFloat look = new AnimatedFloat(this, 520, CubicBezierInterpolator.EASE_OUT_QUINT);
    private boolean material = true;
    private boolean lookSet;

    private int scene, previous;
    private long changedAt;
    private boolean running;
    private final Runnable next = this::nextScene;

    /** The welcome screen: the picture shows both looks by itself, and only while its page is open. */
    private boolean showcase, paused, turned;

    public MaterialDemoView(Context context) {
        super(context);
        setOnClickListener(v -> nextScene());
    }

    public void setMaterial(boolean value) {
        material = value;
        invalidate();
    }

    public void setShowcase() {
        showcase = true;
        material = false;
        setClickable(false);
    }

    public void setPaused(boolean value) {
        if (paused != value) {
            paused = value;
            schedule();
        }
    }

    // ---- scenes ----

    private void nextScene() {
        if (showcase && !turned) {
            // Every scene turns into the other look before the next one comes.
            turned = true;
            material = !material;
            schedule();
            invalidate();
            return;
        }
        turned = false;
        previous = scene;
        scene = (scene + 1) % SCENES;
        changedAt = SystemClock.uptimeMillis();
        schedule();
        invalidate();
    }

    private void schedule() {
        removeCallbacks(next);
        if (running && !paused && SharedConfig.animationsEnabled()) {
            postDelayed(next, showcase ? SHOWCASE_MS : SCENE_MS);
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        running = visibility == VISIBLE;
        schedule();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(next);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int min = dp(MIN_HEIGHT_DP);
        final int mode = MeasureSpec.getMode(heightMeasureSpec), size = MeasureSpec.getSize(heightMeasureSpec);
        final int height = mode == MeasureSpec.EXACTLY ? size : mode == MeasureSpec.AT_MOST ? Math.min(min, size) : min;
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), height);
    }

    // ---- drawing ----

    @Override
    protected void onDraw(Canvas canvas) {
        final int height = getHeight() - (showcase ? 0 : dp(DOTS_DP));
        if (getWidth() == 0 || height <= 0) {
            return;
        }
        updateColors();
        s = getWidth() / W;
        h = height / s;
        final float m = look.set(material ? 1f : 0f, !lookSet || !SharedConfig.animationsEnabled());
        lookSet = true;

        float t = changedAt == 0 || !SharedConfig.animationsEnabled() ? 1f
                : Math.min(1f, (SystemClock.uptimeMillis() - changedAt) / (float) SLIDE_MS);
        t = CubicBezierInterpolator.EASE_BOTH.getInterpolation(t);

        rect.set(0, 0, getWidth(), height);
        clip.rewind();
        clip.addRoundRect(rect, dp(24), dp(24), Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clip);
        canvas.drawColor(bg);
        final float way = LocaleController.isRTL ? -u(40) : u(40);
        if (t < 1f) {
            drawScene(canvas, previous, m, 1f - t, -way * t);
        }
        drawScene(canvas, scene, m, t, way * (1f - t));
        canvas.restore();

        if (!showcase) {
            drawDots(canvas, height, t);
        }
        if (t < 1f) {
            invalidate();
        }
    }

    private void drawScene(Canvas canvas, int index, float m, float opacity, float dx) {
        if (opacity <= 0f) {
            return;
        }
        final int saved;
        if (opacity < 1f) {
            layer.setAlpha(Math.round(255 * opacity));
            saved = canvas.saveLayer(0, 0, getWidth(), h * s, layer);
        } else {
            saved = canvas.save();
        }
        canvas.translate(dx, 0);
        alpha = 1f;
        if (index == 0) {
            drawList(canvas, m);
        } else if (index == 1) {
            drawChat(canvas, m);
        } else {
            drawPlayer(canvas, m);
        }
        alpha = 1f;
        canvas.restoreToCount(saved);
    }

    private void drawDots(Canvas canvas, int top, float t) {
        final float gap = dp(8), r = dp(3), long_ = dp(12);
        float x = (getWidth() - (long_ + 2 * r * (SCENES - 1) + gap * (SCENES - 1))) / 2f;
        final float cy = top + dp(DOTS_DP) - r;
        for (int i = 0; i < SCENES; i++) {
            final int place = LocaleController.isRTL ? SCENES - 1 - i : i;
            final float on = place == scene ? t : place == previous ? 1f - t : 0f;
            final float w = lerp(2 * r, long_, on);
            fill.setColor(ColorUtils.blendARGB(ColorUtils.setAlphaComponent(sub | 0xFF000000, 0x66), accent, on));
            rect.set(x, cy - r, x + w, cy + r);
            canvas.drawRoundRect(rect, r, r, fill);
            x += w + gap;
        }
    }

    // ---- chat list ----

    private void drawRows(Canvas canvas, float top) {
        int i = 0;
        for (float y = top; y < h; y += 60, i++) {
            final int k = i % NAMES.length;
            circle(canvas, 36, y + 30, 22, avatarColor(i));
            bar(canvas, 72, y + 17, NAMES[k], 9, tint(onBg, .82f));
            bar(canvas, 72, y + 36, MESSAGES[k], 7, tint(sub, .5f));
            bar(canvas, W - 42, y + 18, 26, 6, tint(sub, .42f));
            if (i % 3 == 1) {
                bar(canvas, W - 38, y + 32, 22, 16, accent);
                bar(canvas, W - 31, y + 38, 8, 4, onAccent);
            }
        }
    }

    private void drawList(Canvas canvas, float m) {
        final float top = lerp(118f, 52f, m);
        drawRows(canvas, top);

        // The header: name, search field and folder chips turn into one bar with tabs.
        fillRect(canvas, 0, 0, W, top, 0, bg);
        alpha = fadeOut(m);
        if (alpha > 0) {
            text(canvas, LocaleController.getString(R.string.AppName), 16, 31, 20, onBg);
            fillRect(canvas, 12, 44, W - 12, 78, 17, panel);
            icon(canvas, R.drawable.outline_header_search, 31, 61, 17, sub);
            bar(canvas, 48, 58, 64, 6, tint(sub, .6f));
            fillRect(canvas, 12, 86, 62, 110, 12, tint(accent, .16f));
            bar(canvas, 23, 95, 28, 7, accent);
            bar(canvas, 78, 95, 46, 7, tint(sub, .7f));
            bar(canvas, 142, 95, 34, 7, tint(sub, .7f));
            bar(canvas, 194, 95, 52, 7, tint(sub, .7f));
        }
        alpha = fadeIn(m);
        if (alpha > 0) {
            icon(canvas, R.drawable.baseline_menu_24, 28, 26, 23, onBg);
            bar(canvas, 66, 23, 28, 7, accent);
            fillRect(canvas, 63, 49, 97, 52, 1.5f, accent);
            bar(canvas, 122, 23, 46, 7, tint(sub, .7f));
            bar(canvas, 196, 23, 34, 7, tint(sub, .7f));
            bar(canvas, 258, 23, 44, 7, tint(sub, .7f));
            fillRect(canvas, W - 52, 0, W, 50, 0, bg);
            icon(canvas, R.drawable.outline_header_search, W - 27, 26, 22, onBg);
        }
        alpha = 1f;

        final float fab = lerp(h - 76, h - 78, m);
        fillRect(canvas, W - 62, fab - 46, W - 16, fab, 15, accent);
        icon(canvas, R.drawable.filled_fab_compose_32, W - 39, fab - 23, 26, onAccent);
        drawNavigation(canvas, m);
    }

    /** The floating pill over the list becomes a bar docked to the bottom edge. */
    private void drawNavigation(Canvas canvas, float m) {
        final float l = lerp(62f, 0f, m), r = W - l, t = lerp(h - 64, h - 62, m), b = lerp(h - 12, h, m);
        fillRect(canvas, l, t, r, b, lerp(26f, 0f, m), ColorUtils.blendARGB(glass, panel, m));
        final int[] res = {R.drawable.tabs_chats_active_24, R.drawable.baseline_settings_24, R.drawable.msg_openprofile};
        final float slot = (r - l) / 3;
        for (int i = 0; i < 3; i++) {
            final float cx = l + slot * (i + .5f);
            int color = tint(onBg, .8f);
            if (i == 0) {
                final float half = lerp(slot / 2 - 5, 28f, m);
                fillRect(canvas, cx - half, t + lerp(5f, 7f, m), cx + half, lerp(b - 5, t + 35, m), lerp(21f, 14f, m),
                        ColorUtils.blendARGB(ColorUtils.setAlphaComponent(accent, 0x2E), tonal, m));
                color = ColorUtils.blendARGB(accent, onTonal, m);
            }
            icon(canvas, res[i], cx, t + lerp(20f, 21f, m), 22, color);
            bar(canvas, cx - 14, t + lerp(37f, 45f, m), 28, 5, i == 0 ? ColorUtils.blendARGB(accent, onBg, m) : tint(onBg, .6f));
        }
    }

    // ---- chat ----

    private void drawChat(Canvas canvas, float m) {
        int wallpaper = Theme.getColor(Theme.key_chat_wallpaper) | 0xFF000000;
        fillRect(canvas, 0, 0, W, h, 0, wallpaper);
        final int in = Theme.getColor(Theme.key_chat_inBubble), out = Theme.getColor(Theme.key_chat_outBubble);
        final int inText = Theme.getColor(Theme.key_chat_messageTextIn), outText = Theme.getColor(Theme.key_chat_messageTextOut);
        // From the newest message up, under the header while it floats.
        float y = h - 68;
        for (int i = 0; y > 0; i++) {
            final int k = i % BUBBLES.length;
            final boolean mine = OUT[k] == 1;
            final boolean two = k % 2 == 0;
            final float bh = two ? 52 : 36, bw = BUBBLES[k];
            final float l = mine ? W - 10 - bw : 10;
            fillRect(canvas, l, y - bh, l + bw, y, 15, mine ? out : in);
            final int c = tint(mine ? outText : inText, .72f);
            bar(canvas, l + 13, y - bh + 14, bw - 26, 7, c);
            if (two) {
                bar(canvas, l + 13, y - bh + 31, (bw - 26) * .62f, 7, c);
            }
            y -= bh + 8;
        }

        // The header: three glass capsules join into one bar.
        fillRect(canvas, lerp(54f, 0f, m), lerp(8f, 0f, m), W - lerp(54f, 0f, m), lerp(48f, 54f, m), lerp(20f, 0f, m),
                ColorUtils.blendARGB(glass, bg, m));
        alpha = 1f - m;
        circle(canvas, 28, 28, 20, glass);
        circle(canvas, W - 28, 28, 20, glass);
        alpha = 1f;
        icon(canvas, R.drawable.ic_ab_back, lerp(28f, 27f, m), 28, 22, onBg);
        icon(canvas, R.drawable.ic_ab_other, W - lerp(28f, 25f, m), 28, 22, onBg);
        circle(canvas, lerp(75f, 71f, m), 28, lerp(16f, 18f, m), avatarColor(1));
        bar(canvas, lerp(100f, 99f, m), 18, 96, 8, tint(onBg, .85f));
        bar(canvas, lerp(100f, 99f, m), 33, 60, 6, tint(sub, .6f));

        // The input: a floating pill and a round button become a docked field.
        final float t = lerp(h - 52, h - 56, m), b = lerp(h - 10, h, m);
        fillRect(canvas, lerp(8f, 0f, m), t, lerp(W - 58, W, m), b, lerp(21f, 0f, m), ColorUtils.blendARGB(glass, bg, m));
        final float cy = (t + b) / 2;
        alpha = 1f - m;
        circle(canvas, W - 29, cy, 21, glass);
        alpha = 1f;
        icon(canvas, R.drawable.input_smile, lerp(30f, 28f, m), cy, 23, sub);
        bar(canvas, 54, cy - 4, 84, 8, tint(sub, .5f));
        icon(canvas, R.drawable.input_attach, W - lerp(80f, 72f, m), cy, 23, sub);
        icon(canvas, R.drawable.input_mic, W - lerp(29f, 28f, m), cy, 23, ColorUtils.blendARGB(onBg, sub, m));
    }

    // ---- player ----

    private void drawPlayer(Canvas canvas, float m) {
        final float top = lerp(Math.max(24, h - 224), 0f, m);
        drawRows(canvas, 4);
        fillRect(canvas, 0, 0, W, h, 0, 0x59000000);
        fillRect(canvas, 0, top, W, h + 30, lerp(16f, 0f, m), bg);

        // The cover grows out of the corner.
        final float big = Math.max(72, Math.min(200, h - 186));
        final float cl = lerp(W - 76, (W - big) / 2, m), ct = lerp(top + 22, 18f, m), cs = lerp(56f, big, m);
        fillRect(canvas, cl, ct, cl + cs, ct + cs, lerp(8f, 24f, m), avatarColor(3));
        icon(canvas, R.drawable.msg_filled_data_music, cl + cs / 2, ct + cs / 2, cs * .42f, 0xFFFFFFFF);

        final float names = lerp(top + 32, big + 34, m);
        bar(canvas, lerp(20f, 24f, m), names, 150, 11, tint(onBg, .85f));
        bar(canvas, lerp(20f, 24f, m), names + 20, 96, 7, tint(sub, .6f));

        // The thin line with a dot becomes a thick track with a handle.
        final float sy = lerp(top + 108, big + 80, m), sl = lerp(20f, 24f, m), sr = W - sl, at = lerp(sl, sr, .42f);
        final float th = lerp(1.5f, 6f, m), gap = lerp(0f, 7f, m), hw = lerp(6f, 2f, m), hh = lerp(6f, 14f, m);
        fillRect(canvas, at + gap, sy - th, sr, sy + th, th, ColorUtils.blendARGB(tint(sub, .35f), tonal, m));
        fillRect(canvas, sl, sy - th, at - gap, sy + th, th, accent);
        fillRect(canvas, at - hw, sy - hh, at + hw, sy + hh, hw, accent);

        final float cy = lerp(top + 172, h - 46, m), c = W / 2, side = lerp(78f, 74f, m);
        alpha = m;
        fillRect(canvas, c - 36, cy - 30, c + 36, cy + 30, 22, accent);
        fillRect(canvas, c - side - 26, cy - 26, c - side + 26, cy + 26, 26, tonal);
        fillRect(canvas, c + side - 26, cy - 26, c + side + 26, cy + 26, 26, tonal);
        alpha = 1f;
        icon(canvas, R.drawable.baseline_pause_24, c, cy, lerp(42f, 32f, m), ColorUtils.blendARGB(onBg, onAccent, m));
        final int skip = ColorUtils.blendARGB(onBg, onTonal, m);
        icon(canvas, R.drawable.round_skip_previous_36, c - side, cy, lerp(38f, 30f, m), skip);
        icon(canvas, R.drawable.round_skip_next_36, c + side, cy, lerp(38f, 30f, m), skip);
        icon(canvas, R.drawable.player_new_shuffle, 38, cy, 24, sub);
        icon(canvas, R.drawable.player_new_repeatall, W - 38, cy, 24, sub);
    }

    // ---- helpers ----

    /** The parts of one look leave before the parts of the other come, so they never lie on each other. */
    private static float fadeOut(float m) {
        return Math.max(0f, 1f - m * 2f);
    }

    private static float fadeIn(float m) {
        return Math.max(0f, m * 2f - 1f);
    }
}
