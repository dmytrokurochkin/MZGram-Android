package org.mzgram.settings;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.core.app.NotificationManagerCompat;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.PushListenerController;
import org.telegram.messenger.GooglePushListenerServiceProvider;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UnifiedPushService;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.SlideChooseView;
import org.telegram.ui.LaunchActivity;

import java.util.regex.Pattern;

import org.mzgram.MZGramConfig;
import org.mzgram.chats.ChatsConfig;
import org.mzgram.general.GeneralConfig;
import org.mzgram.general.GeneralHelper;
import org.mzgram.core.CoreConfig;
import org.mzgram.core.settings.CoreTranslatorSettingsActivity;
import org.mzgram.core.config.ConfigItem;
import org.mzgram.core.helpers.AppRestartHelper;
import org.mzgram.core.helpers.MessageHelper;
import org.mzgram.core.settings.BaseCoreSettingsActivity;
import org.mzgram.core.ui.cells.HeaderCell;
import org.mzgram.core.utils.AndroidUtil;
import org.mzgram.ext.ExtConfig;
import org.mzgram.notifications.DeviceCheckActivity;
import org.mzgram.notifications.ReliableDelivery;
import org.mzgram.notifications.PushDiagnostics;
import org.mzgram.notifications.PushTest;

public class MZGramGeneralActivity extends BaseCoreSettingsActivity {

    private static final int TYPE_SLIDE = 100;
    private static final int PUSH_SERVICE_IN_APP = 0;
    private static final int PUSH_SERVICE_UNIFIED = 2;

    private static final Pattern SAVE_PATH_PATTERN = Pattern.compile("^(?!\\.{1,2}$)[A-Za-z0-9._ -]{1,255}$");

    private static final String ZALGO_SAMPLE =
            "Z\u0334\u034d\u030c\u0301a\u0308\u0325\u0347\u0303l\u0302\u031e\u0356\u0300"
                    + "g\u0300\u035d\u0345\u0330o\u0304\u0353\u0359\u0306";

    private int translateButtonRow = -1;
    private int translateChatButtonRow = -1;

    private int translateHeaderRow;
    private int translatorRow;
    private int translateInSheetRow;
    private int translateDividerRow;

    private int generalHeaderRow;
    private int disableNumberRoundingRow;
    private int formatTimeWithSecondsRow;
    private int inAppVibrationRow;
    private int filterZalgoRow;
    private int generalDividerRow;

    private int speedHeaderRow;
    private int downloadSpeedRow;
    private int uploadBoostRow;
    private int speedDividerRow;

    private int networkHeaderRow;
    private int useIPv6Row;
    private int dnsTypeRow;
    private int customDoHRow;
    private int networkDividerRow;

    private int storageHeaderRow;
    private int saveToChatSubfolderRow;
    private int savePathRow;
    private int storageDividerRow;

    private int botPrivacyHeaderRow;
    private int botPrivacyAccountRow;
    private int botPrivacyInfoRow;

    private int profileHeaderRow;
    private int relativeLastSeenRow;
    private int hidePhoneRow;
    private int showIdAndDcRow;
    // MZGram: these were only in the hidden advanced screen, so nobody could change them
    private int nameOrderRow = -1;
    private int mediaPreviewRow = -1;
    private int showFullAboutRow = -1;
    private int preferGroupsTabRow = -1;
    private int profileDividerRow;

    private int archiveHeaderRow;
    private int sortByUnreadRow;
    private int unlimitedPinnedRow;
    private int hideArchiveRow;
    private int archiveOnPullRow;
    private int disableUnarchiveSwipeRow;
    private int archiveDividerRow;

    private int mapsHeaderRow;
    private int mapProviderRow;
    private int mapDriftingFixRow;
    private int mapPreviewRow;
    private int mapsDividerRow;
    private int notificationsHeaderRow;
    private int pushServiceTypeRow;
    private int pushGatewayRow;
    private int residentNotificationRow;
    private int reliableDeliveryRow;
    private int notificationBubblesRow;
    private int pushStatusRow;
    private int batteryOptimizationRow;
    private int deviceCheckRow;
    private int glyphRow;
    private int notificationsDividerRow;

    private int fiveMinutesAgo;

    public MZGramGeneralActivity() {
        super();
    }

    /** The speed slider has no title of its own, so its "i" sits in the header above it. */
    @Override
    protected String mzInfoKey(int position) {
        if (position < 0) return null;
        if (position == speedHeaderRow) return "downloadSpeed";
        if (position == downloadSpeedRow) return null;
        return super.mzInfoKey(position);
    }

    @Override
    public boolean onFragmentCreate() {
        GeneralConfig.init();
        fiveMinutesAgo = getConnectionsManager().getCurrentTime() - 300;
        return super.onFragmentCreate();
    }

