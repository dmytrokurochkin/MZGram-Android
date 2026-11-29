package org.mzgram.guide;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Canvas;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;


import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.mzgram.ai.ui.AiSettingsActivity;
import org.mzgram.core.CoreConfig;
import org.mzgram.core.settings.BaseCoreSettingsActivity;
import org.mzgram.core.settings.CoreTranslatorSettingsActivity;
import org.mzgram.core.ui.cells.HeaderCell;
import org.mzgram.ext.ExtConfig;
import org.mzgram.plugins.ui.PluginsActivity;
import org.mzgram.settings.MZGramAppearanceActivity;
import org.mzgram.settings.MZGramArcMomentsActivity;
import org.mzgram.settings.MZGramChatsActivity;
import org.mzgram.settings.MZGramGeneralActivity;
import org.mzgram.settings.MZGramOtherActivity;
import org.mzgram.updater.UpdaterSheet;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.LanguageSelectActivity;

/**
 * MZGram → Guide: starts the tour again and answers "How do I…?" by opening
 * the right screen and lighting up the setting.
 */
public class GuideActivity extends BaseCoreSettingsActivity {

    /** A "How do I…" row: like a TextCell, but long answers wrap instead of being cut. */
    private static final int TYPE_HOW = 100;

    /** One "How do I…" answer: its words, its icon and where it leads. */
    private static final class How {
        final String key;
        final int textRes;
        final int iconRes;

        How(String key, int textRes, int iconRes) {
            this.key = key;
            this.textRes = textRes;
            this.iconRes = iconRes;
        }
    }

    private static final How[] HOWS = {
            new How("howGhostRead", R.string.MZGuideHowGhostRead, R.drawable.arc_ghost),
            new How("howDeleted", R.string.MZGuideHowDeleted, R.drawable.msg_delete),
            new How("howEdited", R.string.MZGuideHowEdited, R.drawable.msg_edit),
            new How("howTranslate", R.string.MZGuideHowTranslate, R.drawable.msg_translate),
            new How("howAskAI", R.string.MZGuideHowAskAI, R.drawable.ai_chat),
            new How("howLook", R.string.MZGuideHowLook, R.drawable.msg_theme),
            new How("howDoubleTap", R.string.MZGuideHowDoubleTap, R.drawable.msg_reactions2),
            new How("howHideRows", R.string.MZGuideHowHideRows, R.drawable.msg_stories_myhide),
            new How("howNotifications", R.string.MZGuideHowNotifications, R.drawable.msg_notifications),
            new How("howBackup", R.string.MZGuideHowBackup, R.drawable.msg_saved),
            new How("howPlugins", R.string.MZGuideHowPlugins, R.drawable.msg_plugins),
            new How("howLanguage", R.string.MZGuideHowLanguage, R.drawable.msg_language),
            new How("howUpdate", R.string.MZGuideHowUpdate, R.drawable.msg_download),
    };

    private int tourRow;
    private int infoButtonsRow;
    private int tourDividerRow;
    private int sectionsHeaderRow;
    private int sectionsStartRow;
    private int sectionsEndRow;
    private int sectionsDividerRow;
    private int howHeaderRow;
    private int howStartRow;
    private int howEndRow;
    private int footerRow;

    @Override
    protected void updateRows() {
        super.updateRows();
        tourRow = addRow("tour");
        infoButtonsRow = addRow("settingInfo");
        tourDividerRow = addRow();
        sectionsHeaderRow = addRow("sectionGuidesHeader");
        sectionsStartRow = -1;
        for (String id : SectionGuides.IDS) {
            int row = addRow("sectionGuide_" + id);
            if (sectionsStartRow < 0) {
                sectionsStartRow = row;
            }
        }
        sectionsEndRow = sectionsStartRow + SectionGuides.IDS.length;
        sectionsDividerRow = addRow();
        howHeaderRow = addRow("howHeader");
        howStartRow = -1;
        for (How how : HOWS) {
            int row = addRow(how.key);
            if (howStartRow < 0) {
                howStartRow = row;
            }
        }
        howEndRow = howStartRow + HOWS.length;
        footerRow = addRow();
    }

    @Override
    protected String getActionBarTitle() {
        return getString(R.string.MZGramGuide);
    }

