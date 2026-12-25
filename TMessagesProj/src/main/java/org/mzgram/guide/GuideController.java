package org.mzgram.guide;

import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import org.mzgram.appearance.MaterialChoice;
import org.mzgram.appearance.MaterialChoiceActivity;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.INavigationLayout;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.MainTabsActivity;

import java.util.ArrayList;
import java.util.List;

/**
 * Runs the MZGram tour: offers it on the chat list until the person starts or skips it, moves
 * from step to step, waits for each screen to settle and takes the overlay away at the end.
 * The first visit to a screen with a guide asks the same way: start or skip, never a quiet note.
 */
public final class GuideController {

    /** The welcome card was answered: the tour was started or skipped. */
    private static final String PREF_OFFERED = "mz_guide_welcome";
    /** A guide to one screen was finished: its row on the Guide screen gets a check. */
    private static final String PREF_DONE = "mz_guide_done_";
    /** The first-visit card of a screen was answered, or its guide was opened with "?". */
    private static final String PREF_ASKED = "mz_guide_asked_";
    private static final long SECTION_OFFER_DELAY_MS = 450;
    private static final long OFFER_DELAY_MS = 1200;
    private static final long POLL_MS = 80;
    private static final long WAIT_LIMIT_MS = 2000;

    private static GuideOverlayView overlay;
    private static List<GuideStep> steps;
    private static int index = -1;
    private static boolean offerPending;
    /** The guide to one screen that is running, or null for the main tour. */
    private static String sectionId;
    /** The screen of that guide while only its first-visit card is up: the steps are built on Start. */
    private static BaseFragment sectionScreen;
    /** The last card after skipping the tour: where to find the guides later. */
    private static boolean farewell;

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

