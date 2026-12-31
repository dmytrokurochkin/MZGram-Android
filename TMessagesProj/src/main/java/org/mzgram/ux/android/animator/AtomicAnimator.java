/*
 * This is the source code of MZGram for Android,
 * a fork of Telegram for Android.
 */

package org.mzgram.ux.android.animator;

import android.view.animation.Interpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;

import org.mzgram.ux.core.lambda.FutureFloat;

public class AtomicAnimator<AtomicValue extends FutureFloat> implements FutureFloat {
  private static class TemporaryValue<AtomicValue extends FutureFloat> implements FutureFloat {
    private final AtomicAnimator<AtomicValue> animator;
    private final FutureFloat fromValue;
    private final AtomicValue toValue;
    private final float factor;
    public TemporaryValue (AtomicAnimator<AtomicValue> animator, FutureFloat fromValue, AtomicValue toValue, float factor) {
      this.animator = animator;
      this.fromValue = fromValue;
      this.toValue = toValue;
      this.factor = factor;
    }
    @Override
    public float getFloatValue () {
      return animator.interpolate(
        fromValue,
        toValue,
        factor
      );
    }
  }

  public interface Target<AtomicValue extends FutureFloat> {
    void onAtomicValueUpdate (AtomicAnimator<AtomicValue> animator, float newValue);
  }

  private final @NonNull Target<AtomicValue> target;

  private @NonNull FutureFloat currentValue;
  private @Nullable AtomicValue futureValue;
  private final @NonNull FactorAnimator animator;
  public AtomicAnimator (@NonNull Target<AtomicValue> target, Interpolator interpolator, long duration, @NonNull AtomicValue currentValue) {
    this.target = target;
    this.currentValue = currentValue;
    this.lastNotifiedValue = currentValue.getFloatValue();
    this.animator = new FactorAnimator(0, new FactorAnimator.Target() {
      @Override
      public void onFactorChanged (int id, float factor, float fraction, FactorAnimator callee) {
        notifyValueChanged(false);
      }

      @Override
      public void onFactorChangeFinished (int id, float finalFactor, FactorAnimator callee) {
        applyCurrentValue(true);
      }
    }, interpolator, duration);
  }
  protected void applyCurrentValue (boolean forceApplyFuture) {
    if (futureValue != null) {
      float factor = animator.getFactor();
      if (factor == 1f || forceApplyFuture) {
        currentValue = futureValue;
        futureValue = null;
      } else if (factor == 0f) {
        futureValue = null;
      } else {
        currentValue = new TemporaryValue<>(this, currentValue, futureValue, factor);
        futureValue = null;
      }
      animator.forceFactor(0f);
    }
  }

  public final void setValue (AtomicValue atomicValue, boolean animated) {
    float lastValue = getFloatValue();
    if (animated) {
      applyCurrentValue(false);
      this.futureValue = atomicValue;
      animator.animateTo(1f);
    } else {
      this.animator.cancel();
      this.futureValue = null;
      this.currentValue = atomicValue;
      this.animator.forceFactor(0f);
      notifyValueChanged(lastValue != getFloatValue());
    }
  }

  protected float interpolate (FutureFloat fromValue, AtomicValue toValue, float factor) {
    return AndroidUtilities.lerp(
      fromValue.getFloatValue(),
      toValue.getFloatValue(),
      factor
    );
  }

  @Override
  public final float getFloatValue () {
    if (futureValue != null) {
      float factor = animator.getFactor();
      if (factor == 1f) {
        return futureValue.getFloatValue();
      } else if (factor > 0f) {
        return interpolate(currentValue, futureValue, factor);
      }
    }
    return currentValue.getFloatValue();
  }

  private float lastNotifiedValue;

  private void notifyValueChanged (boolean force) {
    float newValue = getFloatValue();
    if (newValue != lastNotifiedValue || force) {
      this.lastNotifiedValue = newValue;
      target.onAtomicValueUpdate(this, newValue);
    }
  }
}