    @Override
    protected String getKey() {
        return "guide";
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) {
        return new ListAdapter(context);
    }

    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (position == tourRow) {
            GuideController.startFromGuideScreen();
        } else if (position == infoButtonsRow) {
            boolean value = !org.mzgram.settings.info.SettingInfoRows.enabled();
            org.mzgram.settings.info.SettingInfoRows.setEnabled(value);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
            listAdapter.notifyItemChanged(infoButtonsRow);
        } else if (position >= sectionsStartRow && position < sectionsEndRow) {
            GuideController.openSection(this, SectionGuides.IDS[position - sectionsStartRow]);
        } else if (position >= howStartRow && position < howEndRow) {
            openHow(HOWS[position - howStartRow].key);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        // a guide finished on its screen gets its check here
        if (listAdapter != null && sectionsStartRow >= 0) {
            listAdapter.notifyItemRangeChanged(sectionsStartRow, SectionGuides.IDS.length);
        }
    }

    private void openHow(String key) {
        switch (key) {
            case "howGhostRead":
                openAt(new MZGramArcMomentsActivity(), "arcGhost");
                break;
            case "howDeleted":
                openAt(new MZGramArcMomentsActivity(), ExtConfig.INSTANCE.getEnableSaveDeletedMessages().getKey());
                break;
            case "howEdited":
                openAt(new MZGramArcMomentsActivity(), ExtConfig.INSTANCE.getEnableSaveEditsHistory().getKey());
                break;
            case "howTranslate": {
                CoreTranslatorSettingsActivity fragment = new CoreTranslatorSettingsActivity();
                if (presentFragment(fragment)) {
                    AndroidUtilities.runOnUIThread(() -> fragment.scrollToRow(CoreConfig.showTranslate.getKey(), null));
                }
                break;
            }
            case "howAskAI":
                presentFragment(new AiSettingsActivity());
                break;
            case "howLook":
                presentFragment(new MZGramAppearanceActivity());
                break;
            case "howDoubleTap":
                openAt(new MZGramChatsActivity(), "doubleTapPreview");
                break;
            case "howHideRows":
                openAt(new MZGramChatsActivity(MZGramChatsActivity.SCREEN_HIDING), "hideSettingsSections");
                break;
            case "howNotifications":
                openAt(new MZGramGeneralActivity(), "pushServiceType");
                break;
            case "howBackup":
                openAt(new MZGramOtherActivity(), "exportBackupSettings");
                break;
            case "howPlugins":
                presentFragment(new PluginsActivity());
                break;
            case "howLanguage":
                presentFragment(new LanguageSelectActivity());
                break;
            case "howUpdate":
                showDialog(new UpdaterSheet(this));
                break;
        }
    }

    /** Opens a settings screen and lights up one row on it, like settings search does. */
    private void openAt(BaseCoreSettingsActivity fragment, String rowKey) {
        if (presentFragment(fragment)) {
            AndroidUtilities.runOnUIThread(() -> fragment.scrollToRow(rowKey, null));
        }
    }

    private class ListAdapter extends BaseListAdapter {

        ListAdapter(Context context) {
            super(context);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position, boolean partial) {
            switch (holder.getItemViewType()) {
                case TYPE_HEADER: {
                    HeaderCell cell = (HeaderCell) holder.itemView;
                    if (position == howHeaderRow) {
                        cell.setText(getString(R.string.MZGuideHowHeader));
                    } else if (position == sectionsHeaderRow) {
                        cell.setText(getString(R.string.MZGuideSectionsHeader));
                    }
                    break;
                }
                case TYPE_TEXT: {
                    TextCell cell = (TextCell) holder.itemView;
                    cell.setSubtitle(null);
                    cell.heightDp = 50;
                    if (position == tourRow) {
                        cell.setTextAndIcon(getString(R.string.MZGuideStart), R.drawable.msg_help, true);
                        cell.setSubtitle(getString(R.string.MZGuideTourSummary));
                        cell.heightDp = 64;
                        cell.setColors(Theme.key_windowBackgroundWhiteBlueIcon, Theme.key_windowBackgroundWhiteBlueText4);
                    } else if (position >= sectionsStartRow && position < sectionsEndRow) {
                        String id = SectionGuides.IDS[position - sectionsStartRow];
                        cell.setColors(Theme.key_windowBackgroundWhiteGrayIcon, Theme.key_windowBackgroundWhiteBlackText);
                        cell.setTextAndValueAndIcon(getString(SectionGuides.titleRes(id)),
                                GuideController.isDone(id) ? "✓" : "", SectionGuides.iconRes(id), position + 1 < sectionsEndRow);
                        cell.setSubtitle(getString(SectionGuides.subtitleRes(id)));
                        cell.heightDp = 64;
                    }
                    cell.setImageLeft(21);
                    cell.setOffsetFromImage(71);
                    break;
                }
                case TYPE_CHECK: {
                    if (position == infoButtonsRow) {
                        ((TextCheckCell) holder.itemView).setTextAndValueAndCheck(getString(R.string.MZInfoShowButtons),
                                getString(R.string.MZInfoShowButtonsInfo), org.mzgram.settings.info.SettingInfoRows.enabled(), true, false);
                    }
                    break;
                }
                case TYPE_HOW: {
                    if (position >= howStartRow && position < howEndRow) {
                        How how = HOWS[position - howStartRow];
                        ((HowCell) holder.itemView).set(getString(how.textRes), how.iconRes, position + 1 < howEndRow);
                    }
                    break;
                }
                case TYPE_INFO_PRIVACY: {
                    TextInfoPrivacyCell cell = (TextInfoPrivacyCell) holder.itemView;
                    if (position == footerRow) {
                        cell.setText(getString(R.string.MZGuideNotFound));
                        cell.setBackground(Theme.getThemedDrawable(mContext,
                                R.drawable.greydivider_bottom, Theme.key_windowBackgroundGrayShadow));
                    }
                    break;
                }
            }
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return holder.getItemViewType() == TYPE_TEXT || holder.getItemViewType() == TYPE_HOW || holder.getItemViewType() == TYPE_CHECK;
        }

