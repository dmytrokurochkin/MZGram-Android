package org.mzgram.core.helpers;

import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.ui.ProfileActivity.sendLogs;

import android.app.Activity;
import android.net.Uri;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.LiteModeSettingsActivity;
import org.telegram.ui.PrivacySettingsActivity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import org.mzgram.ai.ui.AiSettingsActivity;
import org.mzgram.feed.ui.FeedChannelsActivity;
import org.mzgram.icons.IconPacksActivity;
import org.mzgram.pillstack.pills.weather.WeatherSettingsActivity;
import org.mzgram.settings.InlineResultsActivity;
import org.mzgram.settings.MZGramCloudActivity;
import org.mzgram.settings.MZGramGlyphActivity;
import org.mzgram.pillstack.PillStackSettingsActivity;
import org.mzgram.plugins.ui.PluginsActivity;
import org.mzgram.settings.MZGramAppNavigationActivity;
import org.mzgram.settings.MZGramAppearanceActivity;
import org.mzgram.settings.MZGramArcMomentsActivity;
import org.mzgram.settings.MZGramChatsActivity;
import org.mzgram.settings.MZGramGeneralActivity;
import org.mzgram.settings.MZGramOtherActivity;
import org.mzgram.settings.MZGramSettingsActivity;
import org.mzgram.speech.VoskSettingsActivity;
import org.mzgram.core.settings.BaseCoreSettingsActivity;
import org.mzgram.core.settings.BaseCoreXSettingsActivity;
import org.mzgram.core.settings.GhostModeActivity;
import org.mzgram.core.settings.CoreEmojiSettingsActivity;
import org.mzgram.core.settings.CorePasscodeSettingsActivity;
import org.mzgram.core.settings.CoreTranslatorSettingsActivity;

public class SettingsHelper {

    private static final String HOST_CORE = "coresettings";
    private static final String HOST_MZGRAM = "mzgram";

    private static final Map<String, String> SEARCH_TITLE_ALIASES = new HashMap<>();
    private static final Map<String, String> TRANSLATOR_ROWS = new HashMap<>();
    private static final Map<String, String> MZGRAM_ROWS = new HashMap<>();
    private static final Map<String, String> MOVED_ROWS = new HashMap<>();

