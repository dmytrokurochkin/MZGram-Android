package org.mzgram.guide;

import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.INavigationLayout;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.MainTabsActivity;

import java.util.ArrayList;
import java.util.List;

/**
 * Runs the MZGram tour: offers it once on the chat list, moves from step to step,
 * waits for each screen to settle and takes the overlay away at the end.
 */
public final class GuideController {

    private static final String PREF_OFFERED = "mz_guide_offered";
    /** A guide to one screen was finished: its row on the Guide screen gets a check. */
    private static final String PREF_DONE = "mz_guide_done_";
    /** The one-time "a short guide is here" note of a screen was shown or its guide was run. */
    private static final String PREF_HINTED = "mz_guide_hinted_";
    private static final long HINT_DELAY_MS = 700;
    private static final long OFFER_DELAY_MS = 1500;
    private static final long POLL_MS = 80;
    private static final long WAIT_LIMIT_MS = 2000;

    private static GuideOverlayView overlay;
    private static List<GuideStep> steps;
    private static int index = -1;
    private static boolean offerPending;
    /** The guide to one screen that is running, or null for the main tour. */
    private static String sectionId;

    private static final RectF lastRect = new RectF();
    private static boolean lastRectValid;
    private static long waitStart;
    private static final Runnable poll = GuideController::poll;

    private static final List<View> hiddenForAccessibility = new ArrayList<>();
    private static final List<Integer> hiddenModes = new ArrayList<>();

    private GuideController() {
    }

    public static boolean isActive() {
        return overlay != null;
    }

    // ---- entry points ----

    /** Called when the main chat list shows up; offers the tour once. */
    public static void maybeOffer(DialogsActivity fragment) {
        if (fragment == null || overlay != null || offerPending || AndroidUtilities.isTablet()) {
            return;
        }
        if (!fragment.isMainDialogList() || wasOffered()) {
            return;
        }
        offerPending = true;
        AndroidUtilities.runOnUIThread(() -> {
            offerPending = false;
            if (canOfferNow(fragment)) {
                start(GuideTour.build(), 0, null);
            }
        }, OFFER_DELAY_MS);
    }

    /** "Start the tour" on the Guide screen: back to the chat list, then step 1. */
    public static void startFromGuideScreen() {
        LaunchActivity activity = LaunchActivity.instance;
        if (activity == null || overlay != null) {
            return;
        }
        INavigationLayout layout = activity.getActionBarLayout();
        if (layout != null) {
            List<BaseFragment> stack = layout.getFragmentStack();
            while (stack.size() > 2) {
                layout.removeFragmentFromStack(stack.get(1));
            }
            if (stack.size() == 2) {
                layout.closeLastFragment(true);
            }
            if (!stack.isEmpty() && stack.get(0) instanceof MainTabsActivity) {
                ((MainTabsActivity) stack.get(0)).mzShowChats();
            }
        }
        start(GuideTour.build(), 1, null);
    }

    // ---- guides to one screen ----

    /** The "?" of a screen, or "Show" on its note: the guide to the screen that is open. */
    public static void startSection(String id, BaseFragment screen) {
        if (id == null || screen == null || overlay != null) {
            return;
        }
        List<GuideStep> list;
        try {
            list = SectionGuides.steps(id, screen);
        } catch (Throwable t) {
            FileLog.e("mzGram: failed to build the guide " + id, t);
            return;
        }
        if (list == null || list.isEmpty()) {
            return;
        }
        markHinted(id);
        start(list, 0, id);
    }

    /** A row on the Guide screen: opens the screen of the guide and runs it once the screen is in place. */
    public static void openSection(BaseFragment from, String id) {
        if (from == null || overlay != null) {
            return;
        }
        BaseFragment screen = SectionGuides.create(id);
        if (screen == null || !from.presentFragment(screen)) {
            return;
        }
        final long started = SystemClock.elapsedRealtime();
        AndroidUtilities.runOnUIThread(new Runnable() {
            @Override
            public void run() {
                View root = screen.getFragmentView();
                boolean ready = LaunchActivity.getLastFragment() == screen && !navigationBusy()
                        && root != null && root.getHeight() > 0;
                if (ready) {
                    startSection(id, screen);
                } else if (SystemClock.elapsedRealtime() - started < 3000 && !screen.isRemovingFromStack()) {
                    AndroidUtilities.runOnUIThread(this, POLL_MS);
                }
            }
        }, POLL_MS);
    }

