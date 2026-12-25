package org.mzgram.appearance;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.util.SparseArray;
import android.view.View;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Dictation.DictationMaterial;

/**
 * A picture drawn in the colours of the current theme on a grid {@link #W} units wide. The look window
 * and the welcome screen draw their scenes with it.
 */
public abstract class SceneView extends View {

    protected static final float W = 360;

    protected final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    protected final Paint layer = new Paint();
    protected final RectF rect = new RectF();
    protected final Path clip = new Path();
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final SparseArray<Drawable> icons = new SparseArray<>();

    /** Pixels in one unit, and the height of the scene in units. */
    protected float s, h;
    protected float alpha = 1f;
    protected int bg, onBg, sub, accent, onAccent, panel, tonal, onTonal, glass;

    protected SceneView(Context context) {
        super(context);
        // The words next to the picture say what it shows.
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    protected void updateColors() {
        bg = Theme.getColor(Theme.key_windowBackgroundWhite) | 0xFF000000;
        onBg = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        sub = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText);
        accent = Theme.getColor(Theme.key_featuredStickers_addButton);
        onAccent = Theme.getColor(Theme.key_featuredStickers_buttonText);
        panel = DictationMaterial.container(null);
        tonal = DictationMaterial.tonal(accent, null);
        onTonal = DictationMaterial.onTonal(accent, null);
        glass = ColorUtils.setAlphaComponent(panel, 0xD9);
    }

    protected float u(float value) {
        return value * s;
    }

    protected static int tint(int color, float part) {
        return Theme.multAlpha(color, part);
    }

    protected static int avatarColor(int index) {
        final int[] keys = {Theme.key_avatar_backgroundBlue, Theme.key_avatar_backgroundGreen, Theme.key_avatar_backgroundOrange,
                Theme.key_avatar_backgroundViolet, Theme.key_avatar_backgroundCyan, Theme.key_avatar_backgroundPink, Theme.key_avatar_backgroundRed};
        return Theme.getColor(keys[index % keys.length]);
    }

    protected void fillRect(Canvas canvas, float l, float t, float r, float b, float radius, int color) {
        fill.setColor(Theme.multAlpha(color, alpha));
        rect.set(u(l), u(t), u(r), u(b));
        if (radius <= 0) {
            canvas.drawRect(rect, fill);
        } else {
            canvas.drawRoundRect(rect, u(radius), u(radius), fill);
        }
    }

    protected void bar(Canvas canvas, float x, float y, float w, float height, int color) {
        fillRect(canvas, x, y, x + w, y + height, height / 2, color);
    }

    protected void circle(Canvas canvas, float cx, float cy, float r, int color) {
        fill.setColor(Theme.multAlpha(color, alpha));
        canvas.drawCircle(u(cx), u(cy), u(r), fill);
    }

    protected void text(Canvas canvas, String value, float x, float baseline, float size, int color) {
        text.setTextSize(u(size));
        text.setTypeface(AndroidUtilities.bold());
        text.setColor(Theme.multAlpha(color, alpha));
        canvas.drawText(value, u(x), u(baseline), text);
    }

    protected void icon(Canvas canvas, int res, float cx, float cy, float size, int color) {
        Drawable drawable = icons.get(res);
        if (drawable == null) {
            final Drawable loaded = ContextCompat.getDrawable(getContext(), res);
            if (loaded == null) {
                return;
            }
            drawable = loaded.mutate();
            icons.put(res, drawable);
        }
        drawable.setColorFilter(new PorterDuffColorFilter(color | 0xFF000000, PorterDuff.Mode.SRC_IN));
        drawable.setAlpha(Math.round((color >>> 24) * alpha));
        final int half = Math.round(u(size) / 2), x = Math.round(u(cx)), y = Math.round(u(cy));
        drawable.setBounds(x - half, y - half, x + half, y + half);
        drawable.draw(canvas);
    }
}
