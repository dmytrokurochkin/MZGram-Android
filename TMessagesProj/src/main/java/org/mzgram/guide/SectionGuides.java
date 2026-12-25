package org.mzgram.guide;

import android.view.View;

import org.mzgram.core.settings.BaseCoreSettingsActivity;
import org.mzgram.core.settings.GhostModeActivity;
import org.mzgram.ext.ExtConfig;
import org.mzgram.plugins.ui.PluginsActivity;
import org.mzgram.settings.MZGramAppearanceActivity;
import org.mzgram.settings.MZGramArcMomentsActivity;
import org.mzgram.settings.MZGramChatsActivity;
import org.mzgram.settings.MZGramGeneralActivity;
import org.mzgram.settings.info.SettingInfoRows;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.LaunchActivity;

import java.util.ArrayList;
import java.util.List;

/**
 * Guides to one screen each: what every part of the screen is for. A guide is built from the
 * screen as it is at that moment, so a part that is not shown (an option that is off, an empty
 * list) is left out instead of being pointed at.
 */
public final class SectionGuides {

    public static final String GENERAL = "general";
    public static final String APPEARANCE = "appearance";
    public static final String CHATS = "chats";
    public static final String ARCHIVE = "archive";
    public static final String GHOST = "ghost";
    public static final String PLUGINS = "plugins";

    /** In the order of the Guide screen, which follows the MZGram settings list. */
    public static final String[] IDS = {GENERAL, APPEARANCE, CHATS, ARCHIVE, GHOST, PLUGINS};

    private SectionGuides() {
    }

    public static int titleRes(String id) {
        switch (id) {
            case GENERAL:
                return R.string.MZGramGeneral;
            case APPEARANCE:
                return R.string.MZGramAppearance;
            case CHATS:
                return R.string.MZGramChats;
            case ARCHIVE:
                return R.string.MZGuideSecArchive;
            case GHOST:
                return R.string.GhostMode;
            case PLUGINS:
                return R.string.MZGramPlugins;
        }
        return 0;
    }

    public static int subtitleRes(String id) {
        switch (id) {
            case GENERAL:
                return R.string.MZGuideSecGeneralInfo;
            case APPEARANCE:
                return R.string.MZGuideSecAppearanceInfo;
            case CHATS:
                return R.string.MZGuideSecChatsInfo;
            case ARCHIVE:
                return R.string.MZGuideSecArchiveInfo;
            case GHOST:
                return R.string.MZGuideSecGhostInfo;
            case PLUGINS:
                return R.string.MZGuideSecPluginsInfo;
        }
        return 0;
    }

    /** The same icons as the rows that open these screens. */
    public static int iconRes(String id) {
        switch (id) {
            case GENERAL:
                return R.drawable.msg_settings_old;
            case APPEARANCE:
                return R.drawable.msg_theme;
            case CHATS:
                return R.drawable.msg_discussion;
            case ARCHIVE:
                return R.drawable.msg_archive;
            case GHOST:
                return R.drawable.arc_ghost;
            case PLUGINS:
                return R.drawable.msg_plugins;
        }
        return R.drawable.msg_help;
    }

    static BaseFragment create(String id) {
        if (id == null) {
            return null;
        }
        switch (id) {
            case GENERAL:
                return new MZGramGeneralActivity();
            case APPEARANCE:
                return new MZGramAppearanceActivity();
            case CHATS:
                return new MZGramChatsActivity(MZGramChatsActivity.SCREEN_CHATS);
            case ARCHIVE:
                return new MZGramArcMomentsActivity();
            case GHOST:
                return new GhostModeActivity();
            case PLUGINS:
                return new PluginsActivity();
        }
        return null;
    }

