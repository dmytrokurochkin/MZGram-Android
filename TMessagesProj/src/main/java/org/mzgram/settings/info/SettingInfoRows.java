package org.mzgram.settings.info;

import static org.telegram.messenger.LocaleController.getString;

import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.SoundEffectConstants;
import android.view.View;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.SimpleTextView;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.NotificationsCheckCell;
import org.telegram.ui.Cells.TextCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextCheckCell2;
import org.telegram.ui.Cells.TextCheckbox2Cell;
import org.telegram.ui.Cells.TextDetailSettingsCell;
import org.telegram.ui.Cells.TextRadioCell;
import org.telegram.ui.Cells.TextSettingsCell;

import java.util.WeakHashMap;

/**
 * Puts the "i" on settings rows and answers taps on it. The settings screens call
 * {@link #bind} after they fill a row and {@link #hit} before they handle a tap.
 */
public final class SettingInfoRows {

    private SettingInfoRows() {
    }

    /** A settings screen that has rows with an "i". */
    public interface Host {
        /** The view now on screen for this row, or null when it is scrolled away. */
        View infoRowView(String key);

        /** Taps the row's switch, as if the person had tapped it. */
        void infoToggle(String key);
    }

    /**
     * A row of its own kind, such as a slider, that has a title. The "i" goes after that
     * title, and a tap on it is answered by the row itself, since such rows are not tappable.
     */
    public interface Titled {
        TextView infoTitle();
    }

    private static final WeakHashMap<View, Integer> actions = new WeakHashMap<>();
    private static final WeakHashMap<View, Boolean> tapRows = new WeakHashMap<>();
    private static long lastOpen;

    private static final String PREF_SHOWN = "mzSettingInfoShown";
    private static Boolean shown;

    /** Whether the "i" buttons are shown. The person can hide them in MZGram > Guide. */
    public static boolean enabled() {
        if (shown == null) {
            shown = org.telegram.messenger.MessagesController.getGlobalMainSettings().getBoolean(PREF_SHOWN, true);
        }
        return shown;
    }

    public static void setEnabled(boolean value) {
        shown = value;
        org.telegram.messenger.MessagesController.getGlobalMainSettings().edit().putBoolean(PREF_SHOWN, value).apply();
    }