    /** Called when the main chat list shows up; opens the look window when it is due and offers the tour once. */
    public static void maybeOffer(DialogsActivity fragment) {
        if (fragment == null || overlay != null || offerPending || AndroidUtilities.isTablet()) {
            return;
        }
        // The look window comes first: the tour then shows the app the way it will stay.
        if (!fragment.isMainDialogList() || wasOffered() && !MaterialChoice.isDue()) {
            return;
        }
        offerPending = true;
        AndroidUtilities.runOnUIThread(() -> {
            offerPending = false;
            if (!canOfferNow(fragment)) {
                return;
            }
            if (MaterialChoice.isDue()) {
                fragment.presentFragment(new MaterialChoiceActivity(true));
            } else if (!wasOffered()) {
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

    /** The "?" of a screen: the guide to the screen that is open, from its first step. */
    public static void startSection(String id, BaseFragment screen) {
        if (id == null || screen == null || overlay != null) {
            return;
        }
        List<GuideStep> list = buildSection(id, screen);
        if (list == null || list.isEmpty()) {
            return;
        }
        markAsked(id);
        start(list, 0, id);
    }

    private static List<GuideStep> buildSection(String id, BaseFragment screen) {
        try {
            return SectionGuides.steps(id, screen);
        } catch (Throwable t) {
            FileLog.e("mzGram: failed to build the guide " + id, t);
            return null;
        }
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
     * The first time a screen with a guide opens, a card in the middle of the dimmed screen asks
     * to start its guide or skip it, and lights up the "?" that brings the guide back any time.
     * It stays until answered. Only after the welcome card of the tour was answered, so a new
     * user never gets two offers at once.
     */
    public static void maybeOfferSection(BaseFragment screen, String id) {
        if (screen == null || id == null || overlay != null || !wasOffered() || wasAsked(id) || isDone(id)) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            if (overlay != null || wasAsked(id) || isDone(id) || screen.isRemovingFromStack() || screen.isPaused()
                    || LaunchActivity.getLastFragment() != screen || screen.getVisibleDialog() != null
                    || navigationBusy()) {
                return;
            }
            GuideStep intro;
            try {
                intro = SectionGuides.intro(id, screen);
            } catch (Throwable t) {
                FileLog.e("mzGram: failed to offer the guide " + id, t);
                return;
            }
            List<GuideStep> list = new ArrayList<>();
            list.add(intro);
            start(list, 0, id);
            if (overlay != null) {
                sectionScreen = screen;
            }
        }, SECTION_OFFER_DELAY_MS);
    }

    public static boolean isDone(String id) {
        return MessagesController.getGlobalMainSettings().getBoolean(PREF_DONE + id, false);
    }

    private static void markDone(String id) {
        MessagesController.getGlobalMainSettings().edit().putBoolean(PREF_DONE + id, true).apply();
    }

    private static boolean wasAsked(String id) {
        return MessagesController.getGlobalMainSettings().getBoolean(PREF_ASKED + id, false);
    }

    private static void markAsked(String id) {
        MessagesController.getGlobalMainSettings().edit().putBoolean(PREF_ASKED + id, true).apply();
    }

    public static boolean onBackPressed(boolean invoked) {
        if (overlay == null) {
            return false;
        }
        if (invoked) {
            if (farewell) {
                finish(true);
            } else {
                skip();
            }
        }
        return true;
    }

    public static void onDestroy() {
        AndroidUtilities.cancelRunOnUIThread(poll);
        GuideOverlayView view = overlay;
        overlay = null;
        index = -1;
        sectionId = null;
        sectionScreen = null;
        farewell = false;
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
        if (overlay != null || activity == null || activity.isFinishing()) {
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
                    // on a welcome-like card the left button is "Skip"
                    if (index == 0 && steps.get(0).screen == GuideStep.SCREEN_WELCOME) {
                        skip();
                    } else {
                        back();
                    }
                }

                @Override
                public void onSkip() {
                    skip();
                }
            });
            container.addView(overlay, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            hideOthersFromAccessibility(container, overlay);
            if (section == null && from > 0) {
                // started from the Guide screen: the welcome card is not needed any more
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
        if (index == 0 && step.screen == GuideStep.SCREEN_WELCOME && !farewell) {
            // the welcome card or the first-visit card of a screen was answered with Start
            if (sectionId == null) {
                markOffered();
            } else {
                markAsked(sectionId);
                if (sectionScreen != null) {
                    // built now, from the screen as it is after the person read the card
                    List<GuideStep> list = buildSection(sectionId, sectionScreen);
                    sectionScreen = null;
                    if (list == null || list.isEmpty()) {
                        finish(false);
                        return;
                    }
                    List<GuideStep> all = new ArrayList<>();
                    all.add(step);
                    all.addAll(list);
                    steps = all;
                }
            }
        }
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

    /** The first step that counts: the welcome-like card before a guide is not a step. */
    private static int firstStep() {
        return steps != null && !steps.isEmpty() && steps.get(0).screen == GuideStep.SCREEN_WELCOME && !farewell ? 1 : 0;
    }

    private static boolean canGoBack(int i) {
        return !farewell && i > firstStep() && steps.get(i - 1).screen == steps.get(i).screen;
    }

    /**
     * "Skip" anywhere, or the system back. Skipping the tour leaves one more card that shows
     * where the guides wait, so the choice is never lost in a note that slides away.
     */
    private static void skip() {
        if (overlay == null) {
            return;
        }
        if (sectionId == null && !farewell) {
            markOffered();
            farewell = true;
            steps = GuideTour.farewell();
            showStep(0);
            return;
        }
        finish(false);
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
        sectionScreen = null;
        farewell = false;
        if (section == null) {
            markOffered();
        } else {
            markAsked(section);
            if (completed) {
                markDone(section);
            }
        }
        restoreAccessibility();
        view.dismiss(() -> {
            if (view.getParent() instanceof ViewGroup) {
                ((ViewGroup) view.getParent()).removeView(view);
            }
        });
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
        // the welcome-like card before a guide is not counted as a step
        int first = firstStep();
        int number = index - first + 1;
        int total = steps.size() - first;
        CharSequence back;
        CharSequence nextText;
        if (farewell) {
            back = null;
            nextText = LocaleController.getString(R.string.MZGuideGotIt);
        } else if (welcome) {
            back = LocaleController.getString(R.string.MZGuideSkip);
            nextText = LocaleController.getString(sectionId != null ? R.string.MZGuideIntroStart : R.string.MZGuideStart);
        } else {
            back = canGoBack(index) ? LocaleController.getString(R.string.MZGuideBack) : null;
            nextText = LocaleController.getString(index + 1 >= steps.size() ? R.string.MZGuideDone : R.string.MZGuideNext);
        }
        CharSequence title = step.title != null ? step.title : LocaleController.getString(step.titleRes);
        CharSequence text;
        if (target != null && target.textRes != 0) {
            text = LocaleController.getString(target.textRes);
        } else {
            text = step.text != null ? step.text : LocaleController.getString(step.textRes);
        }
        overlay.showCard(number, total, title, text, back, nextText, welcome, step.iconRes);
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