    static List<GuideStep> steps(String id, BaseFragment screen) {
        ArrayList<GuideStep> out = new ArrayList<>();
        if (GHOST.equals(id) && screen instanceof GhostModeActivity) {
            ghost(out, (GhostModeActivity) screen);
        } else if (ARCHIVE.equals(id) && screen instanceof MZGramArcMomentsActivity) {
            archive(out, (MZGramArcMomentsActivity) screen);
        } else if (APPEARANCE.equals(id) && screen instanceof MZGramAppearanceActivity) {
            appearance(out, (MZGramAppearanceActivity) screen);
        } else if (CHATS.equals(id) && screen instanceof MZGramChatsActivity) {
            chats(out, (MZGramChatsActivity) screen);
        } else if (GENERAL.equals(id) && screen instanceof MZGramGeneralActivity) {
            general(out, (MZGramGeneralActivity) screen);
        } else if (PLUGINS.equals(id) && screen instanceof PluginsActivity) {
            plugins(out, (PluginsActivity) screen);
        }
        return out;
    }

    /**
     * The card on the first visit to a screen: what the guide is, Start or Skip, and the "?"
     * of the screen lit up, because that is where the guide comes back from any time.
     */
    static GuideStep intro(String id, BaseFragment screen) {
        // The title of the open screen: one guide may cover a screen with a wider name (Ghost Mode and Archive)
        CharSequence name = screen.getActionBar() == null ? null : screen.getActionBar().getTitle();
        if (name == null || name.length() == 0) {
            name = LocaleController.getString(titleRes(id));
        }
        return new GuideStep(GuideStep.SCREEN_WELCOME,
                LocaleController.formatString(R.string.MZGuideIntroTitle, name),
                LocaleController.getString(R.string.MZGuideIntroText), iconRes(id),
                () -> {
                    if (!onScreen(screen)) {
                        return null;
                    }
                    View button = guideButton(screen);
                    return button != null && button.isShown()
                            ? GuideStep.Target.round(button)
                            : new GuideStep.Target(new View[0], 0, false);
                });
    }

    /** The "?" in the top bar of a screen with a guide. */
    private static View guideButton(BaseFragment screen) {
        if (screen instanceof BaseCoreSettingsActivity) {
            return ((BaseCoreSettingsActivity) screen).mzGuideButton();
        } else if (screen instanceof PluginsActivity) {
            return ((PluginsActivity) screen).mzGuideView("guide");
        }
        return null;
    }

    // ---- the guides ----

    private static void ghost(List<GuideStep> out, GhostModeActivity s) {
        // the five options are folded by default; the guide shows them
        s.mzGuideExpand();
        rows(out, s, R.string.MZGuideGhostSwitchTitle, R.string.MZGuideGhostSwitchText, "ghostMode");
        rows(out, s, R.string.MZGuideGhostWhatTitle, R.string.MZGuideGhostWhatText,
                "ghostReadMessages", "ghostReadStories", "ghostOnline", "ghostTyping", "ghostGoOffline");
        rows(out, s, R.string.MZGuideGhostReplyTitle, R.string.MZGuideGhostReplyText, "markReadAfterSend");
        rows(out, s, R.string.MZGuideGhostMarkTitle, R.string.MZGuideGhostMarkText, "ghostReadMark");
        rows(out, s, R.string.MZGuideGhostSendTitle, R.string.MZGuideGhostSendText,
                "sendWithoutSound", "ghostScheduledSend");
        rows(out, s, R.string.MZGuideGhostHandyTitle, R.string.MZGuideGhostHandyText,
                "ghostShortcuts", "ghostIndicator");
        card(out, R.string.MZGuideGhostExceptTitle, R.string.MZGuideGhostExceptText);
    }

