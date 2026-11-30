package org.mzgram.guide;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import org.mzgram.settings.AboutHeaderCell;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;

/**
 * Dims the whole app, cuts a hole over the thing a step talks about and shows a card next to it.
 * The hole follows its views every frame, so it stays in place while a screen settles.
 */
@SuppressLint("ViewConstructor")
final class GuideOverlayView extends FrameLayout {

    interface Callback {
        void onNext();

        void onBack();

        void onSkip();
    }

    private static final int DIM_ALPHA = 0xA8;
    private static final long PULSE_MS = 1400;

    private final Callback callback;

    private final Paint dimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final int[] location = new int[2];
    private final int[] ownLocation = new int[2];

    @Nullable
    private View[] targetViews;
    private boolean targetRound;
    private final RectF liveRect = new RectF();
    private boolean liveValid;

    private final RectF fromRect = new RectF();
    private float fromRadius;
    private final RectF holeRect = new RectF();
    private float holeRadius;
    private boolean holeVisible;
    private boolean holeClosing;
    private float holeProgress = 1f;
    @Nullable
    private ValueAnimator holeAnimator;

    private final RectF anchorRect = new RectF();
    private final RectF frameRect = new RectF();
    private final RectF ringRect = new RectF();
    private boolean anchored;

    private float dimProgress;
    @Nullable
    private ValueAnimator dimAnimator;
    private boolean dismissing;

    private final LinearLayout card;
    private final ImageView logoView;
    private final DotsView dotsView;
    private final TextView skipView;
    private final TextView titleView;
    private final TextView textView;
    private final TextView backView;
    private final TextView nextView;
    private boolean cardShown;

    private float downX, downY;
    private final int touchSlop;

    GuideOverlayView(Context context, Callback callback) {
        super(context);
        this.callback = callback;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setWillNotDraw(false);
        setClickable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

        dimPaint.setColor(Color.BLACK);
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(dp(2));
        ringPaint.setColor(Color.WHITE);

        final boolean rtl = LocaleController.isRTL;
        final int textColor = Theme.getColor(Theme.key_dialogTextBlack);
        final int grayColor = Theme.getColor(Theme.key_dialogTextGray3);
        final int accent = Theme.getColor(Theme.key_featuredStickers_addButton);

        card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(16), dp(20), dp(14));
        card.setBackground(Theme.createRoundRectDrawable(dp(20), Theme.getColor(Theme.key_dialogBackground)));
        card.setClickable(true);
        card.setVisibility(INVISIBLE);
        if (Build.VERSION.SDK_INT >= 21) {
            card.setElevation(dp(8));
        }

