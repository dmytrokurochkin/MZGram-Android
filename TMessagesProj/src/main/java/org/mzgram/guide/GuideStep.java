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

    /** A card that asks to start or skip, before the first step; also the last "where to find it" card. */
    static final int SCREEN_WELCOME = 0;
    static final int SCREEN_CHATS = 1;
    static final int SCREEN_SETTINGS = 2;
    static final int SCREEN_MZGRAM = 3;
    /** Every step of a guide to one settings screen. */
    static final int SCREEN_SECTION = 4;

    final int screen;
    final int titleRes;
    final int textRes;
    /** A title and text put together at run time; when set, they are used instead of the resources. */
    @Nullable
    final CharSequence title;
    @Nullable
    final CharSequence text;
    /** The picture on a welcome-like card; 0 is the MZGram logo. */
    final int iconRes;
    @Nullable
    final Finder finder;
    @Nullable
    final Runnable onNext;

    GuideStep(int screen, int titleRes, int textRes, @Nullable Finder finder, @Nullable Runnable onNext) {
        this.screen = screen;
        this.titleRes = titleRes;
        this.textRes = textRes;
        this.title = null;
        this.text = null;
        this.iconRes = 0;
        this.finder = finder;
        this.onNext = onNext;
    }

    GuideStep(int screen, CharSequence title, CharSequence text, int iconRes, @Nullable Finder finder) {
        this.screen = screen;
        this.titleRes = 0;
        this.textRes = 0;
        this.title = title;
        this.text = text;
        this.iconRes = iconRes;
        this.finder = finder;
        this.onNext = null;
    }
}
