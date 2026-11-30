package org.mzgram.guide;

import android.view.View;

import org.mzgram.settings.AboutHeaderCell;
import org.mzgram.settings.MZGramSettingsActivity;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.MainTabsActivity;
import org.telegram.ui.SettingsActivity;

import java.util.ArrayList;
import java.util.List;

/** The steps of the MZGram tour, in order. Step 0 is the welcome card. */
final class GuideTour {

    private GuideTour() {
    }

    static List<GuideStep> build() {
        List<GuideStep> steps = new ArrayList<>();

        steps.add(new GuideStep(GuideStep.SCREEN_WELCOME,
                R.string.MZGuideWelcomeTitle, R.string.MZGuideWelcomeText, null, null));

        steps.add(new GuideStep(GuideStep.SCREEN_CHATS,
                R.string.MZGuideSettingsTitle, R.string.MZGuideSettingsTabText,
                GuideTour::findSettingsEntry, GuideTour::openSettings));

        steps.add(new GuideStep(GuideStep.SCREEN_SETTINGS,
                R.string.MZGuideSearchTitle, R.string.MZGuideSearchText,
                () -> {
                    SettingsActivity settings = top(SettingsActivity.class);
                    if (settings == null) {
                        return null;
                    }
                    View search = settings.mzSearchButton();
                    return search != null && search.isShown() ? GuideStep.Target.round(search) : null;
                }, null));

        steps.add(new GuideStep(GuideStep.SCREEN_SETTINGS,
                R.string.MZGramPreferences, R.string.MZGuidePrefsText,
                () -> {
                    SettingsActivity settings = top(SettingsActivity.class);
                    if (settings == null) {
                        return null;
                    }
                    return GuideStep.Target.of(settings.mzPreferencesRow());
                },
                () -> {
                    SettingsActivity settings = top(SettingsActivity.class);
                    if (settings != null) {
                        settings.presentFragment(new MZGramSettingsActivity());
                    }
                }));

        steps.add(new GuideStep(GuideStep.SCREEN_MZGRAM,
                R.string.MZGuideCategoriesTitle, R.string.MZGuideCategoriesText,
                () -> {
                    MZGramSettingsActivity mz = top(MZGramSettingsActivity.class);
                    if (mz == null || mz.mzRevealRow("general") == null) {
                        return null;
                    }
                    List<View> rows = new ArrayList<>();
                    for (String key : new String[]{"general", "appearance", "chats", "ghostArchive", "plugins", "other"}) {
                        View row = mz.mzRowView(key);
                        if (row != null && row.isShown()) {
                            rows.add(row);
                        }
                    }
                    return rows.isEmpty() ? null : new GuideStep.Target(rows.toArray(new View[0]), 0, false);
                }, null));

        steps.add(new GuideStep(GuideStep.SCREEN_MZGRAM,
                R.string.MZGramGhostArchive, R.string.MZGuideGhostText,
                () -> {
                    MZGramSettingsActivity mz = top(MZGramSettingsActivity.class);
                    return mz == null ? null : GuideStep.Target.of(mz.mzRevealRow("ghostArchive"));
                }, null));

        steps.add(new GuideStep(GuideStep.SCREEN_MZGRAM,
                R.string.MZGuideUpdateTitle, R.string.MZGuideUpdateText,
                () -> {
                    MZGramSettingsActivity mz = top(MZGramSettingsActivity.class);
                    if (mz == null) {
                        return null;
                    }
                    View about = mz.mzRowView("about");
                    if (about == null || about.getTop() < 0) {
                        mz.mzRevealRow("about");
                        return null;
                    }
                    if (!(about instanceof AboutHeaderCell)) {
                        return null;
                    }
                    AboutHeaderCell cell = (AboutHeaderCell) about;
                    // The logo and the version line together, so the card never covers the version.
                    return new GuideStep.Target(new View[]{cell.getLogoView(), cell.getVersionView()}, 0, false);
                }, null));

        steps.add(new GuideStep(GuideStep.SCREEN_MZGRAM,
                R.string.MZGramGuide, R.string.MZGuideGuideText,
                () -> {
                    MZGramSettingsActivity mz = top(MZGramSettingsActivity.class);
                    return mz == null ? null : GuideStep.Target.of(mz.mzRevealRow("guide"));
                }, null));

        steps.add(new GuideStep(GuideStep.SCREEN_MZGRAM,
                R.string.MZGuideMessagesTitle, R.string.MZGuideMessagesText, null, null));

        return steps;
    }

