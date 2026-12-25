package org.mzgram.welcome;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.viewpager.widget.PagerAdapter;
import androidx.viewpager.widget.ViewPager;

import org.mzgram.appearance.MaterialDemoView;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeDescription;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RLottieDrawable;
import org.telegram.ui.Components.RLottieImageView;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.Components.SimpleThemeDescription;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.Dictation.DictationMaterial;
import org.telegram.ui.IntroActivity;
import org.telegram.ui.LoginActivity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * The first screen of MZGram, before the login: four pages say what the app can do. Finding out which
 * language Telegram offers is still the work of {@link IntroActivity}.
 */
public class WelcomeActivity extends IntroActivity {

    private static final int MAX_WIDTH_DP = 480;
    private static final long LANGUAGE_WAIT_MS = 8000;
    /** The languages of MZGram's own texts, besides English. */
    private static final Set<String> OWN = new HashSet<>(Arrays.asList("uk", "ru", "pl", "es", "de", "fr", "pt", "tr", "ar", "be", "kk"));
    private static final int[] TITLES = {0, R.string.MZWelcomePrivacy, R.string.MZWelcomeLook, R.string.MZWelcomePlugins};
    private static final int[] TEXTS = {R.string.MZWelcomeHelloText, R.string.MZWelcomePrivacyText,
            R.string.MZWelcomeLookText, R.string.MZWelcomePluginsText};

    /** The texts come in the language of the phone, although the app itself still starts in English. */
    private Context texts;
    /** The language of the phone when the app is not in it yet; the login then opens in it. */
    private String phoneLanguage;

    private LinearLayout root, bottom;
    private FrameLayout top, lookFrame;
    private ViewPager pager;
    private WelcomePictureView picture;
    private MaterialDemoView look;
    private Dots dots;
    private TextView languageButton;
    private RLottieDrawable sun;
    private final ArrayList<LinearLayout> blocks = new ArrayList<>();

    @Override
    public boolean onFragmentCreate() {
        return true;
    }

    @Override
    public View createView(Context context) {
        actionBar.setAddToContainer(false);
        chooseLanguage(context);

        root = new LinearLayout(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                final int side = Math.max(0, (MeasureSpec.getSize(widthMeasureSpec) - dp(MAX_WIDTH_DP)) / 2);
                setPadding(side, getPaddingTop(), side, getPaddingBottom());
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            }
        };
        root.setOrientation(LinearLayout.VERTICAL);