    static {
        SEARCH_TITLE_ALIASES.put("MZGeneral:botPrivacyAccount", "MZBotPrivacyAccount");
        SEARCH_TITLE_ALIASES.put("MZArc:arcGhost", "GhostMode");
        SEARCH_TITLE_ALIASES.put("MZArc:arcDisableAll", "MZGeneralArcMomentsDisableAll");
        SEARCH_TITLE_ALIASES.put("MZArc:arcClearDatabase", "ClearMessageDatabase");
        SEARCH_TITLE_ALIASES.put("MZArc:counters", "MZArcCountersHeader");
        SEARCH_TITLE_ALIASES.put("MZArc:sizeBar", "MZArcSizeHeader");
        SEARCH_TITLE_ALIASES.put("MZAppearance:appNavigation", "MZAppearanceNavigation");
        SEARCH_TITLE_ALIASES.put("MZChats:hideStories", "MZAppearanceStories");
        SEARCH_TITLE_ALIASES.put("MZChats:hideActionBarStatus", "MZAppearanceHideActionBarStatus");
        SEARCH_TITLE_ALIASES.put("MZChats:hideFloatingButton", "MZAppearanceHideFloatingButton");
        SEARCH_TITLE_ALIASES.put("MZChats:hideSearchBar", "MZAppearanceHideSearchBar");
        SEARCH_TITLE_ALIASES.put("MZChats:hideAllChats", "HideAllTab");
        SEARCH_TITLE_ALIASES.put("MZChats:hideShareButton", "HideShareButtonInChannel");
        SEARCH_TITLE_ALIASES.put("MZChats:hideAi", "MZAppearanceHideAi");
        SEARCH_TITLE_ALIASES.put("MZChats:hideAiEditor", "MZAppearanceHideAiEditor");
        SEARCH_TITLE_ALIASES.put("MZChats:hideAiSummary", "MZAppearanceHideAiSummary");
        SEARCH_TITLE_ALIASES.put("MZChats:hideAiIv", "MZAppearanceHideAiIv");
        SEARCH_TITLE_ALIASES.put("MZChats:hideSettingsSections", "MZAppearanceHideSettingsSections");
        SEARCH_TITLE_ALIASES.put("MZChats:HideRowWallet", "WalletAttachMoney");
        SEARCH_TITLE_ALIASES.put("MZChats:HideRowPremium", "TelegramPremium");
        SEARCH_TITLE_ALIASES.put("MZChats:HideRowStars", "TelegramStars");
        SEARCH_TITLE_ALIASES.put("MZChats:HideRowEarnings", "GramEarnings");
        SEARCH_TITLE_ALIASES.put("MZChats:HideRowBusiness", "TelegramBusiness");
        SEARCH_TITLE_ALIASES.put("MZChats:HideRowGift", "SendAGift");
        SEARCH_TITLE_ALIASES.put("MZChats:HideRowAsk", "AskAQuestion");
        SEARCH_TITLE_ALIASES.put("MZChats:HideRowFaq", "TelegramFAQ");
        SEARCH_TITLE_ALIASES.put("MZChats:HideRowFeatures", "TelegramFeatures");
        SEARCH_TITLE_ALIASES.put("MZChats:HideRowPolicy", "PrivacyPolicy");
        SEARCH_TITLE_ALIASES.put("MZChats:disableGreeting", "MZChatsDisableGreetingSticker");
        SEARCH_TITLE_ALIASES.put("MZChats:hideKeyboardOnScroll", "HideKeyboardOnChatScroll");
        SEARCH_TITLE_ALIASES.put("MZChats:transcribeProvider", "PremiumPreviewVoiceToText");
        SEARCH_TITLE_ALIASES.put("MZGeneral:translator", "TranslatorSettings");
        SEARCH_TITLE_ALIASES.put("MZGeneral:translateInSheet", "MZChatsTranslateInSheet");
        SEARCH_TITLE_ALIASES.put("MZGeneral:glyph", "MZGlyphTitle");
        SEARCH_TITLE_ALIASES.put("MZGram:channel", "ProfileChannel");
        SEARCH_TITLE_ALIASES.put("MZGeneral:downloadSpeed", "MZGeneralSpeedHeader");
        SEARCH_TITLE_ALIASES.put("MZAppearance:md3Styles", "MZAppearanceMaterialDesign3");
        SEARCH_TITLE_ALIASES.put("MZAppearance:md3Loading", "MZAppearanceNewLoadingStyle");
        SEARCH_TITLE_ALIASES.put("MZAppearance:md3Slider", "MZAppearanceSliderStyle");
        SEARCH_TITLE_ALIASES.put("MZAppearance:md3Switch", "MZAppearanceSwitchStyle");
        SEARCH_TITLE_ALIASES.put("MZAppearance:md3NavBar", "MZAppearanceNewNavigationBarStyle");
        SEARCH_TITLE_ALIASES.put("MZAppearance:md3ListItems", "MZAppearanceM3ListItems");
        SEARCH_TITLE_ALIASES.put("MZAppearance:iosStyles", "MZAppearanceIosDesign");
        SEARCH_TITLE_ALIASES.put("MZAppearance:iosNavBar", "MZAppearanceIosNavigationBarStyle");
        SEARCH_TITLE_ALIASES.put("MZChats:doubleTapReaction", "DoubleTapSetting");
        SEARCH_TITLE_ALIASES.put("MZChats:quickTransition", "MZChatsQuickTransitions");
        SEARCH_TITLE_ALIASES.put("MZChats:inlineMathResult", "MZChatsInlineMath");
        SEARCH_TITLE_ALIASES.put("MZChats:searchHashtagChat", "SearchHashtagDefaultPageChat");
        SEARCH_TITLE_ALIASES.put("MZChats:searchHashtagChannel", "SearchHashtagDefaultPageChannel");
        SEARCH_TITLE_ALIASES.put("MZChats:replaceEdited", "MZChatsReplaceEditedWithIcon");
        SEARCH_TITLE_ALIASES.put("MZChats:videoMessagesCamera", "CameraInVideoMessages");
        SEARCH_TITLE_ALIASES.put("MZChats:voskModels", "VoskModelsShort");
        SEARCH_TITLE_ALIASES.put("MZGeneral:cloud", "MZCloudTitle");
        SEARCH_TITLE_ALIASES.put("MZGeneral:feedChannels", "FeedSettings");
        SEARCH_TITLE_ALIASES.put("MZGram:privacy", "MZGramPrivacy");
        SEARCH_TITLE_ALIASES.put("MZGlyph:enable", "MZGlyphEnable");
        SEARCH_TITLE_ALIASES.put("MZGlyph:MZGlyphEnabled", "MZGlyphEnable");
        SEARCH_TITLE_ALIASES.put("MZAppearance:startupFolder", "MZStartupFolder");
        SEARCH_TITLE_ALIASES.put("MZAppearance:playerStyle", "MZPlayerStyleTitle");
        SEARCH_TITLE_ALIASES.put("MZAppearance:md3ChatHeader", "MZAppearanceNewChatHeaderStyle");
        SEARCH_TITLE_ALIASES.put("MZChats:inlineMathSettings", "MZInlineTitle");
        SEARCH_TITLE_ALIASES.put("MZChats:hideAccountsSection", "SettingsAccounts");
        SEARCH_TITLE_ALIASES.put("MZChats:hidePremiumSection", "HidePremiumSection");
        SEARCH_TITLE_ALIASES.put("MZChats:hideHelpSection", "HideHelpSection");
        SEARCH_TITLE_ALIASES.put("MZChats:mediaMenuNoQuoteForward", "NoQuoteForward");
        SEARCH_TITLE_ALIASES.put("MZChats:mediaMenuCopyFrame", "CopyVideoFrame");
        SEARCH_TITLE_ALIASES.put("MZChats:actionBarForward", "Forward");
        SEARCH_TITLE_ALIASES.put("MZCloud:cloudUpload", "MZCloudUpload");
        SEARCH_TITLE_ALIASES.put("MZCloud:cloudRestore", "MZCloudRestore");
        SEARCH_TITLE_ALIASES.put("MZCloud:cloudClear", "MZCloudClear");
        SEARCH_TITLE_ALIASES.put("MZCloud:cloudAutoSync", "MZCloudAutoSync");
        SEARCH_TITLE_ALIASES.put("MZCloud:cloudApiKeys", "CloudConfigIncludeApiKeys");
        SEARCH_TITLE_ALIASES.put("IconPacks:iconPacksEnabled", "IconPackEnable");
        SEARCH_TITLE_ALIASES.put("IconPacks:iconPacksInstall", "IconPackInstall");
        SEARCH_TITLE_ALIASES.put("IconPacks:iconPacksCreate", "IconPackCreate");
        SEARCH_TITLE_ALIASES.put("IconPacks:iconPacksEditing", "IconPackEditIcons");
        SEARCH_TITLE_ALIASES.put("MZPillWeather:weatherCurrentLocation", "PillStackWeatherCurrentLocation");
        SEARCH_TITLE_ALIASES.put("MZPillWeather:weatherCustomLocation", "PillStackWeatherSelectLocation");
        SEARCH_TITLE_ALIASES.put("MZPillWeather:weatherPermission", "PillStackWeatherPermissionGrant");
        SEARCH_TITLE_ALIASES.put("MZPillWeather:weatherLocationServices", "PillStackWeatherServicesEnable");
        SEARCH_TITLE_ALIASES.put("Emoji:useSystemEmoji", "MZAppearanceUseSystemEmoji");
        SEARCH_TITLE_ALIASES.put("Emoji:downloadEmojiPacks", "MZDownloadEmojiPacks");
        SEARCH_TITLE_ALIASES.put("Emoji:customEmojiAdd", "AddEmojiSet");
        // MZGram: rows stay on the screens where MZGram shows them
        MOVED_ROWS.put("chats:translateInSheet", "general");
        MOVED_ROWS.put("other:arcMoments", "arcmoments");
        MOVED_ROWS.put("other:unlimitedPinnedDialogs", "general");
        MOVED_ROWS.put("other:glyph", "general");
        moveRows("chats", "menus", "bottomButton", "adminShortcuts", "chatMenu", "messageMenu",
                "groupedMessageMenu", "textStyle", "TextStyle", "mediaViewerMenu", "actionBarButtons",
                "defaultDeleteMenu", "DefaultDeleteMenu");
        moveRows("chats", "media", "cameraType", "extendedSettings", "videoMessagesCamera",
                "rememberLastUsedCamera", "zoomSlider", "staticZoom", "alwaysSendInHD", "hdrPhotos",
                "disableInstantCamera", "DisableInstantCamera", "doubleTapSeekDuration", "preferOriginalQuality",
                "videoPlayerDecoder", "VideoPlayerDecoder", "swipeToPip", "unmuteWithVolumeButtons", "dontAutoplayWidgets",
                "showSmallGIF", "ShowSmallGIF", "dontAutoPlayNextVoice", "DontAutoPlayNextVoice",
                "disableProximityEvents", "DisableProximityEvents", "pauseOnMinimize", "transcribeProvider",
                "TranscribeProviderShort", "cloudflareCredentials", "CloudflareCredentials", "llmProviderGeminiKey",
                "LlmProviderGeminiKey", "transcribeProviderOpenAI", "TranscribeProviderOpenAI", "voskModels",
                "VoskModelsShort");
        moveRows("chats", "hiding", "disableTrending", "DisableTrending", "hideGroupSticker", "hideReactions",
                "disableGreeting", "hideSendAsPeer", "hideShareButton", "hideGiftButton", "hideSearchButton",
                "hideCameraTile", "premiumElements", "PremiumElements");
        moveRows("other", "media", "noiseSuppressAndVoiceEnhance", "NoiseSuppressAndVoiceEnhance",
                "enhancedVideoBitrate", "EnhancedVideoBitrate");
        moveRows("appearance", "hiding", "hideActionBarStatus", "hideStories", "HideStoriesFromHeader",
                "DisableStories", "hideFloatingButton", "hideSearchBar", "hideAllChats", "hideAi", "hideAiEditor",
                "hideAiSummary", "hideAiIv", "hideSettingsSections", "hidePremiumSection", "HidePremiumSection",
                "hideHelpSection", "HideHelpSection", "HideRowWallet", "HideRowPremium", "HideRowStars", "HideRowEarnings", "HideRowBusiness", "HideRowGift", "HideRowAsk", "HideRowFaq", "HideRowFeatures", "HideRowPolicy");
        TRANSLATOR_ROWS.put("translateButton", "showTranslate");
        TRANSLATOR_ROWS.put("translateChatButton", "TelegramUIAutoTranslate");
        TRANSLATOR_ROWS.put("translationProvider", "translationProvider");
        TRANSLATOR_ROWS.put("translateToLang", "TranslateTo");
        TRANSLATOR_ROWS.put("doNotTranslate", "DoNotTranslate");
        MZGRAM_ROWS.put("HidePremiumSection", "appearance");
        MZGRAM_ROWS.put("HideHelpSection", "appearance");
        MZGRAM_ROWS.put("HideStoriesFromHeader", "appearance");
        MZGRAM_ROWS.put("DisableStories", "appearance");
        MZGRAM_ROWS.put("MainTabsHideTitles", "navigation");
        MZGRAM_ROWS.put("MainTabsHideContacts", "navigation");
        MZGRAM_ROWS.put("MainTabsHideMusic", "navigation");
        MZGRAM_ROWS.put("MainTabsHideCallsSettings", "navigation");
        MZGRAM_ROWS.put("MainTabsHideProfile", "navigation");
        MZGRAM_ROWS.put("AlwaysShowDownloadIcon", "navigation");
        MZGRAM_ROWS.put("AccountsInMenu", "navigation");
        MZGRAM_ROWS.put("showFeedTab", "navigation");
        MZGRAM_ROWS.put("feedSource", "navigation");
        MZGRAM_ROWS.put("hideNewsAds", "navigation");
        MZGRAM_ROWS.put("DisableSystemAccount", "privacy");
        MZGRAM_ROWS.put("PerformanceClass", "powersaving");
        MZGRAM_ROWS.put("VideoPlayerDecoder", "chats");
    }

