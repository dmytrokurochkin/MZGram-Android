/*
 * This is the source code of MZGram for Android,
 * a fork of Telegram for Android.
 */

package org.mzgram.ux.android.animator;

public interface Animatable {
  void finishAnimation (boolean applyFutureState);
  boolean applyAnimation (float factor);

  default boolean hasChanges () { return false; }
  default void prepareChanges () { }
  default void applyChanges () { }
}
