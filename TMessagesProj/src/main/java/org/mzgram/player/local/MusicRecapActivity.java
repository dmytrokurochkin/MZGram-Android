package org.mzgram.player.local;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import org.mzgram.player.PlayerColors;
import org.mzgram.player.online.RemoteArtwork;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.DateFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

/**
 * Full Material 3 Music Recap screen with on-demand Day / Week / Month / Season / Year periods,
 * swipeable story-style slides, and high-res PNG save & share.
 */
public final class MusicRecapActivity extends BaseFragment {
    private static final int MENU_RESET = 1;

    private static final int SLIDE_OVERVIEW = 0;
    private static final int SLIDE_TOP_SONG = 1;
    private static final int SLIDE_TOP_SONGS = 2;
    private static final int SLIDE_TOP_ARTISTS = 3;
    private static final int SLIDE_TOP_ALBUMS = 4;
    private static final int SLIDE_CALENDAR = 5;
    private static final int SLIDE_GENRES = 6;
    private static final int SLIDE_SUMMARY = 7;

    private PlayerColors colors;
    private ListeningStats stats;
    private ListeningStats.Period activePeriod = ListeningStats.Period.SEASON;
    private ListeningStats.RecapReport report;
    private final ArrayList<Integer> slides = new ArrayList<>();

    private final TextView[] periodChips = new TextView[5];
    private LinearLayout segmentsRow;
    private final ArrayList<View> segmentBars = new ArrayList<>();
    private RecyclerView pager;
    private LinearLayoutManager pagerLm;
    private SlideAdapter adapter;
    private LinearLayout emptyView;
    private LinearLayout bottomBar;
    private int currentSlide = 0;

    @Override
    public View createView(Context context) {
        stats = new ListeningStats(context);
        boolean dark = Theme.isCurrentThemeDark();
        int seed = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4);
        if (seed == 0) seed = 0xFF3B9BF2;
        colors = PlayerColors.fromSeed(seed, dark);

        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(getString(R.string.MZMusicRecapTitle));
        actionBar.setBackgroundColor(colors.surface);
        actionBar.setTitleColor(colors.onSurface);
        actionBar.setItemsColor(colors.onSurface, false);
        actionBar.setItemsBackgroundColor(ColorUtils.setAlphaComponent(colors.onSurface, 24), false);

