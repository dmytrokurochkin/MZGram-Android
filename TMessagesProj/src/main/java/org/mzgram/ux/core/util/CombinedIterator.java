/*
 * This is the source code of MZGram for Android,
 * a fork of Telegram for Android.
 */
package org.mzgram.ux.core.util;

import java.util.Iterator;
import java.util.NoSuchElementException;

public class CombinedIterator<T> implements Iterator<T> {
  private final Iterator<Iterator<T>> iterators;
  private Iterator<T> current;

  public CombinedIterator (Iterable<Iterator<T>> iterators) {
    this(iterators.iterator());
  }

  public CombinedIterator (Iterator<Iterator<T>> iterators) {
    this.iterators = iterators;
  }

  @Override
  public boolean hasNext () {
    while (current == null || !current.hasNext()) {
      if (!iterators.hasNext()) {
        current = null;
        return false;
      }
      current = iterators.next();
    }
    return true;
  }

  @Override
  public T next () {
    if (current == null) {
      throw new NoSuchElementException();
    }
    return current.next();
  }
}