    @Override
    protected void updateRows() {
        super.updateRows();

        translateHeaderRow = addRow("translateHeader");
        translatorRow = addRow("translator");
        translateInSheetRow = addRow("translateInSheet");
        translateDividerRow = addRow();

        generalHeaderRow = addRow("generalHeader");
        disableNumberRoundingRow = addRow("disableNumberRounding");
        formatTimeWithSecondsRow = addRow("formatTimeWithSeconds");
        nameOrderRow = addRow("nameOrder", "NameOrder");
        inAppVibrationRow = addRow("inAppVibration");
        filterZalgoRow = addRow("filterZalgo");
        generalDividerRow = addRow();

        speedHeaderRow = addRow("speedHeader");
        downloadSpeedRow = addRow("downloadSpeed");
        uploadBoostRow = addRow("uploadBoost");
        networkHeaderRow = -1;
        useIPv6Row = addRow("IPv6");
        dnsTypeRow = addRow("dnsType", "DnsType");
        customDoHRow = CoreConfig.dnsType.Int() == CoreConfig.DNS_TYPE_CUSTOM_DOH ? addRow("customDoH", "CustomDoH") : -1;
        networkDividerRow = -1;
        speedDividerRow = addRow();

        storageHeaderRow = addRow("storageHeader");
        saveToChatSubfolderRow = addRow("saveToChatSubfolder", "SaveToChatSubfolder");
        savePathRow = addRow("savePath");
        storageDividerRow = addRow();

        botPrivacyHeaderRow = addRow("botPrivacyHeader");
        botPrivacyAccountRow = addRow("botPrivacyAccount", "MZBotPrivacyAccount");
        botPrivacyInfoRow = addRow();

        profileHeaderRow = addRow("profileHeader");
        relativeLastSeenRow = addRow("relativeLastSeen");
        hidePhoneRow = addRow("hidePhone");
        showFullAboutRow = addRow("showFullAbout", "ShowFullAbout");
        preferGroupsTabRow = addRow("preferCommonGroupsTab", "PreferCommonGroupsTab");
        showIdAndDcRow = addRow("showIdAndDc");
        profileDividerRow = addRow();

        archiveHeaderRow = addRow("archiveHeader");
        sortByUnreadRow = addRow("sortByUnread", "SortByUnread");
        mediaPreviewRow = addRow("mediaPreview", "MediaPreview");
        unlimitedPinnedRow = addRow("unlimitedPinnedDialogs", "UnlimitedPinnedDialogs");
        hideArchiveRow = addRow("hideArchive");
        archiveOnPullRow = ExtConfig.INSTANCE.getHideArchive().Bool() ? -1 : addRow("archiveOnPull");
        disableUnarchiveSwipeRow = addRow("disableUnarchiveSwipe");
        archiveDividerRow = addRow();

        mapsHeaderRow = addRow("mapsHeader");
        mapProviderRow = addRow("mapProvider");
        mapDriftingFixRow = CoreConfig.useOSMDroidMap.Bool() ? -1 : addRow("mapDriftingFix");
        mapPreviewRow = addRow("mapPreview");
        mapsDividerRow = addRow();

        notificationsHeaderRow = addRow("notificationsHeader");
        reliableDeliveryRow = addRow("reliableDelivery", "ReliableDelivery");
        pushServiceTypeRow = addRow("pushServiceType", "PushServiceType");
        int pushServiceType = ExtConfig.INSTANCE.getPushServiceType().Int();
        pushGatewayRow = pushServiceType == PUSH_SERVICE_UNIFIED
                ? addRow("pushServiceTypeUnifiedGateway", "PushServiceTypeUnifiedGateway") : -1;
        residentNotificationRow = pushServiceType == PUSH_SERVICE_IN_APP
                ? addRow("pushServiceTypeInAppDialog", "PushServiceTypeInAppDialog") : -1;
        notificationBubblesRow = addRow("disableNotificationBubbles");
        pushStatusRow = addRow("pushStatus");
        batteryOptimizationRow = addRow("batteryOptimization");
        deviceCheckRow = addRow("deviceCheck");
        glyphRow = Build.MANUFACTURER.equalsIgnoreCase("Nothing") ? addRow("glyph") : -1;
        notificationsDividerRow = addRow();
    }

    // ---- MZGram: the screen opens as a list of its sections ----

    @Override
    protected boolean mzUsesSections() {
        return true;
    }

    @Override
    protected BaseCoreSettingsActivity mzCreateSectionPage() {
        return new MZGramGeneralActivity();
    }

    /** One switch and its note: shown on the list itself, a page of its own would hold one row. */
    @Override
    protected boolean mzSectionInline(String section) {
        return "botPrivacyHeader".equals(section);
    }

    @Override
    protected int mzSectionTitleRes(String section) {
        switch (section) {
            case "translateHeader":
                return R.string.MZGeneralTranslateHeader;
            case "generalHeader":
                return R.string.MZGeneralSectionHeader;
            case "speedHeader":
                return R.string.MZGeneralNetworkSpeedHeader;
            case "storageHeader":
                return R.string.MZGeneralStorageHeader;
            case "profileHeader":
                return R.string.MZGeneralProfileHeader;
            case "archiveHeader":
                return R.string.MZGeneralArchiveHeader;
            case "mapsHeader":
                return R.string.MZGeneralMapsHeader;
            case "notificationsHeader":
                return R.string.MZGeneralNotificationsHeader;
            default:
                return 0;
        }
    }

    @Override
    protected int mzSectionIcon(String section) {
        switch (section) {
            case "translateHeader":
                return R.drawable.msg_translate;
            case "speedHeader":
                return R.drawable.msg_speed;
            case "storageHeader":
                return R.drawable.msg_download;
            case "profileHeader":
                return R.drawable.msg_contacts;
            case "archiveHeader":
                return R.drawable.msg_archive;
            case "mapsHeader":
                return R.drawable.msg_location;
            case "notificationsHeader":
                return R.drawable.msg_notifications;
            default:
                return R.drawable.msg_settings_old;
        }
    }

    @Override
    public String mzGuideId() {
        return "general";
    }

    @Override
    protected String getActionBarTitle() {
        return getString(R.string.MZGeneralTitle);
    }

    @Override
    public int getSearchGuid() {
        return 20000;
    }

    @Override
    public int getSearchIcon() {
        return R.drawable.msg_media;
    }

    @Override
    public String getSearchPrefix() {
        return "MZGeneral";
    }

    @Override
    protected String getKey() {
        return "mzgram_general";
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) {
        return new ListAdapter(context);
    }

    private void setBotPrivacyMode(boolean useSelectedAccount, boolean alwaysAsk) {
        GeneralConfig.botPrivacyEnabled.setConfigBool(useSelectedAccount && !alwaysAsk);
        GeneralConfig.botPrivacyAlwaysAsk.setConfigBool(alwaysAsk);
        if (listAdapter != null) {
            listAdapter.notifyItemChanged(botPrivacyAccountRow);
            listAdapter.notifyItemChanged(botPrivacyInfoRow);
        }
    }

    private CharSequence botPrivacyValue() {
        if (GeneralConfig.botPrivacyAlwaysAsk.Bool()) {
            return getString(R.string.MZBotPrivacyAlwaysAsk);
        }
        if (!GeneralConfig.botPrivacyEnabled.Bool()) {
            return getString(R.string.MZBotPrivacyOff);
        }
        return org.mzgram.privacy.BotAccountRouter.accountName(org.mzgram.privacy.BotAccountRouter.configuredAccount());
    }

