package org.mzgram.guide;

import android.view.View;

import androidx.annotation.Nullable;

/** One card of the MZGram tour: what it says, what it points at, and what Next does. */
final class GuideStep {

    /** What a step points at. A finder may pick another text when the usual place is missing. */
    static final class Target {
        final View[] views;
        final int textRes;
        final boolean round;

        Target(View[] views, int textRes, boolean round) {
            this.views = views;
            this.textRes = textRes;
            this.round = round;
        }

        static Target of(View view) {
            return view == null ? null : new Target(new View[]{view}, 0, false);
        }

        static Target round(View view) {
            return view == null ? null : new Target(new View[]{view}, 0, true);
        }

        static Target group(View[] views) {
            return views == null || views.length == 0 ? null : new Target(views, 0, false);
        }
    }

    interface Finder {
        @Nullable
        Target find();
    }

    static final int SCREEN_WELCOME = 0;
    static final int SCREEN_CHATS = 1;
    static final int SCREEN_SETTINGS = 2;
    static final int SCREEN_MZGRAM = 3;
    /** Every step of a guide to one settings screen. */
    static final int SCREEN_SECTION = 4;

    final int screen;
    final int titleRes;
    final int textRes;
    @Nullable
    final Finder finder;
    @Nullable
    final Runnable onNext;

    GuideStep(int screen, int titleRes, int textRes, @Nullable Finder finder, @Nullable Runnable onNext) {
        this.screen = screen;
        this.titleRes = titleRes;
        this.textRes = textRes;
        this.finder = finder;
        this.onNext = onNext;
    }
}