    private static void archive(List<GuideStep> out, MZGramArcMomentsActivity s) {
        ExtConfig ext = ExtConfig.INSTANCE;
        rows(out, s, R.string.MZGuideArcGhostTitle, R.string.MZGuideArcGhostText,
                "arcGhost", ext.getAskBeforeOpeningStory().getKey());
        rows(out, s, R.string.MZGuideArcSaveTitle, R.string.MZGuideArcSaveText,
                "arcSavingHeader", ext.getEnableSaveDeletedMessages().getKey(), ext.getSaveDeletedExceptionsMode().getKey(),
                ext.getEnableSaveEditsHistory().getKey(), ext.getSaveEditedExceptionsMode().getKey());
        rows(out, s, R.string.MZGuideArcMoreTitle, R.string.MZGuideArcMoreText,
                "saveInArchived", ext.getMessageSavingSaveMedia().getKey(), ext.getSaveLocalLastSeen().getKey(),
                ext.getSaveReadDate().getKey());
        rows(out, s, R.string.MZGuideArcKeepTitle, R.string.MZGuideArcKeepText,
                "keepInHeader", "keepPrivateChats", "keepPrivateGroups", "keepPublicGroups",
                "keepPrivateChannels", "keepPublicChannels", "keepBots");
        rows(out, s, R.string.MZGuideArcFilesTitle, R.string.MZGuideArcFilesText,
                "limitsHeader", "limitUsers", "limitBots", "limitGroups", "limitChannels");
        rows(out, s, R.string.MZGuideArcCountTitle, R.string.MZGuideArcCountText,
                "countersHeader", "counters", "countersReset");
        rows(out, s, R.string.MZGuideArcLookTitle, R.string.MZGuideArcLookText,
                "arcDeletedHeader", ext.getReplyToDeletedAsQuote().getKey(), ext.getTranslucentDeletedMessages().getKey(),
                ext.getUseDeletedIcon().getKey(), ext.getCustomDeletedMark().getKey(), ext.getDeletedMarkColor().getKey());
        rows(out, s, R.string.MZGuideArcOtherTitle, R.string.MZGuideArcOtherText,
                "arcOtherHeader", ext.getRegexFiltersEnabled().getKey(), ext.getForwardProtectedAsCopy().getKey(),
                ext.getSaveProtectedContent().getKey());
        rows(out, s, R.string.MZGuideArcBackupTitle, R.string.MZGuideArcBackupText,
                "databaseExport", "databaseImport", "sizeHeader", "sizeBar");
        rows(out, s, R.string.MZGuideArcDangerTitle, R.string.MZGuideArcDangerText,
                "arcDangerHeader", "arcDisableAll", "arcClearDatabase");
        if (ext.getEnableSaveDeletedMessages().Bool() || ext.getEnableSaveEditsHistory().Bool()) {
            card(out, R.string.MZGuideArcChatTitle, R.string.MZGuideArcChatText);
        }
    }

    private static void appearance(List<GuideStep> out, MZGramAppearanceActivity s) {
        rows(out, s, R.string.MZGuideLookAvatarTitle, R.string.MZGuideLookAvatarText, BaseCoreSettingsActivity.MZ_TOP);
        rows(out, s, R.string.MZGuideLookListTitle, R.string.MZGuideLookListText,
                "chatListHeader", "MZHeaderSection", "foldersHeader");
        rows(out, s, R.string.MZGuideLookPartsTitle, R.string.MZGuideLookPartsText,
                "linksHeader", "lookChoice", "appNavigation", "iconPacks", "emojiSets", "pillStack", "playerStyle", "hiding");
        rows(out, s, R.string.MZGuideLookStyleTitle, R.string.MZGuideLookStyleText,
                "appearanceHeader", "iosChatHeader");
        rows(out, s, R.string.MZGuideLookListsTitle, R.string.MZGuideLookListsText,
                "sectionsHeader", "blurHeader");
        infoTip(out);
    }

    private static void chats(List<GuideStep> out, MZGramChatsActivity s) {
        rows(out, s, R.string.MZGuideChatStickersTitle, R.string.MZGuideChatStickersText, "stickersHeader");
        rows(out, s, R.string.MZGuideChatScreensTitle, R.string.MZGuideChatScreensText,
                "linksHeader", "menus", "media", "aiChat", "chatSettings");
        rows(out, s, R.string.MZGuideChatTapTitle, R.string.MZGuideChatTapText, "doubleTapHeader");
        rows(out, s, R.string.MZGuideChatInsideTitle, R.string.MZGuideChatInsideText,
                "chatsHeader", "inputHeader", "searchHeader");
        rows(out, s, R.string.MZGuideChatMessagesTitle, R.string.MZGuideChatMessagesText,
                "messagesHeader", "linkConfirmationsHeader", "channelPostsHeader", "buttonsHeader");
        infoTip(out);
    }

