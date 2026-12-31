package org.mzgram.core.helpers;

import org.mzgram.appearance.AppearanceConfig;
import org.mzgram.appearance.MainTabsUiHelper;

import org.telegram.messenger.UserConfig;
import org.telegram.ui.MainTabsActivity;

import org.mzgram.ext.ExtConfig;

public final class MainTabsHelper {
    public static final int MAIN_TABS_HEIGHT = 56;
    public static final int MAIN_TABS_HEIGHT_IOS = 60;
    public static final int MAIN_TABS_MARGIN = 8;
    public static final int MAIN_TABS_MARGIN_COMPACT = 4;
    public static final int FILTER_TABS_HEIGHT = 36;
    public static final int TAB_WIDTH = 80;
    public static final int TAB_PADDING = 4;

    private MainTabsHelper() {
    }

    public static boolean isMainTabsHideTitleStyle() {
        return ExtConfig.INSTANCE.getMainTabsHideTitles().Bool();
    }

    public static int getMainTabsHeight() {
        if (isMainTabsHideTitleStyle()) {
            return FILTER_TABS_HEIGHT;
        }
        return MainTabsUiHelper.isIosNavigationBar() ? MAIN_TABS_HEIGHT_IOS : MAIN_TABS_HEIGHT;
    }

    public static int getMainTabsMargin() {
        return isMainTabsHideTitleStyle() ? MAIN_TABS_MARGIN_COMPACT : MAIN_TABS_MARGIN;
    }

    public static int getMainTabsHeightWithMargins() {
        return getMainTabsHeight() + getMainTabsMargin() * 2;
    }

    public static boolean isContactsTabHidden() {
        return ExtConfig.INSTANCE.getMainTabsHideContacts().Bool();
    }

    public static boolean isCallsTabHidden() {
        return ExtConfig.INSTANCE.getMainTabsHideCallsSettings().Bool();
    }

    public static boolean isCallsTabShown(int account) {
        return UserConfig.getInstance(account).showCallsTab && !isCallsTabHidden();
    }

    public static boolean isProfileTabHidden() {
        return ExtConfig.INSTANCE.getMainTabsHideProfile().Bool();
    }

    public static boolean isMusicTabHidden() {
        return ExtConfig.INSTANCE.getMainTabsHideMusic().Bool();
    }

    public static boolean isFeedTabShown() {
        return AppearanceConfig.showFeedTab();
    }

    public static boolean hasContactsOrFeedTab() {
        return !isContactsTabHidden() || isFeedTabShown();
    }

    public static int getChatsPosition() {
        return 0;
    }

    public static int getContactsPosition() {
        return 1;
    }

    public static int getCallsOrSettingsPosition() {
        if (isMusicTabHidden()) {
            return hasContactsOrFeedTab() ? 2 : 1;
        }
        return getMusicPosition() + 1;
    }

    public static int getMusicPosition() {
        if (isMusicTabHidden()) {
            return -1;
        }
        return hasContactsOrFeedTab() ? 2 : 1;
    }

    public static int getProfilePosition() {
        if (isProfileTabHidden()) {
            return -1;
        }
        return getCallsOrSettingsPosition() + 1;
    }

    public static int getFragmentsCount() {
        int count = MainTabsActivity.TABS_COUNT;
        if (!hasContactsOrFeedTab()) {
            count--;
        }
        if (isMusicTabHidden()) {
            count--;
        }
        if (isProfileTabHidden()) {
            count--;
        }
        return count;
    }

    public static int getTabsViewWidth() {
        return TAB_WIDTH * getFragmentsCount() + (getMainTabsMargin() + TAB_PADDING) * 2;
    }
}