    /**
     * The one card after skipping the tour: where the tour and the guides to each screen wait.
     * It lights up the next thing to tap on that way from the screen that is open.
     */
    static List<GuideStep> farewell() {
        String where = LocaleController.getString(R.string.Settings) + " → "
                + LocaleController.getString(R.string.MZGramPreferences) + " → "
                + LocaleController.getString(R.string.MZGramGuide);
        List<GuideStep> steps = new ArrayList<>();
        steps.add(new GuideStep(GuideStep.SCREEN_WELCOME,
                LocaleController.getString(R.string.MZGuideFarewellTitle),
                LocaleController.formatString(R.string.MZGuideFarewellText, where),
                R.drawable.msg_help, GuideTour::findGuideEntry));
        return steps;
    }

    private static GuideStep.Target findGuideEntry() {
        BaseFragment visible = LaunchActivity.getLastFragmentIncludeMainTabs();
        if (visible instanceof MZGramSettingsActivity) {
            View row = ((MZGramSettingsActivity) visible).mzRowView("guide");
            return row != null && row.isShown() && row.getTop() >= 0 ? GuideStep.Target.of(row) : noHole(0);
        }
        if (visible instanceof SettingsActivity) {
            View row = ((SettingsActivity) visible).mzPreferencesRow();
            return row != null && row.isShown() ? GuideStep.Target.of(row) : noHole(0);
        }
        BaseFragment last = LaunchActivity.getLastFragment();
        if (last instanceof MainTabsActivity) {
            View tab = ((MainTabsActivity) last).mzSettingsTab();
            if (tab != null && tab.isShown()) {
                return GuideStep.Target.of(tab);
            }
        }
        return noHole(0);
    }

    // ---- step 1: where Settings are ----

    private static GuideStep.Target findSettingsEntry() {
        BaseFragment last = LaunchActivity.getLastFragment();
        if (last instanceof MainTabsActivity) {
            View tab = ((MainTabsActivity) last).mzSettingsTab();
            if (tab != null) {
                return GuideStep.Target.of(tab);
            }
        }
        BaseFragment visible = LaunchActivity.getLastFragmentIncludeMainTabs();
        if (!(visible instanceof DialogsActivity)) {
            return null;
        }
        ActionBar actionBar = visible.getActionBar();
        View menu = actionBar == null ? null : actionBar.getBackButton();
        String openMenu = LocaleController.getString(R.string.AccDescrOpenMenu);
        if (menu != null && menu.isShown() && menu.getContentDescription() != null
                && openMenu.contentEquals(menu.getContentDescription())) {
            return new GuideStep.Target(new View[]{menu}, R.string.MZGuideSettingsMenuText, true);
        }
        return noHole(R.string.MZGuideSettingsOpenText);
    }

    private static void openSettings() {
        BaseFragment last = LaunchActivity.getLastFragment();
        if (last instanceof MainTabsActivity) {
            View tab = ((MainTabsActivity) last).mzSettingsTab();
            if (tab != null) {
                tab.performClick();
                return;
            }
        }
        BaseFragment visible = LaunchActivity.getLastFragmentIncludeMainTabs();
        if (visible != null) {
            visible.presentFragment(new SettingsActivity());
        }
    }

    // ---- helpers ----

    private static GuideStep.Target noHole(int textRes) {
        return new GuideStep.Target(new View[0], textRes, false);
    }

    @SuppressWarnings("unchecked")
    private static <T extends BaseFragment> T top(Class<T> type) {
        BaseFragment fragment = LaunchActivity.getLastFragmentIncludeMainTabs();
        return type.isInstance(fragment) ? (T) fragment : null;
    }
}