    private static void moveRows(String from, String to, String... rows) {
        for (String row : rows) {
            MOVED_ROWS.put(from + ":" + row, to);
        }
    }

    private static final Set<String> MZGRAM_SCREENS = new HashSet<>(Arrays.asList(
            "settings", "general", "appearance", "chats", "stickers", "plugins", "pillstack", "other",
            "arcmoments", "navigation", "menus", "media", "hiding", "ai", "ai_hub", "cloud", "glyph",
            "feed", "iconpacks", "weather", "ghost", "vosk", "inline"));

    private static final Set<String> SKIPPED_SEARCH_KEYS = new HashSet<>(Arrays.asList(
            "about", "preview", "activePills", "hiddenPills",
            // MZGram: by name, "mapPreview", "mediaPreview" and "fixLinkPreview" are settings
            "chatListPreview", "foldersPreview", "doubleTapPreview", "wideChannelPostsPreview",
            "iconPacksBase", "iconPacksList", "weatherLocation",
            "cloudStatus", "cloudActions", "cloudOptions"));

    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile(
            "[\"'«“]?%(?:\\d+\\$)?[sd][\"'»”]?");

    public static boolean isDeepLink(String path) {
        if (path == null) {
            return false;
        }
        if (path.startsWith(HOST_CORE + "/")) {
            return true;
        }
        if (!path.startsWith(HOST_MZGRAM + "/")) {
            return false;
        }
        return MZGRAM_SCREENS.contains(path.substring(HOST_MZGRAM.length() + 1));
    }