        ActionBarMenu menu = actionBar.createMenu();
        ActionBarMenuItem resetItem = menu.addItem(MENU_RESET, R.drawable.msg_delete);
        resetItem.setContentDescription(getString(R.string.Reset));

        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == MENU_RESET) {
                    confirmReset(context);
                }
            }
        });

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(colors.surface);
        fragmentView = root;

        // 1. Period filter chips (Day / Week / Month / Season / Year)
        HorizontalScrollView chipScroll = new HorizontalScrollView(context);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setClipToPadding(false);
        chipScroll.setPadding(dp(16), dp(6), dp(16), dp(8));
        LinearLayout chipRow = new LinearLayout(context);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        ListeningStats.Period[] periods = ListeningStats.Period.values();
        int[] labels = new int[]{
                R.string.MZMusicRecapDay,
                R.string.MZMusicRecapWeek,
                R.string.MZMusicRecapMonth,
                R.string.MZMusicRecapSeason,
                R.string.MZMusicRecapYear
        };
        for (int i = 0; i < periods.length; i++) {
            final ListeningStats.Period p = periods[i];
            TextView chip = new TextView(context);
            chip.setText(getString(labels[i]));
            chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            chip.setTypeface(AndroidUtilities.bold());
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(dp(40));
            chip.setPadding(dp(16), dp(8), dp(16), dp(8));
            chip.setOnClickListener(v -> {
                if (activePeriod != p) {
                    activePeriod = p;
                    currentSlide = 0;
                    updateChipStyles();
                    reloadReport();
                }
            });
            periodChips[i] = chip;
            chipRow.addView(chip, LayoutHelper.createLinear(WRAP_CONTENT, 40, 0, 0, i < periods.length - 1 ? 8 : 0, 0));
        }
        chipScroll.addView(chipRow, LayoutHelper.createFrame(WRAP_CONTENT, WRAP_CONTENT));
        root.addView(chipScroll, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

        // 2. Story-style segmented progress bar
        segmentsRow = new LinearLayout(context);
        segmentsRow.setOrientation(LinearLayout.HORIZONTAL);
        segmentsRow.setPadding(dp(16), dp(4), dp(16), dp(8));
        root.addView(segmentsRow, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

        // 3. Content host (pager + empty state)
        FrameLayout contentHost = new FrameLayout(context);
        pager = new RecyclerView(context);
        pagerLm = new LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false);
        pager.setLayoutManager(pagerLm);
        pager.setOverScrollMode(View.OVER_SCROLL_NEVER);
        adapter = new SlideAdapter();
        pager.setAdapter(adapter);
        new PagerSnapHelper().attachToRecyclerView(pager);
        pager.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    int pos = pagerLm.findFirstCompletelyVisibleItemPosition();
                    if (pos < 0) pos = pagerLm.findFirstVisibleItemPosition();
                    if (pos >= 0 && pos != currentSlide) {
                        currentSlide = pos;
                        updateSegments();
                    }
                }
            }
        });
        contentHost.addView(pager, LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));

        emptyView = buildEmptyState(context);
        emptyView.setVisibility(View.GONE);
        contentHost.addView(emptyView, LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));
        root.addView(contentHost, LayoutHelper.createLinear(MATCH_PARENT, 0, 1f));

        // 4. Bottom action bar (Save PNG + Share)
        bottomBar = new LinearLayout(context);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setPadding(dp(16), dp(10), dp(16), dp(16));

        FrameLayout saveBtn = buildActionButton(context, R.drawable.msg_download, getString(R.string.Save), false);
        saveBtn.setOnClickListener(v -> exportCurrentSlide(false));
        bottomBar.addView(saveBtn, LayoutHelper.createLinear(0, 48, 1f, 0, 0, 10, 0));

        FrameLayout shareBtn = buildActionButton(context, R.drawable.msg_shareout, getString(R.string.MZMusicShare), true);
        shareBtn.setOnClickListener(v -> exportCurrentSlide(true));
        bottomBar.addView(shareBtn, LayoutHelper.createLinear(0, 48, 1.3f));

        root.addView(bottomBar, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

        updateChipStyles();
        reloadReport();
        return root;
    }

    private FrameLayout buildActionButton(Context context, int iconRes, String label, boolean primary) {
        FrameLayout btn = new FrameLayout(context);
        int bg = primary ? colors.primary : colors.surfaceContainer;
        int fg = primary ? colors.onPrimary : colors.onSurface;
        btn.setBackground(pill(bg, 24, primary ? 0 : dp(1), colors.outlineVariant));
        btn.setClickable(true);
        btn.setFocusable(true);
        btn.setContentDescription(label);

        LinearLayout inner = new LinearLayout(context);
        inner.setOrientation(LinearLayout.HORIZONTAL);
        inner.setGravity(Gravity.CENTER);
        ImageView icon = new ImageView(context);
        Drawable d = ContextCompat.getDrawable(context, iconRes);
        if (d != null) {
            Drawable m = d.mutate();
            m.setColorFilter(fg, PorterDuff.Mode.SRC_IN);
            icon.setImageDrawable(m);
        }
        inner.addView(icon, LayoutHelper.createLinear(20, 20, 0, 0, 8, 0));
        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        tv.setTypeface(AndroidUtilities.bold());
        tv.setTextColor(fg);
        tv.setSingleLine();
        inner.addView(tv, LayoutHelper.createLinear(WRAP_CONTENT, WRAP_CONTENT));
        btn.addView(inner, LayoutHelper.createFrame(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER));
        return btn;
    }

    private LinearLayout buildEmptyState(Context context) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(32), dp(24), dp(32), dp(24));

        FrameLayout badge = new FrameLayout(context);
        badge.setBackground(pill(colors.primaryContainer, 28, 0, 0));
        ImageView logo = new ImageView(context);
        Drawable d = ContextCompat.getDrawable(context, R.drawable.mzgram_notification);
        if (d != null) {
            Drawable m = d.mutate();
            m.setColorFilter(colors.onPrimaryContainer, PorterDuff.Mode.SRC_IN);
            logo.setImageDrawable(m);
        }
        badge.addView(logo, LayoutHelper.createFrame(40, 40, Gravity.CENTER));
        box.addView(badge, LayoutHelper.createLinear(76, 76, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 16));

        TextView msg = new TextView(context);
        msg.setText(getString(R.string.MZMusicRecapEmpty));
        msg.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        msg.setTextColor(colors.onSurfaceVariant);
        msg.setGravity(Gravity.CENTER);
        box.addView(msg, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
        return box;
    }

    private void updateChipStyles() {
        ListeningStats.Period[] periods = ListeningStats.Period.values();
        for (int i = 0; i < periodChips.length; i++) {
            TextView chip = periodChips[i];
            if (chip == null) continue;
            boolean sel = periods[i] == activePeriod;
            chip.setBackground(pill(sel ? colors.primaryContainer : colors.surfaceLow, 20,
                    sel ? 0 : dp(1), colors.outlineVariant));
            chip.setTextColor(sel ? colors.onPrimaryContainer : colors.onSurfaceVariant);
        }
    }

    private void reloadReport() {
        final ListeningStats.Period period = activePeriod;
        Utilities.globalQueue.postRunnable(() -> {
            ListeningStats.RecapReport built = stats.buildRecap(period);
            AndroidUtilities.runOnUIThread(() -> {
                if (fragmentView == null || period != activePeriod) return;
                report = built;
                slides.clear();
                if (report != null && !report.isEmpty()) {
                    slides.add(SLIDE_OVERVIEW);
                    if (!report.topTracks.isEmpty()) {
                        slides.add(SLIDE_TOP_SONG);
                        if (report.topTracks.size() > 1) slides.add(SLIDE_TOP_SONGS);
                    }
                    if (!report.topArtists.isEmpty()) {
                        slides.add(SLIDE_TOP_ARTISTS);
                    }
                    if (!report.topAlbums.isEmpty()) {
                        slides.add(SLIDE_TOP_ALBUMS);
                    }
                    if (!report.topArtists.isEmpty() && !report.topArtistDays.isEmpty() && period != ListeningStats.Period.DAY) {
                        slides.add(SLIDE_CALENDAR);
                    }
                    if (!report.topGenres.isEmpty()) {
                        slides.add(SLIDE_GENRES);
                    }
                    slides.add(SLIDE_SUMMARY);
                }
                boolean empty = slides.isEmpty();
                emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
                pager.setVisibility(empty ? View.GONE : View.VISIBLE);
                segmentsRow.setVisibility(empty ? View.GONE : View.VISIBLE);
                bottomBar.setVisibility(empty ? View.GONE : View.VISIBLE);
                currentSlide = 0;
                rebuildSegments();
                adapter.notifyDataSetChanged();
                if (!empty) pager.scrollToPosition(0);
            });
        });
    }

    private void rebuildSegments() {
        segmentsRow.removeAllViews();
        segmentBars.clear();
        for (int i = 0; i < slides.size(); i++) {
            View bar = new View(segmentsRow.getContext());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(3), 1f);
            lp.setMargins(i == 0 ? 0 : dp(3), 0, i == slides.size() - 1 ? 0 : dp(3), 0);
            bar.setLayoutParams(lp);
            segmentBars.add(bar);
            segmentsRow.addView(bar);
        }
        updateSegments();
    }

    private void updateSegments() {
        for (int i = 0; i < segmentBars.size(); i++) {
            int col = i == currentSlide ? colors.primary
                    : (i < currentSlide ? ColorUtils.setAlphaComponent(colors.primary, 130) : colors.outlineVariant);
            segmentBars.get(i).setBackground(pill(col, 2, 0, 0));
        }
    }

    private void confirmReset(Context context) {
        new AlertDialog.Builder(context)
                .setTitle(getString(R.string.Reset))
                .setMessage(getString(R.string.MZMusicRecapEmpty))
                .setPositiveButton(getString(R.string.Reset), (d, w) -> {
                    stats.reset();
                    reloadReport();
                })
                .setNegativeButton(getString(R.string.Cancel), null)
                .show();
    }

    private void exportCurrentSlide(boolean share) {
        if (getParentActivity() == null || pager == null || slides.isEmpty()) return;
        RecyclerView.ViewHolder vh = pager.findViewHolderForAdapterPosition(currentSlide);
        if (vh == null || !(vh.itemView instanceof ViewGroup)) return;
        View card = ((ViewGroup) vh.itemView).getChildAt(0);
        if (card == null || card.getWidth() <= 0 || card.getHeight() <= 0) return;

        int targetW = 1080;
        float scale = (float) targetW / card.getWidth();
        int targetH = Math.max(1350, Math.round(card.getHeight() * scale));
        Bitmap bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.drawColor(colors.surface);
        canvas.scale(scale, scale);
        card.draw(canvas);

        Context app = getParentActivity().getApplicationContext();
        String fileName = "MZGram_Recap_" + activePeriod.name().toLowerCase(Locale.US) + "_" + System.currentTimeMillis() + ".png";
        Utilities.globalQueue.postRunnable(() -> {
            File shareFile = null;
            boolean saved = false;
            try {
                if (share) {
                    shareFile = new File(app.getCacheDir(), fileName);
                    try (FileOutputStream fos = new FileOutputStream(shareFile)) {
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
                    }
                    saved = shareFile.exists();
                } else if (Build.VERSION.SDK_INT >= 29) {
                    ContentResolver cr = app.getContentResolver();
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.Images.Media.DISPLAY_NAME, fileName);
                    cv.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                    cv.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/MZGram");
                    Uri uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                    if (uri != null) {
                        try (OutputStream os = cr.openOutputStream(uri)) {
                            if (os != null) {
                                bmp.compress(Bitmap.CompressFormat.PNG, 100, os);
                                saved = true;
                            }
                        }
                    }
                } else {
                    File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "MZGram");
                    if (!dir.exists()) dir.mkdirs();
                    File out = new File(dir, fileName);
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
                    }
                    saved = out.exists();
                }
            } catch (Throwable ignored) {
            } finally {
                bmp.recycle();
            }
            File finalFile = shareFile;
            boolean finalSaved = saved;
            AndroidUtilities.runOnUIThread(() -> {
                if (getParentActivity() == null) return;
                if (share && finalFile != null && finalFile.exists()) {
                    try {
                        Uri uri = FileProvider.getUriForFile(getParentActivity(),
                                ApplicationLoader.getApplicationId() + ".provider", finalFile);
                        Intent intent = new Intent(Intent.ACTION_SEND);
                        intent.setType("image/png");
                        intent.putExtra(Intent.EXTRA_STREAM, uri);
                        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        getParentActivity().startActivity(Intent.createChooser(intent, getString(R.string.MZMusicRecapTitle)));
                    } catch (Throwable ignored) {
                    }
                } else if (!share && finalSaved) {
                    BulletinFactory.of(this).createSimpleBulletin(R.drawable.msg_download, getString(R.string.MZMusicRecapSaved)).show();
                }
            });
        });
    }

    private String formatPeriodRange() {
        if (report == null) return "";
        Locale loc = Locale.getDefault();
        if (report.period == ListeningStats.Period.DAY) {
            return new SimpleDateFormat("d MMM yyyy", loc).format(new Date(report.endMs));
        }
        if (report.period == ListeningStats.Period.YEAR) {
            return new SimpleDateFormat("yyyy", loc).format(new Date(report.endMs));
        }
        SimpleDateFormat fmt = new SimpleDateFormat("d MMM", loc);
        return fmt.format(new Date(report.startMs)) + " - " + fmt.format(new Date(report.endMs));
    }

    private String formatMinutesLabel(long seconds) {
        long mins = Math.max(1, seconds / 60);
        return mins + " " + getString(R.string.MZMusicRecapMinutes);
    }

    private final class SlideAdapter extends RecyclerView.Adapter<SlideHolder> {
        @NonNull
        @Override
        public SlideHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            FrameLayout wrapper = new FrameLayout(parent.getContext());
            wrapper.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, MATCH_PARENT));
            wrapper.setPadding(dp(16), dp(4), dp(16), dp(8));
            return new SlideHolder(wrapper);
        }

        @Override
        public void onBindViewHolder(@NonNull SlideHolder holder, int position) {
            holder.bind(slides.get(position));
        }

        @Override
        public int getItemCount() {
            return slides.size();
        }
    }

    private final class SlideHolder extends RecyclerView.ViewHolder {
        final FrameLayout wrapper;

        SlideHolder(FrameLayout wrapper) {
            super(wrapper);
            this.wrapper = wrapper;
        }

        void bind(int slideType) {
            wrapper.removeAllViews();
            if (report == null) return;
            Context ctx = wrapper.getContext();

            // Solid Material 3 tonal card container (fits screen cleanly, scrolls internally if narrow)
            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(pill(colors.surfaceLow, 28, dp(1), colors.outlineVariant));
            card.setPadding(dp(20), dp(20), dp(20), dp(16));

            // Top header: period range + slide title
            TextView rangeTv = new TextView(ctx);
            rangeTv.setText(formatPeriodRange());
            rangeTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            rangeTv.setTextColor(colors.primary);
            rangeTv.setTypeface(AndroidUtilities.bold());
            rangeTv.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
            card.addView(rangeTv, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 4));

            TextView titleTv = new TextView(ctx);
            titleTv.setText(slideTitle(slideType));
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22);
            titleTv.setTypeface(AndroidUtilities.bold());
            titleTv.setTextColor(colors.onSurface);
            titleTv.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
            card.addView(titleTv, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 16));

            // Middle body (scrollable on compact screens)
            ScrollView bodyScroll = new ScrollView(ctx);
            bodyScroll.setVerticalScrollBarEnabled(false);
            bodyScroll.setFillViewport(true);
            LinearLayout body = new LinearLayout(ctx);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setGravity(Gravity.CENTER_VERTICAL);

            switch (slideType) {
                case SLIDE_OVERVIEW -> buildOverviewBody(ctx, body);
                case SLIDE_TOP_SONG -> buildTopSongBody(ctx, body);
                case SLIDE_TOP_SONGS -> buildRankedListBody(ctx, body, report.topTracks, false);
                case SLIDE_TOP_ARTISTS -> buildRankedListBody(ctx, body, report.topArtists, true);
                case SLIDE_TOP_ALBUMS -> buildRankedListBody(ctx, body, report.topAlbums, false);
                case SLIDE_CALENDAR -> buildCalendarBody(ctx, body);
                case SLIDE_GENRES -> buildGenresBody(ctx, body);
                case SLIDE_SUMMARY -> buildSummaryBody(ctx, body);
            }

            bodyScroll.addView(body, LayoutHelper.createFrame(MATCH_PARENT, WRAP_CONTENT));
            card.addView(bodyScroll, LayoutHelper.createLinear(MATCH_PARENT, 0, 1f));

            // Footer branding (MZGram mosasaur + "MZGram Music")
            LinearLayout footer = new LinearLayout(ctx);
            footer.setOrientation(LinearLayout.HORIZONTAL);
            footer.setGravity(Gravity.CENTER_VERTICAL);
            footer.setPadding(0, dp(12), 0, 0);

            FrameLayout logoWrap = new FrameLayout(ctx);
            logoWrap.setBackground(pill(colors.primaryContainer, 10, 0, 0));
            ImageView logo = new ImageView(ctx);
            Drawable ld = ContextCompat.getDrawable(ctx, R.drawable.mzgram_notification);
            if (ld != null) {
                Drawable m = ld.mutate();
                m.setColorFilter(colors.onPrimaryContainer, PorterDuff.Mode.SRC_IN);
                logo.setImageDrawable(m);
            }
            logoWrap.addView(logo, LayoutHelper.createFrame(16, 16, Gravity.CENTER));
            footer.addView(logoWrap, LayoutHelper.createLinear(28, 28, 0, 0, 8, 0));

            TextView brand = new TextView(ctx);
            brand.setText("MZGram Music");
            brand.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            brand.setTypeface(AndroidUtilities.bold());
            brand.setTextColor(colors.onSurfaceVariant);
            footer.addView(brand, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f));

            TextView slideNum = new TextView(ctx);
            slideNum.setText((slides.indexOf(slideType) + 1) + " / " + slides.size());
            slideNum.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            slideNum.setTextColor(colors.onSurfaceVariant);
            footer.addView(slideNum, LayoutHelper.createLinear(WRAP_CONTENT, WRAP_CONTENT));

            card.addView(footer, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
            wrapper.addView(card, LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));
        }

        private String slideTitle(int type) {
            return switch (type) {
                case SLIDE_OVERVIEW -> getString(R.string.MZMusicRecapListened);
                case SLIDE_TOP_SONG -> getString(R.string.MZMusicRecapTopSong);
                case SLIDE_TOP_SONGS -> getString(R.string.MZMusicRecapTopSongs);
                case SLIDE_TOP_ARTISTS -> getString(R.string.MZMusicRecapTopArtists);
                case SLIDE_TOP_ALBUMS -> getString(R.string.MZMusicRecapTopAlbums);
                case SLIDE_CALENDAR -> {
                    String artist = report.topArtists.isEmpty() ? "" : report.topArtists.get(0).title;
                    yield LocaleController.formatString(R.string.MZMusicRecapArtistDays, artist, report.topArtistDays.size());
                }
                case SLIDE_GENRES -> getString(R.string.MZMusicRecapTopGenres);
                default -> getString(R.string.MZMusicRecapSummary);
            };
        }

        private void buildOverviewBody(Context ctx, LinearLayout body) {
            LinearLayout hero = new LinearLayout(ctx);
            hero.setOrientation(LinearLayout.VERTICAL);
            hero.setGravity(Gravity.CENTER);
            hero.setBackground(pill(colors.primaryContainer, 24, 0, 0));
            hero.setPadding(dp(20), dp(28), dp(20), dp(28));

            long mins = Math.max(1, report.totalSeconds / 60);
            TextView bigNum = new TextView(ctx);
            bigNum.setText(String.format(Locale.getDefault(), "%,d", mins));
            bigNum.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 48);
            bigNum.setTypeface(AndroidUtilities.bold());
            bigNum.setTextColor(colors.onPrimaryContainer);
            bigNum.setGravity(Gravity.CENTER);
            hero.addView(bigNum, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

            TextView unit = new TextView(ctx);
            String unitText = mins >= 60
                    ? (getString(R.string.MZMusicRecapMinutes) + " · " + ListeningStats.formatTotalTime(report.totalSeconds))
                    : getString(R.string.MZMusicRecapMinutes);
            unit.setText(unitText);
            unit.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            unit.setTextColor(ColorUtils.setAlphaComponent(colors.onPrimaryContainer, 210));
            unit.setGravity(Gravity.CENTER);
            hero.addView(unit, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 4, 0, 0));

            body.addView(hero, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 14));

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.addView(metricTile(ctx, String.valueOf(report.totalPlays), getString(R.string.MZMusicStatsPlays)),
                    LayoutHelper.createLinear(0, WRAP_CONTENT, 1f, 0, 0, 8, 0));
            row.addView(metricTile(ctx, String.valueOf(report.uniqueDays), getString(R.string.MZMusicRecapDays)),
                    LayoutHelper.createLinear(0, WRAP_CONTENT, 1f, 8, 0, 0, 0));
            body.addView(row, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 10));

            LinearLayout row2 = new LinearLayout(ctx);
            row2.setOrientation(LinearLayout.HORIZONTAL);
            row2.addView(metricTile(ctx, String.valueOf(report.uniqueArtists), getString(R.string.MZMusicArtists)),
                    LayoutHelper.createLinear(0, WRAP_CONTENT, 1f, 0, 0, 8, 0));
            row2.addView(metricTile(ctx, String.valueOf(report.uniqueTracks), getString(R.string.MZMusicTracks)),
                    LayoutHelper.createLinear(0, WRAP_CONTENT, 1f, 8, 0, 0, 0));
            body.addView(row2, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
        }

        private LinearLayout metricTile(Context ctx, String value, String label) {
            LinearLayout tile = new LinearLayout(ctx);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setBackground(pill(colors.surfaceContainer, 20, 0, 0));
            tile.setPadding(dp(16), dp(14), dp(16), dp(14));

            TextView val = new TextView(ctx);
            val.setText(value);
            val.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 24);
            val.setTypeface(AndroidUtilities.bold());
            val.setTextColor(colors.onSurface);
            tile.addView(val, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

            TextView lbl = new TextView(ctx);
            lbl.setText(label);
            lbl.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            lbl.setTextColor(colors.onSurfaceVariant);
            lbl.setSingleLine();
            lbl.setEllipsize(TextUtils.TruncateAt.END);
            tile.addView(lbl, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 2, 0, 0));
            return tile;
        }

        private void buildTopSongBody(Context ctx, LinearLayout body) {
            if (report.topTracks.isEmpty()) return;
            ListeningStats.RankedItem top = report.topTracks.get(0);

            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setBackground(pill(colors.surfaceContainer, 24, 0, 0));
            card.setPadding(dp(20), dp(20), dp(20), dp(20));

            FrameLayout artWrap = new FrameLayout(ctx);
            ImageView art = createArtworkView(ctx, top.coverRef, false);
            artWrap.addView(art, LayoutHelper.createFrame(210, 210, Gravity.CENTER));
            card.addView(artWrap, LayoutHelper.createLinear(210, 210, Gravity.CENTER_HORIZONTAL, 0, 4, 0, 16));

            TextView badge = new TextView(ctx);
            badge.setText("#1 · " + formatMinutesLabel(top.seconds));
            badge.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            badge.setTypeface(AndroidUtilities.bold());
            badge.setTextColor(colors.onPrimaryContainer);
            badge.setBackground(pill(colors.primaryContainer, 14, 0, 0));
            badge.setPadding(dp(14), dp(6), dp(14), dp(6));
            card.addView(badge, LayoutHelper.createLinear(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 12));

            TextView t = new TextView(ctx);
            t.setText(top.title);
            t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
            t.setTypeface(AndroidUtilities.bold());
            t.setTextColor(colors.onSurface);
            t.setGravity(Gravity.CENTER);
            t.setMaxLines(2);
            t.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(t, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 4));

            if (!top.subtitle.isEmpty()) {
                TextView a = new TextView(ctx);
                a.setText(top.subtitle);
                a.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
                a.setTextColor(colors.onSurfaceVariant);
                a.setGravity(Gravity.CENTER);
                a.setSingleLine();
                a.setEllipsize(TextUtils.TruncateAt.END);
                card.addView(a, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
            }
            body.addView(card, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
        }

        private void buildRankedListBody(Context ctx, LinearLayout body, List<ListeningStats.RankedItem> items, boolean circular) {
            if (items.isEmpty()) return;
            ListeningStats.RankedItem first = items.get(0);

            // Featured #1 card
            LinearLayout hero = new LinearLayout(ctx);
            hero.setOrientation(LinearLayout.HORIZONTAL);
            hero.setGravity(Gravity.CENTER_VERTICAL);
            hero.setBackground(pill(colors.primaryContainer, 20, 0, 0));
            hero.setPadding(dp(14), dp(14), dp(14), dp(14));

            ImageView heroArt = createArtworkView(ctx, first.coverRef, circular);
            hero.addView(heroArt, LayoutHelper.createLinear(76, 76, 0, 0, 14, 0));

            LinearLayout heroInfo = new LinearLayout(ctx);
            heroInfo.setOrientation(LinearLayout.VERTICAL);
            TextView rank1 = new TextView(ctx);
            rank1.setText("#1 · " + formatMinutesLabel(first.seconds));
            rank1.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            rank1.setTypeface(AndroidUtilities.bold());
            rank1.setTextColor(ColorUtils.setAlphaComponent(colors.onPrimaryContainer, 210));
            heroInfo.addView(rank1, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

            TextView title1 = new TextView(ctx);
            title1.setText(first.title);
            title1.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
            title1.setTypeface(AndroidUtilities.bold());
            title1.setTextColor(colors.onPrimaryContainer);
            title1.setMaxLines(2);
            title1.setEllipsize(TextUtils.TruncateAt.END);
            heroInfo.addView(title1, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 2, 0, 0));

            if (!first.subtitle.isEmpty()) {
                TextView sub1 = new TextView(ctx);
                sub1.setText(first.subtitle);
                sub1.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
                sub1.setTextColor(ColorUtils.setAlphaComponent(colors.onPrimaryContainer, 200));
                sub1.setSingleLine();
                sub1.setEllipsize(TextUtils.TruncateAt.END);
                heroInfo.addView(sub1, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 2, 0, 0));
            }
            hero.addView(heroInfo, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f));
            body.addView(hero, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 12));

            // Ranked #2..#5 rows
            for (int i = 1; i < items.size(); i++) {
                ListeningStats.RankedItem item = items.get(i);
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackground(pill(colors.surfaceContainer, 16, 0, 0));
                row.setPadding(dp(12), dp(10), dp(12), dp(10));

                TextView num = new TextView(ctx);
                num.setText(String.valueOf(i + 1));
                num.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
                num.setTypeface(AndroidUtilities.bold());
                num.setTextColor(colors.primary);
                num.setGravity(Gravity.CENTER);
                row.addView(num, LayoutHelper.createLinear(24, WRAP_CONTENT, 0, 0, 8, 0));

                ImageView thumb = createArtworkView(ctx, item.coverRef, circular);
                row.addView(thumb, LayoutHelper.createLinear(44, 44, 0, 0, 12, 0));

                LinearLayout col = new LinearLayout(ctx);
                col.setOrientation(LinearLayout.VERTICAL);
                TextView tv = new TextView(ctx);
                tv.setText(item.title);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
                tv.setTypeface(AndroidUtilities.bold());
                tv.setTextColor(colors.onSurface);
                tv.setSingleLine();
                tv.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(tv, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

                String sub = item.subtitle.isEmpty() ? formatMinutesLabel(item.seconds)
                        : (item.subtitle + " · " + formatMinutesLabel(item.seconds));
                TextView sv = new TextView(ctx);
                sv.setText(sub);
                sv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
                sv.setTextColor(colors.onSurfaceVariant);
                sv.setSingleLine();
                sv.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(sv, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 1, 0, 0));

                row.addView(col, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f));
                body.addView(row, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 8));
            }
        }

        private void buildCalendarBody(Context ctx, LinearLayout body) {
            if (report.topArtists.isEmpty()) return;
            Calendar cal = Calendar.getInstance();
            cal.setTimeInMillis(report.startMs);
            Calendar endCal = Calendar.getInstance();
            endCal.setTimeInMillis(report.endMs);

            String[] shortMonths = new DateFormatSymbols(Locale.getDefault()).getShortMonths();

            // Group days by month in a clean 3-column (or 1-column for week/month) Material grid
            ArrayList<int[]> months = new ArrayList<>(); // [year, month]
            Calendar iter = (Calendar) cal.clone();
            iter.set(Calendar.DAY_OF_MONTH, 1);
            while (iter.get(Calendar.YEAR) < endCal.get(Calendar.YEAR)
                    || (iter.get(Calendar.YEAR) == endCal.get(Calendar.YEAR) && iter.get(Calendar.MONTH) <= endCal.get(Calendar.MONTH))) {
                months.add(new int[]{iter.get(Calendar.YEAR), iter.get(Calendar.MONTH)});
                iter.add(Calendar.MONTH, 1);
            }

            int cols = months.size() >= 3 ? 3 : months.size();
            for (int r = 0; r < months.size(); r += cols) {
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                for (int c = 0; c < cols; c++) {
                    int idx = r + c;
                    if (idx >= months.size()) {
                        row.addView(new View(ctx), LayoutHelper.createLinear(0, WRAP_CONTENT, 1f));
                        continue;
                    }
                    int year = months.get(idx)[0];
                    int month = months.get(idx)[1];
                    LinearLayout mBox = new LinearLayout(ctx);
                    mBox.setOrientation(LinearLayout.VERTICAL);
                    mBox.setBackground(pill(colors.surfaceContainer, 14, 0, 0));
                    mBox.setPadding(dp(8), dp(8), dp(8), dp(8));

                    TextView mLbl = new TextView(ctx);
                    String mName = (month >= 0 && month < shortMonths.length) ? shortMonths[month] : String.valueOf(month + 1);
                    mLbl.setText(mName.toUpperCase(Locale.getDefault()));
                    mLbl.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
                    mLbl.setTypeface(AndroidUtilities.bold());
                    mLbl.setTextColor(colors.primary);
                    mLbl.setGravity(Gravity.CENTER);
                    mBox.addView(mLbl, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 6));

                    Calendar mc = Calendar.getInstance();
                    mc.set(year, month, 1, 12, 0, 0);
                    int maxDay = mc.getActualMaximum(Calendar.DAY_OF_MONTH);
                    int dotSize = cols == 3 ? dp(8) : dp(14);
                    int dotMargin = cols == 3 ? dp(2) : dp(3);

                    for (int d = 1; d <= maxDay; d += 7) {
                        LinearLayout weekRow = new LinearLayout(ctx);
                        weekRow.setOrientation(LinearLayout.HORIZONTAL);
                        weekRow.setGravity(Gravity.CENTER);
                        for (int wd = 0; wd < 7; wd++) {
                            int dayNum = d + wd;
                            View dot = new View(ctx);
                            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dotSize, dotSize);
                            dlp.setMargins(dotMargin, dotMargin, dotMargin, dotMargin);
                            dot.setLayoutParams(dlp);
                            if (dayNum <= maxDay) {
                                String key = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, dayNum);
                                boolean active = report.topArtistDays.contains(key);
                                dot.setBackground(pill(active ? colors.primary : ColorUtils.setAlphaComponent(colors.outlineVariant, 150),
                                        dotSize / 2, 0, 0));
                            } else {
                                dot.setVisibility(View.INVISIBLE);
                            }
                            weekRow.addView(dot);
                        }
                        mBox.addView(weekRow, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
                    }
                    row.addView(mBox, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f, c == 0 ? 0 : 4, 0, c == cols - 1 ? 0 : 4, 0));
                }
                body.addView(row, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 8));
            }
        }

        private void buildGenresBody(Context ctx, LinearLayout body) {
            int[] barColors = new int[]{
                    colors.primaryContainer,
                    colors.secondaryContainer,
                    colors.surfaceContainer,
                    colors.surfaceContainer,
                    colors.surfaceContainer
            };
            int[] textColors = new int[]{
                    colors.onPrimaryContainer,
                    colors.onSecondaryContainer,
                    colors.onSurface,
                    colors.onSurface,
                    colors.onSurface
            };
            for (int i = 0; i < report.topGenres.size(); i++) {
                ListeningStats.GenreStat g = report.topGenres.get(i);
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackground(pill(barColors[Math.min(i, barColors.length - 1)], 18, 0, 0));
                row.setPadding(dp(16), dp(14), dp(16), dp(14));

                TextView name = new TextView(ctx);
                name.setText((i + 1) + ". " + g.genre);
                name.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
                name.setTypeface(AndroidUtilities.bold());
                name.setTextColor(textColors[Math.min(i, textColors.length - 1)]);
                name.setSingleLine();
                name.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(name, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f));

                TextView pct = new TextView(ctx);
                pct.setText(g.percent + "%");
                pct.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
                pct.setTypeface(AndroidUtilities.bold());
                pct.setTextColor(textColors[Math.min(i, textColors.length - 1)]);
                row.addView(pct, LayoutHelper.createLinear(WRAP_CONTENT, WRAP_CONTENT, 8, 0, 0, 0));

                body.addView(row, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 10));
            }
        }

        private void buildSummaryBody(Context ctx, LinearLayout body) {
            if (!report.topArtists.isEmpty()) {
                body.addView(sectionHeading(ctx, getString(R.string.MZMusicRecapTopArtists)),
                        LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 6));
                body.addView(compactSummaryBlock(ctx, report.topArtists, true),
                        LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 14));
            }
            if (!report.topTracks.isEmpty()) {
                body.addView(sectionHeading(ctx, getString(R.string.MZMusicRecapTopSongs)),
                        LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 6));
                body.addView(compactSummaryBlock(ctx, report.topTracks, false),
                        LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 14));
            }
            // Total listening time bar
            LinearLayout timeBar = new LinearLayout(ctx);
            timeBar.setOrientation(LinearLayout.HORIZONTAL);
            timeBar.setGravity(Gravity.CENTER_VERTICAL);
            timeBar.setBackground(pill(colors.primaryContainer, 18, 0, 0));
            timeBar.setPadding(dp(16), dp(12), dp(16), dp(12));

            TextView lbl = new TextView(ctx);
            lbl.setText(getString(R.string.MZMusicStatsTime));
            lbl.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            lbl.setTextColor(colors.onPrimaryContainer);
            timeBar.addView(lbl, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f));

            TextView val = new TextView(ctx);
            val.setText(formatMinutesLabel(report.totalSeconds));
            val.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            val.setTypeface(AndroidUtilities.bold());
            val.setTextColor(colors.onPrimaryContainer);
            timeBar.addView(val, LayoutHelper.createLinear(WRAP_CONTENT, WRAP_CONTENT));

            body.addView(timeBar, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
        }

        private TextView sectionHeading(Context ctx, String text) {
            TextView tv = new TextView(ctx);
            tv.setText(text);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            tv.setTypeface(AndroidUtilities.bold());
            tv.setTextColor(colors.primary);
            return tv;
        }

        private LinearLayout compactSummaryBlock(Context ctx, List<ListeningStats.RankedItem> items, boolean circular) {
            LinearLayout box = new LinearLayout(ctx);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackground(pill(colors.surfaceContainer, 18, 0, 0));
            box.setPadding(dp(12), dp(10), dp(12), dp(10));
            for (int i = 0; i < Math.min(5, items.size()); i++) {
                ListeningStats.RankedItem it = items.get(i);
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, dp(3), 0, dp(3));

                ImageView thumb = createArtworkView(ctx, it.coverRef, circular);
                row.addView(thumb, LayoutHelper.createLinear(32, 32, 0, 0, 10, 0));

                TextView tv = new TextView(ctx);
                tv.setText((i + 1) + ". " + it.title + (it.subtitle.isEmpty() ? "" : (" - " + it.subtitle)));
                tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
                tv.setTypeface(i == 0 ? AndroidUtilities.bold() : null);
                tv.setTextColor(colors.onSurface);
                tv.setSingleLine();
                tv.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(tv, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f));
                box.addView(row, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
            }
            return box;
        }

        private ImageView createArtworkView(Context ctx, String coverRef, boolean circular) {
            ImageView img = new ImageView(ctx);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setBackground(pill(colors.surfaceHigh, circular ? 999 : 14, 0, 0));
            img.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    if (circular) {
                        outline.setOval(0, 0, view.getWidth(), view.getHeight());
                    } else {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(14));
                    }
                }
            });
            img.setClipToOutline(true);

            Runnable placeholder = () -> {
                Drawable d = ContextCompat.getDrawable(ctx, R.drawable.mzgram_notification);
                if (d != null) {
                    Drawable m = d.mutate();
                    m.setColorFilter(colors.onSurfaceVariant, PorterDuff.Mode.SRC_IN);
                    img.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                    img.setImageDrawable(m);
                }
            };

            if (coverRef != null && coverRef.startsWith("http")) {
                RemoteArtwork.bind(img, coverRef, placeholder, bmp -> {
                    img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    img.setImageBitmap(bmp);
                });
            } else {
                placeholder.run();
            }
            return img;
        }
    }

    private GradientDrawable pill(int fill, int radiusDp, int strokePx, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        if (strokePx > 0) d.setStroke(strokePx, strokeColor);
        return d;
    }
}
