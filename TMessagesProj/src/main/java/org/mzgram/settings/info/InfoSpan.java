package org.mzgram.settings.info;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ReplacementSpan;
import android.view.View;
import android.view.ViewParent;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.ui.ActionBar.SimpleTextView;

/**
 * The small "i" drawn right after a setting's title. It sits on a no-break space,
 * so it always stays on the same line as the last word of the title.
 */
public final class InfoSpan extends ReplacementSpan {

    /** No-break space, then the character the span draws over. */
    static final String SUFFIX = " ￼";

    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

    InfoSpan(int color) {
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(dpf2(1.4f));
        stroke.setColor(color);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        fill.setColor(color);
    }

    @Override
    public int getSize(@NonNull Paint paint, CharSequence text, int start, int end, @Nullable Paint.FontMetricsInt fm) {
        if (fm != null) {
            paint.getFontMetricsInt(fm);
        }
        return dp(20);
    }

    @Override
    public void draw(@NonNull Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom, @NonNull Paint paint) {
        float cx = x + dpf2(10);
        float cy = y + (paint.ascent() + paint.descent()) / 2f;
        float r = dpf2(8f);
        canvas.drawCircle(cx, cy, r, stroke);
        canvas.drawCircle(cx, cy - dpf2(3.6f), dpf2(1.15f), fill);
        stroke.setStrokeWidth(dpf2(1.7f));
        canvas.drawLine(cx, cy - dpf2(0.9f), cx, cy + dpf2(4.2f), stroke);
        stroke.setStrokeWidth(dpf2(1.4f));
    }

    // ---- adding and removing ----

    static boolean has(CharSequence text) {
        return text instanceof Spanned && ((Spanned) text).getSpans(0, text.length(), InfoSpan.class).length > 0;
    }

    static CharSequence add(CharSequence text, int color) {
        SpannableStringBuilder sb = new SpannableStringBuilder(text);
        int start = sb.length() + 1;
        sb.append(SUFFIX);
        sb.setSpan(new InfoSpan(color), start, start + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    static CharSequence remove(CharSequence text) {
        if (!(text instanceof Spanned)) {
            return text;
        }
        Spanned spanned = (Spanned) text;
        InfoSpan[] spans = spanned.getSpans(0, text.length(), InfoSpan.class);
        if (spans.length == 0) {
            return text;
        }
        SpannableStringBuilder sb = new SpannableStringBuilder(text);
        int cut = sb.length();
        for (InfoSpan span : spans) {
            cut = Math.min(cut, sb.getSpanStart(span) - 1);
            sb.removeSpan(span);
        }
        if (cut >= 0 && cut < sb.length()) {
            sb.delete(cut, sb.length());
        }
        return sb;
    }

    /** The title text with the "i" taken out, for the sheet's title. */
    static String plainTitle(CharSequence text) {
        if (text == null) {
            return "";
        }
        return remove(text).toString().replace(' ', ' ').trim();
    }

    // ---- where the "i" is ----

    /**
     * Whether a tap at (x, y), in the row's own coordinates, lands on the "i".
     * The touch area is at least 48 dp square, as Android asks for.
     */
    static boolean hit(View row, View title, float x, float y) {
        if (title == null || !title.isShown()) {
            return false;
        }
        Layout layout;
        float layoutLeft;
        float layoutTop;
        if (title instanceof TextView) {
            TextView tv = (TextView) title;
            layout = tv.getLayout();
            layoutLeft = tv.getTotalPaddingLeft() - tv.getScrollX();
            layoutTop = tv.getTotalPaddingTop() - tv.getScrollY();
        } else if (title instanceof SimpleTextView) {
            SimpleTextView stv = (SimpleTextView) title;
            layout = stv.getLayout();
            // getTextStartX() is in the parent's coordinates; bring it back into the view's own.
            layoutLeft = stv.getTextStartX() - stv.getX();
            layoutTop = (stv.getHeight() - (layout == null ? 0 : layout.getHeight())) / 2f;
        } else {
            return false;
        }
        if (layout == null || !(layout.getText() instanceof Spanned)) {
            return false;
        }
        Spanned shown = (Spanned) layout.getText();
        InfoSpan[] spans = shown.getSpans(0, shown.length(), InfoSpan.class);
        if (spans.length == 0) {
            return false;
        }
        int start = shown.getSpanStart(spans[0]);
        int line = layout.getLineForOffset(start);
        if (layout.getEllipsisCount(line) > 0 && start >= layout.getLineStart(line) + layout.getEllipsisStart(line)) {
            return false;
        }
        float a = layout.getPrimaryHorizontal(start);
        float b = layout.getPrimaryHorizontal(Math.min(shown.length(), start + 1));
        if (Math.abs(b - a) < 1) {
            b = a + dp(20);
        }
        float left = Math.min(a, b);
        float right = Math.max(a, b);
        float lineTop = layout.getLineTop(line);
        float lineBottom = layout.getLineBottom(line);

        float offsetX = layoutLeft;
        float offsetY = layoutTop;
        View view = title;
        while (view != null && view != row) {
            offsetX += view.getLeft() + view.getTranslationX();
            offsetY += view.getTop() + view.getTranslationY();
            ViewParent parent = view.getParent();
            view = parent instanceof View ? (View) parent : null;
        }
        if (view != row) {
            return false;
        }
        float cx = offsetX + (left + right) / 2f;
        float cy = offsetY + (lineTop + lineBottom) / 2f;
        float half = dp(24);
        return Math.abs(x - cx) <= Math.max(half, (right - left) / 2f)
                && Math.abs(y - cy) <= Math.max(half, (lineBottom - lineTop) / 2f);
    }
}
