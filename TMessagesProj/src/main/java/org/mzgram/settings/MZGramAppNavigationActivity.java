package org.mzgram.settings;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.mzgram.appearance.AppearanceConfig;
import org.mzgram.appearance.AvatarCornersSeekBar;
import org.mzgram.drawer.MainMenuHelper;
import org.mzgram.drawer.MainMenuItem;
import org.mzgram.drawer.MainMenuLayout;
import org.mzgram.feed.FeedChoice;
import org.mzgram.settings.utils.SettingsRowMenu;
import org.mzgram.utils.UtilsConfig;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.MainTabsLayout;

import org.mzgram.core.CoreConfig;
import org.mzgram.core.config.ConfigItem;
import org.mzgram.core.helpers.SettingsHelper;
import org.mzgram.ext.ExtConfig;

public class MZGramAppNavigationActivity extends BaseFragment {

    private static final int ID_TABLET_MODE = -101;
    private static final int ID_BACK_ANIMATION = -102;
    private static final int ID_BOTTOM_NAVIGATION_BAR = -106;
    private static final int ID_PREDICTIVE_INTENSITY = -103;
    private static final int ID_DRAWER = -104;
    private static final int ID_IMMERSIVE = -105;
    private static final int ID_HIDE_TAB_TITLES = -107;
    private static final int ID_HIDE_CONTACTS_TAB = -108;
    private static final int ID_HIDE_MUSIC_TAB = -117;
    private static final int ID_HIDE_CALLS_TAB = -109;
    private static final int ID_HIDE_PROFILE_TAB = -110;
    private static final int ID_ALWAYS_DOWNLOADS = -111;
    private static final int ID_ACCOUNTS_MENU = -112;
    private static final int ID_FEED_TAB = -113;
    private static final int ID_FEED_SOURCE = -114;
    private static final int ID_NEWS_HIDE_ADS = -115;
    private static final int ID_FEED_SETTINGS = -116;

    private static final int ID_ADD_DIVIDER = -200;

    private static final int DIVIDER_ID_BASE = -2000;

    private UniversalRecyclerView listView;
    private ActionBarMenuItem resetItem;