    private void showBotPrivacyDialog() {
        if (getParentActivity() == null) {
            return;
        }
        java.util.ArrayList<Integer> accounts = new java.util.ArrayList<>();
        java.util.ArrayList<Long> identities = new java.util.ArrayList<>();
        java.util.ArrayList<CharSequence> titles = new java.util.ArrayList<>();
        titles.add(getString(R.string.MZBotPrivacyOff));
        titles.add(getString(R.string.MZBotPrivacyAlwaysAsk));
        for (int account : org.mzgram.privacy.BotAccountRouter.accounts()) {
            if (org.mzgram.core.helpers.PasscodeHelper.isAccountHidden(account)) {
                continue;
            }
            accounts.add(account);
            identities.add(org.telegram.messenger.UserConfig.getInstance(account).getClientUserId());
            titles.add(org.mzgram.privacy.BotAccountRouter.accountName(account));
        }
        int[] icons = new int[titles.size()];
        java.util.Arrays.fill(icons, R.drawable.msg_openprofile);
        icons[0] = R.drawable.msg_cancel;
        icons[1] = R.drawable.msg_help;
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle(getString(R.string.MZBotPrivacyAccount));
        builder.setItems(titles.toArray(new CharSequence[0]), icons, (dialog, which) -> {
            if (which == 0) {
                setBotPrivacyMode(false, false);
            } else if (which == 1) {
                setBotPrivacyMode(false, true);
            } else {
                int index = which - 2;
                int account = accounts.get(index);
                if (org.telegram.messenger.UserConfig.isValidAccount(account)
                        && !org.mzgram.core.helpers.PasscodeHelper.isAccountHidden(account)
                        && org.telegram.messenger.UserConfig.getInstance(account).getClientUserId() == identities.get(index)) {
                    GeneralConfig.botPrivacyUserId.setConfigLong(identities.get(index));
                    setBotPrivacyMode(true, false);
                }
            }
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        AlertDialog dialog = builder.create();
        showDialog(dialog);
        int selected = 0;
        if (GeneralConfig.botPrivacyAlwaysAsk.Bool()) {
            selected = 1;
        } else if (GeneralConfig.botPrivacyEnabled.Bool()) {
            int configured = accounts.indexOf(org.mzgram.privacy.BotAccountRouter.configuredAccount());
            selected = configured >= 0 ? configured + 2 : -1;
        }
        if (selected >= 0) {
            int accent = getThemedColor(Theme.key_windowBackgroundWhiteBlueText);
            dialog.setItemColor(selected, accent, accent);
        }
    }

    private void rebuildAll() {
        if (getParentLayout() != null) {
            getParentLayout().rebuildAllFragmentViews(false, false);
        }
    }

    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (position == botPrivacyAccountRow) {
            showBotPrivacyDialog();
            return;
        }
        if (position == translatorRow) {
            presentFragment(new CoreTranslatorSettingsActivity());
            return;
        }

        if (position == glyphRow) {
            presentFragment(new MZGramGlyphActivity());
            return;
        }

        if (position == pushStatusRow) {
            showPushStatus();
            return;
        }

        if (position == deviceCheckRow) {
            presentFragment(new DeviceCheckActivity());
            return;
        }

        if (position == mapProviderRow) {
            showMapProviderSelector();
            return;
        }

        if (position == mapDriftingFixRow) {
            boolean value = !CoreConfig.mapDriftingFixForGoogleMaps.Bool();
            CoreConfig.mapDriftingFixForGoogleMaps.setConfigBool(value);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
            return;
        }

        if (position == mapPreviewRow) {
            showMapPreviewSelector();
            return;
        }

        if (position == batteryOptimizationRow) {
            openBatteryOptimizationSettings();
            return;
        }

        if (position == savePathRow) {
            showCustomSavePathDialog();
            return;
        }

        if (position == showIdAndDcRow) {
            showIdAndDcSelector();
            return;
        }

        if (position == dnsTypeRow) {
            showDnsTypeSelector();
            return;
        }

        if (position == nameOrderRow) {
            showNameOrderSelector();
            return;
        }

        if (position == customDoHRow) {
            showCustomDoHDialog();
            return;
        }

        if (position == reliableDeliveryRow) {
            final boolean on = !ReliableDelivery.isOn();
            ReliableDelivery.set(on);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(on);
            }
            return;
        }

        if (position == pushServiceTypeRow) {
            showPushServiceTypeSelector();
            return;
        }

        if (position == pushGatewayRow) {
            showPushGatewayDialog();
            return;
        }

        ConfigItem item = null;
        boolean inverted = false;

        if (position == disableNumberRoundingRow) {
            item = CoreConfig.disableNumberRounding;
        } else if (position == formatTimeWithSecondsRow) {
            item = CoreConfig.showSeconds;
        } else if (position == relativeLastSeenRow) {
            item = MZGramConfig.relativeLastSeen;
        } else if (position == inAppVibrationRow) {
            item = CoreConfig.disableVibration;
            inverted = true;
        } else if (position == filterZalgoRow) {
            item = ExtConfig.INSTANCE.getZalgoFilter();
        } else if (position == uploadBoostRow) {
            item = CoreConfig.uploadBoost;
        } else if (position == hidePhoneRow) {
            item = CoreConfig.hidePhone;
        } else if (position == hideArchiveRow) {
            item = ExtConfig.INSTANCE.getHideArchive();
        } else if (position == archiveOnPullRow) {
            item = CoreConfig.openArchiveOnPull;
        } else if (position == disableUnarchiveSwipeRow) {
            item = ExtConfig.INSTANCE.getDoNotUnarchiveBySwipe();
        } else if (position == useIPv6Row) {
            item = CoreConfig.useIPv6;
        } else if (position == saveToChatSubfolderRow) {
            item = ExtConfig.INSTANCE.getSaveToChatSubfolder();
        } else if (position == sortByUnreadRow) {
            item = ExtConfig.INSTANCE.getSortByUnread();
        } else if (position == mediaPreviewRow) {
            item = CoreConfig.mediaPreview;
        } else if (position == showFullAboutRow) {
            item = ExtConfig.INSTANCE.getShowFullAbout();
        } else if (position == preferGroupsTabRow) {
            item = ExtConfig.INSTANCE.getPreferCommonGroupsTab();
        } else if (position == residentNotificationRow) {
            item = ExtConfig.INSTANCE.getPushServiceTypeInAppDialog();
        } else if (position == notificationBubblesRow) {
            item = CoreConfig.disableNotificationBubbles;
        } else if (position == translateInSheetRow) {
            item = ChatsConfig.translateInSheet;
        } else if (position == unlimitedPinnedRow) {
            item = CoreConfig.unlimitedPinnedDialogs;
        }

        if (item == null) {
            return;
        }

        boolean raw = item.toggleConfigBool();
        boolean shown = inverted != raw;
        if (view instanceof TextCheckCell) {
            ((TextCheckCell) view).setChecked(shown);
        }

        if (position == translateButtonRow || position == translateChatButtonRow) {
            getNotificationCenter().postNotificationName(NotificationCenter.updateSearchSettings);
            rebuildAll();
        }
        if (position == formatTimeWithSecondsRow) {
            LocaleController.getInstance().recreateFormatters();
            rebuildAll();
        }
        if (position == filterZalgoRow) {
            listAdapter.notifyItemChanged(generalDividerRow);
            rebuildAll();
        }
        if (position == relativeLastSeenRow && view instanceof TextCheckCell) {
            ((TextCheckCell) view).setValueText(
                    LocaleController.formatDateOnline(fiveMinutesAgo, new boolean[1], new boolean[1]));
        }
        if (position == hidePhoneRow) {
            getNotificationCenter().postNotificationName(NotificationCenter.mainUserInfoChanged);
            rebuildAll();
        }
        if (position == mediaPreviewRow) {
            getNotificationCenter().postNotificationName(NotificationCenter.dialogsNeedReload, true);
        }
        if (position == sortByUnreadRow) {
            getMessagesController().sortDialogs(null);
            getNotificationCenter().postNotificationName(NotificationCenter.dialogsNeedReload, true);
        }
        if (position == residentNotificationRow) {
            showRestartHint();
        }
        if (position == hideArchiveRow) {
            getMessagesController().checkArchiveFolder();
            getNotificationCenter().postNotificationName(NotificationCenter.dialogsNeedReload, true);
            final int wasPullRow = archiveOnPullRow;
            updateRows();
            if (listAdapter != null) {
                if (archiveOnPullRow == -1) {
                    listAdapter.notifyItemRemoved(wasPullRow);
                } else {
                    listAdapter.notifyItemInserted(archiveOnPullRow);
                }
            }
        }
    }