    public static String linkPathFor(String key) {
        if (key == null) {
            return null;
        }
        switch (key) {
            case "mzgram":
                return HOST_MZGRAM + "/settings";
            case "mzgram_general":
                return HOST_MZGRAM + "/general";
            case "mzgram_appearance":
                return HOST_MZGRAM + "/appearance";
            case "mzgram_chats":
                return HOST_MZGRAM + "/chats";
            case "mzgram_stickers":
                return HOST_MZGRAM + "/stickers";
            case "mzgram_menus":
                return HOST_MZGRAM + "/menus";
            case "mzgram_media":
                return HOST_MZGRAM + "/media";
            case "mzgram_hiding":
                return HOST_MZGRAM + "/hiding";
            case "mzgram_other":
                return HOST_MZGRAM + "/other";
            case "mzgram_arcmoments":
                return HOST_MZGRAM + "/arcmoments";
            case "mzgram_ai":
                return HOST_MZGRAM + "/ai";
            case "mzgram_ai_hub":
                return HOST_MZGRAM + "/ai_hub";
            case "mzgram_cloud":
                return HOST_MZGRAM + "/cloud";
            case "mzgram_glyph":
                return HOST_MZGRAM + "/glyph";
            case "mzgram_feed":
                return HOST_MZGRAM + "/feed";
            case "iconpacks":
                return HOST_MZGRAM + "/iconpacks";
            case "pillstack":
                return HOST_MZGRAM + "/pillstack";
            case "pillstackweather":
                return HOST_MZGRAM + "/weather";
            case "ghost":
            case "ghost_mode":
            case "mzgram_ghost":
                return HOST_MZGRAM + "/ghost";
            case "vosk":
            case "mzgram_vosk":
                return HOST_MZGRAM + "/vosk";
            case "mzgram_inline":
            case "mzgram_inline_results":
                return HOST_MZGRAM + "/inline";
            case "mzgram_navigation":
                return HOST_MZGRAM + "/navigation";
            default:
                return HOST_CORE + "/" + key;
        }
    }

