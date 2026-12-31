/*
 * This is the source code of MZGram for Android,
 * a fork of Telegram for Android.
 */

package org.mzgram.ux.android.animator;

import android.view.animation.Interpolator;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.mzgram.ux.core.lambda.FutureFloat;
import org.mzgram.ux.core.lambda.FutureInt;

public class ColorAnimator extends AtomicAnimator<ColorAnimator.FutureColor> implements FutureInt {
  public interface FutureColor extends FutureFloat, FutureInt {
    @Override
    default float getFloatValue () {
      return Float.intBitsToFloat(getIntValue());
    }
  }
  public ColorAnimator (Target<FutureColor> target, Interpolator interpolator, long duration, @NonNull FutureColor currentValue) {
    super(target, interpolator, duration, currentValue);
  }

  @Override
  protected float interpolate (FutureFloat fromValue, FutureColor toValue, float factor) {
    return Float.intBitsToFloat(
      ColorUtils.blendARGB(
        Float.floatToRawIntBits(fromValue.getFloatValue()),
        toValue.getIntValue(),
        factor
      )
    );
  }

  @Override
  public int getIntValue () {
    return Float.floatToRawIntBits(getFloatValue());
  }
}