        top = new FrameLayout(context);
        top.addView(createThemeButton(context), LayoutHelper.createFrame(48, 48,
                (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.CENTER_VERTICAL, 8, 0, 8, 0));
        root.addView(top, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 56));
        root.addView(createStage(context), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));
        dots = new Dots(context);
        root.addView(dots, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 32));

        bottom = new LinearLayout(context);
        bottom.setOrientation(LinearLayout.VERTICAL);
        startMessagingButton = createButton(context);
        startMessagingButton.setText(texts.getString(R.string.MZWelcomeStart));
        startMessagingButton.setOnClickListener(v -> start());
        ScaleStateListAnimator.apply(startMessagingButton, .02f, 1.2f);
        bottom.addView(startMessagingButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 56, 24, 8, 24, 0));

        languageButton = createButton(context);
        languageButton.setAlpha(0f);
        languageButton.setEnabled(false);
        bottom.addView(languageButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 24, 4, 24, 4));
        // IntroActivity writes here the name of the language that the server offers.
        switchLanguageTextView = new TextView(context) {
            @Override
            protected void onTextChanged(CharSequence text, int start, int before, int after) {
                if (phoneLanguage == null && !TextUtils.isEmpty(text)) {
                    showLanguageButton(text);
                }
            }
        };
        if (phoneLanguage != null) {
            showLanguageButton(context.getString(R.string.ContinueOnThisLanguage));
        }
        languageButton.setOnClickListener(v -> {
            if (phoneLanguage != null) {
                openLogin();
            } else {
                continueInSuggestedLanguage(v.getContext());
            }
        });
        root.addView(bottom, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        root.setPadding(0, AndroidUtilities.statusBarHeight, 0, 0);

        fragmentView = root;
        updateColors();
        showPage(pageAt(0));

        NotificationCenter.getGlobalInstance().addWeakObserver(this, NotificationCenter.suggestedLangpack);
        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.configLoaded);
        ConnectionsManager.getInstance(currentAccount).updateDcSettings();
        LocaleController.getInstance().loadRemoteLanguages(currentAccount);
        checkContinueText();
        return fragmentView;
    }

    // ---- pages ----

    private View createStage(Context context) {
        final FrameLayout pictures = new FrameLayout(context);
        picture = new WelcomePictureView(context);
        pictures.addView(picture, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        look = new MaterialDemoView(context);
        look.setShowcase();
        lookFrame = new FrameLayout(context);
        lookFrame.setPadding(dp(8), dp(8), dp(8), dp(8));
        lookFrame.addView(look, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        pictures.addView(lookFrame, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 316, Gravity.CENTER, 32, 0, 32, 0));

        blocks.clear();
        for (int i = 0; i < WelcomePictureView.PAGES; i++) {
            blocks.add(createText(context, i));
        }
        pager = new ViewPager(context);
        final FrameLayout stage = new FrameLayout(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                final int width = MeasureSpec.getSize(widthMeasureSpec), height = MeasureSpec.getSize(heightMeasureSpec);
                // Every page gives its text the same height, so the titles stay on one line.
                int text = 0;
                for (LinearLayout block : blocks) {
                    block.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                    text = Math.max(text, block.getMeasuredHeight());
                }
                text = Math.min(text, Math.max(0, height - dp(120)));
                for (LinearLayout block : blocks) {
                    ((View) block.getParent()).getLayoutParams().height = text;
                }
                pictures.getLayoutParams().height = height - text;
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            }
        };
        stage.addView(pictures, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.TOP));

        pager.setOffscreenPageLimit(WelcomePictureView.PAGES);
        pager.setAdapter(new Pages());
        pager.addOnPageChangeListener(new ViewPager.SimpleOnPageChangeListener() {
            @Override
            public void onPageScrolled(int position, float offset, int pixels) {
                showPage(position + offset);
            }
        });
        stage.addView(pager, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        if (LocaleController.isRTL) {
            pager.setCurrentItem(WelcomePictureView.PAGES - 1, false);
        }
        return stage;
    }

    private LinearLayout createText(Context context, int page) {
        final LinearLayout block = new LinearLayout(context);
        block.setOrientation(LinearLayout.VERTICAL);
        final TextView title = new TextView(context);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 28);
        title.setTypeface(AndroidUtilities.bold());
        title.setGravity(Gravity.CENTER);
        title.setText(page == WelcomePictureView.HELLO ? LocaleController.getAppName() : texts.getString(TITLES[page]));
        ViewCompat.setAccessibilityHeading(title, true);
        block.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 20, 24, 0));
        final TextView text = new TextView(context);
        text.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        text.setLineSpacing(dp(3), 1f);
        text.setGravity(Gravity.CENTER);
        text.setText(texts.getString(TEXTS[page]));
        block.addView(text, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 32, 10, 32, 12));
        return block;
    }

    /** Right to left the first page is the last one of the pager. */
    private static int pageAt(int position) {
        return LocaleController.isRTL ? WelcomePictureView.PAGES - 1 - position : position;
    }

    private void showPage(float position) {
        final float page = LocaleController.isRTL ? WelcomePictureView.PAGES - 1 - position : position;
        picture.setPage(page);
        dots.setPage(page);
        final float away = WelcomePictureView.LOOK - page;
        final boolean shown = Math.abs(away) < 1f;
        lookFrame.setVisibility(shown ? View.VISIBLE : View.INVISIBLE);
        lookFrame.setAlpha(Math.max(0f, 1f - Math.abs(away) * 1.3f));
        lookFrame.setTranslationX((LocaleController.isRTL ? -away : away) * root.getMeasuredWidth() * .6f);
        look.setPaused(!shown);
    }

    private class Pages extends PagerAdapter {
        private final ScrollView[] views = new ScrollView[WelcomePictureView.PAGES];

        Pages() {
            for (int i = 0; i < views.length; i++) {
                views[i] = new ScrollView(blocks.get(i).getContext());
                views[i].setVerticalScrollBarEnabled(false);
                views[i].addView(blocks.get(i), new ScrollView.LayoutParams(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
                views[i].setLayoutParams(LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));
            }
        }

        @Override
        public int getCount() {
            return views.length;
        }

        @NonNull
        @Override
        public Object instantiateItem(@NonNull ViewGroup container, int position) {
            final ScrollView view = views[pageAt(position)];
            AndroidUtilities.removeFromParent(view);
            final FrameLayout page = new FrameLayout(container.getContext());
            page.addView(view);
            container.addView(page);
            return page;
        }

        @Override
        public void destroyItem(@NonNull ViewGroup container, int position, @NonNull Object object) {
            container.removeView((View) object);
        }

        @Override
        public boolean isViewFromObject(@NonNull View view, @NonNull Object object) {
            return view == object;
        }
    }

    // ---- language and login ----

    private void chooseLanguage(Context context) {
        final LocaleController controller = LocaleController.getInstance();
        final Locale phone = controller.getSystemDefaultLocale();
        final LocaleController.LocaleInfo current = controller.getCurrentLocaleInfo();
        final SharedPreferences preferences = MessagesController.getGlobalMainSettings();
        texts = context;
        phoneLanguage = null;
        if (phone != null && OWN.contains(phone.getLanguage()) && preferences.getString("language", null) == null
                && (current == null || "en".equals(current.shortName))) {
            phoneLanguage = phone.getLanguage();
            final Configuration configuration = new Configuration(context.getResources().getConfiguration());
            configuration.setLocale(phone);
            texts = context.createConfigurationContext(configuration);
        }
    }

    private void showLanguageButton(CharSequence text) {
        languageButton.setText(text);
        if (!languageButton.isEnabled()) {
            languageButton.setEnabled(true);
            languageButton.animate().alpha(1f).setDuration(SharedConfig.animationsEnabled() ? 180 : 0).start();
        }
    }

    private void start() {
        if (startPressed) {
            return;
        }
        final LocaleController.LocaleInfo info = phoneLanguage == null ? null : findPhoneLanguage();
        if (info == null) {
            openLogin(phoneLanguage == null ? null : texts.getResources());
        } else if (suggestedLanguagePack != null && info == localeInfo && info.isUnofficial()) {
            // A language made by volunteers: Telegram asks first.
            continueInSuggestedLanguage(getParentActivity());
        } else {
            openLoginIn(info);
        }
    }

    private LocaleController.LocaleInfo findPhoneLanguage() {
        if (localeInfo != null && matchesPhoneLanguage(localeInfo)) {
            return localeInfo;
        }
        for (LocaleController.LocaleInfo info : LocaleController.getInstance().languages) {
            if (matchesPhoneLanguage(info)) {
                return info;
            }
        }
        return null;
    }

    private boolean matchesPhoneLanguage(LocaleController.LocaleInfo info) {
        return phoneLanguage.equals(info.shortName) || "pt".equals(phoneLanguage) && "pt_br".equals(info.shortName);
    }

    private void openLoginIn(LocaleController.LocaleInfo info) {
        startPressed = true;
        final AlertDialog progress = new AlertDialog(getParentActivity(), AlertDialog.ALERT_TYPE_SPINNER);
        progress.setCanCancel(false);
        progress.showDelayed(500);
        final boolean[] done = new boolean[1];
        final NotificationCenter.NotificationCenterDelegate[] observer = new NotificationCenter.NotificationCenterDelegate[1];
        final Runnable open = () -> {
            if (done[0]) {
                return;
            }
            done[0] = true;
            NotificationCenter.getGlobalInstance().removeObserver(observer[0], NotificationCenter.reloadInterface);
            progress.dismiss();
            startPressed = false;
            openLogin();
        };
        observer[0] = (id, account, args) -> AndroidUtilities.runOnUIThread(open, 100);
        NotificationCenter.getGlobalInstance().addObserver(observer[0], NotificationCenter.reloadInterface);
        // Do not block phone entry if the language pack is slow.
        AndroidUtilities.runOnUIThread(open, LANGUAGE_WAIT_MS);
        LocaleController.getInstance().applyLanguage(info, true, false, currentAccount);
    }

    private void openLogin() {
        openLogin(null);
    }

    private void openLogin(android.content.res.Resources phoneTexts) {
        if (startPressed || destroyed) {
            return;
        }
        startPressed = true;
        presentFragment(new LoginActivity().setWelcomeTexts(phoneTexts), true);
        destroyed = true;
    }

    // ---- views ----

    private View createThemeButton(Context context) {
        final RLottieImageView button = new RLottieImageView(context);
        final boolean dark = Theme.isCurrentThemeDark();
        sun = new RLottieDrawable(R.raw.sun, dp(28), dp(28), true, null);
        sun.setPlayInDirectionOfCustomEndFrame(true);
        sun.beginApplyLayerColors();
        sun.commitApplyLayerColors();
        sun.setCustomEndFrame(dark ? sun.getFramesCount() - 1 : 0);
        sun.setCurrentFrame(dark ? sun.getFramesCount() - 1 : 0, false);
        button.setScaleType(RLottieImageView.ScaleType.CENTER);
        button.setAnimation(sun);
        button.setContentDescription(texts.getString(dark ? R.string.AccDescrSwitchToDayTheme : R.string.AccDescrSwitchToNightTheme));
        button.setOnClickListener(v -> {
            if (DialogsActivity.switchingTheme) {
                return;
            }
            DialogsActivity.switchingTheme = true;
            final boolean toDark = !Theme.isCurrentThemeDark();
            final Theme.ThemeInfo theme = Theme.getTheme(toDark ? "Night" : "Blue");
            Theme.selectedAutoNightType = Theme.AUTO_NIGHT_TYPE_NONE;
            Theme.saveAutoNightThemeConfig();
            Theme.cancelAutoNightThemeCallbacks();
            sun.setCustomEndFrame(toDark ? sun.getFramesCount() - 1 : 0);
            button.playAnimation();
            final int[] place = new int[2];
            button.getLocationInWindow(place);
            place[0] += button.getMeasuredWidth() / 2;
            place[1] += button.getMeasuredHeight() / 2;
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needSetDayNightTheme, theme, false, place, -1, toDark, button);
            button.setContentDescription(texts.getString(toDark ? R.string.AccDescrSwitchToDayTheme : R.string.AccDescrSwitchToNightTheme));
        });
        return button;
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
        button.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        button.setTypeface(AndroidUtilities.bold());
        return button;
    }

    /** The place among the pages: the dot of the open one is long. */
    private static class Dots extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float page;

        Dots(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setPage(float value) {
            page = value;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final int count = WelcomePictureView.PAGES;
            final float d = dp(8), wide = dp(24), gap = dp(8), cy = getHeight() / 2f;
            float x = (getWidth() - (d * (count - 1) + wide + gap * (count - 1))) / 2f;
            final int off = Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText), .24f);
            final int on = Theme.getColor(Theme.key_featuredStickers_addButton);
            for (int i = 0; i < count; i++) {
                final float near = Math.max(0f, 1f - Math.abs(pageAt(i) - page));
                final float w = AndroidUtilities.lerp(d, wide, near);
                paint.setColor(ColorUtils.blendARGB(off, on, near));
                canvas.drawRoundRect(x, cy - d / 2, x + w, cy + d / 2, d / 2, d / 2, paint);
                x += w + gap;
            }
        }
    }

    // ---- screen ----

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    public void onInsets(int left, int topInset, int right, int bottomInset) {
        if (root != null) {
            root.setPadding(root.getPaddingLeft(), AndroidUtilities.statusBarHeight, root.getPaddingRight(), 0);
            bottom.setPadding(0, 0, 0, bottomInset);
        }
    }

    private void updateColors() {
        if (root == null) {
            return;
        }
        final int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
        final int text = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        for (LinearLayout block : blocks) {
            ((TextView) block.getChildAt(0)).setTextColor(text);
            ((TextView) block.getChildAt(1)).setTextColor(Theme.multAlpha(text, .72f));
        }
        startMessagingButton.setTextColor(Theme.getColor(Theme.key_featuredStickers_buttonText));
        startMessagingButton.setBackground(Theme.AdaptiveRipple.filledRect(accent, 28));
        languageButton.setTextColor(accent);
        languageButton.setBackground(Theme.createRadSelectorDrawable(Theme.multAlpha(accent, .12f), 24, 24));
        final GradientDrawable frame = new GradientDrawable();
        frame.setColor(DictationMaterial.tonal(accent, null));
        frame.setCornerRadius(dp(32));
        lookFrame.setBackground(frame);
        sun.setColorFilter(new PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN));
        look.invalidate();
        picture.invalidate();
        dots.invalidate();
    }

    @Override
    public void onThemeColorsChanged() {
        updateColors();
    }

    @Override
    public ArrayList<ThemeDescription> getThemeDescriptions() {
        return SimpleThemeDescription.createThemeDescriptions(this::updateColors, Theme.key_windowBackgroundWhite,
                Theme.key_windowBackgroundWhiteBlackText, Theme.key_featuredStickers_addButton, Theme.key_featuredStickers_buttonText);
    }
}