    public static void processDeepLink(Activity activity, Uri uri, Callback callback, Runnable unknown) {
        if (uri == null) {
            unknown.run();
            return;
        }
        var segments = uri.getPathSegments();
        if (segments.isEmpty() || segments.size() > 2) {
            unknown.run();
            return;
        }
        final boolean mzgram = HOST_MZGRAM.equals(segments.get(0));
        if (!mzgram && !HOST_CORE.equals(segments.get(0))) {
            unknown.run();
            return;
        }
        if (mzgram && segments.size() < 2) {
            unknown.run();
            return;
        }
        var row = uri.getQueryParameter("r");
        if (TextUtils.isEmpty(row)) {
            row = uri.getQueryParameter("row");
        }
        BaseFragment fragment;
        BaseCoreSettingsActivity core_fragment = null;
        BaseCoreXSettingsActivity corex_fragment = null;
        MZGramAppNavigationActivity navigation_fragment = null;
        String screen = mzgram ? segments.get(1) : mzgramScreen(segments.size() == 1 ? null : segments.get(1), row);
        if (screen == null && segments.size() == 2 && segments.get(1).startsWith("mzgram_")) {
            String base = segments.get(1).substring("mzgram_".length());
            if (row != null && MOVED_ROWS.containsKey(base + ":" + row)) {
                screen = base;
            }
        }
        if (screen != null && row != null) {
            String moved = MOVED_ROWS.get(screen + ":" + row);
            if (moved != null) {
                screen = moved;
            }
        }
        if (screen != null) {
            switch (screen) {
                case "settings":
                    fragment = core_fragment = new MZGramSettingsActivity();
                    break;
                case "general":
                    if (TRANSLATOR_ROWS.containsKey(row)) {
                        fragment = corex_fragment = new CoreTranslatorSettingsActivity();
                        row = TRANSLATOR_ROWS.get(row);
                    } else {
                        fragment = core_fragment = new MZGramGeneralActivity();
                    }
                    break;
                case "appearance":
                    fragment = core_fragment = "useSystemEmoji".equals(row)
                            ? new CoreEmojiSettingsActivity() : new MZGramAppearanceActivity();
                    break;
                case "chats":
                case "stickers":
                    fragment = core_fragment = new MZGramChatsActivity();
                    break;
                case "menus":
                    fragment = core_fragment = new MZGramChatsActivity(MZGramChatsActivity.SCREEN_MENUS);
                    break;
                case "media":
                    fragment = core_fragment = new MZGramChatsActivity(MZGramChatsActivity.SCREEN_MEDIA);
                    break;
                case "hiding":
                    fragment = core_fragment = new MZGramChatsActivity(MZGramChatsActivity.SCREEN_HIDING);
                    break;
                case "other":
                    fragment = core_fragment = new MZGramOtherActivity();
                    break;
                case "arcmoments":
                    fragment = core_fragment = new MZGramArcMomentsActivity();
                    break;
                case "ai":
                case "ai_hub":
                    fragment = core_fragment = new AiSettingsActivity();
                    break;
                case "cloud":
                    fragment = core_fragment = new MZGramCloudActivity();
                    break;
                case "glyph":
                    fragment = core_fragment = new MZGramGlyphActivity();
                    break;
                case "feed":
                    fragment = new FeedChannelsActivity();
                    break;
                case "iconpacks":
                    fragment = core_fragment = new IconPacksActivity();
                    break;
                case "weather":
                    fragment = core_fragment = new WeatherSettingsActivity();
                    break;
                case "ghost":
                    fragment = core_fragment = new GhostModeActivity();
                    break;
                case "vosk":
                    fragment = core_fragment = new VoskSettingsActivity();
                    break;
                case "inline":
                    fragment = new InlineResultsActivity();
                    break;
                case "pillstack":
                    fragment = core_fragment = new PillStackSettingsActivity();
                    break;
                case "plugins":
                    fragment = new PluginsActivity();
                    break;
                case "navigation":
                    fragment = navigation_fragment = new MZGramAppNavigationActivity();
                    break;
                case "privacy":
                    fragment = new PrivacySettingsActivity();
                    break;
                case "powersaving":
                    fragment = new LiteModeSettingsActivity();
                    break;
                default:
                    unknown.run();
                    return;
            }
        } else if (PasscodeHelper.getSettingsKey().equals(segments.get(1))) {
            fragment = core_fragment = new CorePasscodeSettingsActivity();
        } else {
            switch (segments.get(1)) {
                case "about":
                    fragment = core_fragment = new MZGramSettingsActivity();
                    break;
                case "emoji":
                    fragment = core_fragment = new CoreEmojiSettingsActivity();
                    break;
                case "translator":
                case "translate":
                case "t":
                    fragment = corex_fragment = new CoreTranslatorSettingsActivity();
                    break;
                case "mzgram":
                    fragment = core_fragment = new MZGramSettingsActivity();
                    break;
                case "mzgram_general":
                    if (TRANSLATOR_ROWS.containsKey(row)) {
                        fragment = corex_fragment = new CoreTranslatorSettingsActivity();
                        row = TRANSLATOR_ROWS.get(row);
                    } else {
                        fragment = core_fragment = new MZGramGeneralActivity();
                    }
                    break;
                case "mzgram_appearance":
                    fragment = core_fragment = "useSystemEmoji".equals(row)
                            ? new CoreEmojiSettingsActivity() : new MZGramAppearanceActivity();
                    break;
                case "mzgram_chats":
                case "mzgram_stickers":
                    fragment = core_fragment = new MZGramChatsActivity();
                    break;
                case "mzgram_other":
                    fragment = core_fragment = new MZGramOtherActivity();
                    break;
                case "mzgram_arcmoments":
                    fragment = core_fragment = new MZGramArcMomentsActivity();
                    break;
                case "pillstack":
                    fragment = core_fragment = new PillStackSettingsActivity();
                    break;
                case "pillstackweather":
                    fragment = core_fragment = new WeatherSettingsActivity();
                    break;
                case "iconpacks":
                    fragment = core_fragment = new IconPacksActivity();
                    break;
                case "mzgram_ai":
                case "mzgram_ai_hub":
                    fragment = core_fragment = new AiSettingsActivity();
                    break;
                case "mzgram_cloud":
                    fragment = core_fragment = new MZGramCloudActivity();
                    break;
                case "mzgram_glyph":
                    fragment = core_fragment = new MZGramGlyphActivity();
                    break;
                case "mzgram_vosk":
                    fragment = core_fragment = new VoskSettingsActivity();
                    break;
                case "mzgram_inline_results":
                    fragment = new InlineResultsActivity();
                    break;
                case "ghost_mode":
                    fragment = core_fragment = new GhostModeActivity();
                    break;
                case "send_logs":
                    sendLogs(activity, false);
                    return;
                default:
                    unknown.run();
                    return;
            }
        }
        callback.presentFragment(fragment);
        var value = uri.getQueryParameter("v");
        if (TextUtils.isEmpty(value)) {
            value = uri.getQueryParameter("value");
        }
        if (!TextUtils.isEmpty(row)) {
            var rowFinal = row;
            if (core_fragment != null) {
                BaseCoreSettingsActivity finalCore_fragment = core_fragment;
                AndroidUtilities.runOnUIThread(() -> finalCore_fragment.scrollToRow(rowFinal, unknown));
            } else if (navigation_fragment != null) {
                MZGramAppNavigationActivity finalNavigation_fragment = navigation_fragment;
                AndroidUtilities.runOnUIThread(() -> finalNavigation_fragment.scrollToRow(rowFinal, unknown));
            } else if (corex_fragment != null) {
                BaseCoreXSettingsActivity finalCoreX_fragment = corex_fragment;
                if (!TextUtils.isEmpty(value)) {
                    String finalValue = value;
                    AndroidUtilities.runOnUIThread(() -> finalCoreX_fragment.importToRow(rowFinal, finalValue, unknown));
                } else {
                    AndroidUtilities.runOnUIThread(() -> finalCoreX_fragment.scrollToRow(rowFinal, unknown));
                }
            }
        }
    }

