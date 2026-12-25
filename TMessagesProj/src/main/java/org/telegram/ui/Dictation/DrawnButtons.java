package org.telegram.ui.Dictation;

import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.customview.widget.ExploreByTouchHelper;

import org.telegram.messenger.AndroidUtilities;

import java.util.List;

/**
 * MZGram: the speech to text windows draw their buttons on one canvas, so a screen reader had nothing to land on. This
 * gives every drawn button a node of its own: a name, a place and a tap that does the same as a finger.
 */
public final class DrawnButtons extends ExploreByTouchHelper {

    public interface Source {
        /** the buttons that can be pressed now, bit {@code 1 << id} each */
        int buttons();

        /** the button's frame in the host's coordinates */
        void bounds(int id, RectF out);

        CharSequence label(int id);

        void press(int id);
    }

    private final View host;
    private final Source source;
    private final RectF frame = new RectF();
    private final Rect rounded = new Rect();
    private int announced;

    public DrawnButtons(@NonNull View host, @NonNull Source source) {
        super(host);
        this.host = host;
        this.source = source;
        host.setFocusable(false); // the host lies over the whole chat: only its buttons are for the reader
        ViewCompat.setAccessibilityDelegate(host, this);
    }

    /** From the host's drawing: buttons came or went, so the reader has to look again. */
    public void onFrame() {
        final int now = source.buttons();
        if (now == announced || !AndroidUtilities.isAccessibilityTouchExplorationEnabled()) return;
        announced = now;
        host.post(this::invalidateRoot);
    }

    @Override
    protected int getVirtualViewAt(float x, float y) {
        final int shown = source.buttons();
        for (int id = 0; id < 31; id++) {
            if ((shown & 1 << id) == 0) continue;
            source.bounds(id, frame);
            if (frame.contains(x, y)) return id;
        }
        return INVALID_ID;
    }

    @Override
    protected void getVisibleVirtualViews(List<Integer> ids) {
        final int shown = source.buttons();
        for (int id = 0; id < 31; id++) {
            if ((shown & 1 << id) != 0) ids.add(id);
        }
    }

    @Override
    protected void onPopulateNodeForVirtualView(int id, @NonNull AccessibilityNodeInfoCompat info) {
        final CharSequence label = (source.buttons() & 1 << id) != 0 ? source.label(id) : null;
        source.bounds(id, frame);
        frame.roundOut(rounded);
        if (rounded.isEmpty()) rounded.set(0, 0, 1, 1); // the helper refuses an empty frame (a button just folding away)
        info.setContentDescription(label == null ? "" : label);
        info.setClassName("android.widget.Button");
        info.setBoundsInParent(rounded);
        info.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
    }

    @Override
    protected boolean onPerformActionForVirtualView(int id, int action, @Nullable Bundle args) {
        if (action != AccessibilityNodeInfoCompat.ACTION_CLICK || (source.buttons() & 1 << id) == 0) return false;
        source.press(id);
        return true;
    }
}
