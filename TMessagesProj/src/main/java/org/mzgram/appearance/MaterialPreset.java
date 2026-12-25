package org.mzgram.appearance;

import org.mzgram.core.CoreConfig;
import org.mzgram.core.config.ConfigItem;
import org.mzgram.ext.ExtConfig;
import org.telegram.messenger.MessagesController;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.Switch;
import org.telegram.ui.MainTabsLayout;

/**
 * The two ready looks of the app: full Material Design and the standard Telegram design.
 * The Material group in Appearance and the look window both write the switches through here.
 */
public final class MaterialPreset {

    /** The bool switches of the group, plus the slider and the switch style. */
    public static final int SWITCH_COUNT = 13;

    public static final int CUSTOM = 0;
    public static final int FULL = 1;
    public static final int STANDARD = 2;

    private static final int SLIDER_STYLE_M3 = 2;

    private MaterialPreset() {
    }

    /** All switches of the group that are stored as on or off. The bottom bar is counted by {@link #navBarShown()}. */
    private static ConfigItem[] switches() {
        return new ConfigItem[]{
                AppearanceConfig.newLoadingStyle, AppearanceConfig.newChatHeaderStyle, AppearanceConfig.newNavigationBarStyle,
                AppearanceConfig.m3ListItems, AppearanceConfig.md3Player, AppearanceConfig.md3MiniPlayer,
                AppearanceConfig.materialSurfaces, AppearanceConfig.materialDialogs, AppearanceConfig.materialBars,
                AppearanceConfig.materialInput, AppearanceConfig.md3QrScanner
        };
    }

    public static boolean isMd3Slider() {
        return ExtConfig.INSTANCE.getSliderStyle().Int() == SLIDER_STYLE_M3;
    }

    public static boolean isMd3Switch() {
        final int style = ExtConfig.INSTANCE.getSwitchStyle().Int();
        return style == 2 || style == Switch.SWITCH_STYLE_M3;
    }

    /**
     * The Material 3 bar as the user sees it. Choosing the floating bar keeps the Material 3 setting (so "Show"
     * brings that bar back), but while the floating bar is on screen the switch reads off.
     */
    public static boolean navBarShown() {
        return AppearanceConfig.newNavigationBarStyle.Bool() && !MainTabsLayout.isBottomNavigationFloating();
    }

    public static int selectedCount() {
        int n = 0;
        for (ConfigItem item : switches()) {
            if (item == AppearanceConfig.newNavigationBarStyle ? navBarShown() : item.Bool()) n++;
        }
        if (isMd3Slider()) n++;
        if (isMd3Switch()) n++;
        return n;
    }

    /** Turns the whole group on or off. The caller rebuilds the screens. */
    public static void setAll(boolean on) {
        for (ConfigItem item : switches()) {
            item.setConfigBool(on);
        }
        ExtConfig.INSTANCE.getSliderStyle().setConfigInt(on ? SLIDER_STYLE_M3 : 0);
        ExtConfig.INSTANCE.getSwitchStyle().setConfigInt(on ? Switch.SWITCH_STYLE_M3 : 0);
        if (on) {
            clearIos();
            if (MainTabsLayout.isBottomNavigationFloating()) {
                MainTabsLayout.setBottomNavigationMode(MainTabsLayout.BOTTOM_NAVIGATION_MODE_SHOW);
            }
        }
        AppearanceConfig.invalidateDividerStyle();
        Theme.applyCommonTheme();
    }

    private static void clearIos() {
        AppearanceConfig.iosNavigationBarStyle.setConfigBool(false);
        AppearanceConfig.iosChatHeader.setConfigBool(false);
    }

    /** Which ready look the settings match now. */
    public static int current() {
        if (AppearanceConfig.iosNavigationBarStyle.Bool() || AppearanceConfig.iosChatHeader.Bool()) {
            return CUSTOM;
        }
        final int on = selectedCount();
        final boolean compact = AppearanceConfig.compactDialogsHeader(), drawer = AppearanceConfig.navigationDrawer();
        if (on == SWITCH_COUNT && compact && drawer) {
            return FULL;
        }
        return on == 0 && !compact && !drawer ? STANDARD : CUSTOM;
    }

    /** Glass and blur are set up when the app starts, so only a change of the panels needs a restart. */
    public static boolean needsRestart(boolean full) {
        return AppearanceConfig.materialSurfaces.Bool() != full;
    }

    /**
     * Full Material: every switch of the group, the compact chat list header with its folder tabs and
     * search button, and the side menu. Standard: all of that off. Colours, icons and fonts stay as they are.
     */
    public static void apply(boolean full) {
        clearIos();
        setAll(full);
        AppearanceConfig.dialogsHeaderStyle.setConfigInt(full ? AppearanceConfig.HEADER_COMPACT : AppearanceConfig.HEADER_STANDARD);
        AppearanceConfig.hideDialogsSearch.setConfigBool(false);
        AppearanceConfig.hideFolderTabs.setConfigBool(false);
        ExtConfig.INSTANCE.getHideDialogsSearchField().setConfigBool(false);
        AppearanceConfig.navigationDrawer.setConfigBool(full);
    }

    /** Waits until the settings are on disk: the restart kills the process at once. */
    static void flush() {
        CoreConfig.getPreferences().edit().commit();
        MessagesController.getGlobalMainSettings().edit().commit();
    }
}
