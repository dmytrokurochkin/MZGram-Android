package org.telegram.ui.Dictation;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import androidx.core.graphics.ColorUtils;

import org.mzgram.appearance.AppearanceConfig;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;

/**
 * MZGram: the speech to text windows (the composer's dictation, the live transcript over a voice message, their pills
 * and menus) under Material surfaces. Blurred glass, bright rims, reflections, stardust and the flowing halo give way
 * to opaque tonal containers and one accent outline, the way a focused Material text field shows that it is listening.
 * Every colour comes from the theme's own roles, so Material You and custom themes carry over.
 */
public final class DictationMaterial {

    private static final float LIFT_DARK = .12f, LIFT_LIGHT = .07f;

    private DictationMaterial() {
    }

    public static boolean on() {
        return AppearanceConfig.materialSurfaces();
    }

    private static boolean isDark(int color) {
        return AndroidUtilities.computePerceivedBrightness(color) < .5f;
    }

    /** A surface step above {@code base}: opaque, moved a little towards the colour of the text on it. */
    private static int lift(int base, int text) {
        base |= 0xFF000000;
        return ColorUtils.blendARGB(base, text | 0xFF000000, isDark(base) ? LIFT_DARK : LIFT_LIGHT);
    }

    /** The transcript field over the chat. */
    public static int field(Theme.ResourcesProvider rp) {
        return lift(Theme.getColor(Theme.key_chat_messagePanelBackground, rp), Theme.getColor(Theme.key_chat_messagePanelText, rp));
    }

    /** The hint on {@link #field}: on surface variant, readable on every theme (the theme's own hint is tuned for the bar). */
    public static int onFieldVariant(Theme.ResourcesProvider rp) {
        return ColorUtils.blendARGB(field(rp), Theme.getColor(Theme.key_chat_messagePanelText, rp) | 0xFF000000, .68f);
    }

    /** The pills beside the field and the menus growing out of them: one surface, so the pill turns into its menu. */
    public static int container(Theme.ResourcesProvider rp) {
        return lift(Theme.getColor(Theme.key_windowBackgroundWhite, rp), Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp));
    }

    /** Secondary container in the send button's hue: the one pill that acts at once ("Send" as text). */
    public static int tonal(Theme.ResourcesProvider rp) {
        return tonal(Theme.getColor(Theme.key_chat_messagePanelSend, rp), rp);
    }

    /** Secondary container in {@code accent}'s hue. */
    public static int tonal(int accent, Theme.ResourcesProvider rp) {
        final boolean dark = isDark(Theme.getColor(Theme.key_windowBackgroundWhite, rp));
        return tone(accent, dark ? 30 : 90, dark ? 24 : 18);
    }

    /** Text and icon on {@link #tonal}. */
    public static int onTonal(Theme.ResourcesProvider rp) {
        return onTonal(Theme.getColor(Theme.key_chat_messagePanelSend, rp), rp);
    }

    /** Text and icon on {@link #tonal(int, Theme.ResourcesProvider)}. */
    public static int onTonal(int accent, Theme.ResourcesProvider rp) {
        final boolean dark = isDark(Theme.getColor(Theme.key_windowBackgroundWhite, rp));
        return tone(accent, dark ? 90 : 14, dark ? 12 : 22);
    }

    /** {@code color}'s hue at the given lightness, its colourfulness held under {@code maxChroma}. */
    private static int tone(int color, double lightness, double maxChroma) {
        final double[] lab = new double[3];
        ColorUtils.colorToLAB(color | 0xFF000000, lab);
        final double chroma = Math.hypot(lab[1], lab[2]);
        final double k = chroma > maxChroma ? maxChroma / chroma : 1;
        return ColorUtils.LABToColor(lightness, lab[1] * k, lab[2] * k);
    }

    /**
     * The focused field's outline: 2 dp in the accent, up to 1.5 dp thicker with the voice. Drawn inside {@code field},
     * so it never leaves the shape. {@code paint} is the caller's own.
     */
    static void drawOutline(Canvas canvas, RectF field, float radius, float intensity, float level, int accent, Paint paint, RectF tmp) {
        final float w = dpf2(2f) + dpf2(1.5f) * Math.max(0f, Math.min(1f, level));
        tmp.set(field);
        tmp.inset(w / 2f, w / 2f);
        if (tmp.width() <= 0 || tmp.height() <= 0) return;
        final float r = Math.max(0f, Math.min(radius, field.height() / 2f) - w / 2f);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(w);
        paint.setColor(accent | 0xFF000000);
        paint.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, intensity))));
        canvas.drawRoundRect(tmp, r, r, paint);
    }
}
