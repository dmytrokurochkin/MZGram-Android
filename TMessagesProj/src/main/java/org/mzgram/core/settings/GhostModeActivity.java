package org.mzgram.core.settings;

import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.ui.LaunchActivity.getLastFragment;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.mzgram.arc.utils.ArcState;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextCheckCell2;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.BulletinFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;

import org.mzgram.core.CoreConfig;
import org.mzgram.core.config.ConfigItem;
import org.mzgram.core.helpers.PopupHelper;
import org.mzgram.core.ui.cells.HeaderCell;
import org.mzgram.ext.ExtConfig;

public class GhostModeActivity extends BaseCoreSettingsActivity {

    private int ghostEssentialsHeaderRow;
    private int ghostModeToggleRow;

    private int sendReadMessagePacketsRow;
    private int sendReadStoriesPacketsRow;
    private int sendOnlinePacketsRow;
    private int sendUploadProgressRow;
    private int sendOfflinePacketAfterOnlineRow;
    private int ghostModeNoticeRow;
    private int markReadAfterSendRow;
    private int markReadAfterSendNoticeRow;
    private int ghostReadMarkRow;
    private int ghostReadMarkNoticeRow;

    private int sendWithoutSoundRow;
    private int sendWithoutSoundNoticeRow;
    private int scheduledSendRow;
    private int scheduledSendNoticeRow;
    private int showGhostInDrawerRow;
    private int showGhostModeStatusRow;
    private boolean ghostModeMenuExpanded;