        @Override
        protected boolean isSectionContent(int viewType) {
            return viewType == TYPE_HOW || super.isSectionContent(viewType);
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == TYPE_HOW) {
                HowCell cell = new HowCell(mContext);
                cell.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
                cell.setLayoutParams(new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
                return new RecyclerListView.Holder(cell);
            }
            return super.onCreateViewHolder(parent, viewType);
        }

        @Override
        public int getItemViewType(int position) {
            if (position >= howStartRow && position < howEndRow) {
                return TYPE_HOW;
            } else if (position == infoButtonsRow) {
                return TYPE_CHECK;
            } else if (position == howHeaderRow) {
                return TYPE_HEADER;
            } else if (position == sectionsHeaderRow) {
                return TYPE_HEADER;
            } else if (position == tourDividerRow || position == sectionsDividerRow) {
                return TYPE_SHADOW;
            } else if (position == footerRow) {
                return TYPE_INFO_PRIVACY;
            }
            return TYPE_TEXT;
        }
    }

    /** Icon and text that wraps to more lines when a language needs it. */
    private final class HowCell extends FrameLayout {
        private final ImageView icon;
        private final TextView text;
        private boolean divider;

        HowCell(Context context) {
            super(context);
            setWillNotDraw(false);
            boolean rtl = org.telegram.messenger.LocaleController.isRTL;
            icon = new ImageView(context);
            icon.setScaleType(ImageView.ScaleType.CENTER);
            icon.setColorFilter(new android.graphics.PorterDuffColorFilter(
                    getThemedColor(Theme.key_windowBackgroundWhiteGrayIcon), android.graphics.PorterDuff.Mode.SRC_IN));
            addView(icon, LayoutHelper.createFrame(24, 24,
                    (rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL, rtl ? 0 : 21, 0, rtl ? 21 : 0, 0));
            // Same text start as a TextCell with an icon (60 with Material rows, 71 without).
            int start = org.mzgram.appearance.M3ListItems.enabled() ? 60 : 71;
            text = new TextView(context);
            text.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            text.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
            text.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
            text.setLineSpacing(AndroidUtilities.dp(2), 1f);
            addView(text, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                    (rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL, rtl ? 21 : start, 12, rtl ? start : 21, 12));
            setMinimumHeight(AndroidUtilities.dp(org.mzgram.appearance.M3ListItems.rowHeight(50)));
        }

        void set(CharSequence value, int iconRes, boolean needDivider) {
            text.setText(value);
            icon.setImageResource(iconRes);
            divider = needDivider;
            setContentDescription(value);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (divider) {
                boolean rtl = org.telegram.messenger.LocaleController.isRTL;
                int left = AndroidUtilities.dp(68);
                canvas.drawLine(rtl ? 0 : left, getHeight() - 1, getWidth() - (rtl ? left : 0), getHeight() - 1, Theme.dividerPaint);
            }
        }
    }
}
