package org.mzgram.player;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;

// The queue under the player. At rest only a strip with the next track shows
// at the bottom; a swipe up opens it to half the screen (the title, seek bar
// and buttons move up above it) and then to the whole screen, where a small
// "now playing" row sits on top.
public class PlayerQueueView extends FrameLayout implements NotificationCenter.NotificationCenterDelegate {

    public static final int PEEK_DP = 40;
    private static final int NOW_DP = 64;
    private static final int HEADER_DP = 64;

    public interface Callback {
        void onExpandTo(float target);
    }

    private final int account;
    private final Callback callback;
    private PlayerColors colors;
    private int colorStamp;
    private int rippleColor;
    private float expansion;
    private int topInset;
    private int bottomInset;

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private final LinearLayout peekRow;
    private final TextView peekText;

    private final LinearLayout nowRow;
    private final CoverImage nowCover;
    private final TextView nowTitle;
    private final TextView nowArtist;
    private final RingPlayButton nowPlay;
    private final ImageView nowClose;
    private final PlayerIcon nowCloseIcon = PlayerIcon.stroke(PlayerIcon.CHEVRON_DOWN, 24);

    private final FrameLayout body;
    private final TextView queueTitle;
    private final TextView subtitle;
    private final TextView chip;
    private final GradientDrawable chipBg = new GradientDrawable();
    private final PlayerIcon chipIcon = PlayerIcon.stroke(PlayerIcon.SHUFFLE, 18);
    private final RecyclerListView list;
    private final LinearLayoutManager layoutManager;
    private final Adapter adapter = new Adapter();
    private final ArrayList<MessageObject> items = new ArrayList<>();
    private final ItemTouchHelper touchHelper;
    private boolean dragging;