    @Override
    protected void updateRows() {
        super.updateRows();

        ghostEssentialsHeaderRow = addRow("ghostEssentialsHeader");
        ghostModeToggleRow = addRow("ghostMode");
        if (ghostModeMenuExpanded) {
            sendReadMessagePacketsRow = addRow("ghostReadMessages");
            sendReadStoriesPacketsRow = addRow("ghostReadStories");
            sendOnlinePacketsRow = addRow("ghostOnline");
            sendUploadProgressRow = addRow("ghostTyping");
            sendOfflinePacketAfterOnlineRow = addRow("ghostGoOffline");
            ghostModeNoticeRow = addRow();
        } else {
            sendReadMessagePacketsRow = -1;
            sendReadStoriesPacketsRow = -1;
            sendOnlinePacketsRow = -1;
            sendUploadProgressRow = -1;
            sendOfflinePacketAfterOnlineRow = -1;
            ghostModeNoticeRow = -1;
        }
        markReadAfterSendRow = addRow("markReadAfterSend");
        markReadAfterSendNoticeRow = addRow();
        ghostReadMarkRow = addRow("ghostReadMark");
        ghostReadMarkNoticeRow = addRow();
        sendWithoutSoundRow = addRow("sendWithoutSound");
        sendWithoutSoundNoticeRow = addRow();
        scheduledSendRow = addRow("ghostScheduledSend");
        scheduledSendNoticeRow = addRow();
        showGhostInDrawerRow = addRow("ghostShortcuts");
        showGhostModeStatusRow = addRow("ghostIndicator");
    }

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        return true;
    }

    @Override
    public void onFragmentDestroy() {
        super.onFragmentDestroy();
    }

    private void updateGhostViews() {
        var isActive = CoreConfig.isGhostModeActive();

        listAdapter.notifyItemChanged(ghostModeToggleRow, PARTIAL);
        if (sendReadMessagePacketsRow >= 0) { // the five rows are there only while the group is open
            listAdapter.notifyItemChanged(sendReadMessagePacketsRow, !isActive);
            listAdapter.notifyItemChanged(sendOnlinePacketsRow, !isActive);
            listAdapter.notifyItemChanged(sendUploadProgressRow, !isActive);
            listAdapter.notifyItemChanged(sendReadStoriesPacketsRow, !isActive);
            listAdapter.notifyItemChanged(sendOfflinePacketAfterOnlineRow, isActive);
        }

        NotificationCenter.getInstance(UserConfig.selectedAccount).postNotificationName(NotificationCenter.mainUserInfoChanged);
    }


    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (position == ghostModeToggleRow) {
            ghostModeMenuExpanded ^= true;
            updateRows();
            listAdapter.notifyItemChanged(ghostModeToggleRow, PARTIAL);
            if (ghostModeMenuExpanded) {
                listAdapter.notifyItemRangeInserted(ghostModeToggleRow + 1, 6);
            } else {
                listAdapter.notifyItemRangeRemoved(ghostModeToggleRow + 1, 6);
            }
        } else if (position == sendReadMessagePacketsRow) {
            if (!view.isEnabled()) return;
            CoreConfig.sendReadMessagePackets.toggleConfigBool();
            ((CheckBoxCell) view).setChecked(CoreConfig.sendReadMessagePackets.Bool(), true);
            ArcState.setAllowReadPacket(false, -1);
            updateGhostViews();
        } else if (position == sendReadStoriesPacketsRow) {
            if (!view.isEnabled()) return;
            CoreConfig.sendReadStoriesPackets.toggleConfigBool();
            ((CheckBoxCell) view).setChecked(CoreConfig.sendReadStoriesPackets.Bool(), true);
            updateGhostViews();
        } else if (position == sendOnlinePacketsRow) {
            if (!view.isEnabled()) return;
            CoreConfig.sendOnlinePackets.toggleConfigBool();
            ((CheckBoxCell) view).setChecked(CoreConfig.sendOnlinePackets.Bool(), true);
            updateGhostViews();
        } else if (position == sendUploadProgressRow) {
            if (!view.isEnabled()) return;
            CoreConfig.sendUploadProgress.toggleConfigBool();
            ((CheckBoxCell) view).setChecked(CoreConfig.sendUploadProgress.Bool(), true);
            updateGhostViews();
        } else if (position == sendOfflinePacketAfterOnlineRow) {
            if (!view.isEnabled()) return;
            CoreConfig.sendOfflinePacketAfterOnline.toggleConfigBool();
            ((CheckBoxCell) view).setChecked(CoreConfig.sendOfflinePacketAfterOnline.Bool(), true);
            updateGhostViews();
        } else if (position == markReadAfterSendRow) {
            CoreConfig.markReadAfterSend.toggleConfigBool();
            ((TextCheckCell) view).setChecked(CoreConfig.markReadAfterSend.Bool());
            ArcState.setAllowReadPacket(false, -1);
        } else if (position == ghostReadMarkRow) {
            PopupHelper.show(
                    getString(R.string.GhostReadMark),
                    new ArrayList<>(Arrays.asList(getString(R.string.GhostReadMarkGhost), getString(R.string.GhostReadMarkUnread))),
                    new ArrayList<>(Arrays.asList(getString(R.string.GhostReadMarkGhostInfo), getString(R.string.GhostReadMarkUnreadInfo))),
                    CoreConfig.ghostReadShowUnread.Bool() ? 1 : 0, view.getContext(), i -> {
                        CoreConfig.ghostReadShowUnread.setConfigBool(i == 1);
                        listAdapter.notifyItemChanged(ghostReadMarkRow);
                    }, getResourceProvider());
        } else if (position == sendWithoutSoundRow) {
            ExtConfig.INSTANCE.getSilentMessageByDefault().toggleConfigBool();
            ((TextCheckCell) view).setChecked(ExtConfig.INSTANCE.getSilentMessageByDefault().Bool());
        } else if (position == scheduledSendRow) {
            ExtConfig.INSTANCE.getGhostScheduledSend().toggleConfigBool();
            ((TextCheckCell) view).setChecked(ExtConfig.INSTANCE.getGhostScheduledSend().Bool());
        } else if (position == showGhostInDrawerRow) {
            CoreConfig.showGhostInDrawer.toggleConfigBool();
            ((TextCheckCell) view).setChecked(CoreConfig.showGhostInDrawer.Bool());
            NotificationCenter.getInstance(UserConfig.selectedAccount).postNotificationName(NotificationCenter.mainUserInfoChanged);
        } else if (position == showGhostModeStatusRow) {
            CoreConfig.showGhostModeStatus.toggleConfigBool();
            ((TextCheckCell) view).setChecked(CoreConfig.showGhostModeStatus.Bool());
            NotificationCenter.getInstance(UserConfig.selectedAccount).postNotificationName(NotificationCenter.mainUserInfoChanged);
        }
    }

    @Override
    protected boolean onItemLongClick(View view, int position, float x, float y) {
        ConfigItem targetItem = null;
        ConfigItem lockedItem = null;

        if (position == sendReadMessagePacketsRow) {
            targetItem = CoreConfig.sendReadMessagePackets;
            lockedItem = CoreConfig.sendReadMessagePacketsLocked;
        } else if (position == sendReadStoriesPacketsRow) {
            targetItem = CoreConfig.sendReadStoriesPackets;
            lockedItem = CoreConfig.sendReadStoriesPacketsLocked;
        } else if (position == sendOnlinePacketsRow) {
            targetItem = CoreConfig.sendOnlinePackets;
            lockedItem = CoreConfig.sendOnlinePacketsLocked;
        } else if (position == sendUploadProgressRow) {
            targetItem = CoreConfig.sendUploadProgress;
            lockedItem = CoreConfig.sendUploadProgressLocked;
        } else if (position == sendOfflinePacketAfterOnlineRow) {
            targetItem = CoreConfig.sendOfflinePacketAfterOnline;
            lockedItem = CoreConfig.sendOfflinePacketAfterOnlineLocked;
        }

        if (lockedItem != null && targetItem != null) {
            boolean currentLocked = lockedItem.Bool();
            if (!currentLocked && getGhostModeLockedCount() >= 4) {
                AndroidUtilities.shakeViewSpring(view, -4);
                return true;
            }
            lockedItem.setConfigBool(!currentLocked);
            view.setEnabled(currentLocked);
            listAdapter.notifyItemChanged(ghostModeToggleRow, PARTIAL);
            return true;
        }
        return super.onItemLongClick(view, position, x, y);
    }

    /** The guide opens the list of the five options so it can point at them. */
    public void mzGuideExpand() {
        if (!ghostModeMenuExpanded && listAdapter != null) {
            ghostModeMenuExpanded = true;
            updateRows();
            listAdapter.notifyItemChanged(ghostModeToggleRow, PARTIAL);
            listAdapter.notifyItemRangeInserted(ghostModeToggleRow + 1, 6);
        }
    }

    @Override
    public String mzGuideId() {
        return "ghost";
    }

    @Override
    protected String getActionBarTitle() {
        return getString(R.string.GhostMode);
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) {
        return new ListAdapter(context);
    }

    private int getGhostModeSelectedCount() {
        int count = 0;
        if (!CoreConfig.sendReadMessagePackets.Bool()) count++;
        if (!CoreConfig.sendReadStoriesPackets.Bool()) count++;
        if (!CoreConfig.sendOnlinePackets.Bool()) count++;
        if (!CoreConfig.sendUploadProgress.Bool()) count++;
        if (CoreConfig.sendOfflinePacketAfterOnline.Bool()) count++;
        return count;
    }

    private int getGhostModeLockedCount() {
        int count = 0;
        if (CoreConfig.sendReadMessagePacketsLocked.Bool()) count++;
        if (CoreConfig.sendReadStoriesPacketsLocked.Bool()) count++;
        if (CoreConfig.sendOnlinePacketsLocked.Bool()) count++;
        if (CoreConfig.sendUploadProgressLocked.Bool()) count++;
        if (CoreConfig.sendOfflinePacketAfterOnlineLocked.Bool()) count++;
        return count;
    }

    private class ListAdapter extends BaseListAdapter {

        public ListAdapter(Context context) {
            super(context);
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int type = holder.getItemViewType();
            if (type == TYPE_CHECKBOX2) {
                return holder.itemView.isEnabled();
            }
            return type == TYPE_CHECK || type == TYPE_CHECK2 || type == TYPE_SETTINGS;
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position, boolean payload) {
            switch (holder.getItemViewType()) {
                case TYPE_SHADOW:
                    holder.itemView.setBackground(Theme.getThemedDrawable(mContext, R.drawable.greydivider, Theme.key_windowBackgroundGrayShadow));
                    break;
                case TYPE_CHECK:
                    TextCheckCell textCheckCell = (TextCheckCell) holder.itemView;
                    textCheckCell.setEnabled(true, null);
                    if (position == markReadAfterSendRow) {
                        textCheckCell.setTextAndCheck(getString(R.string.MarkReadAfterSend), CoreConfig.markReadAfterSend.Bool(), true);
                    } else if (position == sendWithoutSoundRow) {
                        textCheckCell.setTextAndCheck(getString(R.string.SilentMessageByDefault), ExtConfig.INSTANCE.getSilentMessageByDefault().Bool(), true);
                    } else if (position == scheduledSendRow) {
                        textCheckCell.setTextAndCheck(getString(R.string.GhostScheduledSend), ExtConfig.INSTANCE.getGhostScheduledSend().Bool(), true);
                    } else if (position == showGhostInDrawerRow) {
                        textCheckCell.setTextAndCheck(getString(R.string.GhostModeInDrawer), CoreConfig.showGhostInDrawer.Bool(), true);
                    } else if (position == showGhostModeStatusRow) {
                        textCheckCell.setTextAndCheck(getString(R.string.GhostModeStatusIndicator), CoreConfig.showGhostModeStatus.Bool(), false);
                    }
                    break;
                case TYPE_SETTINGS:
                    TextSettingsCell settingsCell = (TextSettingsCell) holder.itemView;
                    if (position == ghostReadMarkRow) {
                        settingsCell.setTextAndValue(getString(R.string.GhostReadMark),
                                getString(CoreConfig.ghostReadShowUnread.Bool() ? R.string.GhostReadMarkUnread : R.string.GhostReadMarkGhost), payload, true);
                    }
                    break;
                case TYPE_HEADER:
                    HeaderCell headerCell = (HeaderCell) holder.itemView;
                    if (position == ghostEssentialsHeaderRow) {
                        headerCell.setText(getString(R.string.GhostEssentialsHeader));
                    }
                    break;
                case TYPE_INFO_PRIVACY:
                    TextInfoPrivacyCell cell = (TextInfoPrivacyCell) holder.itemView;
                    cell.setBackground(Theme.getThemedDrawable(mContext, R.drawable.greydivider, Theme.key_windowBackgroundGrayShadow));
                    if (position == ghostModeNoticeRow) {
                        cell.setText(getString(R.string.GhostModeNotice));
                    } else if (position == markReadAfterSendNoticeRow) {
                        cell.setText(getString(R.string.MarkReadAfterSendNotice));
                    } else if (position == ghostReadMarkNoticeRow) {
                        cell.setText(getString(R.string.GhostReadMarkNotice));
                    } else if (position == sendWithoutSoundNoticeRow) {
                        cell.setText(getString(R.string.SendWithoutSoundRowNotice));
                    } else if (position == scheduledSendNoticeRow) {
                        cell.setText(getString(R.string.GhostScheduledSendNotice));
                    }
                    break;
                case TYPE_CHECK2:
                    TextCheckCell2 checkCell = (TextCheckCell2) holder.itemView;
                    if (position == ghostModeToggleRow) {
                        int selectedCount = getGhostModeSelectedCount();
                        boolean isActive = CoreConfig.isGhostModeActive();
                        checkCell.setTextAndCheck(getString(R.string.GhostMode), isActive, true, true);
                        checkCell.setCollapseArrow(String.format(Locale.US, "%d/5", selectedCount), !ghostModeMenuExpanded, () -> {
                            CoreConfig.toggleGhostMode();
                            String msg = isActive
                                    ? getString(R.string.GhostModeDisabled)
                                    : getString(R.string.GhostModeEnabled);
                            BulletinFactory.of(getLastFragment()).createSuccessBulletin(msg).show();
                            updateGhostViews();
                        });
                    }
                    checkCell.getCheckBox().setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked, Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
                    checkCell.getCheckBox().setDrawIconType(0);
                    break;
                case TYPE_CHECKBOX2:
                    CheckBoxCell checkBoxCell = (CheckBoxCell) holder.itemView;
                    ConfigItem item = null;
                    ConfigItem lockedItem = null;
                    boolean checkValue = false;
                    String title = "";

                    if (position == sendReadMessagePacketsRow) {
                        item = CoreConfig.sendReadMessagePackets;
                        lockedItem = CoreConfig.sendReadMessagePacketsLocked;
                        checkValue = !item.Bool();
                        title = getString(R.string.DontSendReadMessagePackets);
                    } else if (position == sendReadStoriesPacketsRow) {
                        item = CoreConfig.sendReadStoriesPackets;
                        lockedItem = CoreConfig.sendReadStoriesPacketsLocked;
                        checkValue = !item.Bool();
                        title = getString(R.string.DontReadStoriesPackets);
                    } else if (position == sendOnlinePacketsRow) {
                        item = CoreConfig.sendOnlinePackets;
                        lockedItem = CoreConfig.sendOnlinePacketsLocked;
                        checkValue = !item.Bool();
                        title = getString(R.string.DontSendOnlinePackets);
                    } else if (position == sendUploadProgressRow) {
                        item = CoreConfig.sendUploadProgress;
                        lockedItem = CoreConfig.sendUploadProgressLocked;
                        checkValue = !item.Bool();
                        title = getString(R.string.DontSendUploadProgress);
                    } else if (position == sendOfflinePacketAfterOnlineRow) {
                        item = CoreConfig.sendOfflinePacketAfterOnline;
                        lockedItem = CoreConfig.sendOfflinePacketAfterOnlineLocked;
                        checkValue = item.Bool();
                        title = getString(R.string.SendOfflinePacketAfterOnline);
                    }

                    if (item != null && lockedItem != null) {
                        boolean isLocked = lockedItem.Bool();
                        checkBoxCell.setText(title, "", checkValue, true, true);
                        checkBoxCell.setEnabled(!isLocked);
                    }
                    checkBoxCell.setPad(1);
                    break;
            }
        }

        @Override
        public int getItemViewType(int position) {
            if (position == ghostEssentialsHeaderRow) {
                return TYPE_HEADER;
            } else if (position == ghostModeNoticeRow || position == markReadAfterSendNoticeRow || position == ghostReadMarkNoticeRow || position == sendWithoutSoundNoticeRow || position == scheduledSendNoticeRow) {
                return TYPE_INFO_PRIVACY;
            } else if (position == ghostReadMarkRow) {
                return TYPE_SETTINGS;
            } else if (position == ghostModeToggleRow) {
                return TYPE_CHECK2;
            } else if (sendReadMessagePacketsRow >= 0 && position >= sendReadMessagePacketsRow && position <= sendOfflinePacketAfterOnlineRow) {
                return TYPE_CHECKBOX2;
            }
            return TYPE_CHECK;
        }
    }
}