    private final ArrayList<Integer> stableDividerIds = new ArrayList<>();
    private int nextDividerId = DIVIDER_ID_BASE;

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(getString(R.string.MZAppNavigation));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        final FrameLayout contentView = new FrameLayout(context);
        contentView.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));

        listView = new UniversalRecyclerView(this, this::fillItems, this::onItemClick, this::onItemLongClick);
        listView.setSections();
        listView.adapter.setApplyBackground(false);
        listView.allowReorder(true);
        listView.listenReorder(this::onReordered);
        listView.setReorderClampToSection(true);
        contentView.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        actionBar.setAdaptiveBackground(listView);

        resetItem = actionBar.createMenu().addItem(0, R.drawable.msg_reset);
        resetItem.setContentDescription(getString(R.string.Reset));
        resetItem.setOnClickListener(v -> resetMenuLayout());
        updateResetButtonVisibility(false);

        fragmentView = contentView;
        return fragmentView;
    }

    private void resetMenuLayout() {
        MainMenuLayout.reset();
        stableDividerIds.clear();
        nextDividerId = DIVIDER_ID_BASE;
        update();
    }

    private void updateResetButtonVisibility(boolean animated) {
        if (resetItem == null) {
            return;
        }
        final boolean show = !MainMenuLayout.getLayout().equals(MainMenuLayout.getDefaultLayout());
        if (show && resetItem.getVisibility() != View.VISIBLE) {
            AndroidUtilities.updateViewVisibilityAnimated(resetItem, true, 0.5f, animated);
        } else if (!show && resetItem.getVisibility() == View.VISIBLE) {
            AndroidUtilities.updateViewVisibilityAnimated(resetItem, false, 0.5f, animated);
        }
    }


    private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        items.add(UItem.asHeader(getString(R.string.MZGeneral)));
        items.add(UItem.asButton(ID_TABLET_MODE, getString(R.string.MZTabletMode),
                tabletModes()[clamp(CoreConfig.tabletMode.Int(), 3)]));
        int backAnimation = clamp(ExtConfig.INSTANCE.getBackAnimationStyle().Int(), backAnimations().length);
        items.add(UItem.asButton(ID_BACK_ANIMATION, getString(R.string.MZBackAnimation),
                backAnimations()[backAnimation]));
        if (android.os.Build.VERSION.SDK_INT >= 34 && backAnimation == BACK_ANIMATION_PREDICTIVE) {
            items.add(UItem.asCustom(ID_PREDICTIVE_INTENSITY, createIntensitySlider()));
        }
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader(getString(R.string.MZBottomNavigationBar)));
        items.add(UItem.asButton(ID_BOTTOM_NAVIGATION_BAR, getString(R.string.MZBottomNavigationBarMode),
                bottomNavigationModes()[MainTabsLayout.getBottomNavigationMode()]));
        if (hasBottomTabs()) {
            items.add(UItem.asCheck(ID_HIDE_TAB_TITLES, getString(R.string.MainTabsHideTitles))
                    .setChecked(ExtConfig.INSTANCE.getMainTabsHideTitles().Bool()));
            items.add(UItem.asCheck(ID_HIDE_CONTACTS_TAB, getString(R.string.MainTabsHideContacts))
                    .setChecked(ExtConfig.INSTANCE.getMainTabsHideContacts().Bool()));
            items.add(UItem.asCheck(ID_HIDE_MUSIC_TAB, getString(R.string.MainTabsHideMusic))
                    .setChecked(ExtConfig.INSTANCE.getMainTabsHideMusic().Bool()));
            items.add(UItem.asCheck(ID_HIDE_CALLS_TAB, getString(R.string.MainTabsHideCallsSettings))
                    .setChecked(ExtConfig.INSTANCE.getMainTabsHideCallsSettings().Bool()));
            items.add(UItem.asCheck(ID_HIDE_PROFILE_TAB, getString(R.string.MainTabsHideProfile))
                    .setChecked(ExtConfig.INSTANCE.getMainTabsHideProfile().Bool()));
        }
        items.add(UItem.asCheck(ID_ALWAYS_DOWNLOADS, getString(R.string.AlwaysShowDownloadIcon))
                .setChecked(ExtConfig.INSTANCE.getAlwaysShowDownloadIcon().Bool()));
        items.add(UItem.asShadow(null));

        final boolean news = FeedChoice.isTelegramNews(currentAccount);
        items.add(UItem.asHeader(getString(R.string.FeedAndNews)));
        if (hasBottomTabs()) {
            items.add(UItem.asCheck(ID_FEED_TAB, getString(R.string.FeedTabShow))
                    .setChecked(AppearanceConfig.showFeedTab()));
        }
        items.add(UItem.asButton(ID_FEED_SOURCE, getString(R.string.FeedSource),
                FeedChoice.title(AppearanceConfig.feedSource())));
        if (news) {
            items.add(UItem.asCheck(ID_NEWS_HIDE_ADS, getString(R.string.NewsHideAds))
                    .setChecked(AppearanceConfig.hideNewsAds()));
        }
        items.add(UItem.asButton(ID_FEED_SETTINGS, getString(news ? R.string.FeedNewsSettings : R.string.FeedSettings)));
        items.add(UItem.asShadow(getString(R.string.FeedSourceInfo)));

        items.add(UItem.asHeader(getString(R.string.MZNavigationDrawerHeader)));
        items.add(UItem.asCheck(ID_DRAWER, getString(R.string.MZNavigationDrawer))
                .setChecked(AppearanceConfig.navigationDrawer()));
        if (AppearanceConfig.navigationDrawer()) {
            items.add(UItem.asCheck(ID_IMMERSIVE, getString(R.string.MZNavigationDrawerImmersive))
                    .setChecked(AppearanceConfig.immersiveDrawerAnimation()));
        } else {
            // The drawer lists the accounts itself; without it they can be at the end of the ⋮ menu.
            items.add(UItem.asCheck(ID_ACCOUNTS_MENU, getString(R.string.AccountsInMenu))
                    .setChecked(ExtConfig.INSTANCE.getAccountsInMenu().Bool()));
        }
        items.add(UItem.asShadow(getString(R.string.MZNavigationDrawerInfo)));

        addMenuSection(items, adapter, getString(R.string.MZMainMenuItems), MainMenuLayout.getLayout(), true);
        items.add(UItem.asShadow(getString(R.string.MZMainMenuItemsInfo)));

        final List<Integer> hidden = MainMenuLayout.getHiddenItems();
        if (!hidden.isEmpty()) {
            addMenuSection(items, adapter, getString(R.string.MZMainMenuHiddenItems), hidden, false);
            items.add(UItem.asShadow(null));
        }
    }

    private void addMenuSection(ArrayList<UItem> items, UniversalAdapter adapter,
                                String title, List<Integer> ids, boolean reorderable) {
        adapter.whiteSectionStart();
        items.add(UItem.asHeader(title));
        adapter.reorderSectionStart();

        int dividerIndex = 0;
        for (int id : ids) {
            if (id == MainMenuItem.DIVIDER.getId()) {
                if (reorderable) {
                    while (stableDividerIds.size() <= dividerIndex) {
                        stableDividerIds.add(nextDividerId--);
                    }
                    items.add(createMenuItem(stableDividerIds.get(dividerIndex), null));
                } else {
                    items.add(createMenuItem(MainMenuItem.DIVIDER.getId(), null));
                }
                dividerIndex++;
                continue;
            }
            final MainMenuHelper.MenuItemInfo info = MainMenuHelper.describeItem(id);
            if (info != null) {
                items.add(createMenuItem(id, info));
            }
        }

        adapter.reorderSectionEnd();
        if (reorderable) {
            items.add(UItem.asButton(ID_ADD_DIVIDER, R.drawable.msg_add,
                    getString(R.string.MZMainMenuAddDivider)).accent());
        }
        adapter.whiteSectionEnd();
    }

    private UItem createMenuItem(int id, MainMenuHelper.MenuItemInfo info) {
        if (info == null) {
            return UItem.asButton(id, R.drawable.msg_block, getString(R.string.MZMainMenuDivider));
        }
        return UItem.asButton(id, info.iconRes(), info.text());
    }

    private View createIntensitySlider() {
        final AvatarCornersSeekBar slider = new AvatarCornersSeekBar(getContext(),
                value -> UtilsConfig.predictiveBackIntensity.setConfigInt(value),
                0, 200,
                getString(R.string.MZPredictiveBackIntensity),
                getString(R.string.MZPredictiveBackOff),
                getString(R.string.MZPredictiveBackMax));
        slider.setValueSuffix("%");
        slider.setValue(UtilsConfig.predictiveBackIntensity.Int());
        return slider;
    }


    private static final int[] LINK_IDS = {
            ID_TABLET_MODE, ID_BACK_ANIMATION, ID_PREDICTIVE_INTENSITY, ID_BOTTOM_NAVIGATION_BAR,
            ID_HIDE_TAB_TITLES, ID_HIDE_CONTACTS_TAB, ID_HIDE_MUSIC_TAB, ID_HIDE_CALLS_TAB, ID_HIDE_PROFILE_TAB,
            ID_DRAWER, ID_IMMERSIVE, ID_ALWAYS_DOWNLOADS, ID_ACCOUNTS_MENU,
            ID_FEED_TAB, ID_FEED_SOURCE, ID_NEWS_HIDE_ADS
    };
    private static final String[] LINK_KEYS = {
            "tabletMode", "backAnimation", "predictiveBackIntensity", "bottomNavigationBar",
            "MainTabsHideTitles", "MainTabsHideContacts", "MainTabsHideMusic", "MainTabsHideCallsSettings", "MainTabsHideProfile",
            "navigationDrawer", "immersiveDrawerAnimation", "AlwaysShowDownloadIcon", "AccountsInMenu",
            "showFeedTab", "feedSource", "hideNewsAds"
    };

    private static String linkKey(int id) {
        for (int i = 0; i < LINK_IDS.length; i++) {
            if (LINK_IDS[i] == id) {
                return LINK_KEYS[i];
            }
        }
        return null;
    }

    private static int linkId(String key) {
        for (int i = 0; i < LINK_KEYS.length; i++) {
            if (LINK_KEYS[i].equals(key)) {
                return LINK_IDS[i];
            }
        }
        return 0;
    }

    private boolean onItemLongClick(UItem item, View view, int position, float x, float y) {
        final String key = item == null ? null : linkKey(item.id);
        if (key == null) {
            return false;
        }
        SettingsRowMenu.show(this, view, String.format(Locale.US, "https://%s/%s?r=%s",
                getMessagesController().linkPrefix, SettingsHelper.linkPathFor("mzgram_navigation"), key));
        return true;
    }

    public void scrollToRow(String key, Runnable unknown) {
        final int id = linkId(key);
        final int position = id == 0 || listView == null ? -1 : listView.findPositionByItemId(id);
        if (position < 0) {
            if (unknown != null) {
                unknown.run();
            }
            return;
        }
        listView.highlightRow(() -> {
            listView.layoutManager.scrollToPositionWithOffset(position, dp(60));
            return position;
        });
    }

    private void onItemClick(UItem item, View view, int position, float x, float y) {
        final int id = item.id;

        if (id == ID_TABLET_MODE) {
            showChoice(getString(R.string.MZTabletMode), tabletModes(),
                    CoreConfig.tabletMode.Int(), which -> {
                        CoreConfig.tabletMode.setConfigInt(which);
                        update();
                    });
            return;
        }
        if (id == ID_BOTTOM_NAVIGATION_BAR) {
            showChoice(getString(R.string.MZBottomNavigationBarMode), bottomNavigationModes(),
                    MainTabsLayout.getBottomNavigationMode(), which -> {
                        MainTabsLayout.setBottomNavigationMode(which);
                        update();
                        if (getParentLayout() != null) {
                            getParentLayout().rebuildAllFragmentViews(false, false);
                        }
                    });
            return;
        }
        if (id == ID_BACK_ANIMATION) {
            showChoice(getString(R.string.MZBackAnimation), backAnimations(),
                    ExtConfig.INSTANCE.getBackAnimationStyle().Int(), which -> {
                        ExtConfig.INSTANCE.getBackAnimationStyle().setConfigInt(which);
                        if (which == BACK_ANIMATION_SPRING) {
                            MessagesController.getGlobalMainSettings().edit()
                                    .putBoolean("view_animations", true).apply();
                            SharedConfig.setAnimationsEnabled(true);
                        }
                        update();
                    });
            return;
        }
        if (id == ID_DRAWER) {
            AppearanceConfig.navigationDrawer.setConfigBool(!AppearanceConfig.navigationDrawer());
            if (getParentActivity() instanceof LaunchActivity launchActivity) {
                launchActivity.syncDrawerContainerEnabled();
            }
            getNotificationCenter().postNotificationName(NotificationCenter.mainUserInfoChanged);
            update();
            if (getParentLayout() != null) {
                getParentLayout().rebuildFragments(0);
            }
            return;
        }
        if (id == ID_IMMERSIVE) {
            AppearanceConfig.immersiveDrawerAnimation.setConfigBool(!AppearanceConfig.immersiveDrawerAnimation());
            update();
            return;
        }
        if (id == ID_HIDE_TAB_TITLES || id == ID_HIDE_CONTACTS_TAB
                || id == ID_HIDE_MUSIC_TAB
                || id == ID_HIDE_CALLS_TAB || id == ID_HIDE_PROFILE_TAB) {
            toggleMainTab(mainTabConfig(id));
            return;
        }
        if (id == ID_FEED_TAB) {
            FeedChoice.setTabShown(currentAccount, !AppearanceConfig.showFeedTab());
            update();
            return;
        }
        if (id == ID_FEED_SOURCE) {
            FeedChoice.showPicker(this, this::update);
            return;
        }
        if (id == ID_NEWS_HIDE_ADS) {
            AppearanceConfig.hideNewsAds.toggleConfigBool();
            FeedChoice.notifyTabs(currentAccount);
            update();
            return;
        }
        if (id == ID_FEED_SETTINGS) {
            FeedChoice.presentSettings(this);
            return;
        }
        if (id == ID_ACCOUNTS_MENU) {
            ExtConfig.INSTANCE.getAccountsInMenu().toggleConfigBool();
            update();
            return;
        }
        if (id == ID_ALWAYS_DOWNLOADS) {
            ConfigItem downloads = ExtConfig.INSTANCE.getAlwaysShowDownloadIcon();
            downloads.setConfigBool(!downloads.Bool());
            update();
            getNotificationCenter().postNotificationName(NotificationCenter.onDownloadingFilesChanged);
            return;
        }
        if (id == ID_ADD_DIVIDER) {
            stableDividerIds.add(nextDividerId--);
            final ArrayList<Integer> layout = MainMenuLayout.getLayoutMutable();
            layout.add(MainMenuItem.DIVIDER.getId());
            MainMenuLayout.save(layout, MainMenuLayout.getHiddenItems());
            update();
            return;
        }

        if (id <= DIVIDER_ID_BASE) {
            final int index = stableDividerIds.indexOf(id);
            if (index < 0) {
                return;
            }
            final ArrayList<Integer> layout = MainMenuLayout.getLayoutMutable();
            int seen = 0;
            for (int i = 0; i < layout.size(); i++) {
                if (layout.get(i) == MainMenuItem.DIVIDER.getId()) {
                    if (seen == index) {
                        stableDividerIds.remove(index);
                        layout.remove(i);
                        MainMenuLayout.save(layout, MainMenuLayout.getHiddenItems());
                        update();
                        return;
                    }
                    seen++;
                }
            }
            return;
        }

        toggleMenuItem(id);
    }

    private void toggleMenuItem(int id) {
        final ArrayList<Integer> layout = MainMenuLayout.getLayoutMutable();
        final ArrayList<Integer> hidden = MainMenuLayout.getHiddenItemsMutable();

        if (id == MainMenuItem.DIVIDER.getId()) {
            hidden.remove(Integer.valueOf(id));
            MainMenuLayout.save(layout, hidden);
            update();
            return;
        }

        if (id == MainMenuItem.SETTINGS.getId() && layout.contains(id) && !hasBottomTabs()) {
            BulletinFactory.of(this)
                    .createErrorBulletin(getString(R.string.MZMainMenuRemoveSettingsInfo))
                    .show();
            return;
        }

        if (layout.contains(Integer.valueOf(id))) {
            layout.remove(Integer.valueOf(id));
            if (!hidden.contains(Integer.valueOf(id))) {
                hidden.add(0, id);
            }
        } else if (hidden.contains(Integer.valueOf(id))) {
            hidden.remove(Integer.valueOf(id));
            layout.add(id);
        }
        MainMenuLayout.save(layout, hidden);
        update();
    }

    @Override
    public void onResume() {
        super.onResume();
        // back from the feed's own settings, where the same choices are
        if (listView != null && listView.adapter != null) {
            listView.adapter.update(false);
        }
    }

    private void onReordered(int section, ArrayList<UItem> reordered) {
        final ArrayList<Integer> ids = new ArrayList<>(reordered.size());
        for (UItem item : reordered) {
            ids.add(item.id <= DIVIDER_ID_BASE ? MainMenuItem.DIVIDER.getId() : item.id);
        }
        if (section == 0) {
            stableDividerIds.clear();
            for (UItem item : reordered) {
                if (item.id <= DIVIDER_ID_BASE) {
                    stableDividerIds.add(item.id);
                }
            }
            MainMenuLayout.save(ids, MainMenuLayout.getHiddenItems());
        } else {
            MainMenuLayout.save(MainMenuLayout.getLayout(), ids);
        }
        updateResetButtonVisibility(true);
        getNotificationCenter().postNotificationName(NotificationCenter.mainUserInfoChanged);
    }


    private void update() {
        if (listView != null && listView.adapter != null) {
            listView.adapter.update(true);
        }
        updateResetButtonVisibility(true);
        getNotificationCenter().postNotificationName(NotificationCenter.mainUserInfoChanged);
    }

    private void showChoice(String title, CharSequence[] options, int selected,
                            Utilities.Callback<Integer> onSelected) {
        if (getParentActivity() == null) {
            return;
        }
        showDialog(org.mzgram.settings.utils.MZChoice.create(getParentActivity(), title, options, selected,
                (dialog, which) -> onSelected.run(which)));
    }

    private static ConfigItem mainTabConfig(int id) {
        if (id == ID_HIDE_TAB_TITLES) {
            return ExtConfig.INSTANCE.getMainTabsHideTitles();
        } else if (id == ID_HIDE_CONTACTS_TAB) {
            return ExtConfig.INSTANCE.getMainTabsHideContacts();
        } else if (id == ID_HIDE_MUSIC_TAB) {
            return ExtConfig.INSTANCE.getMainTabsHideMusic();
        } else if (id == ID_HIDE_CALLS_TAB) {
            return ExtConfig.INSTANCE.getMainTabsHideCallsSettings();
        }
        return ExtConfig.INSTANCE.getMainTabsHideProfile();
    }

    private void toggleMainTab(ConfigItem item) {
        item.setConfigBool(!item.Bool());
        update();
        if (getParentLayout() != null) {
            getParentLayout().rebuildFragments(0);
        }
    }

    private boolean hasBottomTabs() {
        return MainTabsLayout.isBottomNavigationVisible();
    }

    private CharSequence[] tabletModes() {
        return new CharSequence[]{
                getString(R.string.MZTabletModeAuto),
                getString(R.string.MZTabletModeOn),
                getString(R.string.MZTabletModeOff),
        };
    }

    private CharSequence[] bottomNavigationModes() {
        return new CharSequence[]{
                getString(R.string.MZBottomNavigationModeShow),
                getString(R.string.MZBottomNavigationModeHide),
                getString(R.string.MZBottomNavigationModeFloating),
        };
    }

    private static final int BACK_ANIMATION_SPRING = 1;
    private static final int BACK_ANIMATION_PREDICTIVE = 2;

    private CharSequence[] backAnimations() {
        if (android.os.Build.VERSION.SDK_INT < 34) {
            return new CharSequence[]{
                    getString(R.string.MZBackAnimationClassic),
                    getString(R.string.MZBackAnimationSpring),
                    getString(R.string.MZBackAnimationPredictive),
            };
        }
        return new CharSequence[]{
                getString(R.string.MZBackAnimationClassic),
                getString(R.string.MZBackAnimationSpring),
                getString(R.string.MZBackAnimationPredictive),
                getString(R.string.MZBackAnimationSlide),
        };
    }

    private static int clamp(int value, int size) {
        return value < 0 || value >= size ? 0 : value;
    }
}