    /**
     * The first time a screen with a guide opens, a short note offers the guide. Only after the
     * main tour was offered, so a new user never gets two offers at once.
     */
    public static void maybeHintSection(BaseFragment screen, String id) {
        if (screen == null || id == null || overlay != null || !wasOffered() || wasHinted(id) || isDone(id)) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            if (overlay != null || wasHinted(id) || screen.isRemovingFromStack() || screen.isPaused()
                    || LaunchActivity.getLastFragment() != screen || screen.getVisibleDialog() != null) {
                return;
            }
            markHinted(id);
            try {
                BulletinFactory.of(screen).createSimpleBulletin(R.raw.info,
                        LocaleController.getString(R.string.MZGuideScreenHint),
                        LocaleController.getString(R.string.MZGuideScreenHintShow),
                        () -> startSection(id, screen)).setDuration(Bulletin.DURATION_PROLONG).show();
            } catch (Throwable t) {
                FileLog.e(t);
            }
        }, HINT_DELAY_MS);
    }

    public static boolean isDone(String id) {
        return MessagesController.getGlobalMainSettings().getBoolean(PREF_DONE + id, false);
    }

    private static void markDone(String id) {
        MessagesController.getGlobalMainSettings().edit().putBoolean(PREF_DONE + id, true).apply();
    }

    private static boolean wasHinted(String id) {
        return MessagesController.getGlobalMainSettings().getBoolean(PREF_HINTED + id, false);
    }

    private static void markHinted(String id) {
        MessagesController.getGlobalMainSettings().edit().putBoolean(PREF_HINTED + id, true).apply();
    }

    public static boolean onBackPressed(boolean invoked) {
        if (overlay == null) {
            return false;
        }
        if (invoked) {
            finish(false);
        }
        return true;
    }

    public static void onDestroy() {
        AndroidUtilities.cancelRunOnUIThread(poll);
        GuideOverlayView view = overlay;
        overlay = null;
        index = -1;
        sectionId = null;
        restoreAccessibility();
        if (view != null && view.getParent() instanceof ViewGroup) {
            ((ViewGroup) view.getParent()).removeView(view);
        }
    }

    // ---- offer checks ----

    private static boolean wasOffered() {
        return MessagesController.getGlobalMainSettings().getBoolean(PREF_OFFERED, false);
    }

    private static void markOffered() {
        MessagesController.getGlobalMainSettings().edit().putBoolean(PREF_OFFERED, true).apply();
    }

    private static boolean canOfferNow(DialogsActivity fragment) {
        LaunchActivity activity = LaunchActivity.instance;
        if (overlay != null || wasOffered() || activity == null || activity.isFinishing()) {
            return false;
        }
        if (fragment.getParentActivity() != activity || fragment.isPaused() || !activity.hasWindowFocus()) {
            return false;
        }
        if (LaunchActivity.getLastFragmentIncludeMainTabs() != fragment) {
            return false;
        }
        BaseFragment last = LaunchActivity.getLastFragment();
        if (fragment.getVisibleDialog() != null || last != null && last.getVisibleDialog() != null) {
            return false;
        }
        if (SharedConfig.isWaitingForPasscodeEnter) {
            return false;
        }
        if (!UserConfig.getInstance(fragment.getCurrentAccount()).isClientActivated()) {
            return false;
        }
        if (fragment.getActionBar() != null && fragment.getActionBar().isSearchFieldVisible()) {
            return false;
        }
        INavigationLayout layout = activity.getActionBarLayout();
        return layout == null || !layout.isTransitionAnimationInProgress();
    }

    // ---- running ----

    private static void start(List<GuideStep> list, int from, String section) {
        LaunchActivity activity = LaunchActivity.instance;
        if (activity == null || overlay != null) {
            return;
        }
        FrameLayout container = activity.getMainContainerFrameLayout();
        if (container == null) {
            return;
        }
        try {
            steps = list;
            sectionId = section;
            overlay = new GuideOverlayView(activity, new GuideOverlayView.Callback() {
                @Override
                public void onNext() {
                    next();
                }

                @Override
                public void onBack() {
                    if (index == 0 && sectionId == null) {
                        finish(false);
                    } else {
                        back();
                    }
                }

                @Override
                public void onSkip() {
                    finish(false);
                }
            });
            container.addView(overlay, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            hideOthersFromAccessibility(container, overlay);
            if (section == null) {
                markOffered();
            }
            overlay.appear();
            showStep(from);
        } catch (Throwable t) {
            FileLog.e("mzGram: failed to start the guide", t);
            onDestroy();
        }
    }

    private static void next() {
        if (overlay == null || !overlay.isCardShown()) {
            return;
        }
        GuideStep step = steps.get(index);
        if (index + 1 >= steps.size()) {
            finish(true);
            return;
        }
        if (step.onNext != null) {
            overlay.closeHole();
            try {
                step.onNext.run();
            } catch (Throwable t) {
                FileLog.e("mzGram: guide step action failed", t);
            }
        }
        showStep(index + 1);
    }

    private static void back() {
        if (overlay == null || !overlay.isCardShown() || !canGoBack(index)) {
            return;
        }
        showStep(index - 1);
    }

    private static boolean canGoBack(int i) {
        int first = sectionId != null ? 0 : 1;
        return i > first && steps.get(i - 1).screen == steps.get(i).screen;
    }

    private static void finish(boolean completed) {
        GuideOverlayView view = overlay;
        if (view == null) {
            return;
        }
        AndroidUtilities.cancelRunOnUIThread(poll);
        String section = sectionId;
        overlay = null;
        index = -1;
        sectionId = null;
        if (section == null) {
            markOffered();
        } else if (completed) {
            markDone(section);
        }
        restoreAccessibility();
        view.dismiss(() -> {
            if (view.getParent() instanceof ViewGroup) {
                ((ViewGroup) view.getParent()).removeView(view);
            }
        });
        if (!completed && section == null) {
            showLaterHint();
        }
    }

    private static void showLaterHint() {
        BaseFragment fragment = LaunchActivity.getLastFragmentIncludeMainTabs();
        if (fragment == null) {
            return;
        }
        String where = LocaleController.getString(R.string.MZGramPreferences) + " → " + LocaleController.getString(R.string.MZGramGuide);
        try {
            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.info,
                    LocaleController.formatString(R.string.MZGuideLater, where)).show();
        } catch (Throwable t) {
            FileLog.e(t);
        }
    }

    // ---- showing one step ----

    private static void showStep(int i) {
        if (overlay == null) {
            return;
        }
        index = i;
        overlay.hideCard();
        lastRectValid = false;
        waitStart = SystemClock.elapsedRealtime();
        AndroidUtilities.cancelRunOnUIThread(poll);
        AndroidUtilities.runOnUIThread(poll, steps.get(i).finder == null ? 140 : POLL_MS);
    }

    private static void poll() {
        if (overlay == null || index < 0) {
            return;
        }
        GuideStep step = steps.get(index);
        if (step.finder == null) {
            present(step, null);
            return;
        }
        boolean timeUp = SystemClock.elapsedRealtime() - waitStart > WAIT_LIMIT_MS;
        GuideStep.Target target = null;
        if (!navigationBusy()) {
            try {
                target = step.finder.find();
            } catch (Throwable t) {
                FileLog.e("mzGram: guide target lookup failed", t);
            }
            if (target != null) {
                if (target.views.length == 0) {
                    present(step, target);
                    return;
                }
                RectF rect = new RectF();
                if (overlay.measure(target.views, rect)) {
                    if (lastRectValid && rect.equals(lastRect)) {
                        present(step, target);
                        return;
                    }
                    lastRect.set(rect);
                    lastRectValid = true;
                } else {
                    target = null;
                }
            }
        }
        if (timeUp) {
            present(step, target);
            return;
        }
        AndroidUtilities.runOnUIThread(poll, POLL_MS);
    }

    private static boolean navigationBusy() {
        LaunchActivity activity = LaunchActivity.instance;
        INavigationLayout layout = activity == null ? null : activity.getActionBarLayout();
        return layout != null && layout.isTransitionAnimationInProgress();
    }

    private static void present(GuideStep step, GuideStep.Target target) {
        if (overlay == null) {
            return;
        }
        boolean welcome = step.screen == GuideStep.SCREEN_WELCOME;
        if (target != null && target.views.length > 0) {
            overlay.setTarget(target.views, target.round);
        } else {
            overlay.setTarget(null, false);
        }
        int textRes = target != null && target.textRes != 0 ? target.textRes : step.textRes;
        // the main tour does not count its welcome card; a guide to one screen has none
        int number = sectionId != null ? index + 1 : index;
        int total = sectionId != null ? steps.size() : steps.size() - 1;
        CharSequence back;
        CharSequence nextText;
        if (welcome) {
            back = LocaleController.getString(R.string.MZGuideNotNow);
            nextText = LocaleController.getString(R.string.MZGuideStart);
        } else {
            back = canGoBack(index) ? LocaleController.getString(R.string.MZGuideBack) : null;
            nextText = LocaleController.getString(index + 1 >= steps.size() ? R.string.MZGuideDone : R.string.MZGuideNext);
        }
        overlay.showCard(number, total, LocaleController.getString(step.titleRes), LocaleController.getString(textRes),
                back, nextText, welcome);
    }

    // ---- accessibility ----

    private static void hideOthersFromAccessibility(ViewGroup container, View keep) {
        restoreAccessibility();
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            if (child == keep) {
                continue;
            }
            hiddenForAccessibility.add(child);
            hiddenModes.add(child.getImportantForAccessibility());
            child.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
    }

    private static void restoreAccessibility() {
        for (int i = 0; i < hiddenForAccessibility.size(); i++) {
            hiddenForAccessibility.get(i).setImportantForAccessibility(hiddenModes.get(i));
        }
        hiddenForAccessibility.clear();
        hiddenModes.clear();
    }
}