    private CharSequence[] idOptions() {
        return new CharSequence[]{getString(R.string.Hide), "Telegram API", "Bot API"};
    }

    private CharSequence[] mapProviderOptions() {
        return new CharSequence[]{"Google Maps", "OpenStreetMap"};
    }

    private CharSequence[] mapPreviewOptions() {
        return new CharSequence[]{
                getString(R.string.MapPreviewProviderTelegram),
                getString(R.string.MapPreviewProviderNobody)};
    }

    /** Stored values are 0 Telegram and 2 none (1 was a removed provider), the list shows only the first and the last. */
    private static int mapPreviewIndex() {
        return CoreConfig.mapPreviewProvider.Int() == 2 ? 1 : 0;
    }

    private void showMapProviderSelector() {
        if (getParentActivity() == null) {
            return;
        }
        showDialog(org.mzgram.settings.utils.MZChoice.create(getParentActivity(), getString(R.string.MZGeneralMapProvider), mapProviderOptions(),
                CoreConfig.useOSMDroidMap.Bool() ? 1 : 0, (dialog, which) -> {
            CoreConfig.useOSMDroidMap.setConfigBool(which == 1);
            ApplicationLoader.resetMapsProvider();
            updateRows();
            if (listAdapter != null) {
                listAdapter.notifyDataSetChanged();
            }
        }));
    }

    private void showMapPreviewSelector() {
        if (getParentActivity() == null) {
            return;
        }
        showDialog(org.mzgram.settings.utils.MZChoice.create(getParentActivity(), getString(R.string.MZGeneralMapPreview), mapPreviewOptions(),
                mapPreviewIndex(), (dialog, which) -> {
            CoreConfig.mapPreviewProvider.setConfigInt(which == 1 ? 2 : 0);
            if (listAdapter != null) {
                listAdapter.notifyItemChanged(mapPreviewRow);
            }
        }));
    }

    private void showIdAndDcSelector() {
        if (getParentActivity() == null) {
            return;
        }
        showDialog(org.mzgram.settings.utils.MZChoice.create(getParentActivity(), getString(R.string.MZGeneralShowIdAndDc), idOptions(),
                ExtConfig.INSTANCE.getIdDcType().Int(), (dialog, which) -> {
            ExtConfig.INSTANCE.getIdDcType().setConfigInt(which);
            if (listAdapter != null) {
                listAdapter.notifyItemChanged(showIdAndDcRow);
            }
            getNotificationCenter().postNotificationName(NotificationCenter.mainUserInfoChanged);
            rebuildAll();
        }));
    }

    private void showCustomSavePathDialog() {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }

        EditTextBoldCursor editText = new EditTextBoldCursor(context);
        editText.lineYFix = true;
        editText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        editText.setText(CoreConfig.customSavePath.String());
        editText.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        editText.setHintColor(getThemedColor(Theme.key_groupcreate_hintText));
        editText.setHintText(getString(R.string.MZGeneralSavePathHint));
        editText.setFocusable(true);
        editText.setSingleLine(true);
        editText.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        editText.setBackground(null);
        editText.setLineColors(getThemedColor(Theme.key_windowBackgroundWhiteInputField),
                getThemedColor(Theme.key_windowBackgroundWhiteInputFieldActivated),
                getThemedColor(Theme.key_text_RedRegular));
        editText.setCursorColor(getThemedColor(Theme.key_windowBackgroundWhiteInputFieldActivated));
        editText.setPadding(0, dp(6), 0, dp(6));

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.addView(editText, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT,
                LayoutHelper.WRAP_CONTENT, 24f, 0f, 24f, 10f));

        AlertDialog.Builder builder = new AlertDialog.Builder(context, resourcesProvider);
        builder.setTitle(getString(R.string.MZGeneralSavePath));
        builder.makeCustomMaxHeight();
        builder.setView(container);
        builder.setWidth(dp(292));
        builder.setPositiveButton(getString(R.string.Done), (dialog, which) -> {
            String value = editText.getText() == null ? "" : editText.getText().toString().trim();
            if (!TextUtils.isEmpty(value) && !SAVE_PATH_PATTERN.matcher(value).matches()) {
                AndroidUtilities.shakeView(editText);
                return;
            }
            CoreConfig.customSavePath.setConfigString(value);
            if (listAdapter != null) {
                listAdapter.notifyItemChanged(savePathRow);
                listAdapter.notifyItemChanged(storageDividerRow);
            }
            dialog.dismiss();
        });
        builder.setNegativeButton(getString(R.string.Cancel), (dialog, which) -> dialog.dismiss());

        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> {
            editText.requestFocus();
            editText.setSelection(editText.length());
            AndroidUtilities.showKeyboard(editText);
        });
        dialog.setDismissDialogByButtons(false);
        showDialog(dialog, d -> AndroidUtilities.hideKeyboard(editText));
    }

    private void showRestartHint() {
        if (getParentActivity() == null) {
            return;
        }
        BulletinFactory.of(this)
                .createSimpleBulletin(R.raw.info, getString(R.string.MZAppearanceNeedRestart),
                        getString(R.string.MZAppearanceRestartNow),
                        () -> {
                            Activity activity = getParentActivity();
                            if (activity != null) {
                                AppRestartHelper.triggerRebirth(activity,
                                        new Intent(activity, LaunchActivity.class));
                            }
                        })
                .show();
    }

    private CharSequence[] dnsTypeOptions() {
        return new CharSequence[]{
                getString(R.string.MapPreviewProviderTelegram),
                getString(R.string.MZGeneralDnsOverHttps),
                getString(R.string.DnsTypeSystem),
                getString(R.string.CustomDoH)};
    }

    private CharSequence[] nameOrderOptions() {
        return new CharSequence[]{getString(R.string.LastFirst), getString(R.string.FirstLast)};
    }

    private void showNameOrderSelector() {
        if (getParentActivity() == null) {
            return;
        }
        showDialog(org.mzgram.settings.utils.MZChoice.create(getParentActivity(), getString(R.string.NameOrder), nameOrderOptions(),
                CoreConfig.nameOrder.Int(), (dialog, which) -> {
            if (CoreConfig.nameOrder.Int() == which) {
                return;
            }
            CoreConfig.nameOrder.setConfigInt(which);
            if (listAdapter != null) {
                listAdapter.notifyItemChanged(nameOrderRow);
            }
            getNotificationCenter().postNotificationName(NotificationCenter.dialogsNeedReload, true);
            showRestartHint();
        }));
    }

    private void showDnsTypeSelector() {
        if (getParentActivity() == null) {
            return;
        }
        showDialog(org.mzgram.settings.utils.MZChoice.create(getParentActivity(), getString(R.string.DnsType), dnsTypeOptions(),
                CoreConfig.dnsType.Int(), (dialog, which) -> {
            if (CoreConfig.dnsType.Int() == which) {
                return;
            }
            CoreConfig.dnsType.setConfigInt(which);
            updateRows();
            if (listAdapter != null) {
                listAdapter.notifyDataSetChanged();
            }
            showRestartHint();
        }));
    }

    private void showCustomDoHDialog() {
        GeneralHelper.showTextInputDialog(this, getString(R.string.CustomDoH),
                "https://1.0.0.1/dns-query, https://...", CoreConfig.customDoH.String(), value -> {
                    CoreConfig.customDoH.setConfigString(value.trim());
                    if (listAdapter != null) {
                        listAdapter.notifyItemChanged(customDoHRow);
                    }
                });
    }

    private CharSequence[] pushServiceTypeOptions() {
        return new CharSequence[]{
                getString(R.string.PushServiceTypeInApp),
                getString(R.string.PushServiceTypeFCM),
                getString(R.string.PushServiceTypeUnified),
                getString(R.string.PushServiceTypeMicroG)};
    }

    private void showPushServiceTypeSelector() {
        if (getParentActivity() == null) {
            return;
        }
        showDialog(org.mzgram.settings.utils.MZChoice.create(getParentActivity(), getString(R.string.PushServiceType), pushServiceTypeOptions(),
                ExtConfig.INSTANCE.getPushServiceType().Int(), (dialog, which) -> {
            if (ExtConfig.INSTANCE.getPushServiceType().Int() == which) {
                return;
            }
            ExtConfig.INSTANCE.getPushServiceType().setConfigInt(which);
            PushListenerController.reconcilePushRegistration();
            if (which == PUSH_SERVICE_IN_APP) {
                AndroidUtil.setPushService(false);
            } else {
                ExtConfig.INSTANCE.getPushServiceTypeInAppDialog().setConfigBool(false);
            }
            updateRows();
            if (listAdapter != null) {
                listAdapter.notifyDataSetChanged();
            }
            showRestartHint();
        }));
    }

    private void showPushGatewayDialog() {
        ConfigItem gateway = ExtConfig.INSTANCE.getPushServiceTypeUnifiedGateway();
        GeneralHelper.showTextInputDialog(this, getString(R.string.PushServiceTypeUnifiedGateway),
                UnifiedPushService.UP_GATEWAY_DEFAULT, gateway.String(), value -> {
                    String trimmed = value.trim();
                    gateway.setConfigString(trimmed.isEmpty() ? (String) gateway.defaultValue : trimmed);
                    if (listAdapter != null) {
                        listAdapter.notifyItemChanged(pushGatewayRow);
                    }
                    showRestartHint();
                });
    }

    private void showUnifiedPushStatistics() {
        if (getParentActivity() == null) {
            return;
        }
        long received = UnifiedPushService.getNumOfReceivedNotifications();
        String text = received == 0
                ? getString(R.string.UnifiedPushNeverReceivedNotifications)
                : LocaleController.formatString(R.string.UnifiedPushLastReceivedNotification,
                        (SystemClock.elapsedRealtime() - UnifiedPushService.getLastReceivedNotification()) / 1000,
                        received);
        text += "\n\n" + LocaleController.formatString(R.string.UnifiedPushCurrentEndpoint, SharedConfig.pushString);
        showDialog(new AlertDialog.Builder(getParentActivity())
                .setTitle(getString(R.string.PushServiceTypeUnified))
                .setMessage(text)
                .setPositiveButton(getString(R.string.OK), null)
                .create());
    }

    @Override
    protected boolean onItemLongClick(View view, int position, float x, float y) {
        if (position == pushGatewayRow) {
            showUnifiedPushStatistics();
            return true;
        }
        return super.onItemLongClick(view, position, x, y);
    }

    private String getSavePathInfo() {
        String path = CoreConfig.customSavePath.String();
        return TextUtils.isEmpty(path)
                ? getString(R.string.MZGeneralSavePathInfo)
                : LocaleController.formatString(R.string.MZGeneralSavePathInfoFolder, path);
    }

    private boolean osNotificationsEnabled() {
        try {
            return NotificationManagerCompat.from(ApplicationLoader.applicationContext).areNotificationsEnabled();
        } catch (Exception e) {
            return true;
        }
    }

    private boolean batteryUnrestricted() {
        try {
            PowerManager pm = (PowerManager) ApplicationLoader.applicationContext.getSystemService(Context.POWER_SERVICE);
            return pm == null || pm.isIgnoringBatteryOptimizations(ApplicationLoader.applicationContext.getPackageName());
        } catch (Exception e) {
            return true;
        }
    }

    private String formatPushStatus() {
        final int type = ExtConfig.INSTANCE.getPushServiceType().Int();
        // MZGram: name the service the same way the chooser above does, in the app's language
        final CharSequence[] services = pushServiceTypeOptions();
        final CharSequence name = services[type < 0 || type >= services.length ? 1 : type];
        if (!osNotificationsEnabled()) {
            return name + " \u00b7 " + getString(R.string.MZGeneralPushStatusBlocked);
        }
        if (TextUtils.isEmpty(SharedConfig.pushString)) {
            return name + " \u00b7 " + getString(R.string.MZGeneralPushStatusNoToken);
        }
        if (!UserConfig.getInstance(UserConfig.selectedAccount).registeredForPush) {
            return name + " \u00b7 " + getString(R.string.MZGeneralPushStatusNotRegistered);
        }
        if (SharedConfig.pushLastReceivedTime <= 0) {
            return name + " \u00b7 " + getString(R.string.MZGeneralPushStatusNothing);
        }
        return name + " \u00b7 " + LocaleController.formatDateTime(
                SharedConfig.pushLastReceivedTime / 1000L, true);
    }

    // Push status: the report, Copy, and Test push while UnifiedPush has an endpoint.
    private void showPushStatus() {
        if (getParentActivity() == null) {
            return;
        }
        final String report = PushDiagnostics.report();
        final AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), resourcesProvider);
        builder.setTitle(getString(R.string.MZGeneralPushStatus));
        builder.setMessage(report);
        builder.setPositiveButton(getString(R.string.Copy), (dialog, which) -> {
            AndroidUtilities.addToClipboard(report);
            BulletinFactory.of(this).createCopyBulletin(getString(R.string.TextCopied)).show();
        });
        if (PushTest.available()) {
            builder.setNeutralButton(getString(R.string.PushTest), (dialog, which) -> runPushTest());
        }
        builder.setNegativeButton(getString(R.string.Close), null);
        showDialog(builder.create());
    }

    private void runPushTest() {
        BulletinFactory.of(this).createSimpleBulletin(R.raw.info, getString(R.string.PushTestSending)).show();
        PushTest.send((outcome, detail) -> {
            if (getParentActivity() == null) {
                return;
            }
            final String text;
            switch (outcome) {
                case ARRIVED:
                    text = LocaleController.formatString(R.string.PushTestArrived, detail);
                    break;
                case LOST:
                    text = LocaleController.formatString(R.string.PushTestLost, detail, PushTest.WAIT_SECONDS);
                    break;
                case REFUSED:
                    text = "403".equals(detail) ? getString(R.string.PushTestForbidden)
                            : LocaleController.formatString(R.string.PushTestRefused, detail);
                    break;
                case NO_ENDPOINT:
                    text = getString(R.string.PushTestNoEndpoint);
                    break;
                default:
                    text = LocaleController.formatString(R.string.PushTestFailed, detail);
                    break;
            }
            final AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), resourcesProvider);
            builder.setTitle(getString(R.string.PushTest));
            builder.setMessage(text);
            builder.setPositiveButton(getString(R.string.OK), null);
            showDialog(builder.create());
            if (listAdapter != null) {
                listAdapter.notifyItemChanged(pushStatusRow);
            }
        });
    }

    private void openBatteryOptimizationSettings() {
        if (getParentActivity() == null) {
            return;
        }
        final String pkg = ApplicationLoader.applicationContext.getPackageName();
        if (!batteryUnrestricted()) {
            try {
                getParentActivity().startActivity(new Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + pkg)));
                return;
            } catch (Exception ignored) {
            }
        }
        try {
            getParentActivity().startActivity(
                    new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (Exception e) {
            BulletinFactory.of(this).createErrorBulletin(
                    getString(R.string.MZGeneralBatteryOptimizationUnavailable)).show();
        }
    }

    private class ListAdapter extends BaseListAdapter {

        public ListAdapter(Context context) {
            super(context);
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            if (viewType == TYPE_SLIDE) {
                SlideChooseView slide = new SlideChooseView(mContext, resourcesProvider);
                slide.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
                slide.setLayoutParams(new RecyclerView.LayoutParams(
                        RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
                return new org.telegram.ui.Components.RecyclerListView.Holder(slide);
            }
            return super.onCreateViewHolder(parent, viewType);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position, boolean partial) {
            switch (holder.getItemViewType()) {
                case TYPE_HEADER: {
                    HeaderCell cell = (HeaderCell) holder.itemView;
                    if (position == botPrivacyHeaderRow) {
                        cell.setText(getString(R.string.FilterBots));
                    } else if (position == translateHeaderRow) {
                        cell.setText(getString(R.string.MZGeneralTranslateHeader));
                    } else if (position == mapsHeaderRow) {
                        cell.setText(getString(R.string.MZGeneralMapsHeader));
                    } else if (position == notificationsHeaderRow) {
                        cell.setText(getString(R.string.MZGeneralNotificationsHeader));
                    } else if (position == generalHeaderRow) {
                        cell.setText(getString(R.string.MZGeneralSectionHeader));
                    } else if (position == speedHeaderRow) {
                        cell.setText(getString(R.string.MZGeneralNetworkSpeedHeader));
                    } else if (position == storageHeaderRow) {
                        cell.setText(getString(R.string.MZGeneralStorageHeader));
                    } else if (position == profileHeaderRow) {
                        cell.setText(getString(R.string.MZGeneralProfileHeader));
                    } else if (position == archiveHeaderRow) {
                        cell.setText(getString(R.string.MZGeneralArchiveHeader));
                    } else if (position == networkHeaderRow) {
                        cell.setText(getString(R.string.MZGeneralNetworkHeader));
                    }
                    break;
                }
                case TYPE_SLIDE: {
                    SlideChooseView slide = (SlideChooseView) holder.itemView;
                    slide.setCallback(index -> GeneralConfig.downloadSpeedBoost.setConfigInt(index));
                    slide.setOptions(GeneralConfig.downloadSpeedBoost.Int(),
                            getString(R.string.MZGeneralSpeedOff),
                            getString(R.string.MZGeneralSpeedFast),
                            getString(R.string.MZGeneralSpeedUltra));
                    break;
                }
                case TYPE_CHECK: {
                    TextCheckCell cell = (TextCheckCell) holder.itemView;
                    if (position == mapDriftingFixRow) {
                        cell.setTextAndCheck(getString(R.string.MZGeneralMapDriftingFix),
                                CoreConfig.mapDriftingFixForGoogleMaps.Bool(), true);
                    } else if (position == disableNumberRoundingRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.MZGeneralDisableNumberRounding),
                                getString(R.string.MZGeneralDisableNumberRoundingValue),
                                CoreConfig.disableNumberRounding.Bool(), true, true);
                    } else if (position == formatTimeWithSecondsRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.MZGeneralFormatTimeWithSeconds),
                                getString(R.string.MZGeneralFormatTimeWithSecondsValue),
                                CoreConfig.showSeconds.Bool(), true, true);
                    } else if (position == inAppVibrationRow) {
                        cell.setTextAndCheck(getString(R.string.MZGeneralInAppVibration),
                                !CoreConfig.disableVibration.Bool(), true);
                    } else if (position == filterZalgoRow) {
                        cell.setTextAndCheck(getString(R.string.MZGeneralFilterZalgo),
                                ExtConfig.INSTANCE.getZalgoFilter().Bool(), false);
                    } else if (position == uploadBoostRow) {
                        cell.setTextAndCheck(getString(R.string.MZGeneralUploadBoost),
                                CoreConfig.uploadBoost.Bool(), true);
                    } else if (position == translateInSheetRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.MZChatsTranslateInSheet),
                                getString(R.string.MZChatsTranslateInSheetInfo), ChatsConfig.translateInSheet.Bool(), true, false);
                    } else if (position == unlimitedPinnedRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.UnlimitedPinnedDialogs),
                                getString(R.string.UnlimitedPinnedDialogsAbout),
                                CoreConfig.unlimitedPinnedDialogs.Bool(), true, true);
                    } else if (position == relativeLastSeenRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.MZGeneralRelativeLastSeen),
                                LocaleController.formatDateOnline(fiveMinutesAgo, new boolean[1], new boolean[1]),
                                MZGramConfig.relativeLastSeen.Bool(), false, true);
                    } else if (position == hidePhoneRow) {
                        cell.setTextAndCheck(getString(R.string.MZGeneralHidePhone),
                                CoreConfig.hidePhone.Bool(), true);
                    } else if (position == showFullAboutRow) {
                        cell.setTextAndCheck(getString(R.string.ShowFullAbout),
                                ExtConfig.INSTANCE.getShowFullAbout().Bool(), true);
                    } else if (position == preferGroupsTabRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.PreferCommonGroupsTab),
                                getString(R.string.PreferCommonGroupsTabNotice),
                                ExtConfig.INSTANCE.getPreferCommonGroupsTab().Bool(), true, true);
                    } else if (position == hideArchiveRow) {
                        cell.setTextAndCheck(getString(R.string.MZGeneralHideArchive),
                                ExtConfig.INSTANCE.getHideArchive().Bool(), true);
                    } else if (position == archiveOnPullRow) {
                        cell.setTextAndCheck(getString(R.string.MZGeneralArchiveOnPull),
                                CoreConfig.openArchiveOnPull.Bool(), true);
                    } else if (position == disableUnarchiveSwipeRow) {
                        cell.setTextAndCheck(getString(R.string.MZGeneralDisableUnarchiveSwipe),
                                ExtConfig.INSTANCE.getDoNotUnarchiveBySwipe().Bool(), false);
                    } else if (position == useIPv6Row) {
                        cell.setTextAndValueAndCheck(getString(R.string.IPv6), getString(R.string.MZGeneralIPv6Info),
                                CoreConfig.useIPv6.Bool(), true, true);
                    } else if (position == saveToChatSubfolderRow) {
                        cell.setTextAndCheck(getString(R.string.SaveToChatSubfolder),
                                ExtConfig.INSTANCE.getSaveToChatSubfolder().Bool(), true);
                    } else if (position == sortByUnreadRow) {
                        cell.setTextAndCheck(getString(R.string.SortByUnread),
                                ExtConfig.INSTANCE.getSortByUnread().Bool(), true);
                    } else if (position == mediaPreviewRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.MediaPreview),
                                getString(R.string.MZGeneralMediaPreviewInfo), CoreConfig.mediaPreview.Bool(), true, true);
                    } else if (position == reliableDeliveryRow) {
                        cell.setTextAndCheck(getString(R.string.MZReliable), ReliableDelivery.isOn(), true);
                    } else if (position == residentNotificationRow) {
                        cell.setTextAndCheck(getString(R.string.PushServiceTypeInAppDialog),
                                ExtConfig.INSTANCE.getPushServiceTypeInAppDialog().Bool(), true);
                    } else if (position == notificationBubblesRow) {
                        cell.setTextAndCheck(getString(R.string.disableNotificationBubbles),
                                CoreConfig.disableNotificationBubbles.Bool(), true);
                    }
                    break;
                }
                case TYPE_SETTINGS: {
                    TextSettingsCell cell = (TextSettingsCell) holder.itemView;
                    if (position == translatorRow) {
                        cell.setText(getString(R.string.TranslatorSettings), true);
                    } else if (position == glyphRow) {
                        cell.setText(getString(R.string.MZGlyphTitle), false);
                    } else if (position == pushStatusRow) {
                        cell.setTextAndValue(getString(R.string.MZGeneralPushStatus),
                                formatPushStatus(), true);
                    } else if (position == batteryOptimizationRow) {
                        cell.setTextAndValue(getString(R.string.MZGeneralBatteryOptimization),
                                getString(batteryUnrestricted()
                                        ? R.string.MZGeneralBatteryOptimizationOff
                                        : R.string.MZGeneralBatteryOptimizationOn), true);
                    } else if (position == deviceCheckRow) {
                        cell.setText(getString(R.string.DeviceCheck), glyphRow != -1);
                    } else if (position == savePathRow) {
                        String path = CoreConfig.customSavePath.String();
                        cell.setTextAndValue(getString(R.string.MZGeneralSavePath),
                                TextUtils.isEmpty(path)
                                        ? getString(R.string.MZGeneralSavePathDefault)
                                        : path,
                                false);
                    } else if (position == mapProviderRow) {
                        cell.setTextAndValue(getString(R.string.MZGeneralMapProvider),
                                mapProviderOptions()[CoreConfig.useOSMDroidMap.Bool() ? 1 : 0], true);
                    } else if (position == mapPreviewRow) {
                        cell.setTextAndValue(getString(R.string.MZGeneralMapPreview),
                                mapPreviewOptions()[mapPreviewIndex()], false);
                    } else if (position == showIdAndDcRow) {
                        int type = ExtConfig.INSTANCE.getIdDcType().Int();
                        CharSequence[] options = idOptions();
                        cell.setTextAndValue(getString(R.string.MZGeneralShowIdAndDc),
                                options[type < 0 || type >= options.length ? 0 : type], false);
                    } else if (position == botPrivacyAccountRow) {
                        cell.setTextAndValue(getString(R.string.MZBotPrivacyAccount), botPrivacyValue(), false);
                    } else if (position == nameOrderRow) {
                        CharSequence[] options = nameOrderOptions();
                        int order = CoreConfig.nameOrder.Int();
                        cell.setTextAndValue(getString(R.string.NameOrder),
                                options[order < 0 || order >= options.length ? 1 : order], true);
                    } else if (position == dnsTypeRow) {
                        CharSequence[] options = dnsTypeOptions();
                        int type = CoreConfig.dnsType.Int();
                        cell.setTextAndValue(getString(R.string.DnsType),
                                options[type < 0 || type >= options.length ? 0 : type], customDoHRow != -1);
                    } else if (position == customDoHRow) {
                        cell.setTextAndValue(getString(R.string.CustomDoH), CoreConfig.customDoH.String(), false);
                    } else if (position == pushServiceTypeRow) {
                        CharSequence[] options = pushServiceTypeOptions();
                        int type = ExtConfig.INSTANCE.getPushServiceType().Int();
                        cell.setTextAndValue(getString(R.string.PushServiceType),
                                options[type < 0 || type >= options.length ? 0 : type], true);
                    } else if (position == pushGatewayRow) {
                        String gateway = ExtConfig.INSTANCE.getPushServiceTypeUnifiedGateway().String();
                        cell.setTextAndValue(getString(R.string.PushServiceTypeUnifiedGateway),
                                TextUtils.isEmpty(gateway) ? UnifiedPushService.UP_GATEWAY_DEFAULT : gateway, true);
                    }
                    break;
                }
                case TYPE_INFO_PRIVACY: {
                    TextInfoPrivacyCell cell = (TextInfoPrivacyCell) holder.itemView;
                    boolean bottom = position == notificationsDividerRow;
                    if (position == mapsDividerRow) {
                        cell.setText(getString(R.string.MZGeneralUseOsmMapInfo));
                    } else if (position == notificationsDividerRow) {
                        cell.setText(getString(R.string.MZGeneralNotificationsInfo));
                    } else if (position == generalDividerRow) {
                        cell.setText(LocaleController.formatString(R.string.MZGeneralFilterZalgoInfo,
                                MessageHelper.zalgoFilter(ZALGO_SAMPLE)));
                    } else if (position == speedDividerRow) {
                        cell.setText(getString(R.string.MZGeneralSpeedBoostInfo));
                    } else if (position == storageDividerRow) {
                        cell.setText(getSavePathInfo());
                    } else if (position == botPrivacyInfoRow) {
                        cell.setText(getString(GeneralConfig.botPrivacyAlwaysAsk.Bool() ? R.string.MZBotPrivacyAskPrivacyInfo : R.string.MZBotPrivacyInfo));
                    } else if (position == profileDividerRow) {
                        cell.setText(getString(R.string.MZGeneralShowIdAndDcInfo));
                    } else if (position == archiveDividerRow) {
                        cell.setText(getString(R.string.MZGeneralDisableUnarchiveSwipeInfo));
                    }
                    cell.setBackground(Theme.getThemedDrawable(mContext,
                            bottom ? R.drawable.greydivider_bottom : R.drawable.greydivider,
                            Theme.key_windowBackgroundGrayShadow));
                    break;
                }
            }
        }

        @Override
        public int getItemViewType(int position) {
            final int mzType = mzSectionItemViewType(position);
            if (mzType != -1) {
                return mzType;
            }
            if (position == botPrivacyHeaderRow || position == mapsHeaderRow || position == notificationsHeaderRow
                    || position == translateHeaderRow
                    || position == generalHeaderRow || position == networkHeaderRow
                    || position == speedHeaderRow
                    || position == storageHeaderRow || position == profileHeaderRow
                    || position == archiveHeaderRow) {
                return TYPE_HEADER;
            } else if (position == botPrivacyInfoRow || position == mapsDividerRow
                    || position == notificationsDividerRow
                    || position == generalDividerRow
                    || position == speedDividerRow
                    || position == storageDividerRow || position == profileDividerRow
                    || position == archiveDividerRow) {
                return TYPE_INFO_PRIVACY;
            } else if (position == networkDividerRow || position == translateDividerRow) {
                return TYPE_SHADOW;
            } else if (position == downloadSpeedRow) {
                return TYPE_SLIDE;
            } else if (position == botPrivacyAccountRow || position == dnsTypeRow || position == customDoHRow
                    || position == nameOrderRow
                    || position == pushServiceTypeRow || position == pushGatewayRow) {
                return TYPE_SETTINGS;
            } else if (position == mapProviderRow || position == mapPreviewRow
                    || position == pushStatusRow || position == batteryOptimizationRow || position == deviceCheckRow
                    || position == savePathRow
                    || position == showIdAndDcRow
                    || position == translatorRow || position == glyphRow) {
                return TYPE_SETTINGS;
            }
            return TYPE_CHECK;
        }
    }
}
