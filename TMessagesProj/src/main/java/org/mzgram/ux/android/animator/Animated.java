/*
 * This is the source code of MZGram for Android,
 * a fork of Telegram for Android.
 */

package org.mzgram.ux.android.animator;

import android.view.View;

import org.mzgram.ux.android.ViewUtils;

public interface Animated {
  default void runOnceViewBecomesReady (View view, Runnable action) {
    ViewUtils.runJustBeforeBeingDrawn(view, action);
  }
}