    /**
     * Adds the "i" to a row that has an explanation and takes it off a row that has none.
     * Call it every time the row is filled, also after a partial refresh.
     */
    public static void bind(BaseFragment fragment, Host host, View row, String key) {
        if (row == null) {
            return;
        }
        View title = titleOf(row);
        SettingInfo info = enabled() ? SettingInfo.find(key) : null;
        listenOwnTaps(fragment, host, row, title != null && info != null ? key : null);
        Integer old = actions.remove(row);
        if (old != null) {
            ViewCompat.removeAccessibilityAction(row, old);
        }
        if (title == null) {
            return;
        }
        CharSequence text = textOf(title);
        if (text == null) {
            return;
        }
        if (info == null) {
            if (InfoSpan.has(text)) {
                setText(title, InfoSpan.remove(text));
            }
            return;
        }
        if (!InfoSpan.has(text)) {
            int color = ColorUtils.setAlphaComponent(
                    Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, fragment.getResourceProvider()), 0xB3);
            setText(title, InfoSpan.add(text, color));
        }
        int id = ViewCompat.addAccessibilityAction(row, getString(R.string.MZInfoWhatIsThis), (view, arguments) -> {
            open(fragment, host, key);
            return true;
        });
        if (id != View.NO_ID) {
            actions.put(row, id);
        }
    }

    /** Whether a tap at (x, y), in the row's coordinates, is on the row's "i". */
    public static boolean hit(View row, float x, float y) {
        return row != null && InfoSpan.hit(row, titleOf(row), x, y);
    }

    /** Whether this row has an explanation. */
    public static boolean has(String key) {
        return enabled() && SettingInfo.find(key) != null;
    }

    /** Opens the explanation for a row. */
    public static void open(BaseFragment fragment, Host host, String key) {
        SettingInfo info = SettingInfo.find(key);
        if (info == null || fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastOpen < 500) {
            return;
        }
        lastOpen = now;
        View row = host.infoRowView(key);
        CharSequence title = row == null ? null : textOf(titleOf(row));
        new SettingInfoSheet(fragment, host, key, info, InfoSpan.plainTitle(title)).show();
    }

    /** The text with the "i" taken out, for copies of a row's text. */
    public static CharSequence strip(CharSequence text) {
        return text == null ? null : InfoSpan.remove(text);
    }

    /** Whether the row is on, or null when it has no switch. */
    static Boolean checkedState(View row) {
        if (row instanceof TextCheckCell) {
            return ((TextCheckCell) row).isChecked();
        }
        if (row instanceof NotificationsCheckCell) {
            return ((NotificationsCheckCell) row).isChecked();
        }
        if (row instanceof TextCheckCell2) {
            return ((TextCheckCell2) row).isChecked();
        }
        if (row instanceof TextCheckbox2Cell) {
            return ((TextCheckbox2Cell) row).isChecked();
        }
        if (row instanceof CheckBoxCell) {
            return ((CheckBoxCell) row).isChecked();
        }
        if (row instanceof TextCell && ((TextCell) row).getCheckBox() != null
                && ((TextCell) row).getCheckBox().getVisibility() == View.VISIBLE) {
            return ((TextCell) row).isChecked();
        }
        return null;
    }

    /** Where to tap so the row flips its switch and does not open anything else. */
    public static float switchX(View row) {
        boolean rtl = row.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        if (row instanceof CheckBoxCell || row instanceof TextCheckbox2Cell) {
            return rtl ? row.getWidth() - org.telegram.messenger.AndroidUtilities.dp(32) : org.telegram.messenger.AndroidUtilities.dp(32);
        }
        return rtl ? org.telegram.messenger.AndroidUtilities.dp(40) : row.getWidth() - org.telegram.messenger.AndroidUtilities.dp(40);
    }

    /**
     * Headers and rows of their own kind are not tappable, so the list never reports a tap on
     * their "i". Such a row listens for that tap itself; a tap anywhere else goes on as before.
     */
    private static void listenOwnTaps(BaseFragment fragment, Host host, View row, String key) {
        if (!(row instanceof HeaderCell) && !(row instanceof org.mzgram.core.ui.cells.HeaderCell)
                && !(row instanceof Titled)) {
            return;
        }
        if (key == null) {
            if (tapRows.remove(row) != null) {
                row.setOnTouchListener(null);
            }
            return;
        }
        tapRows.put(row, Boolean.TRUE);
        row.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    return hit(view, event.getX(), event.getY());
                case MotionEvent.ACTION_UP:
                    if (hit(view, event.getX(), event.getY())) {
                        view.playSoundEffect(SoundEffectConstants.CLICK);
                        open(fragment, host, key);
                    }
                    return true;
                default:
                    return true;
            }
        });
    }

    static View titleOf(View row) {
        if (row instanceof Titled) {
            return ((Titled) row).infoTitle();
        }
        if (row instanceof HeaderCell) {
            return ((HeaderCell) row).getTextView();
        }
        if (row instanceof org.mzgram.core.ui.cells.HeaderCell) {
            return ((org.mzgram.core.ui.cells.HeaderCell) row).getTextView();
        }
        if (row instanceof TextCheckCell) {
            return ((TextCheckCell) row).getTextView();
        }
        if (row instanceof TextSettingsCell) {
            return ((TextSettingsCell) row).getTextView();
        }
        if (row instanceof TextDetailSettingsCell) {
            return ((TextDetailSettingsCell) row).getTextView();
        }
        if (row instanceof NotificationsCheckCell) {
            return ((NotificationsCheckCell) row).getTextView();
        }
        if (row instanceof TextCheckCell2) {
            return ((TextCheckCell2) row).getTextView();
        }
        if (row instanceof TextCheckbox2Cell) {
            return ((TextCheckbox2Cell) row).getTextView();
        }
        if (row instanceof TextRadioCell) {
            return ((TextRadioCell) row).getTextView();
        }
        if (row instanceof CheckBoxCell) {
            return ((CheckBoxCell) row).getTextView();
        }
        if (row instanceof TextCell) {
            return ((TextCell) row).getTextView();
        }
        return null;
    }

    private static CharSequence textOf(View title) {
        if (title instanceof TextView) {
            return ((TextView) title).getText();
        }
        if (title instanceof SimpleTextView) {
            return ((SimpleTextView) title).getText();
        }
        return null;
    }

    private static void setText(View title, CharSequence text) {
        if (title instanceof TextView) {
            ((TextView) title).setText(text);
        } else if (title instanceof SimpleTextView) {
            ((SimpleTextView) title).setText(text);
        }
    }
}
