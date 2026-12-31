/*
 * This is the source code of MZGram for Android,
 * a fork of Telegram for Android.
 */

package org.mzgram.ux.core.reference;

import androidx.annotation.NonNull;

import java.lang.ref.Reference;
import java.lang.ref.WeakReference;

public interface ReferenceCreator<T> {
  default Reference<T> newReference (@NonNull T item) {
    return new WeakReference<>(item);
  }
}
