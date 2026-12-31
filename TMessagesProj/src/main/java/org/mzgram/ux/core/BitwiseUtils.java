/*
 * This is the source code of MZGram for Android,
 * a fork of Telegram for Android.
 */

package org.mzgram.ux.core;

public final class BitwiseUtils {
  private BitwiseUtils () { }

  public static boolean hasFlag (int flags, int flag) {
    return (flags & flag) != 0;
  }

  public static boolean hasFlag (long flags, long flag) {
    return (flags & flag) != 0;
  }

  public static boolean flagChanged (long flags, long oldFlags, long flag) {
    return (flags & flag) != (oldFlags & flag);
  }

  public static boolean hasAllFlags (int flags, int flag) {
    return (flags & flag) == flag;
  }

  public static boolean hasAllFlags (long flags, long flag) {
    return (flags & flag) == flag;
  }

  public static int setFlag (int flags, int flag, boolean enabled) {
    if (enabled) {
      flags |= flag;
    } else {
      flags &= ~flag;
    }
    return flags;
  }

  public static long setFlag (long flags, long flag, boolean enabled) {
    if (enabled) {
      flags |= flag;
    } else {
      flags &= ~flag;
    }
    return flags;
  }

  public static int optional (int flag, boolean condition) {
    return condition ? flag : 0;
  }
}