    private static String mzgramScreen(String segment, String row) {
        if (segment == null) {
            return "settings";
        }
        String fallback;
        switch (segment) {
            case "general":
            case "g":
                fallback = "general";
                break;
            case "chat":
            case "chats":
            case "c":
                fallback = "chats";
                break;
            case "experimental":
            case "e":
                fallback = "other";
                break;
            default:
                return null;
        }
        String moved = row == null ? null : MZGRAM_ROWS.get(row);
        return moved != null ? moved : fallback;
    }

    public static String rowTitle(BaseCoreSettingsActivity fragment, String key) {
        return rowTitle(fragment.getSearchPrefix(), key);
    }

    private static final class SearchScreen {
        final Supplier<BaseCoreSettingsActivity> factory;
        final int fallbackGuid;
        final int fallbackIcon;
        final String fallbackPrefix;

        SearchScreen(Supplier<BaseCoreSettingsActivity> factory) {
            this(factory, 0, 0, null);
        }

        SearchScreen(Supplier<BaseCoreSettingsActivity> factory, int fallbackGuid, int fallbackIcon, String fallbackPrefix) {
            this.factory = factory;
            this.fallbackGuid = fallbackGuid;
            this.fallbackIcon = fallbackIcon;
            this.fallbackPrefix = fallbackPrefix;
        }
    }

    private static boolean isSkippableSearchKey(String key, int rowIndex) {
        if (key == null || key.isEmpty() || key.equals(String.valueOf(rowIndex))) {
            return true;
        }
        if (SKIPPED_SEARCH_KEYS.contains(key)) {
            return true;
        }
        if (key.endsWith("Header") || key.endsWith("Divider") || key.endsWith("Info")
                || key.endsWith("Shadow")) {
            return true;
        }
        return key.endsWith("Section") && !key.startsWith("hide");
    }

    private static String formattedRowTitle(String prefix, String key) {
        if ("MZChats".equals(prefix)) {
            if ("replaceEdited".equals(key)) {
                return LocaleController.formatString(R.string.MZChatsReplaceEditedWithIcon,
                        getString(R.string.EditedMessage));
            }
            if ("hideMoneyButton".equals(key)) {
                return LocaleController.formatString(R.string.MZChatsHideMoneyButton,
                        getString(R.string.WalletAttachMoney));
            }
            if ("hideShareButton".equals(key)) {
                return LocaleController.formatString(R.string.MZChatsHideShareButton,
                        getString(R.string.ShareFile));
            }
            if ("hideAllChats".equals(key)) {
                return LocaleController.formatString(R.string.MZAppearanceHideAllChats,
                        getString(R.string.FilterAllChats));
            }
        }
        return null;
    }

    private static String sanitizeSearchTitle(String title) {
        if (title == null || title.isEmpty()) {
            return null;
        }
        if (title.indexOf('%') < 0) {
            return title;
        }
        String cleaned = PLACEHOLDER_PATTERN.matcher(title).replaceAll("").replaceAll("\\s{2,}", " ").trim();
        return cleaned.isEmpty() ? null : cleaned;
    }

    private static String rowTitle(String prefix, String key) {
        String formatted = formattedRowTitle(prefix, key);
        if (formatted != null && !formatted.isEmpty()) {
            return sanitizeSearchTitle(formatted);
        }
        String title = getString(key);
        if (title != null && !title.isEmpty() && !title.equals(key)) {
            return sanitizeSearchTitle(title);
        }
        if (key.isEmpty()) {
            return null;
        }
        String capitalized = Character.toUpperCase(key.charAt(0)) + key.substring(1);
        if (prefix != null) {
            String alias = SEARCH_TITLE_ALIASES.get(prefix + ":" + key);
            if (alias != null) {
                title = resolved(alias);
                if (title != null) {
                    return sanitizeSearchTitle(title);
                }
            }
            title = resolved(prefix + capitalized);
            if (title != null) {
                return sanitizeSearchTitle(title);
            }
        }
        return sanitizeSearchTitle(resolved(capitalized));
    }

