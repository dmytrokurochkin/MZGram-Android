package org.mzgram.appearance;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.view.ViewCompat;

import org.mzgram.core.helpers.AppRestartHelper;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeDescription;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RadioButton;
import org.telegram.ui.Components.SimpleThemeDescription;
import org.telegram.ui.Dictation.DictationMaterial;
import org.telegram.ui.LaunchActivity;

import java.util.ArrayList;

/**
 * The look window: full Material Design or the standard Telegram design, with a live picture of both.
 * It opens by itself after the first login and after an update, and then stays open for the first
 * {@link #LOCK_MS}. From Appearance it is an ordinary screen without the wait.
 */
public class MaterialChoiceActivity extends BaseFragment {

    private static final long LOCK_MS = 5000;

    /** Opened by itself, not from Appearance. */
    private final boolean offered;
    private boolean full;
    private boolean closed;

    /** When the window may be closed; 0 while the wait has not started. */
    private long unlockAt;
    private final Runnable tick = this::tick;

    private LinearLayout root, bottom;
    private ScrollView scroll;
    private TextView titleView, infoView, applyButton, keepButton;
    private MaterialDemoView demo;
    private OptionCard fullCard, standardCard;
    private TextCheckCell neverCell;

    public MaterialChoiceActivity(boolean offered) {
        this.offered = offered;
        // The full look is what the window recommends; whoever has the standard one starts from it.
        full = MaterialPreset.current() != MaterialPreset.STANDARD;
    }

    @Override
    public ActionBar createActionBar(Context context) {
        final ActionBar bar = super.createActionBar(context);
        if (offered) {
            bar.setAddToContainer(false);
        }
        return bar;
    }

