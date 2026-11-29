package org.mzgram.guide;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.View;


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
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.LanguageSelectActivity;

/**
 * MZGram → Guide: starts the tour again and answers "How do I…?" by opening
 * the right screen and lighting up the setting.
 */
public class GuideActivity extends BaseCoreSettingsActivity {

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
    private int tourDividerRow;
    private int howHeaderRow;
    private int howStartRow;
    private int howEndRow;
    private int footerRow;

    @Override
    protected void updateRows() {
        super.updateRows();
        tourRow = addRow("tour");
        tourDividerRow = addRow();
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
        } else if (position >= howStartRow && position < howEndRow) {
            openHow(HOWS[position - howStartRow].key);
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
                    }
                    break;
                }
                case TYPE_TEXT: {
                    TextCell cell = (TextCell) holder.itemView;
                    cell.setSubtitle(null);
                    cell.heightDp = 50;
                    if (position == tourRow) {
                        cell.setTextAndIcon(getString(R.string.MZGuideStart), R.drawable.msg_help, false);
                        cell.setSubtitle(getString(R.string.MZGuideTourSummary));
                        cell.heightDp = 64;
                        cell.setColors(Theme.key_windowBackgroundWhiteBlueIcon, Theme.key_windowBackgroundWhiteBlueText4);
                    } else if (position >= howStartRow && position < howEndRow) {
                        How how = HOWS[position - howStartRow];
                        cell.setColors(Theme.key_windowBackgroundWhiteGrayIcon, Theme.key_windowBackgroundWhiteBlackText);
                        cell.setTextAndIcon(getString(how.textRes), how.iconRes, position + 1 < howEndRow);
                    }
                    cell.setImageLeft(21);
                    cell.setOffsetFromImage(71);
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
            return holder.getItemViewType() == TYPE_TEXT;
        }

        @Override
        public int getItemViewType(int position) {
            if (position == howHeaderRow) {
                return TYPE_HEADER;
            } else if (position == tourDividerRow) {
                return TYPE_SHADOW;
            } else if (position == footerRow) {
                return TYPE_INFO_PRIVACY;
            }
            return TYPE_TEXT;
        }
    }
}