    /** Titles that are templates, with the word their screen puts in, so summaries and search read like the row. */
    private static final Map<String, String> TITLE_ARGS = new HashMap<>();

    static {
        TITLE_ARGS.put("MZChatsReplaceEditedWithIcon", "EditedMessage");
        TITLE_ARGS.put("MZChatsHideShareButton", "ShareFile");
        TITLE_ARGS.put("MZChatsHideMoneyButton", "WalletAttachMoney");
        TITLE_ARGS.put("MZAppearanceHideAllChats", "FilterAllChats");
    }

    private static String resolved(String name) {
        if (LocaleController.getStringResId(name) == 0) {
            return null;
        }
        String value = getString(name);
        if (value == null || value.isEmpty()) {
            return null;
        }
        String arg = TITLE_ARGS.get(name);
        if (arg != null && value.contains("%1$s")) {
            value = value.replace("%1$s", getString(arg));
        }
        return value;
    }

    private static void addNavSearchItem(ArrayList<SettingsSearchResult> items, Callback callback,
                                         int guid, int titleRes, String path1, String path2, String key) {
        items.add(new SettingsSearchResult(guid, getString(titleRes), path1, path2, R.drawable.msg_list, () -> {
            MZGramAppNavigationActivity nav = new MZGramAppNavigationActivity();
            callback.presentFragment(nav);
            if (key != null) {
                AndroidUtilities.runOnUIThread(() -> nav.scrollToRow(key, null));
            }
        }));
    }

    public interface Callback {
        void presentFragment(BaseFragment fragment);
    }