    @Override
    public View createView(Context context) {
        if (!offered) {
            actionBar.setBackButtonImage(R.drawable.ic_ab_back);
            actionBar.setAllowOverlayTitle(true);
            actionBar.setTitle(getString(R.string.MZLookTitle));
            actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
                @Override
                public void onItemClick(int id) {
                    if (id == -1) {
                        finishFragment();
                    }
                }
            });
        }

        root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);

        scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

        final LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content, new ScrollView.LayoutParams(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        final int side = LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT;
        if (offered) {
            titleView = new TextView(context);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 28);
            titleView.setTypeface(AndroidUtilities.bold());
            titleView.setGravity(side);
            titleView.setText(getString(R.string.MZLookTitle));
            ViewCompat.setAccessibilityHeading(titleView, true);
            content.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 24, 24, 0));
        }
        infoView = new TextView(context);
        infoView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        infoView.setGravity(side);
        infoView.setLineSpacing(dp(2), 1f);
        infoView.setText(getString(offered ? R.string.MZLookTextOffered : R.string.MZLookText));
        content.addView(infoView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 8, 24, 0));

        demo = new MaterialDemoView(context);
        demo.setMaterial(full);
        content.addView(demo, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f, 0, 16, 16, 16, 0));

        fullCard = new OptionCard(context, getString(R.string.MZLookFull), getString(R.string.MZLookFullInfo));
        fullCard.setOnClickListener(v -> select(true));
        content.addView(fullCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 16, 16, 0));
        standardCard = new OptionCard(context, getString(R.string.MZLookStandard), getString(R.string.MZLookStandardInfo));
        standardCard.setOnClickListener(v -> select(false));
        content.addView(standardCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 8, 16, 0));

        neverCell = new TextCheckCell(context);
        neverCell.setTextAndCheck(getString(R.string.MZLookNever), MaterialChoice.isNever(), false);
        neverCell.setOnClickListener(v -> {
            MaterialChoice.setNever(!MaterialChoice.isNever());
            neverCell.setChecked(MaterialChoice.isNever());
        });
        content.addView(neverCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 4));

        bottom = new LinearLayout(context);
        bottom.setOrientation(LinearLayout.VERTICAL);
        applyButton = createButton(context);
        applyButton.setOnClickListener(v -> apply());
        bottom.addView(applyButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 16, 8, 16, 0));
        if (offered) {
            keepButton = createButton(context);
            keepButton.setText(getString(R.string.MZLookKeep));
            keepButton.setOnClickListener(v -> close());
            bottom.addView(keepButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 16, 4, 16, 0));
        }
        root.addView(bottom, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        applyInsets(0, 0, 0);

        fragmentView = root;
        updateColors();
        updateSelection(false);
        updateButtons();
        return fragmentView;
    }

    private static TextView createButton(Context context) {
        final TextView button = new TextView(context) {
            @Override
            public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                info.setClassName("android.widget.Button");
            }
        };
        button.setGravity(Gravity.CENTER);
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setPadding(dp(16), 0, dp(16), 0);
        button.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        button.setTypeface(AndroidUtilities.bold());
        return button;
    }

    // ---- choice ----

    private void select(boolean value) {
        if (full == value) {
            return;
        }
        full = value;
        demo.setMaterial(value);
        updateSelection(true);
        updateButtons();
    }

    private void updateSelection(boolean animated) {
        fullCard.setSelectedOption(full, animated);
        standardCard.setSelectedOption(!full, animated);
    }

    private void apply() {
        final Activity activity = getParentActivity();
        if (isLocked() || closed || activity == null) {
            return;
        }
        closed = true;
        MaterialChoice.markSeen();
        final boolean restart = MaterialPreset.needsRestart(full);
        MaterialPreset.apply(full);
        if (restart) {
            MaterialPreset.flush();
            AppRestartHelper.triggerRebirth(activity, new Intent(activity, LaunchActivity.class));
            return;
        }
        if (activity instanceof LaunchActivity) {
            ((LaunchActivity) activity).syncDrawerContainerEnabled();
        }
        getNotificationCenter().postNotificationName(NotificationCenter.mainUserInfoChanged);
        if (parentLayout != null) {
            parentLayout.rebuildAllFragmentViews(false, false);
        }
        finishFragment();
    }

    /** Closes the window and leaves the settings alone. */
    private void close() {
        if (isLocked() || closed) {
            return;
        }
        closed = true;
        MaterialChoice.markSeen();
        finishFragment();
    }

    // ---- the first five seconds ----

    private boolean isLocked() {
        return offered && (unlockAt == 0 || SystemClock.elapsedRealtime() < unlockAt);
    }

    private void tick() {
        updateButtons();
        if (isLocked()) {
            final long left = unlockAt - SystemClock.elapsedRealtime();
            AndroidUtilities.runOnUIThread(tick, Math.max(16, (left - 1) % 1000 + 1));
        }
    }

    private void updateButtons() {
        if (applyButton == null) {
            return;
        }
        final boolean locked = isLocked();
        final String label = getString(MaterialPreset.needsRestart(full) ? R.string.MZLookApplyRestart : R.string.MZLookApply);
        final int accent = getThemedColor(Theme.key_featuredStickers_addButton);
        final int text = getThemedColor(Theme.key_windowBackgroundWhiteBlackText);
        if (locked) {
            final int left = unlockAt == 0 ? (int) (LOCK_MS / 1000)
                    : (int) Math.ceil((unlockAt - SystemClock.elapsedRealtime()) / 1000f);
            applyButton.setText(label + " · " + left);
            applyButton.setContentDescription(label + ", " + LocaleController.formatString(R.string.MZLookWait, left));
            applyButton.setTextColor(Theme.multAlpha(text, .62f));
            if (!(applyButton.getBackground() instanceof WaitDrawable)) {
                applyButton.setBackground(new WaitDrawable());
            }
        } else {
            applyButton.setText(label);
            applyButton.setContentDescription(null);
            applyButton.setTextColor(getThemedColor(Theme.key_featuredStickers_buttonText));
            applyButton.setBackground(Theme.AdaptiveRipple.filledRect(accent, 24));
        }
        applyButton.setEnabled(!locked);
        if (keepButton != null) {
            keepButton.setEnabled(!locked);
            keepButton.setTextColor(locked ? Theme.multAlpha(text, .38f) : accent);
            keepButton.setBackground(locked ? null : Theme.createRadSelectorDrawable(Theme.multAlpha(accent, .12f), 24, 24));
        }
    }

    /** The button while the window waits: a quiet pill that fills up as the seconds pass. */
    private class WaitDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path clip = new Path();

        @Override
        public void draw(Canvas canvas) {
            final float w = getBounds().width(), h = getBounds().height();
            final int text = getThemedColor(Theme.key_windowBackgroundWhiteBlackText);
            rect.set(0, 0, w, h);
            paint.setColor(Theme.multAlpha(text, .08f));
            canvas.drawRoundRect(rect, h / 2, h / 2, paint);
            if (unlockAt == 0) {
                return;
            }
            final long left = Math.max(0, unlockAt - SystemClock.elapsedRealtime());
            final float done = 1f - Math.min(1f, left / (float) LOCK_MS);
            clip.rewind();
            clip.addRoundRect(rect, h / 2, h / 2, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clip);
            paint.setColor(DictationMaterial.tonal(getThemedColor(Theme.key_featuredStickers_addButton), getResourceProvider()));
            if (LocaleController.isRTL) {
                canvas.drawRect(w * (1f - done), 0, w, h, paint);
            } else {
                canvas.drawRect(0, 0, w * done, h, paint);
            }
            canvas.restore();
            if (left > 0 && SharedConfig.animationsEnabled()) {
                invalidateSelf();
            }
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    // ---- screen ----

    @Override
    public void onResume() {
        super.onResume();
        if (offered && unlockAt == 0) {
            unlockAt = SystemClock.elapsedRealtime() + LOCK_MS;
        }
        AndroidUtilities.cancelRunOnUIThread(tick);
        tick();
    }

    @Override
    public void onPause() {
        super.onPause();
        AndroidUtilities.cancelRunOnUIThread(tick);
    }

    @Override
    public void onFragmentDestroy() {
        super.onFragmentDestroy();
        AndroidUtilities.cancelRunOnUIThread(tick);
    }

    @Override
    public boolean onBackPressed(boolean invoked) {
        if (isLocked()) {
            return false;
        }
        if (offered && invoked) {
            MaterialChoice.markSeen();
        }
        return super.onBackPressed(invoked);
    }

    @Override
    public boolean isSwipeBackEnabled(MotionEvent event) {
        // A swipe would leave the window without marking it as seen.
        return !offered;
    }

    @Override
    public boolean canBeginSlide() {
        return !offered && super.canBeginSlide();
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    public void onInsets(int left, int top, int right, int bottomInset) {
        applyInsets(left, right, bottomInset);
    }

    private void applyInsets(int left, int right, int bottomInset) {
        if (root == null) {
            return;
        }
        root.setPadding(left, offered ? AndroidUtilities.statusBarHeight : 0, right, 0);
        bottom.setPadding(0, 0, 0, bottomInset + dp(offered ? 4 : 12));
    }

    @Override
    public boolean isLightStatusBar() {
        if (!offered) {
            return super.isLightStatusBar();
        }
        return AndroidUtilities.computePerceivedBrightness(getThemedColor(Theme.key_windowBackgroundGray)) > .721f;
    }

    private void updateColors() {
        if (root == null) {
            return;
        }
        final int text = getThemedColor(Theme.key_windowBackgroundWhiteBlackText);
        root.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundGray));
        if (titleView != null) {
            titleView.setTextColor(text);
        }
        infoView.setTextColor(Theme.multAlpha(text, .72f));
        fullCard.updateColors();
        standardCard.updateColors();
        neverCell.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));
        demo.invalidate();
        updateButtons();
    }

    @Override
    public ArrayList<ThemeDescription> getThemeDescriptions() {
        return SimpleThemeDescription.createThemeDescriptions(this::updateColors,
                Theme.key_windowBackgroundGray, Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhiteBlackText,
                Theme.key_windowBackgroundWhiteGrayText, Theme.key_featuredStickers_addButton, Theme.key_featuredStickers_buttonText);
    }

    /** One look: a radio button, its name and what it changes. */
    private class OptionCard extends FrameLayout {
        private final RadioButton radio;
        private final TextView name, about;
        private boolean on;

        OptionCard(Context context, String title, String info) {
            super(context);
            setMinimumHeight(dp(72));
            final boolean rtl = LocaleController.isRTL;
            final int side = rtl ? Gravity.RIGHT : Gravity.LEFT;

            radio = new RadioButton(context);
            radio.setSize(dp(20));
            addView(radio, LayoutHelper.createFrame(22, 22, side | Gravity.CENTER_VERTICAL, 16, 0, 16, 0));

            final LinearLayout texts = new LinearLayout(context);
            texts.setOrientation(LinearLayout.VERTICAL);
            name = new TextView(context);
            name.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            name.setTypeface(AndroidUtilities.bold());
            name.setGravity(side);
            name.setText(title);
            texts.addView(name, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            about = new TextView(context);
            about.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            about.setGravity(side);
            about.setText(info);
            texts.addView(about, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
            addView(texts, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL,
                    rtl ? 16 : 54, 12, rtl ? 54 : 16, 12));
            setContentDescription(title + ". " + info);
        }

        void setSelectedOption(boolean value, boolean animated) {
            on = value;
            radio.setChecked(value, animated && SharedConfig.animationsEnabled());
            updateColors();
        }

        void updateColors() {
            final int accent = getThemedColor(Theme.key_featuredStickers_addButton);
            final int text = on ? DictationMaterial.onTonal(accent, getResourceProvider()) : getThemedColor(Theme.key_windowBackgroundWhiteBlackText);
            name.setTextColor(text);
            about.setTextColor(Theme.multAlpha(text, .76f));
            radio.setColor(Theme.multAlpha(text, .6f), text);
            setBackground(Theme.AdaptiveRipple.filledRect(on ? DictationMaterial.tonal(accent, getResourceProvider())
                    : getThemedColor(Theme.key_windowBackgroundWhite), 16));
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.RadioButton");
            info.setCheckable(true);
            info.setChecked(on);
        }
    }
}