    public PlayerQueueView(Context context, int account, PlayerColors colors, Callback callback) {
        super(context);
        this.account = account;
        this.colors = colors;
        this.callback = callback;
        setWillNotDraw(false);
        setClipChildren(true);

        peekRow = new LinearLayout(context);
        peekRow.setOrientation(LinearLayout.HORIZONTAL);
        // The closed strip stays quiet: a handle and one short centred line on the
        // player's own background, the card only fades in as the queue opens.
        peekRow.setGravity(Gravity.CENTER);
        peekRow.setPadding(dp(32), dp(10), dp(32), 0);
        peekText = new TextView(context);
        peekText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        peekText.setTypeface(AndroidUtilities.bold());
        peekText.setGravity(Gravity.CENTER);
        peekText.setSingleLine(true);
        peekText.setEllipsize(TextUtils.TruncateAt.END);
        peekRow.addView(peekText, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        peekRow.setOnClickListener(v -> callback.onExpandTo(1f));
        addView(peekRow);

        nowRow = new LinearLayout(context);
        nowRow.setOrientation(LinearLayout.HORIZONTAL);
        nowRow.setGravity(Gravity.CENTER_VERTICAL);
        nowRow.setPadding(dp(16), 0, dp(8), 0);
        nowRow.setOnClickListener(v -> callback.onExpandTo(0f));
        nowCover = new CoverImage(context, 20);
        nowCover.setRadius(dp(10));
        nowRow.addView(nowCover, LayoutHelper.createLinear(44, 44));
        LinearLayout nowTexts = new LinearLayout(context);
        nowTexts.setOrientation(LinearLayout.VERTICAL);
        nowTitle = new TextView(context);
        nowTitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        nowTitle.setTypeface(AndroidUtilities.bold());
        nowTitle.setSingleLine(true);
        nowTitle.setEllipsize(TextUtils.TruncateAt.END);
        nowTexts.addView(nowTitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        nowArtist = new TextView(context);
        nowArtist.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        nowArtist.setSingleLine(true);
        nowArtist.setEllipsize(TextUtils.TruncateAt.END);
        nowTexts.addView(nowArtist, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        nowRow.addView(nowTexts, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 12, 0, 8, 0));
        nowPlay = new RingPlayButton(context, 20, 3, 22, 1.3f, 12);
        nowPlay.setRingVisible(true);
        nowPlay.setOnClickListener(v -> {
            MediaController mc = MediaController.getInstance();
            MessageObject mo = mc.getPlayingMessageObject();
            if (mo == null || mc.isDownloadingCurrentMessage()) {
                return;
            }
            if (mc.isMessagePaused()) {
                mc.playMessage(mo);
            } else {
                mc.pauseMessage(mo);
            }
        });
        nowRow.addView(nowPlay, LayoutHelper.createLinear(48, 48));
        nowClose = new ImageView(context);
        nowClose.setScaleType(ImageView.ScaleType.CENTER);
        nowClose.setImageDrawable(nowCloseIcon);
        nowClose.setContentDescription(getString(R.string.MZPlayerBackToPlayer));
        nowClose.setOnClickListener(v -> callback.onExpandTo(0f));
        nowRow.addView(nowClose, LayoutHelper.createLinear(48, 48, 4, 0, 0, 0));
        nowRow.setVisibility(INVISIBLE);
        addView(nowRow);

        body = new FrameLayout(context);
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(24), 0, dp(20), 0);
        LinearLayout titles = new LinearLayout(context);
        titles.setOrientation(LinearLayout.VERTICAL);
        queueTitle = new TextView(context);
        queueTitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        queueTitle.setTypeface(AndroidUtilities.bold());
        queueTitle.setText(getString(R.string.MZPlayerQueue));
        titles.addView(queueTitle, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        subtitle = new TextView(context);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        titles.addView(subtitle, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        header.addView(titles, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
        chip = new TextView(context);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        chip.setTypeface(AndroidUtilities.bold());
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(12), 0, dp(16), 0);
        chip.setCompoundDrawablePadding(dp(8));
        chip.setCompoundDrawablesWithIntrinsicBounds(chipIcon, null, null, null);
        chip.setText(getString(R.string.MZPlayerShuffle));
        chip.setBackground(chipBg);
        chip.setOnClickListener(v -> {
            MediaController.getInstance().setPlaybackOrderType(SharedConfig.shuffleMusic ? 0 : 2);
            onModesChanged();
            PlayerSheet.onModesChanged();
        });
        header.addView(chip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 40, 12, 0, 0, 0));
        body.addView(header, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, HEADER_DP, Gravity.TOP));

        list = new RecyclerListView(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                setPadding(dp(12), 0, dp(12), dp(24) + bottomInset);
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        layoutManager = new LinearLayoutManager(context);
        list.setLayoutManager(layoutManager);
        syncItems(true);
        list.setAdapter(adapter);
        list.setClipToPadding(false);
        list.setVerticalScrollBarEnabled(false);
        list.setSelectorDrawableColor(0);
        list.setOnItemClickListener((view, position) -> onItemClick(view, position));
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                int last = layoutManager.findLastVisibleItemPosition();
                if (last >= adapter.getItemCount() - 5) {
                    MediaController.getInstance().loadMoreMusic();
                }
            }
        });
        body.addView(list, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.TOP, 0, HEADER_DP, 0, 0));
        touchHelper = new ItemTouchHelper(new ItemTouchHelper.Callback() {
            @Override
            public int getMovementFlags(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
                return makeMovementFlags(canReorder() ? ItemTouchHelper.UP | ItemTouchHelper.DOWN : 0, 0);
            }

            @Override
            public boolean isLongPressDragEnabled() {
                return canReorder();
            }

            @Override
            public boolean isItemViewSwipeEnabled() {
                return false;
            }

            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder source, @NonNull RecyclerView.ViewHolder target) {
                return moveItem(source.getAdapterPosition(), target.getAdapterPosition());
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
            }

            @Override
            public void onSelectedChanged(RecyclerView.ViewHolder viewHolder, int actionState) {
                super.onSelectedChanged(viewHolder, actionState);
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null && viewHolder.itemView instanceof Row) {
                    dragging = true;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    viewHolder.itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    ((Row) viewHolder.itemView).setDragging(true);
                }
            }

            @Override
            public void clearView(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
                super.clearView(recyclerView, viewHolder);
                dragging = false;
                if (viewHolder.itemView instanceof Row) {
                    ((Row) viewHolder.itemView).setDragging(false);
                }
                // Re-sync adapter & RecyclerView positions after drag settles so clicks always hit the exact track.
                list.post(() -> syncItems(true));
            }
        });
        touchHelper.attachToRecyclerView(list);
        body.setVisibility(INVISIBLE);
        addView(body);

        setColors(colors);
        updateTexts(false);
        setExpansion(0f);
    }

    // Called by the player as the panel moves: 0 is the strip at the bottom,
    // 1 is half the screen, 2 is the whole screen.
    public void setExpansion(float q) {
        expansion = q;
        float full = clamp01(q - 1f);
        float peekAlpha = 1f - clamp01(q * 3f);
        peekRow.setAlpha(peekAlpha);
        peekRow.setVisibility(peekAlpha > 0f ? VISIBLE : INVISIBLE);
        float nowAlpha = clamp01((q - 1.4f) / 0.6f);
        nowRow.setAlpha(nowAlpha);
        nowRow.setVisibility(nowAlpha > 0f ? VISIBLE : INVISIBLE);
        float bodyAlpha = clamp01(q * 2.5f);
        body.setAlpha(bodyAlpha);
        body.setVisibility(bodyAlpha > 0f ? VISIBLE : INVISIBLE);
        body.setTranslationY((dp(20) - bodyTop()) * (1f - full));
        invalidate();
    }

    public float getExpansion() {
        return expansion;
    }

    public void setInsets(int top, int bottom) {
        if (topInset != top || bottomInset != bottom) {
            topInset = top;
            bottomInset = bottom;
            requestLayout();
            setExpansion(expansion);
        }
    }

    private int bodyTop() {
        return topInset + dp(NOW_DP);
    }

    // The top part of the open panel (the "now playing" row and the queue
    // header): a drag down there always closes the panel.
    public int headerBottom() {
        return bodyTop() + dp(HEADER_DP);
    }

    public boolean canListScrollUp() {
        return list.canScrollVertically(-1);
    }

    public boolean isReordering() {
        return dragging;
    }

    // Allows dragging tracks by the right-edge handle in both half-open (phase 1) and full-screen (phase 2) queue.
    public boolean isPointOnDragHandle(float parentX, float parentY) {
        if (!canReorder() || getVisibility() != VISIBLE || body.getVisibility() != VISIBLE) {
            return false;
        }
        float localY = parentY - getTranslationY();
        float listTop = body.getTop() + body.getTranslationY() + list.getTop();
        if (localY < listTop || localY > getHeight()) {
            return false;
        }
        return parentX >= getWidth() - dp(68);
    }

    private boolean canReorder() {
        return !SharedConfig.shuffleMusic && expansion >= 0.99f;
    }

    // The panel starts opening: the playing track goes to the top of the list.
    public void onOpening() {
        syncItems(false);
        int index = indexOfPlaying();
        if (index >= 0) {
            layoutManager.scrollToPositionWithOffset(index, 0);
        }
    }

    public void onModesChanged() {
        updateChip();
        if (!syncItems(false)) {
            refreshRows();
        }
        updateTexts(true);
    }

    private void refreshRows() {
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (child instanceof Row) {
                ((Row) child).updateState();
            }
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getSize(heightMeasureSpec);
        int exactW = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY);
        peekRow.measure(exactW, MeasureSpec.makeMeasureSpec(dp(PEEK_DP), MeasureSpec.EXACTLY));
        nowRow.measure(exactW, MeasureSpec.makeMeasureSpec(dp(NOW_DP), MeasureSpec.EXACTLY));
        body.measure(exactW, MeasureSpec.makeMeasureSpec(Math.max(0, height - bodyTop()), MeasureSpec.EXACTLY));
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        peekRow.layout(0, 0, width, dp(PEEK_DP));
        nowRow.layout(0, topInset, width, topInset + dp(NOW_DP));
        int top = bodyTop();
        body.layout(0, top, width, top + body.getMeasuredHeight());
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float full = clamp01(expansion - 1f);
        float radius = dp(28) * (1f - full);
        float card = clamp01(expansion * 4f);
        if (card > 0f) {
            bgPaint.setColor(ColorUtils.blendARGB(colors.surfaceContainer, colors.surface, full));
            bgPaint.setAlpha(Math.round(bgPaint.getAlpha() * card));
            rect.set(0, 0, getWidth(), getHeight() + radius);
            canvas.drawRoundRect(rect, radius, radius, bgPaint);
        }
        if (full < 1f) {
            handlePaint.setColor(ColorUtils.setAlphaComponent(colors.onSurfaceVariant, (int) (0x73 * (1f - full))));
            float cx = getWidth() / 2f;
            rect.set(cx - dp(16), dp(6), cx + dp(16), dp(10));
            canvas.drawRoundRect(rect, dp(2), dp(2), handlePaint);
        }
    }

    // Called every frame of the player's colour change, so it only sets colours.
    public void setColors(PlayerColors c) {
        colors = c;
        colorStamp++;
        peekText.setTextColor(c.onSurfaceVariant);
        int ripple = c.ripple();
        if (ripple != rippleColor) {
            rippleColor = ripple;
            peekRow.setBackground(Theme.createSelectorDrawable(ripple, Theme.RIPPLE_MASK_ALL));
            nowRow.setBackground(Theme.createSelectorDrawable(ripple, Theme.RIPPLE_MASK_ALL));
            nowPlay.setBackground(Theme.createSelectorDrawable(ripple, Theme.RIPPLE_MASK_CIRCLE_20DP));
            nowClose.setBackground(Theme.createSelectorDrawable(ripple, Theme.RIPPLE_MASK_CIRCLE_20DP));
        }
        nowTitle.setTextColor(c.onSurface);
        nowArtist.setTextColor(c.onSurfaceVariant);
        nowCover.setColors(c.primaryContainer, c.onPrimaryContainer);
        nowPlay.setColors(c.primary, ColorUtils.setAlphaComponent(c.primary, 46), c.onSurface);
        nowCloseIcon.setColor(c.onSurfaceVariant);
        queueTitle.setTextColor(c.onSurface);
        subtitle.setTextColor(c.onSurfaceVariant);
        updateChip();
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (child instanceof Row) {
                ((Row) child).applyColors();
            }
        }
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        NotificationCenter nc = NotificationCenter.getInstance(account);
        nc.addObserver(this, NotificationCenter.messagePlayingDidStart);
        nc.addObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        nc.addObserver(this, NotificationCenter.messagePlayingDidReset);
        nc.addObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
        nc.addObserver(this, NotificationCenter.moreMusicDidLoad);
        nc.addObserver(this, NotificationCenter.musicDidLoad);
        syncItems(false);
        updateTexts(false);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        NotificationCenter nc = NotificationCenter.getInstance(account);
        nc.removeObserver(this, NotificationCenter.messagePlayingDidStart);
        nc.removeObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        nc.removeObserver(this, NotificationCenter.messagePlayingDidReset);
        nc.removeObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
        nc.removeObserver(this, NotificationCenter.moreMusicDidLoad);
        nc.removeObserver(this, NotificationCenter.musicDidLoad);
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.messagePlayingProgressDidChanged) {
            if (nowRow.getVisibility() == VISIBLE) {
                nowPlay.progressChanged();
            }
            return;
        }
        if (id == NotificationCenter.moreMusicDidLoad || id == NotificationCenter.musicDidLoad) {
            syncItems(true);
            updateTexts(true);
            return;
        }
        if (!syncItems(false)) {
            refreshRows();
        }
        updateTexts(true);
    }

    private void updateTexts(boolean animated) {
        MediaController mc = MediaController.getInstance();
        int count = mc.getPlaylist().size();
        String tracks = LocaleController.formatPluralString("MZPlayerTracks", count);
        subtitle.setText(tracks);
        MessageObject next = nextItem();
        if (next != null) {
            peekText.setText(LocaleController.formatString(R.string.MZPlayerUpNext, next.getMusicTitle()));
        } else {
            peekText.setText(getString(R.string.MZPlayerQueue) + " · " + tracks);
        }
        peekRow.setContentDescription(peekText.getText());
        MessageObject playing = mc.getPlayingMessageObject();
        if (playing != null) {
            nowCover.setMessage(playing);
            nowTitle.setText(playing.getMusicTitle());
            nowArtist.setText(playing.getMusicAuthor());
            nowPlay.setMessage(playing);
        }
        boolean paused = mc.isMessagePaused();
        nowPlay.setPlaying(playing != null && !paused, animated);
        nowPlay.setContentDescription(getString(paused ? R.string.AccActionPlay : R.string.AccActionPause));
    }

    // The track that plays after this one, when it is known (not in shuffle).
    private MessageObject nextItem() {
        if (SharedConfig.shuffleMusic || items.isEmpty()) {
            return null;
        }
        MessageObject current = currentItem();
        int index = current != null ? items.indexOf(current) : -1;
        if (index < 0) {
            return null;
        }
        if (index + 1 < items.size()) {
            return items.get(index + 1);
        }
        return SharedConfig.repeatMode == 1 && items.size() > 1 ? items.get(0) : null;
    }

    private void updateChip() {
        boolean on = SharedConfig.shuffleMusic;
        chipBg.setCornerRadius(dp(on ? 12 : 20));
        chipBg.setColor(on ? colors.secondaryContainer : 0);
        chipBg.setStroke(on ? 0 : dp(1), colors.outlineVariant);
        int fg = on ? colors.onSecondaryContainer : colors.onSurfaceVariant;
        chip.setTextColor(fg);
        chipIcon.setColor(fg);
    }

    private int playlistIndex(int position) {
        return direct() ? position : items.size() - 1 - position;
    }

    private boolean moveItem(int from, int to) {
        if (from < 0 || to < 0 || from >= items.size() || to >= items.size() || from == to) {
            return false;
        }
        if (!MediaController.getInstance().movePlaylistItem(playlistIndex(from), playlistIndex(to))) {
            return false;
        }
        items.add(to, items.remove(from));
        adapter.notifyItemMoved(from, to);
        updateTexts(true);
        return true;
    }

    private static boolean direct() {
        return MediaController.getInstance().isPlaylistOrderReversed();
    }

    private MessageObject itemAt(int position) {
        if (position < 0 || position >= items.size()) {
            return null;
        }
        return items.get(position);
    }

    private boolean syncItems(boolean force) {
        ArrayList<MessageObject> playlist = MediaController.getInstance().getPlaylist();
        ArrayList<MessageObject> ordered = new ArrayList<>(playlist);
        if (!direct()) {
            Collections.reverse(ordered);
        }
        boolean changed = force || ordered.size() != items.size();
        for (int i = 0; !changed && i < ordered.size(); i++) {
            changed = ordered.get(i) != items.get(i);
        }
        if (!changed) {
            return false;
        }
        items.clear();
        items.addAll(ordered);
        adapter.notifyDataSetChanged();
        return true;
    }

    private static MessageObject currentItem() {
        MediaController mc = MediaController.getInstance();
        MessageObject playing = mc.getPlayingMessageObject();
        if (playing == null) {
            return null;
        }
        ArrayList<MessageObject> playlist = mc.getPlaylist();
        for (int i = 0; i < playlist.size(); i++) {
            if (playlist.get(i) == playing) {
                return playing;
            }
        }
        for (int i = 0; i < playlist.size(); i++) {
            MessageObject mo = playlist.get(i);
            if (mo.getDialogId() == playing.getDialogId() && mo.getId() == playing.getId()) {
                return mo;
            }
        }
        String key = PlayerArt.key(playing);
        for (int i = 0; i < playlist.size(); i++) {
            MessageObject mo = playlist.get(i);
            if (key.equals(PlayerArt.key(mo))) {
                return mo;
            }
        }
        return null;
    }

    private int indexOfPlaying() {
        MessageObject current = currentItem();
        return current != null ? items.indexOf(current) : -1;
    }

    private void onItemClick(View view, int position) {
        MessageObject mo = view instanceof Row && ((Row) view).message != null
                ? ((Row) view).message
                : itemAt(position);
        if (mo == null) {
            return;
        }
        MediaController mc = MediaController.getInstance();
        if (mc.isPlayingMessage(mo)) {
            if (mc.isMessagePaused()) {
                mc.playMessage(mo);
            } else {
                mc.pauseMessage(mo);
            }
        } else {
            mc.findMessageInPlaylistAndPlay(mo);
        }
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private class Adapter extends RecyclerListView.SelectionAdapter {

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return true;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Row row = new Row(parent.getContext());
            row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(72)));
            return new RecyclerListView.Holder(row);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            ((Row) holder.itemView).bind(itemAt(position));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private class Row extends FrameLayout {

        private final CoverImage cover;
        private final TextView title;
        private final TextView artist;
        private final TextView duration;
        private final Equalizer equalizer;
        private final View handle;
        private final PlayerIcon handleIcon = PlayerIcon.stroke(PlayerIcon.DRAG, 22);
        private final GradientDrawable bg = new GradientDrawable();
        private MessageObject message;
        private boolean draggingRow;
        private int appliedStamp = -1;

        Row(Context context) {
            super(context);
            bg.setCornerRadius(dp(20));
            setBackground(bg);
            setPadding(dp(10), 0, dp(14), 0);
            cover = new CoverImage(context, 22);
            cover.setRadius(dp(14));
            addView(cover, LayoutHelper.createFrame(52, 52, Gravity.LEFT | Gravity.CENTER_VERTICAL));
            LinearLayout texts = new LinearLayout(context);
            texts.setOrientation(LinearLayout.VERTICAL);
            title = new TextView(context);
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            title.setTypeface(AndroidUtilities.bold());
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            artist = new TextView(context);
            artist.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            artist.setSingleLine(true);
            artist.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(artist, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
            addView(texts, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.CENTER_VERTICAL, 66, 0, 88, 0));
            duration = new TextView(context);
            duration.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            duration.setFontFeatureSettings("tnum");
            addView(duration, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 36, 0));
            equalizer = new Equalizer(context);
            addView(equalizer, LayoutHelper.createFrame(22, 20, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 36, 0));
            FrameLayout handleBox = new FrameLayout(context);
            View iconView = new View(context);
            iconView.setBackground(handleIcon);
            handleBox.addView(iconView, LayoutHelper.createFrame(22, 22, Gravity.CENTER));
            handle = handleBox;
            handle.setContentDescription(getString(R.string.MZPlayerDragToReorder));
            handle.setOnTouchListener((v, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN && canReorder()) {
                    RecyclerView.ViewHolder holder = list.findContainingViewHolder(this);
                    if (holder != null) {
                        dragging = true;
                        if (getParent() != null) {
                            getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        if (PlayerQueueView.this.getParent() != null) {
                            PlayerQueueView.this.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        touchHelper.startDrag(holder);
                        return true;
                    }
                }
                return false;
            });
            addView(handle, LayoutHelper.createFrame(44, 52, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, -10, 0));
            applyColors();
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (appliedStamp != colorStamp) {
                applyColors();
            }
        }

        void applyColors() {
            appliedStamp = colorStamp;
            cover.setColors(colors.primaryContainer, colors.onPrimaryContainer);
            duration.setTextColor(colors.onSurfaceVariant);
            handleIcon.setColor(colors.onSurfaceVariant);
            equalizer.invalidate();
            updateState();
        }

        void setDragging(boolean value) {
            draggingRow = value;
            setElevation(value ? dp(4) : 0);
            updateState();
        }

        void bind(MessageObject mo) {
            message = mo;
            if (appliedStamp != colorStamp) {
                applyColors();
            }
            if (mo == null) {
                return;
            }
            cover.setMessage(mo);
            title.setText(mo.getMusicTitle());
            artist.setText(mo.getMusicAuthor());
            int d = (int) Math.round(mo.getDuration());
            duration.setText(String.format(Locale.US, "%d:%02d", d / 60, d % 60));
            updateState();
        }

        void updateState() {
            boolean current = message != null && message == currentItem();
            bg.setColor(current ? colors.secondaryContainer : draggingRow ? colors.surfaceHigh : 0);
            handle.setVisibility(SharedConfig.shuffleMusic ? INVISIBLE : VISIBLE);
            title.setTextColor(current ? colors.onSecondaryContainer : colors.onSurface);
            artist.setTextColor(current ? colors.onSecondaryContainer : colors.onSurfaceVariant);
            duration.setVisibility(current ? GONE : VISIBLE);
            equalizer.setVisibility(current ? VISIBLE : GONE);
            equalizer.setPlaying(current && !MediaController.getInstance().isMessagePaused());
        }
    }

    private class Equalizer extends View {

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bar = new RectF();
        private boolean playing;
        private float phase;
        private long lastFrame;

        Equalizer(Context context) {
            super(context);
        }

        void setPlaying(boolean value) {
            if (playing != value) {
                playing = value;
                lastFrame = 0;
                invalidate();
            }
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            long now = SystemClock.elapsedRealtime();
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (now - lastFrame) / 1000f);
            lastFrame = now;
            if (playing) {
                phase += 6f * dt;
            }
            paint.setColor(colors.primary);
            float[] still = {6, 11, 8};
            float barW = dp(4);
            float gap = dp(3);
            float total = barW * 3 + gap * 2;
            float x = (getWidth() - total) / 2f;
            float bottom = getHeight();
            for (int k = 0; k < 3; k++) {
                float h = playing ? dp(5 + Math.abs((float) Math.sin(phase * 1.6f + k * 2.1f)) * 13) : dp(still[k]);
                bar.set(x, bottom - h, x + barW, bottom);
                canvas.drawRoundRect(bar, dp(2), dp(2), paint);
                x += barW + gap;
            }
            if (playing) {
                postInvalidateOnAnimation();
            } else {
                lastFrame = 0;
            }
        }
    }
}