    public static ArrayList<SettingsSearchResult> onCreateSearchArray(Callback callback) {
        ArrayList<SettingsSearchResult> items = new ArrayList<>();
        ArrayList<Supplier<BaseCoreXSettingsActivity>> extraFactories = new ArrayList<>();
        extraFactories.add(CoreTranslatorSettingsActivity::new);

        ArrayList<SearchScreen> mzgramScreens = new ArrayList<>();
        mzgramScreens.add(new SearchScreen(MZGramSettingsActivity::new));
        mzgramScreens.add(new SearchScreen(MZGramGeneralActivity::new));
        mzgramScreens.add(new SearchScreen(MZGramAppearanceActivity::new));
        mzgramScreens.add(new SearchScreen(MZGramChatsActivity::new));
        mzgramScreens.add(new SearchScreen(() -> new MZGramChatsActivity(MZGramChatsActivity.SCREEN_MENUS)));
        mzgramScreens.add(new SearchScreen(() -> new MZGramChatsActivity(MZGramChatsActivity.SCREEN_MEDIA)));
        mzgramScreens.add(new SearchScreen(() -> new MZGramChatsActivity(MZGramChatsActivity.SCREEN_HIDING)));
        mzgramScreens.add(new SearchScreen(MZGramOtherActivity::new));
        mzgramScreens.add(new SearchScreen(MZGramArcMomentsActivity::new));
        mzgramScreens.add(new SearchScreen(MZGramCloudActivity::new));
        mzgramScreens.add(new SearchScreen(MZGramGlyphActivity::new));
        mzgramScreens.add(new SearchScreen(PillStackSettingsActivity::new));
        mzgramScreens.add(new SearchScreen(WeatherSettingsActivity::new, 34000, R.drawable.msg_location, "MZPillWeather"));
        mzgramScreens.add(new SearchScreen(AiSettingsActivity::new));
        mzgramScreens.add(new SearchScreen(IconPacksActivity::new, 33000, R.drawable.msg_sticker, "IconPacks"));
        mzgramScreens.add(new SearchScreen(CoreEmojiSettingsActivity::new, 29000, R.drawable.msg_emoji_smiles, "Emoji"));
        mzgramScreens.add(new SearchScreen(VoskSettingsActivity::new, 37000, R.drawable.msg_voice_unmuted, "Vosk"));
        mzgramScreens.add(new SearchScreen(GhostModeActivity::new, 35000, R.drawable.arc_ghost, null));

        String e_title = getString(R.string.MZGram);
        for (SearchScreen screen : mzgramScreens) {
            BaseCoreSettingsActivity probe;
            try {
                probe = screen.factory.get();
                probe.buildRowsForSearch();
            } catch (Exception e) {
                continue;
            }
            int uid = probe.getSearchGuid();
            if (uid == 0) {
                uid = screen.fallbackGuid;
            }
            int drawable = probe.getSearchIcon();
            if (drawable == 0) {
                drawable = screen.fallbackIcon;
            }
            String prefix = probe.getSearchPrefix();
            if (prefix == null) {
                prefix = screen.fallbackPrefix;
            }
            // MZGram: rows of the root screen show "MZGram" once, not "MZGram > MZGram"
            String f_title = e_title.equals(probe.getSearchTitle()) ? null : probe.getSearchTitle();
            for (Map.Entry<Integer, String> entry : probe.getSearchRows().entrySet()) {
                String key = entry.getValue();
                if (isSkippableSearchKey(key, entry.getKey())) {
                    continue;
                }
                String title = rowTitle(prefix, key);
                if (title == null || title.isEmpty()) {
                    continue;
                }
                Runnable open = () -> {
                    BaseCoreSettingsActivity target = screen.factory.get();
                    callback.presentFragment(target);
                    AndroidUtilities.runOnUIThread(() -> target.scrollToRow(key, null));
                };
                items.add(new SettingsSearchResult(
                        uid + entry.getKey(), title, e_title, f_title, drawable, open));
            }
        }

        String voskTitle = getString(R.string.VoskTitle);
        items.add(new SettingsSearchResult(37900, voskTitle, e_title, voskTitle,
                R.drawable.msg_voice_unmuted, () -> callback.presentFragment(new VoskSettingsActivity())));

        String navTitle = getString(R.string.MZAppNavigation);
        addNavSearchItem(items, callback, 39000, R.string.MZAppNavigation, e_title, navTitle, null);
        addNavSearchItem(items, callback, 39001, R.string.MZTabletMode, e_title, navTitle, "tabletMode");
        addNavSearchItem(items, callback, 39002, R.string.MZBackAnimation, e_title, navTitle, "backAnimation");
        addNavSearchItem(items, callback, 39003, R.string.MZBottomNavigationBarMode, e_title, navTitle, "bottomNavigationBar");
        addNavSearchItem(items, callback, 39004, R.string.MainTabsHideTitles, e_title, navTitle, "MainTabsHideTitles");
        addNavSearchItem(items, callback, 39005, R.string.MainTabsHideContacts, e_title, navTitle, "MainTabsHideContacts");
        addNavSearchItem(items, callback, 39014, R.string.MainTabsHideMusic, e_title, navTitle, "MainTabsHideMusic");
        addNavSearchItem(items, callback, 39006, R.string.MainTabsHideCallsSettings, e_title, navTitle, "MainTabsHideCallsSettings");
        addNavSearchItem(items, callback, 39007, R.string.MainTabsHideProfile, e_title, navTitle, "MainTabsHideProfile");
        addNavSearchItem(items, callback, 39008, R.string.MZNavigationDrawer, e_title, navTitle, "navigationDrawer");
        addNavSearchItem(items, callback, 39009, R.string.MZNavigationDrawerImmersive, e_title, navTitle, "immersiveDrawerAnimation");
        addNavSearchItem(items, callback, 39010, R.string.AlwaysShowDownloadIcon, e_title, navTitle, "AlwaysShowDownloadIcon");
        addNavSearchItem(items, callback, 39011, R.string.FeedTabShow, e_title, navTitle, "showFeedTab");
        addNavSearchItem(items, callback, 39012, R.string.FeedSource, e_title, navTitle, "feedSource");
        addNavSearchItem(items, callback, 39013, R.string.NewsHideAds, e_title, navTitle, "hideNewsAds");

        String pluginsTitle = getString(R.string.MZGramPlugins);
        items.add(new SettingsSearchResult(39100, pluginsTitle, e_title, pluginsTitle,
                R.drawable.msg_plugins, () -> callback.presentFragment(new PluginsActivity())));

        String feedTitle = getString(R.string.FeedSettings);
        int[] feedStrings = {
                R.string.FeedSettings,
                R.string.FeedBottomTab,
                R.string.FeedUnreadCounter,
                R.string.FeedIncludeArchived,
                R.string.FeedAddNewChannels,
                R.string.FeedCategories
        };
        for (int i = 0; i < feedStrings.length; i++) {
            items.add(new SettingsSearchResult(39200 + i, getString(feedStrings[i]), e_title,
                    feedTitle, R.drawable.msg_channel, () -> callback.presentFragment(new FeedChannelsActivity())));
        }

        String inlineTitle = getString(R.string.MZInlineTitle);
        items.add(new SettingsSearchResult(39300, inlineTitle, e_title, inlineTitle,
                R.drawable.msg_settings, () -> callback.presentFragment(new InlineResultsActivity())));

        String n_title = getString(R.string.Language);
        for (Supplier<BaseCoreXSettingsActivity> factory : extraFactories) {
            BaseCoreXSettingsActivity probe;
            try {
                probe = factory.get();
            } catch (Exception e) {
                continue;
            }
            int uid = probe.getBaseGuid();
            int drawable = probe.getDrawable();
            String f_title = probe.getTitle();
            for (Map.Entry<Integer, String> entry : probe.getRowMapReverse().entrySet()) {
                Integer i = entry.getKey();
                String key = entry.getValue();
                if (isSkippableSearchKey(key, i)) {
                    continue;
                }
                int guid = uid + i;
                String title = sanitizeSearchTitle(getString(key));
                if (title == null || title.isEmpty()) {
                    continue;
                }
                Runnable open = () -> {
                    BaseCoreXSettingsActivity target = factory.get();
                    callback.presentFragment(target);
                    AndroidUtilities.runOnUIThread(() -> target.scrollToRow(key, null));
                };
                SettingsSearchResult result = new SettingsSearchResult(
                        guid, title, n_title, f_title, drawable, open
                );
                items.add(result);
            }
        }
        return items;
    }
}
