package org.mzgram.settings.info;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

/**
 * What a setting does: two small pictures, off and on, with the changed parts circled, a plain
 * explanation and a button that flips the setting right here.
 */
final class SettingInfoSheet extends BottomSheet {

    private final SettingInfoRows.Host host;
    private final String key;
    private final InfoScene scene;
    private final int accent;

    private LinearLayout cards;
    private View offCard;
    private View onCard;
    private TextView offNow;
    private TextView onNow;
    private TextView toggleButton;
    private Boolean state;

    SettingInfoSheet(BaseFragment fragment, SettingInfoRows.Host host, String key, SettingInfo info, String title) {
        super(fragment.getParentActivity(), false, fragment.getResourceProvider());
        this.host = host;
        this.key = key;
        this.scene = InfoScene.parse(info.scene);
        fixNavigationBar();
        Context context = getContext();
        accent = getThemedColor(Theme.key_featuredStickers_addButton);
        View row = host.infoRowView(key);
        state = row == null ? null : SettingInfoRows.checkedState(row);

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(8), dp(20), dp(16));

        View handle = new View(context);
        handle.setBackground(Theme.createRoundRectDrawable(dp(2), ColorUtils.setAlphaComponent(getThemedColor(Theme.key_dialogTextGray2), 0x66)));
        content.addView(handle, LayoutHelper.createLinear(32, 4, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 14));

        TextView titleView = new TextView(context);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        titleView.setGravity(Gravity.START);
        titleView.setText(TextUtils.isEmpty(title) ? getString(R.string.MZInfoWhatIsThis) : title);
        content.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 4, 0, 4, 0));

        if (scene != null) {
            cards = new LinearLayout(context);
            cards.setOrientation(LinearLayout.HORIZONTAL);
            cards.setGravity(Gravity.CENTER_HORIZONTAL);
            if (scene.changes()) {
                int offLabel = info.offLabelRes != 0 ? info.offLabelRes : state != null ? R.string.MZInfoOff : R.string.MZInfoBefore;
                int onLabel = info.onLabelRes != 0 ? info.onLabelRes : state != null ? R.string.MZInfoOn : R.string.MZInfoAfter;
                offCard = card(context, getString(offLabel), false, true);
                onCard = card(context, getString(onLabel), true, true);
                cards.addView(offCard, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 5, 0));
                cards.addView(onCard, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 5, 0, 0, 0));
            } else {
                View single = card(context, getString(R.string.MZInfoExample), true, false);
                cards.addView(single, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 0.6f));
                cards.setWeightSum(1f);
            }
            content.addView(cards, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 16, 0, 0));
        }

        TextView explanation = new TextView(context);
        explanation.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        explanation.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        explanation.setLineSpacing(dp(2), 1f);
        explanation.setText(AndroidUtilities.replaceTags(getString(info.textRes)));
        content.addView(explanation, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 4, 16, 4, 0));

        if (state != null) {
            toggleButton = button(context, true);
            toggleButton.setOnClickListener(v -> toggle());
            content.addView(toggleButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 20, 0, 0));
        }
        TextView close = button(context, state == null);
        close.setText(getString(R.string.Close));
        close.setOnClickListener(v -> dismiss());
        content.addView(close, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, state != null ? 8 : 20, 0, 0));

        updateState();

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content);
        setCustomView(scroll);
    }

    private View card(Context context, String label, boolean on, boolean withNow) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(8), dp(8), dp(8), dp(8));

        FrameLayout top = new FrameLayout(context);
        TextView labelView = new TextView(context);
        labelView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        labelView.setTypeface(AndroidUtilities.bold());
        labelView.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        labelView.setSingleLine(true);
        labelView.setEllipsize(TextUtils.TruncateAt.END);
        labelView.setText(label);
        top.addView(labelView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                Gravity.CENTER_VERTICAL | Gravity.START, 4, 0, 44, 0));
        if (withNow) {
            TextView now = new TextView(context);
            now.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
            now.setTypeface(AndroidUtilities.bold());
            now.setTextColor(accent);
            now.setText(getString(R.string.MZInfoNow));
            now.setPadding(dp(7), dp(1), dp(7), dp(2));
            now.setBackground(Theme.createRoundRectDrawable(dp(9), ColorUtils.setAlphaComponent(accent, 0x26)));
            now.setVisibility(View.GONE);
            top.addView(now, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                    Gravity.CENTER_VERTICAL | Gravity.END));
            if (on) {
                onNow = now;
            } else {
                offNow = now;
            }
        }
        card.addView(top, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 22, 0, 0, 0, 6));

        InfoSceneView picture = new InfoSceneView(context, scene, on, resourcesProvider);
        picture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(picture, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        card.setContentDescription(label);
        return card;
    }

    private TextView button(Context context, boolean filled) {
        TextView button = new TextView(context);
        button.setGravity(Gravity.CENTER);
        button.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        button.setTypeface(AndroidUtilities.bold());
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setPadding(dp(16), 0, dp(16), 0);
        button.setTextColor(filled ? getThemedColor(Theme.key_featuredStickers_buttonText) : accent);
        button.setBackground(Theme.AdaptiveRipple.filledRect(filled ? accent : ColorUtils.setAlphaComponent(accent, 0x1F), 24));
        return button;
    }

    private void updateState() {
        if (offCard != null) {
            offCard.setBackground(cardBackground(Boolean.FALSE.equals(state)));
            onCard.setBackground(cardBackground(Boolean.TRUE.equals(state)));
            offNow.setVisibility(Boolean.FALSE.equals(state) ? View.VISIBLE : View.GONE);
            onNow.setVisibility(Boolean.TRUE.equals(state) ? View.VISIBLE : View.GONE);
        } else if (cards != null && cards.getChildCount() > 0) {
            cards.getChildAt(0).setBackground(cardBackground(false));
        }
        if (toggleButton != null && state != null) {
            toggleButton.setText(getString(state ? R.string.MZInfoTurnOff : R.string.MZInfoTurnOn));
        }
    }

    private GradientDrawable cardBackground(boolean current) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setCornerRadius(dp(18));
        drawable.setColor(getThemedColor(Theme.key_graySection));
        if (current) {
            drawable.setStroke(dp(2), accent);
        }
        return drawable;
    }

    private void toggle() {
        Boolean before = state;
        host.infoToggle(key);
        AndroidUtilities.runOnUIThread(() -> {
            View row = host.infoRowView(key);
            Boolean after = row == null ? null : SettingInfoRows.checkedState(row);
            if (after == null || after.equals(before)) {
                // The setting asked something first, or is not a plain switch: let the person see that.
                dismiss();
                return;
            }
            state = after;
            updateState();
        }, 180);
    }
}