        logoView = new ImageView(context);
        logoView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        logoView.setBackgroundColor(AboutHeaderCell.LOGO_BACKGROUND);
        logoView.setImageResource(R.drawable.mzgram_icon);
        logoView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        logoView.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(16));
            }
        });
        logoView.setClipToOutline(true);
        card.addView(logoView, LayoutHelper.createLinear(56, 56, Gravity.CENTER_HORIZONTAL, 0, 4, 0, 12));

        LinearLayout topRow = new LinearLayout(context);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        dotsView = new DotsView(context, accent, grayColor);
        skipView = new TextView(context);
        skipView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        skipView.setTextColor(grayColor);
        skipView.setText(LocaleController.getString(R.string.MZGuideSkip));
        skipView.setPadding(dp(10), dp(6), dp(10), dp(6));
        skipView.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(14), 0, Theme.getColor(Theme.key_listSelector)));
        skipView.setOnClickListener(v -> callback.onSkip());
        View spacer = new View(context);
        if (rtl) {
            topRow.addView(skipView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 0));
            topRow.addView(spacer, LayoutHelper.createLinear(0, 1, 1f));
            topRow.addView(dotsView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 12));
        } else {
            topRow.addView(dotsView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 12));
            topRow.addView(spacer, LayoutHelper.createLinear(0, 1, 1f));
            topRow.addView(skipView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, -10, 0));
        }
        card.addView(topRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));

        titleView = new TextView(context);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setTextColor(textColor);
        titleView.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        card.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        textView = new TextView(context);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        textView.setTextColor(textColor);
        textView.setLineSpacing(dp(2), 1f);
        textView.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        card.addView(textView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));

        LinearLayout buttons = new LinearLayout(context);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity((rtl ? Gravity.LEFT : Gravity.RIGHT) | Gravity.CENTER_VERTICAL);

        backView = new TextView(context);
        backView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        backView.setTypeface(AndroidUtilities.bold());
        backView.setTextColor(accent);
        backView.setGravity(Gravity.CENTER);
        backView.setPadding(dp(16), 0, dp(16), 0);
        backView.setMinWidth(dp(64));
        backView.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(20), 0, Theme.getColor(Theme.key_listSelector)));
        backView.setOnClickListener(v -> callback.onBack());

        nextView = new TextView(context);
        nextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        nextView.setTypeface(AndroidUtilities.bold());
        nextView.setTextColor(Theme.getColor(Theme.key_featuredStickers_buttonText));
        nextView.setGravity(Gravity.CENTER);
        nextView.setPadding(dp(22), 0, dp(22), 0);
        nextView.setMinWidth(dp(96));
        nextView.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(20), accent, androidx.core.graphics.ColorUtils.blendARGB(accent, Color.BLACK, 0.15f)));
        nextView.setOnClickListener(v -> callback.onNext());
        nextView.setSingleLine(true);
        nextView.setEllipsize(TextUtils.TruncateAt.END);
        backView.setSingleLine(true);
        backView.setEllipsize(TextUtils.TruncateAt.END);

        if (rtl) {
            buttons.addView(nextView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 40, 0, 0, 0, 0));
            buttons.addView(backView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 40, 8, 0, 0, 0));
        } else {
            buttons.addView(backView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 40, 0, 0, 8, 0));
            buttons.addView(nextView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 40));
        }
        card.addView(buttons, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 16, 0, 0));

        addView(card, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
    }

    // ---- appearing and going away ----

    void appear() {
        animateDim(1f, 250, null);
    }

    void dismiss(Runnable onEnd) {
        if (dismissing) {
            return;
        }
        dismissing = true;
        card.animate().cancel();
        card.animate().alpha(0f).setDuration(150).start();
        animateDim(0f, 220, onEnd);
    }

    private void animateDim(float to, long duration, @Nullable Runnable onEnd) {
        if (dimAnimator != null) {
            dimAnimator.cancel();
        }
        dimAnimator = ValueAnimator.ofFloat(dimProgress, to);
        dimAnimator.addUpdateListener(a -> {
            dimProgress = (float) a.getAnimatedValue();
            invalidate();
        });
        dimAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (onEnd != null) {
                    onEnd.run();
                }
            }
        });
        dimAnimator.setDuration(duration);
        dimAnimator.setInterpolator(CubicBezierInterpolator.DEFAULT);
        dimAnimator.start();
    }

    // ---- the hole ----

    /** Where the given views are on screen, in this view's coordinates, or false when one is not shown. */
    boolean measure(View[] views, RectF out) {
        if (views == null || views.length == 0) {
            return false;
        }
        getLocationOnScreen(ownLocation);
        boolean any = false;
        for (View v : views) {
            if (v == null || !v.isAttachedToWindow() || !v.isShown() || v.getWidth() <= 0 || v.getHeight() <= 0) {
                continue;
            }
            v.getLocationOnScreen(location);
            float l = location[0] - ownLocation[0];
            float t = location[1] - ownLocation[1];
            float r = l + v.getWidth() * v.getScaleX();
            float b = t + v.getHeight() * v.getScaleY();
            if (!any) {
                out.set(l, t, r, b);
                any = true;
            } else {
                out.union(l, t, r, b);
            }
        }
        return any;
    }

    private float radiusFor(RectF r, boolean round) {
        return round ? Math.min(r.width(), r.height()) / 2f : Math.min(dp(16), Math.min(r.width(), r.height()) / 2f);
    }

    /** Points the hole at new views. Null or empty removes the hole. */
    void setTarget(@Nullable View[] views, boolean round) {
        RectF next = new RectF();
        boolean has = views != null && measure(views, next);
        if (has) {
            next.inset(-dp(6), -dp(6));
        }
        if (holeVisible && !holeClosing) {
            fromRect.set(holeRect);
            fromRadius = holeRadius;
        } else if (has) {
            float grow = Math.max(next.width(), next.height()) * 0.9f + dp(40);
            fromRect.set(next);
            fromRect.inset(-grow, -grow);
            fromRadius = radiusFor(fromRect, round);
        }
        targetViews = has ? views : null;
        targetRound = round;
        liveValid = has;
        if (has) {
            liveRect.set(next);
            anchorRect.set(next);
            anchored = true;
            holeVisible = true;
            holeClosing = false;
        } else {
            anchored = false;
            if (holeVisible) {
                closeHole();
                return;
            }
        }
        startHoleAnimation();
        requestLayout();
    }

    /** Shrinks the hole away, used before moving to another screen. */
    void closeHole() {
        targetViews = null;
        liveValid = false;
        anchored = false;
        if (!holeVisible || holeClosing) {
            return;
        }
        holeClosing = true;
        fromRect.set(holeRect);
        fromRadius = holeRadius;
        startHoleAnimation();
    }

    private void startHoleAnimation() {
        if (holeAnimator != null) {
            holeAnimator.cancel();
        }
        holeProgress = 0f;
        holeAnimator = ValueAnimator.ofFloat(0f, 1f);
        holeAnimator.addUpdateListener(a -> {
            holeProgress = (float) a.getAnimatedValue();
            invalidate();
        });
        holeAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                holeProgress = 1f;
                if (holeClosing) {
                    holeClosing = false;
                    holeVisible = false;
                }
                invalidate();
            }
        });
        holeAnimator.setDuration(holeClosing ? 200 : 320);
        holeAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        holeAnimator.start();
    }

    boolean isInsideHole(float x, float y) {
        return holeVisible && !holeClosing && holeRect.contains(x, y);
    }

    // ---- the card ----

    void showCard(int step, int total, CharSequence title, CharSequence text,
                  @Nullable CharSequence back, CharSequence next, boolean welcome, int iconRes) {
        logoView.setVisibility(welcome ? VISIBLE : GONE);
        if (welcome) {
            setPicture(iconRes);
        }
        dotsView.setVisibility(welcome ? GONE : VISIBLE);
        skipView.setVisibility(welcome ? GONE : VISIBLE);
        dotsView.set(step, total);
        dotsView.setContentDescription(LocaleController.formatString(R.string.MZGuideStepOf, step, total));
        titleView.setText(title);
        textView.setText(text);
        if (back == null) {
            backView.setVisibility(GONE);
        } else {
            backView.setVisibility(VISIBLE);
            backView.setText(back);
        }
        nextView.setText(next);
        if (welcome) {
            titleView.setGravity(Gravity.CENTER_HORIZONTAL);
            textView.setGravity(Gravity.CENTER_HORIZONTAL);
        } else {
            titleView.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
            textView.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        }
        requestLayout();

        cardShown = true;
        card.animate().cancel();
        card.setVisibility(VISIBLE);
        card.setAlpha(0f);
        card.setScaleX(0.94f);
        card.setScaleY(0.94f);
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(240)
                .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).setListener(null).start();

        StringBuilder spoken = new StringBuilder();
        if (!welcome) {
            spoken.append(dotsView.getContentDescription()).append(". ");
        }
        spoken.append(title).append(". ").append(text);
        card.announceForAccessibility(spoken);
    }

    /** The MZGram logo, or the icon of a screen on its first-visit card. */
    private void setPicture(int iconRes) {
        if (iconRes == 0) {
            logoView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            logoView.setBackgroundColor(AboutHeaderCell.LOGO_BACKGROUND);
            logoView.setImageResource(R.drawable.mzgram_icon);
            logoView.clearColorFilter();
        } else {
            int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
            logoView.setScaleType(ImageView.ScaleType.CENTER);
            logoView.setBackgroundColor(accent);
            logoView.setImageResource(iconRes);
            logoView.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_featuredStickers_buttonText), PorterDuff.Mode.SRC_IN));
        }
    }

    void hideCard() {
        if (!cardShown) {
            return;
        }
        cardShown = false;
        card.animate().cancel();
        card.animate().alpha(0f).scaleX(0.97f).scaleY(0.97f).setDuration(120).setListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (!cardShown) {
                    card.setVisibility(INVISIBLE);
                }
            }
        }).start();
    }

    boolean isCardShown() {
        return cardShown;
    }

    private void nudge() {
        if (!cardShown) {
            return;
        }
        card.animate().cancel();
        card.animate().scaleX(1.04f).scaleY(1.04f).setDuration(110).setListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                card.animate().scaleX(1f).scaleY(1f).setDuration(180).setListener(null)
                        .setInterpolator(CubicBezierInterpolator.EASE_OUT_BACK).start();
            }
        }).start();
    }

    // ---- layout ----

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = MeasureSpec.getSize(heightMeasureSpec);
        int cardWidth = Math.min(w - dp(32), dp(420));
        card.measure(MeasureSpec.makeMeasureSpec(cardWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST));
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int w = right - left;
        int h = bottom - top;
        int cw = card.getMeasuredWidth();
        int ch = card.getMeasuredHeight();

        int insetTop = AndroidUtilities.statusBarHeight;
        int insetBottom = AndroidUtilities.navigationBarHeight;
        if (Build.VERSION.SDK_INT >= 23) {
            WindowInsets insets = getRootWindowInsets();
            if (insets != null) {
                insetTop = insets.getSystemWindowInsetTop();
                insetBottom = insets.getSystemWindowInsetBottom();
            }
        }
        getLocationInWindow(ownLocation);
        View root = getRootView();
        int rootHeight = root != null && root.getHeight() > 0 ? root.getHeight() : ownLocation[1] + h;
        int topLimit = Math.max(0, insetTop - ownLocation[1]) + dp(12);
        int bottomLimit = h - Math.max(0, ownLocation[1] + h - (rootHeight - insetBottom)) - dp(12);

        int x = (w - cw) / 2;
        int y;
        if (!anchored) {
            y = (topLimit + bottomLimit - ch) / 2;
        } else {
            int below = (int) anchorRect.bottom + dp(16);
            int above = (int) anchorRect.top - dp(16) - ch;
            if (below + ch <= bottomLimit) {
                y = below;
            } else if (above >= topLimit) {
                y = above;
            } else if (anchorRect.centerY() > h / 2f) {
                y = topLimit;
            } else {
                y = bottomLimit - ch;
            }
        }
        y = Math.max(topLimit, Math.min(y, bottomLimit - ch));
        card.layout(x, y, x + cw, y + ch);
        card.setPivotX(cw / 2f);
        card.setPivotY(anchored && anchorRect.centerY() < y ? 0 : ch);
    }

    // ---- drawing ----

    @Override
    protected void dispatchDraw(Canvas canvas) {
        final int w = getWidth();
        final int h = getHeight();

        if (targetViews != null) {
            RectF now = frameRect;
            if (measure(targetViews, now)) {
                now.inset(-dp(6), -dp(6));
                liveRect.set(now);
                liveValid = true;
                if (anchored && cardShown && (Math.abs(now.top - anchorRect.top) > dp(4) || Math.abs(now.bottom - anchorRect.bottom) > dp(4))) {
                    anchorRect.set(now);
                    post(this::requestLayout);
                }
            }
        }

        if (holeVisible) {
            float p = holeProgress;
            if (holeClosing) {
                float cx = fromRect.centerX();
                float cy = fromRect.centerY();
                holeRect.set(
                        AndroidUtilities.lerp(fromRect.left, cx, p),
                        AndroidUtilities.lerp(fromRect.top, cy, p),
                        AndroidUtilities.lerp(fromRect.right, cx, p),
                        AndroidUtilities.lerp(fromRect.bottom, cy, p));
                holeRadius = AndroidUtilities.lerp(fromRadius, 0, p);
            } else if (liveValid) {
                float toRadius = radiusFor(liveRect, targetRound);
                holeRect.set(
                        AndroidUtilities.lerp(fromRect.left, liveRect.left, p),
                        AndroidUtilities.lerp(fromRect.top, liveRect.top, p),
                        AndroidUtilities.lerp(fromRect.right, liveRect.right, p),
                        AndroidUtilities.lerp(fromRect.bottom, liveRect.bottom, p));
                holeRadius = AndroidUtilities.lerp(fromRadius, toRadius, p);
            }
        }

        int dimAlpha = (int) (DIM_ALPHA * dimProgress);
        if (dimAlpha > 0) {
            path.rewind();
            path.setFillType(Path.FillType.EVEN_ODD);
            path.addRect(0, 0, w, h, Path.Direction.CW);
            if (holeVisible && holeRect.width() > 1 && holeRect.height() > 1) {
                path.addRoundRect(holeRect, holeRadius, holeRadius, Path.Direction.CW);
            }
            dimPaint.setAlpha(dimAlpha);
            canvas.drawPath(path, dimPaint);

            if (holeVisible && !holeClosing && holeProgress >= 1f && !dismissing) {
                float t = (SystemClock.uptimeMillis() % PULSE_MS) / (float) PULSE_MS;
                float grow = dp(12) * CubicBezierInterpolator.EASE_OUT.getInterpolation(t);
                ringPaint.setAlpha((int) (220 * (1f - t) * dimProgress));
                ringRect.set(holeRect);
                ringRect.inset(-grow, -grow);
                float r = holeRadius + grow;
                canvas.drawRoundRect(ringRect, r, r, ringPaint);
            }
        }

        super.dispatchDraw(canvas);

        if (!dismissing && (holeVisible || targetViews != null)) {
            postInvalidateOnAnimation();
        }
    }

    // ---- touches ----

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                break;
            case MotionEvent.ACTION_UP:
                if (Math.abs(event.getX() - downX) < touchSlop && Math.abs(event.getY() - downY) < touchSlop) {
                    if (cardShown && isInsideHole(event.getX(), event.getY())) {
                        callback.onNext();
                    } else {
                        nudge();
                    }
                }
                break;
        }
        return true;
    }

    /** Progress dots: the current step is a wide pill, the rest are small dots. */
    private static final class DotsView extends View {
        private final Paint active = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint idle = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private int current = 1;
        private int total = 1;

        DotsView(Context context, int activeColor, int idleColor) {
            super(context);
            active.setColor(activeColor);
            idle.setColor(idleColor);
            idle.setAlpha(110);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        void set(int current, int total) {
            this.current = current;
            this.total = Math.max(1, total);
            requestLayout();
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            // Same sums as onDraw, so rounding of dp() never cuts the last dot.
            int width = (total - 1) * (dp(6) + dp(6)) + dp(18);
            setMeasuredDimension(width, dp(12));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cy = getHeight() / 2f;
            float x = 0;
            boolean rtl = LocaleController.isRTL;
            for (int i = 1; i <= total; i++) {
                int index = rtl ? total - i + 1 : i;
                boolean on = index == current;
                float width = on ? dp(18) : dp(6);
                rect.set(x, cy - dp(3), x + width, cy + dp(3));
                canvas.drawRoundRect(rect, dp(3), dp(3), on || index < current ? active : idle);
                x += width + dp(6);
            }
        }
    }
}