    private static void general(List<GuideStep> out, MZGramGeneralActivity s) {
        rows(out, s, R.string.MZGuideGenTranslateTitle, R.string.MZGuideGenTranslateText, "translateHeader");
        rows(out, s, R.string.MZGuideGenAppTitle, R.string.MZGuideGenAppText, "generalHeader", "speedHeader");
        rows(out, s, R.string.MZGuideGenFilesTitle, R.string.MZGuideGenFilesText,
                "storageHeader", "botPrivacyHeader", "botPrivacyAccount");
        rows(out, s, R.string.MZGuideGenProfileTitle, R.string.MZGuideGenProfileText, "profileHeader", "archiveHeader");
        rows(out, s, R.string.MZGuideGenNotifyTitle, R.string.MZGuideGenNotifyText, "mapsHeader", "notificationsHeader");
        infoTip(out);
    }

    private static void plugins(List<GuideStep> out, PluginsActivity s) {
        boolean enabled = s.mzGuideHas("install");
        out.add(new GuideStep(GuideStep.SCREEN_SECTION, R.string.MZGuidePlugEngineTitle,
                enabled ? R.string.MZGuidePlugEngineText : R.string.MZGuidePlugEngineOffText,
                () -> onScreen(s) ? GuideStep.Target.of(s.mzGuideView("engine")) : null, null));
        if (enabled) {
            out.add(new GuideStep(GuideStep.SCREEN_SECTION, R.string.MZGuidePlugInstallTitle, R.string.MZGuidePlugInstallText,
                    () -> onScreen(s) ? GuideStep.Target.of(s.mzGuideView("install")) : null, null));
        }
        if (s.mzGuideHas("plugin")) {
            out.add(new GuideStep(GuideStep.SCREEN_SECTION, R.string.MZGuidePlugCardTitle, R.string.MZGuidePlugCardText,
                    () -> onScreen(s) ? GuideStep.Target.of(s.mzGuideView("plugin")) : null, null));
            out.add(new GuideStep(GuideStep.SCREEN_SECTION, R.string.MZGuidePlugSearchTitle, R.string.MZGuidePlugSearchText,
                    () -> onScreen(s) ? GuideStep.Target.round(s.mzGuideView("search")) : null, null));
        }
        out.add(new GuideStep(GuideStep.SCREEN_SECTION, R.string.MZGuidePlugEngineSetTitle, R.string.MZGuidePlugEngineSetText,
                () -> onScreen(s) ? GuideStep.Target.round(s.mzGuideView("info")) : null, null));
        out.add(new GuideStep(GuideStep.SCREEN_SECTION, R.string.MZGuidePlugMoreTitle, R.string.MZGuidePlugMoreText,
                () -> onScreen(s) ? GuideStep.Target.round(s.mzGuideView("more")) : null, null));
    }

    // ---- helpers ----

    /** A step that lights up the rows of these keys that are on the screen; none of them, no step. */
    private static void rows(List<GuideStep> out, BaseCoreSettingsActivity s, int titleRes, int textRes, String... keys) {
        ArrayList<String> present = new ArrayList<>();
        for (String key : keys) {
            if (key != null && s.mzHasRow(key)) {
                present.add(key);
            }
        }
        if (present.isEmpty()) {
            return;
        }
        String[] found = present.toArray(new String[0]);
        out.add(new GuideStep(GuideStep.SCREEN_SECTION, titleRes, textRes,
                () -> onScreen(s) ? GuideStep.Target.group(s.mzRevealGroup(found)) : null, null));
    }

    /** A card that points at nothing: something that is not on this screen. */
    private static void card(List<GuideStep> out, int titleRes, int textRes) {
        out.add(new GuideStep(GuideStep.SCREEN_SECTION, titleRes, textRes, null, null));
    }

    /** The last card of a list of sections: the "i" next to a setting explains it. */
    private static void infoTip(List<GuideStep> out) {
        if (SettingInfoRows.enabled()) {
            card(out, R.string.MZGuideInfoTipTitle, R.string.MZGuideInfoTipText);
        }
    }

    private static boolean onScreen(BaseFragment screen) {
        return LaunchActivity.getLastFragment() == screen && screen.getFragmentView() != null;
    }
}
