package org.mzgram.feed;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.Gravity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import org.mzgram.appearance.AppearanceConfig;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProvider;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProviderBuilder;
import org.telegram.ui.Dictation.DictationMaterial;

/**
 * MZGram: Telegram News in the look of the rest of the app. With Solid panels its glass islands turn into opaque tonal
 * surfaces without rims and shadows, the prompt cards into Material cards with filter chips and full-size buttons; with
 * Material bars the header is a solid top bar with an underlined tab row. Colours come from the theme's own roles.
 */
public final class NewsMaterial {

    /** A prompt card: its side and top margins, inner padding and corners, in dp. */
    public static final int CARD_SIDE = 12, CARD_GAP = 6, CARD_PADDING = 16, CARD_RADIUS = 16;
    public static final int CHIP_HEIGHT = 32, CHIP_GAP = 8, CHIP_RADIUS = 8, CHIP_ICON = 18, BUTTON_HEIGHT = 40, CLOSE_SIZE = 48;

    private NewsMaterial() {
    }

    /** Solid panels. */
    public static boolean surfaces() {
        return AppearanceConfig.materialSurfaces();
    }

    /** Material bars. */
    public static boolean bars() {
        return AppearanceConfig.materialBars();
    }

    /** Corners of the lifted post and of its menu: the app's own menus' under Solid panels, else News's rounder ones. */
    public static int menuRadius() {
        return dp(surfaces() ? 12 : 22);
    }

    public static int startGravity() {
        return (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL;
    }

    // MARK: colours

    /** Secondary text and icons on {@link #container}, as a colour that follows the theme by itself. */
    public static final ThemeBind.Spec VARIANT = ThemeBind.blend(Theme.key_windowBackgroundWhiteBlackText, Theme.key_windowBackgroundWhite, .28f);

    private static int text(Theme.ResourcesProvider rp) {
        return Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp) | 0xFF000000;
    }

    private static int accent(Theme.ResourcesProvider rp) {
        return Theme.getColor(Theme.key_featuredStickers_addButton, rp);
    }

    /** A surface step above the feed: cards, the refresh disc, the raised search field. */
    public static int container(Theme.ResourcesProvider rp) {
        return DictationMaterial.container(rp);
    }

    /** An unselected chip: one step above what it lies on. */
    public static int chip(Theme.ResourcesProvider rp, boolean onCard) {
        final int container = container(rp);
        if (!onCard) return container;
        final boolean dark = AndroidUtilities.computePerceivedBrightness(container) < .5f;
        return ColorUtils.blendARGB(container, text(rp), dark ? .10f : .07f);
    }

    public static int onChip(Theme.ResourcesProvider rp) {
        return text(rp);
    }

    /** Selected chips and secondary buttons. */
    public static int tonal(Theme.ResourcesProvider rp) {
        return DictationMaterial.tonal(accent(rp), rp);
    }

    public static int onTonal(Theme.ResourcesProvider rp) {
        return DictationMaterial.onTonal(accent(rp), rp);
    }

    public static int disabledContainer(Theme.ResourcesProvider rp) {
        return ColorUtils.blendARGB(container(rp), text(rp), .12f);
    }

    public static int onDisabledContainer(Theme.ResourcesProvider rp) {
        return ColorUtils.blendARGB(container(rp), text(rp), .38f);
    }

    /** The panels that are glass in Telegram: one opaque tone, no rim and no shadow. */
    public static BlurredBackgroundProvider flat(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> container(r))
            .setStrokeColorFull((r, isDark) -> 0)
            .setShadowLayer(0, 0, 0)
            .setStrokeWidth(0, 0)
            .build();
    }

    // MARK: the check mark

    /** The Material check mark in an 18dp box at (x, y), {@code progress} from hidden to whole. */
    public static void drawCheck(Canvas canvas, float x, float y, float progress, int color, Paint paint, Path path) {
        if (progress <= 0) return;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dpf2(2));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(color);
        paint.setAlpha(Math.round((color >>> 24) * Math.min(1f, progress)));
        path.rewind();
        path.moveTo(x + dpf2(3.75f), y + dpf2(9.5f));
        path.lineTo(x + dpf2(7.25f), y + dpf2(13f));
        path.lineTo(x + dpf2(14.5f), y + dpf2(5.5f));
        canvas.drawPath(path, paint);
    }

    /** A chip's emoji that gives way to the check mark once the chip is selected. The emoji's own paint is shared, so it fades in a layer. */
    public static class ChipIcon extends Drawable implements Drawable.Callback {
        private final Drawable icon;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private float selected;
        private int color;

        public ChipIcon(Drawable icon) {
            this.icon = icon;
            icon.setCallback(this);
        }

        public void setSelected(float selected, int color) {
            this.selected = selected;
            this.color = color;
        }

        @Override
        protected void onBoundsChange(@NonNull Rect bounds) {
            icon.setBounds(bounds);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            final Rect b = getBounds();
            final float iconAlpha = Math.max(0f, 1f - selected * 2f);
            if (iconAlpha >= 1f) {
                icon.draw(canvas);
            } else if (iconAlpha > 0) {
                final int save = canvas.saveLayerAlpha(b.left, b.top, b.right, b.bottom, Math.round(255 * iconAlpha));
                icon.draw(canvas);
                canvas.restoreToCount(save);
            }
            drawCheck(canvas, b.exactCenterX() - dpf2(CHIP_ICON / 2f), b.exactCenterY() - dpf2(CHIP_ICON / 2f), Math.max(0f, selected * 2f - 1f), color, paint, path);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }

        @Override
        public void invalidateDrawable(@NonNull Drawable who) {
            invalidateSelf();
        }

        @Override
        public void scheduleDrawable(@NonNull Drawable who, @NonNull Runnable what, long when) {
            scheduleSelf(what, when);
        }

        @Override
        public void unscheduleDrawable(@NonNull Drawable who, @NonNull Runnable what) {
            unscheduleSelf(what);
        }
    }
}
