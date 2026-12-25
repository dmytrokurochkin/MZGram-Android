package org.mzgram.feed;

import static org.telegram.messenger.LocaleController.getString;

import org.mzgram.appearance.AppearanceConfig;
import org.mzgram.feed.ui.FeedActivity;
import org.mzgram.feed.ui.FeedChannelsActivity;
import org.mzgram.settings.utils.MZChoice;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.NewsActivity;
import org.telegram.ui.NewsSettingsActivity;

/**
 * Which feed the user reads: MZGram's own (posts of the user's channels) or Telegram News, and whether it has a tab in
 * the bottom bar. Every place that shows or changes this choice goes through here.
 */
public final class FeedChoice {

    private FeedChoice() {
    }

    /** The feed in use now: with "Automatic" it is Telegram News where the server offers it. */
    public static boolean isTelegramNews(int account) {
        final int source = AppearanceConfig.feedSource();
        return source == AppearanceConfig.FEED_SOURCE_TELEGRAM
                || source == AppearanceConfig.FEED_SOURCE_AUTO && MessagesController.getInstance(account).isOfficialNewsSupportedByServer();
    }

    public static String title(int source) {
        if (source == AppearanceConfig.FEED_SOURCE_LOCAL) {
            return getString(R.string.FeedSourceLocal);
        }
        if (source == AppearanceConfig.FEED_SOURCE_TELEGRAM) {
            return getString(R.string.FeedSourceTelegram);
        }
        return getString(R.string.FeedSourceAuto);
    }

    public static void setTabShown(int account, boolean shown) {
        AppearanceConfig.showFeedTab.setConfigBool(shown);
        notifyTabs(account);
    }

    public static void setSource(int account, int source) {
        AppearanceConfig.feedSource.setConfigInt(source);
        notifyTabs(account);
    }

    /** The bottom bar rebuilds the tab, and the chat list follows it. */
    public static void notifyTabs(int account) {
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.feedTabVisibleToggled);
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogsNeedReload);
    }

    public static void showPicker(BaseFragment fragment, Runnable onChanged) {
        if (fragment.getParentActivity() == null) {
            return;
        }
        // the order of the FEED_SOURCE_* constants
        final CharSequence[] labels = {
                title(AppearanceConfig.FEED_SOURCE_AUTO),
                title(AppearanceConfig.FEED_SOURCE_LOCAL),
                title(AppearanceConfig.FEED_SOURCE_TELEGRAM)
        };
        fragment.showDialog(MZChoice.create(fragment.getParentActivity(), getString(R.string.FeedSource), labels,
                AppearanceConfig.feedSource(), (dialog, which) -> {
                    if (which != AppearanceConfig.feedSource()) {
                        setSource(fragment.getCurrentAccount(), which);
                    }
                    if (onChanged != null) {
                        onChanged.run();
                    }
                }));
    }

    /** "Feed" in the side menu: News only for those who picked it, else MZGram's own feed as before. */
    public static void present(BaseFragment fragment) {
        if (fragment != null && AppearanceConfig.feedSource() == AppearanceConfig.FEED_SOURCE_TELEGRAM) {
            fragment.presentFragment(NewsActivity.standalone());
        } else {
            FeedActivity.presentFeed(fragment);
        }
    }

    /** The settings of the feed in use. */
    public static void presentSettings(BaseFragment fragment) {
        fragment.presentFragment(isTelegramNews(fragment.getCurrentAccount())
                ? new NewsSettingsActivity(null) : new FeedChannelsActivity());
    }
}
