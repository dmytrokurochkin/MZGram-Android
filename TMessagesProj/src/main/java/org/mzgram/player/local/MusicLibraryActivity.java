package org.mzgram.player.local;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.ui.Components.LayoutHelper.MATCH_PARENT;
import static org.telegram.ui.Components.LayoutHelper.WRAP_CONTENT;

import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONException;
import org.mzgram.appearance.MainTabsUiHelper;
import org.mzgram.player.AudioFileCover;
import org.mzgram.player.CoverImage;
import org.mzgram.player.Md3Player;
import org.mzgram.player.PlayerColors;
import org.mzgram.player.local.MusicLibrary.Group;
import org.mzgram.player.local.MusicLibrary.Track;
import org.mzgram.player.local.MusicPlaylists.Playlist;
import org.mzgram.player.online.OnlineMusicPreferences;
import org.mzgram.player.online.OnlineTrack;
import org.mzgram.player.online.RemoteArtwork;
import org.mzgram.player.online.TelegramMusicSearch;
import org.mzgram.player.online.YouTubeMusicClient;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.MainTabsActivity;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class MusicLibraryActivity extends BaseFragment implements MainTabsActivity.TabFragmentDelegate,
        NotificationCenter.NotificationCenterDelegate {

    private static final int REQUEST_AUDIO = 7341;
    private static final int MENU_REFRESH = 1;
    private static final int MENU_PLAYLIST_EDIT = 2;
    private static final int MENU_STATS = 3;
    private static final int MAX_LOCAL_QUEUE_WINDOW = 150;

    private static final int TAB_TRACKS = 0;
    private static final int TAB_ONLINE = 1;
    private static final int TAB_PLAYLISTS = 2;
    private static final int TAB_ALBUMS = 3;
    private static final int TAB_ARTISTS = 4;
    private static final int TAB_FOLDERS = 5;

    private static final int DETAIL_NONE = 0;
    private static final int DETAIL_FAVORITES = 1;
    private static final int DETAIL_PLAYLIST = 2;
    private static final int DETAIL_ALBUM = 3;
    private static final int DETAIL_ARTIST = 4;
    private static final int DETAIL_FOLDER = 5;

    private static final int VIEW_TRACKS_HEADER = 0;
    private static final int VIEW_DETAIL_HEADER = 1;
    private static final int VIEW_TRACK = 2;
    private static final int VIEW_PLAYLIST_NEW = 3;
    private static final int VIEW_PLAYLIST_FAV = 4;
    private static final int VIEW_PLAYLIST = 5;
    private static final int VIEW_ALBUM_CARD = 6;
    private static final int VIEW_GROUP_ROW = 7;
    private static final int VIEW_ONLINE_HEADER = 8;
    private static final int VIEW_ONLINE_CONSENT = 9;
    private static final int VIEW_ONLINE_TRACK = 10;
    private static final int VIEW_ONLINE_STATUS = 11;
    private static final int VIEW_ONLINE_QUICK_GRID = 12;
    private static final int VIEW_BROWSE_HERO = 13;
    private static final int VIEW_SECTION_TITLE = 14;
    private static final int VIEW_BROWSE_CAROUSEL = 15;
    private static final int VIEW_ONLINE_SHIMMER = 16;

    private static final int[] SORT = {
            R.string.MZMusicTitle,
            R.string.MZMusicArtist,
            R.string.MZMusicNewest,
            R.string.MZMusicSortAlbum,
            R.string.MZMusicSortDuration
    };

    private static final int[] TAB_TITLES = {
            R.string.MZMusicTracks,
            R.string.MZMusicOnline,
            R.string.MZMusicLists,
            R.string.MZMusicAlbums,
            R.string.MZMusicArtists,
            R.string.MZMusicFolders
    };

    private static final int[] TAB_ICONS = {
            R.drawable.search_music_filled,
            R.drawable.msg_search,
            R.drawable.msg_list,
            R.drawable.msg_photos,
            R.drawable.msg_contacts,
            R.drawable.msg_folders
    };

    private final boolean inTabs;
    private PlayerColors colors;
    private MusicPlaylists playlists;
    private OnlineMusicPreferences onlinePrefs;
    private ListeningStats listeningStats;
    private MusicLibrary music;

    private ArrayList<Track> tracks = new ArrayList<>();
    private ArrayList<Group> groups = new ArrayList<>();
    private ArrayList<OnlineTrack> onlineTracks = new ArrayList<>();
    private ArrayList<OnlineTrack> onlineYoutube = new ArrayList<>();
    private ArrayList<OnlineTrack> onlineTelegram = new ArrayList<>();
    private boolean onlineLoading, onlineError;
    private String onlineLastQuery = "";
    private int onlineFilter = YouTubeMusicClient.FILTER_ALL;
    private final ArrayDeque<OnlineTrack> browseStack = new ArrayDeque<>();
    private OnlineTrack browsingOnline;
    private YouTubeMusicClient.BrowsePage browsingPage;
    private final ArrayList<BrowseRow> browseRows = new ArrayList<>();
    private String homeSeedSignature = "";
    private boolean homePreloading;
    private String bufferingTrackKey = "";
    private int onlineSearchId;
    private int tgSearchReqId = -1;
    private boolean showingHomeGrid;

    private int activeTab = TAB_TRACKS;
    private int detailMode = DETAIL_NONE;
    private Playlist selectedPlaylist;
    private Group selectedGroup;

    private boolean loading, denied, failed;
    private int loadId, filterId, playId, bottomPadding, topPadding;

    private LinearLayout rootLayout;
    private LinearLayout controls;
    private HorizontalScrollView chipScroll;
    private final LinearLayout[] chipViews = new LinearLayout[TAB_TITLES.length];
    private final ImageView[] chipIcons = new ImageView[TAB_TITLES.length];
    private final TextView[] chipLabels = new TextView[TAB_TITLES.length];

    private LinearLayout searchPill;
    private EditText search;
    private ImageView searchClear;

    private LinearLayout state;
    private FrameLayout stateIconWrap;
    private ImageView stateIcon;
    private TextView stateTitle, notice, retry;

    private RecyclerView list;
    private GridLayoutManager layoutManager;
    private ActionBarMenuItem refreshItem, editPlaylistItem, statsItem;

    private final Rows rows = new Rows();
    private final Runnable filterRunnable = this::filter;

    private static WeakReference<MusicLibraryActivity> activeInstance;
    private static String pendingArtistName;

    public MusicLibraryActivity(boolean inTabs) {
        this.inTabs = inTabs;
    }

    public static void open() {
        BaseFragment fragment = LaunchActivity.getLastFragment();
        if (fragment instanceof MainTabsActivity tabs) {
            tabs.openDeviceMusic();
        } else if (fragment != null && !(fragment instanceof MusicLibraryActivity)) {
            fragment.presentFragment(new MusicLibraryActivity(false));
        }
    }

    public static boolean canOpenArtist(Context context, String artistName) {
        if (context == null || artistName == null) return false;
        String clean = artistName.replace(" - Topic", "").trim();
        if (clean.isEmpty() || clean.equalsIgnoreCase("Unknown Artist")) return false;
        String unknown = getString(R.string.MZMusicUnknownArtist);
        if (clean.equalsIgnoreCase(unknown)) return false;
        return new OnlineMusicPreferences(context).isYouTubeConsented();
    }

    public static void openArtist(String artistName) {
        if (artistName == null) return;
        String clean = artistName.replace(" - Topic", "").trim();
        if (clean.isEmpty()) return;
        BaseFragment fragment = LaunchActivity.getLastFragment();
        if (fragment instanceof MusicLibraryActivity lib) {
            lib.openOnlineArtistByName(clean);
            return;
        }
        pendingArtistName = clean;
        if (fragment instanceof MainTabsActivity tabs) {
            tabs.openDeviceMusic();
            MusicLibraryActivity existing = activeInstance != null ? activeInstance.get() : null;
            if (existing != null && existing.fragmentView != null) {
                AndroidUtilities.runOnUIThread(existing::consumePendingArtist);
            } else {
                // Retry once after tab view finishes attaching.
                AndroidUtilities.runOnUIThread(() -> {
                    MusicLibraryActivity attached = activeInstance != null ? activeInstance.get() : null;
                    if (attached != null && attached.fragmentView != null) {
                        attached.consumePendingArtist();
                    }
                }, 120);
            }
        } else if (fragment != null) {
            fragment.presentFragment(new MusicLibraryActivity(false));
        }
    }

    private void consumePendingArtist() {
        String artist = pendingArtistName;
        if (artist == null || artist.isEmpty() || fragmentView == null) return;
        pendingArtistName = null;
        openOnlineArtistByName(artist);
    }

    private void openOnlineArtistByName(String artistName) {
        if (artistName == null || artistName.trim().isEmpty() || fragmentView == null) return;
        String clean = artistName.replace(" - Topic", "").trim();
        if (onlinePrefs == null) onlinePrefs = new OnlineMusicPreferences(fragmentView.getContext());
        if (listeningStats == null) listeningStats = new ListeningStats(fragmentView.getContext());

        activeTab = TAB_ONLINE;
        detailMode = DETAIL_NONE;
        selectedPlaylist = null;
        selectedGroup = null;
        updateChipStyles();

        if (!onlinePrefs.isYouTubeConsented()) {
            if (search != null) search.setText(clean);
            bind();
            return;
        }

        OnlineTrack placeholder = new OnlineTrack(
                OnlineTrack.SOURCE_YOUTUBE, OnlineTrack.KIND_ARTIST,
                "", "pending", clean, "", "", 0, "", null);
        if (browsingOnline != null && !browsingOnline.browseId.isEmpty() && !"pending".equals(browsingOnline.browseId)) {
            browseStack.push(browsingOnline);
        }
        browsingOnline = placeholder;
        browsingPage = null;
        browseRows.clear();
        int request = ++onlineSearchId;
        onlineLoading = true;
        onlineError = false;
        onlineTracks.clear();
        if (list != null) list.scrollToPosition(0);
        bind();

        Locale locale = Locale.getDefault();
        Utilities.globalQueue.postRunnable(() -> {
            OnlineTrack artistHit = findOnlineArtistHit(clean, locale);
            if (artistHit == null) {
                String primary = extractPrimaryArtist(clean);
                if (!primary.isEmpty() && !primary.equalsIgnoreCase(clean)) {
                    artistHit = findOnlineArtistHit(primary, locale);
                }
            }
            OnlineTrack finalHit = artistHit;
            AndroidUtilities.runOnUIThread(() -> {
                if (request != onlineSearchId || fragmentView == null) return;
                if (finalHit != null) {
                    openOnlineBrowseInternal(finalHit, false);
                } else {
                    browsingOnline = null;
                    browsingPage = null;
                    browseRows.clear();
                    if (search != null) search.setText(clean);
                    runOnlineSearch();
                }
            });
        });
    }

    private static OnlineTrack findOnlineArtistHit(String query, Locale locale) {
        if (query == null || query.trim().isEmpty()) return null;
        try {
            ArrayList<OnlineTrack> found = YouTubeMusicClient.search(query.trim(), YouTubeMusicClient.FILTER_ARTISTS, locale, 5);
            for (OnlineTrack t : found) {
                if (t.isArtist() && !t.browseId.isEmpty()) {
                    return t;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String extractPrimaryArtist(String raw) {
        if (raw == null) return "";
        String[] seps = new String[]{",", " feat.", " ft.", " & ", " x ", " / ", ";", " і "};
        String s = raw.trim();
        for (String sep : seps) {
            int idx = s.toLowerCase(Locale.ROOT).indexOf(sep);
            if (idx > 0) {
                s = s.substring(0, idx).trim();
            }
        }
        return s;
    }

    @Override
    public boolean onFragmentCreate() {
        getNotificationCenter().addObserver(this, NotificationCenter.messagePlayingDidStart);
        getNotificationCenter().addObserver(this, NotificationCenter.messagePlayingDidReset);
        getNotificationCenter().addObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        if (activeInstance != null && activeInstance.get() == this) {
            activeInstance = null;
        }
        ++loadId;
        ++filterId;
        ++playId;
        ++onlineSearchId;
        TelegramMusicSearch.cancel(currentAccount, tgSearchReqId);
        tgSearchReqId = -1;
        AndroidUtilities.cancelRunOnUIThread(filterRunnable);
        getNotificationCenter().removeObserver(this, NotificationCenter.messagePlayingDidStart);
        getNotificationCenter().removeObserver(this, NotificationCenter.messagePlayingDidReset);
        getNotificationCenter().removeObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        if (list != null) list.setAdapter(null);
        super.onFragmentDestroy();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (list != null) rows.notifyDataSetChanged();
    }

    private void refreshPalette() {
        Theme.ResourcesProvider rp = getResourceProvider();
        colors = PlayerColors.fromSeed(PlayerColors.noCoverSeed(rp), PlayerColors.isDark(rp));
    }

    @Override
    public View createView(Context context) {
        refreshPalette();

        actionBar.setAddToContainer(false);
        actionBar.setCastShadows(false);
        actionBar.setBackgroundColor(colors.surface);
        actionBar.setTitleColor(colors.onSurface);
        actionBar.setSubtitleColor(colors.onSurfaceVariant);
        actionBar.setItemsColor(colors.onSurface, false);
        actionBar.setItemsBackgroundColor(colors.ripple(), false);

        ActionBarMenu menu = actionBar.createMenu();
        statsItem = menu.addItem(MENU_STATS, R.drawable.msg_stats);
        statsItem.setContentDescription(getString(R.string.MZMusicStatsTitle));
        refreshItem = menu.addItem(MENU_REFRESH, R.drawable.msg_retry);
        refreshItem.setContentDescription(getString(R.string.MZMusicRefresh));
        editPlaylistItem = menu.addItem(MENU_PLAYLIST_EDIT, R.drawable.ic_ab_other);
        editPlaylistItem.setContentDescription(getString(R.string.MZMusicEdit));
        editPlaylistItem.setVisibility(View.GONE);

        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    if (onBackPressed(true)) finishFragment();
                } else if (id == MENU_STATS) {
                    presentFragment(new MusicRecapActivity());
                } else if (id == MENU_REFRESH) {
                    if (isOnlineTabActive()) {
                        RemoteArtwork.clear();
                        if (browsingOnline != null) {
                            openOnlineBrowseInternal(browsingOnline, false);
                        } else {
                            if (onlinePrefs != null && onlineLastQuery.isEmpty()) {
                                onlinePrefs.clearHomeCache();
                                homeSeedSignature = "";
                                onlineTracks.clear();
                                onlineYoutube.clear();
                            }
                            runOnlineSearch();
                        }
                    } else {
                        LocalArtwork.clear();
                        load();
                    }
                } else if (id == MENU_PLAYLIST_EDIT && selectedPlaylist != null) {
                    editMenu(selectedPlaylist);
                }
            }
        });

        rootLayout = new LinearLayout(context);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(colors.surface);
        fragmentView = rootLayout;

        AndroidUtilities.removeFromParent(actionBar);
        rootLayout.addView(actionBar, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

        controls = new LinearLayout(context);
        controls.setOrientation(LinearLayout.VERTICAL);
        rootLayout.addView(controls, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

        // Material 3 pill search bar
        searchPill = new LinearLayout(context);
        searchPill.setOrientation(LinearLayout.HORIZONTAL);
        searchPill.setGravity(Gravity.CENTER_VERTICAL);
        searchPill.setPadding(dp(14), 0, dp(6), 0);
        searchPill.setBackground(pillDrawable(colors.surfaceHigh, 24, 0, 0));

        ImageView searchIcon = new ImageView(context);
        searchIcon.setImageResource(R.drawable.msg_search);
        searchIcon.setColorFilter(colors.onSurfaceVariant);
        searchPill.addView(searchIcon, LayoutHelper.createLinear(20, 20, 0, 0, 10, 0));

        search = new EditText(context);
        search.setSingleLine();
        search.setBackground(null);
        search.setHint(getString(R.string.MZMusicSearch));
        search.setTextSize(15);
        search.setTextColor(colors.onSurface);
        search.setHintTextColor(colors.onSurfaceVariant);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v, id, event) -> {
            AndroidUtilities.hideKeyboard(v);
            if (activeTab == TAB_ONLINE && detailMode == DETAIL_NONE) {
                AndroidUtilities.cancelRunOnUIThread(filterRunnable);
                runOnlineSearch();
            }
            return true;
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (searchClear != null) {
                    searchClear.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                }
                ++filterId;
                AndroidUtilities.cancelRunOnUIThread(filterRunnable);
                long delay = (activeTab == TAB_ONLINE && detailMode == DETAIL_NONE) ? 420 : 140;
                AndroidUtilities.runOnUIThread(filterRunnable, delay);
            }
        });
        searchPill.addView(search, LayoutHelper.createLinear(0, MATCH_PARENT, 1f));

        searchClear = new ImageView(context);
        searchClear.setImageResource(R.drawable.msg_close);
        searchClear.setColorFilter(colors.onSurfaceVariant);
        searchClear.setScaleType(ImageView.ScaleType.CENTER);
        searchClear.setBackground(Theme.createSelectorDrawable(colors.ripple(), Theme.RIPPLE_MASK_CIRCLE_20DP));
        searchClear.setContentDescription(getString(R.string.ClearSearch));
        searchClear.setVisibility(View.GONE);
        searchClear.setOnClickListener(v -> {
            search.setText("");
            AndroidUtilities.hideKeyboard(search);
        });
        searchPill.addView(searchClear, LayoutHelper.createLinear(36, 36));
        controls.addView(searchPill, LayoutHelper.createLinear(MATCH_PARENT, 46, 16, 4, 16, 8));

        // Scrollable Material 3 category chips
        chipScroll = new HorizontalScrollView(context);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setClipToPadding(false);
        chipScroll.setPadding(dp(16), 0, dp(16), dp(8));

        LinearLayout chipRow = new LinearLayout(context);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < TAB_TITLES.length; i++) {
            final int tabIndex = i;
            LinearLayout chip = new LinearLayout(context);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(dp(14), 0, dp(16), 0);
            chip.setOnClickListener(v -> selectTab(tabIndex));

            ImageView icon = new ImageView(context);
            icon.setImageResource(TAB_ICONS[i]);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            chip.addView(icon, LayoutHelper.createLinear(18, 18, 0, 0, 7, 0));

            TextView label = new TextView(context);
            label.setText(getString(TAB_TITLES[i]));
            label.setTextSize(13.5f);
            label.setTypeface(AndroidUtilities.bold());
            label.setSingleLine();
            chip.addView(label, LayoutHelper.createLinear(WRAP_CONTENT, WRAP_CONTENT));

            chipViews[i] = chip;
            chipIcons[i] = icon;
            chipLabels[i] = label;
            chipRow.addView(chip, LayoutHelper.createLinear(WRAP_CONTENT, 38, 0, 0, i == TAB_TITLES.length - 1 ? 0 : 8, 0));
        }
        chipScroll.addView(chipRow, LayoutHelper.createFrame(WRAP_CONTENT, WRAP_CONTENT));
        controls.addView(chipScroll, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

        // Empty / Permission / Loading state
        state = new LinearLayout(context);
        state.setOrientation(LinearLayout.VERTICAL);
        state.setGravity(Gravity.CENTER);
        state.setPadding(dp(28), dp(24), dp(28), dp(24));

        stateIconWrap = new FrameLayout(context);
        stateIconWrap.setBackground(pillDrawable(colors.secondaryContainer, 34, 0, 0));
        stateIcon = new ImageView(context);
        stateIcon.setImageResource(R.drawable.search_music_filled);
        stateIcon.setColorFilter(colors.onSecondaryContainer);
        stateIconWrap.addView(stateIcon, LayoutHelper.createFrame(32, 32, Gravity.CENTER));
        state.addView(stateIconWrap, LayoutHelper.createLinear(68, 68, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 16));

        stateTitle = new TextView(context);
        stateTitle.setTextSize(17);
        stateTitle.setTypeface(AndroidUtilities.bold());
        stateTitle.setTextColor(colors.onSurface);
        stateTitle.setGravity(Gravity.CENTER);
        state.addView(stateTitle, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 6));

        notice = new TextView(context);
        notice.setTextSize(14);
        notice.setTextColor(colors.onSurfaceVariant);
        notice.setGravity(Gravity.CENTER);
        state.addView(notice, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 18));

        retry = new TextView(context);
        retry.setTextSize(14.5f);
        retry.setTypeface(AndroidUtilities.bold());
        retry.setGravity(Gravity.CENTER);
        retry.setPadding(dp(24), 0, dp(24), 0);
        retry.setBackground(Theme.AdaptiveRipple.filledRect(colors.primary, 22));
        retry.setTextColor(colors.onPrimary);
        retry.setOnClickListener(v -> requestOrRetry());
        state.addView(retry, LayoutHelper.createLinear(WRAP_CONTENT, 44, Gravity.CENTER_HORIZONTAL));
        rootLayout.addView(state, LayoutHelper.createLinear(MATCH_PARENT, 0, 1f));

        // Main RecyclerView (switches between 1-col list and 2-col album grid)
        list = new RecyclerView(context);
        layoutManager = new GridLayoutManager(context, 1);
        list.setLayoutManager(layoutManager);
        list.setClipToPadding(false);
        list.setItemAnimator(null);
        list.setAdapter(rows);
        rootLayout.addView(list, LayoutHelper.createLinear(MATCH_PARENT, 0, 1f));

        updateChipStyles();
        insets();
        activeInstance = new WeakReference<>(this);
        bind();
        consumePendingArtist();
        return rootLayout;
    }

    private void updateChipStyles() {
        for (int i = 0; i < chipViews.length; i++) {
            if (chipViews[i] == null) continue;
            boolean selected = (i == activeTab);
            chipViews[i].setSelected(selected);
            if (selected) {
                chipViews[i].setBackground(Theme.AdaptiveRipple.filledRect(colors.secondaryContainer, 19));
                chipIcons[i].setColorFilter(colors.onSecondaryContainer);
                chipLabels[i].setTextColor(colors.onSecondaryContainer);
            } else {
                chipViews[i].setBackground(pillDrawable(colors.surfaceLow, 19, dp(1), colors.outlineVariant));
                chipIcons[i].setColorFilter(colors.onSurfaceVariant);
                chipLabels[i].setTextColor(colors.onSurfaceVariant);
            }
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (fragmentView == null) return;
        onlinePrefs = new OnlineMusicPreferences(fragmentView.getContext());
        listeningStats = new ListeningStats(fragmentView.getContext());
        activeInstance = new WeakReference<>(this);
        consumePendingArtist();
        try {
            String prevPlaylistName = selectedPlaylist == null ? null : selectedPlaylist.name;
            playlists = new MusicPlaylists(fragmentView.getContext());
            if (detailMode == DETAIL_PLAYLIST && prevPlaylistName != null) {
                selectedPlaylist = null;
                for (Playlist p : playlists.lists) {
                    if (p.name.equals(prevPlaylistName)) {
                        selectedPlaylist = p;
                        break;
                    }
                }
                if (selectedPlaylist == null) {
                    detailMode = DETAIL_NONE;
                }
            }
        } catch (JSONException e) {
            playlists = null;
            failed = true;
            bind();
            return;
        }
        load();
        preloadOnlineHomeInBackground();
    }

    /** Silently pre-fetches personalized Online Home picks + tile covers while user is on Tracks tab. */
    private void preloadOnlineHomeInBackground() {
        if (homePreloading || onlinePrefs == null || !onlinePrefs.includesYouTube() || !onlinePrefs.isYouTubeConsented()) {
            return;
        }
        // Immediately hydrate from disk cache if empty so switching to Online tab shows tiles in 0ms.
        if (onlineTracks.isEmpty() && onlineLastQuery.isEmpty() && browsingOnline == null) {
            ArrayList<OnlineTrack> cached = onlinePrefs.loadHomeCache();
            if (!cached.isEmpty()) {
                onlineYoutube = cached;
                onlineTracks = cached;
                showingHomeGrid = true;
                RemoteArtwork.preloadThumbs(cached, 18);
            }
        }
        // Keep home tiles stable while cache is fresh (6h) — only refresh on expiry or manual Refresh button.
        if (!onlineTracks.isEmpty() && onlinePrefs.isHomeCacheFresh()) {
            homeSeedSignature = computeHomeSeedSignature();
            return;
        }
        String sig = computeHomeSeedSignature();
        homePreloading = true;
        List<String> recentIds = listeningStats == null ? Collections.emptyList() : listeningStats.recentYouTubeIds(3);
        List<String> topArtists = listeningStats == null ? Collections.emptyList() : listeningStats.topArtistNames(4);
        ArrayList<String> localArtists = collectLocalArtistSeeds();
        Locale locale = Locale.getDefault();
        Utilities.globalQueue.postRunnable(() -> {
            ArrayList<OnlineTrack> fresh = new ArrayList<>();
            try {
                fresh = YouTubeMusicClient.fetchPersonalizedHome(recentIds, topArtists, localArtists, locale, 36);
            } catch (Throwable ignored) {
            }
            ArrayList<OnlineTrack> finalFresh = fresh;
            if (!finalFresh.isEmpty()) {
                RemoteArtwork.preloadThumbs(finalFresh, 18);
            }
            AndroidUtilities.runOnUIThread(() -> {
                homePreloading = false;
                if (finalFresh.isEmpty()) return;
                if (onlinePrefs != null) onlinePrefs.saveHomeCache(finalFresh);
                homeSeedSignature = sig;
                if (browsingOnline == null && onlineLastQuery.isEmpty()) {
                    onlineYoutube = finalFresh;
                    onlineTracks = finalFresh;
                    showingHomeGrid = true;
                    onlineLoading = false;
                    onlineError = false;
                    if (isOnlineTabActive()) bind();
                }
            });
        });
    }

    private void load() {
        int request = ++loadId;
        ++filterId;
        failed = false;
        Context context = fragmentView.getContext().getApplicationContext();
        if (!DeviceMusic.allowed(context)) {
            music = null;
            tracks.clear();
            groups.clear();
            loading = false;
            bind();
            return;
        }
        loading = true;
        bind();
        Utilities.globalQueue.postRunnable(() -> {
            MusicLibrary result;
            try {
                result = DeviceMusic.read(context.getContentResolver());
            } catch (RuntimeException e) {
                result = null;
            }
            MusicLibrary loaded = result;
            AndroidUtilities.runOnUIThread(() -> {
                if (request != loadId) return;
                loading = false;
                music = loaded;
                failed = loaded == null;
                if (failed) {
                    bind();
                } else {
                    refreshSelectedGroup();
                    filter();
                }
            });
        });
    }

    private void refreshSelectedGroup() {
        if (music == null || detailMode == DETAIL_NONE || detailMode == DETAIL_FAVORITES || detailMode == DETAIL_PLAYLIST || selectedGroup == null) {
            return;
        }
        String key = selectedGroup.key;
        Locale locale = Locale.getDefault();
        ArrayList<Group> all;
        if (detailMode == DETAIL_ALBUM) {
            all = music.albums("", getString(R.string.MZMusicUnknownAlbum), getString(R.string.MZMusicUnknownArtist), locale);
        } else if (detailMode == DETAIL_ARTIST) {
            all = music.artists("", getString(R.string.MZMusicUnknownArtist), locale);
        } else {
            all = music.folders("", locale);
        }
        Group matched = null;
        for (Group g : all) {
            if (g.key.equals(key)) {
                matched = g;
                break;
            }
        }
        selectedGroup = matched;
        if (selectedGroup == null) {
            detailMode = DETAIL_NONE;
        }
    }

    private void selectTab(int tab) {
        if (activeTab == tab && detailMode == DETAIL_NONE) {
            if (list != null) list.scrollToPosition(0);
            return;
        }
        activeTab = tab;
        detailMode = DETAIL_NONE;
        selectedPlaylist = null;
        selectedGroup = null;
        updateChipStyles();
        if (list != null) list.scrollToPosition(0);
        filter();
    }

    private void openFavorites() {
        detailMode = DETAIL_FAVORITES;
        selectedPlaylist = null;
        selectedGroup = null;
        clearSearchAndFilter();
    }

    private void openPlaylist(Playlist playlist) {
        detailMode = DETAIL_PLAYLIST;
        selectedPlaylist = playlist;
        selectedGroup = null;
        clearSearchAndFilter();
    }

    private void openGroup(int mode, Group group) {
        detailMode = mode;
        selectedPlaylist = null;
        selectedGroup = group;
        clearSearchAndFilter();
    }

    private void exitDetail() {
        detailMode = DETAIL_NONE;
        selectedPlaylist = null;
        selectedGroup = null;
        clearSearchAndFilter();
    }

    private void clearSearchAndFilter() {
        AndroidUtilities.hideKeyboard(search);
        if (search.length() > 0) {
            search.setText("");
        }
        search.clearFocus();
        AndroidUtilities.cancelRunOnUIThread(filterRunnable);
        if (list != null) list.scrollToPosition(0);
        filter();
    }

    private void filter() {
        int request = ++filterId;
        if (detailMode == DETAIL_NONE && activeTab == TAB_ONLINE) {
            runOnlineSearch();
            return;
        }
        if (playlists == null || music == null || loading) {
            bind();
            return;
        }
        final MusicLibrary source = music;
        final String query = search == null ? "" : search.getText().toString();
        final int order = playlists.order;
        final int tab = activeTab;
        final int mode = detailMode;
        final ArrayList<String> playlistPaths;
        if (mode == DETAIL_PLAYLIST && selectedPlaylist != null) {
            playlistPaths = new ArrayList<>(selectedPlaylist.paths);
        } else if (mode == DETAIL_FAVORITES) {
            playlistPaths = new ArrayList<>(playlists.favorites);
        } else if (selectedGroup != null && (mode == DETAIL_ALBUM || mode == DETAIL_ARTIST || mode == DETAIL_FOLDER)) {
            playlistPaths = new ArrayList<>(selectedGroup.tracks.size());
            for (Track t : selectedGroup.tracks) playlistPaths.add(t.path);
        } else {
            playlistPaths = null;
        }
        final String unknownAlbum = getString(R.string.MZMusicUnknownAlbum);
        final String unknownArtist = getString(R.string.MZMusicUnknownArtist);
        final Locale locale = Locale.getDefault();

        Utilities.globalQueue.postRunnable(() -> {
            ArrayList<Track> nextTracks = new ArrayList<>();
            ArrayList<Group> nextGroups = new ArrayList<>();
            if (mode != DETAIL_NONE) {
                nextTracks = source.select(playlistPaths, query, order, locale);
            } else if (tab == TAB_TRACKS) {
                nextTracks = source.select(null, query, order, locale);
            } else if (tab == TAB_ALBUMS) {
                nextGroups = source.albums(query, unknownAlbum, unknownArtist, locale);
            } else if (tab == TAB_ARTISTS) {
                nextGroups = source.artists(query, unknownArtist, locale);
            } else if (tab == TAB_FOLDERS) {
                nextGroups = source.folders(query, locale);
            }
            ArrayList<Track> finalTracks = nextTracks;
            ArrayList<Group> finalGroups = nextGroups;
            AndroidUtilities.runOnUIThread(() -> {
                if (request != filterId) return;
                tracks = finalTracks;
                groups = finalGroups;
                bind();
            });
        });
    }

    private boolean isOnlineTabActive() {
        return detailMode == DETAIL_NONE && activeTab == TAB_ONLINE;
    }

    private boolean needsYouTubeConsent() {
        return onlinePrefs != null && onlinePrefs.includesYouTube() && !onlinePrefs.isYouTubeConsented();
    }

    private void setOnlineSource(int source) {
        if (onlinePrefs == null) return;
        onlinePrefs.setSource(source);
        browseStack.clear();
        browsingOnline = null;
        browsingPage = null;
        browseRows.clear();
        updateSearchHint();
        runOnlineSearch();
    }

    private void setOnlineFilter(int filter) {
        if (onlineFilter == filter && browsingOnline == null) return;
        onlineFilter = filter;
        browseStack.clear();
        browsingOnline = null;
        browsingPage = null;
        browseRows.clear();
        runOnlineSearch();
    }

    private void openOnlineBrowse(OnlineTrack item) {
        openOnlineBrowseInternal(item, true);
    }

    private void openOnlineBrowseInternal(OnlineTrack item, boolean pushPrevious) {
        if (item == null || item.browseId.isEmpty()) return;
        AndroidUtilities.hideKeyboard(search);
        if (pushPrevious && browsingOnline != null && !browsingOnline.browseId.equals(item.browseId)) {
            browseStack.push(browsingOnline);
        }
        browsingOnline = item;
        browsingPage = null;
        browseRows.clear();
        int request = ++onlineSearchId;
        onlineLoading = true;
        onlineError = false;
        onlineTracks.clear();
        if (list != null) list.scrollToPosition(0);
        bind();
        Locale locale = Locale.getDefault();
        Utilities.globalQueue.postRunnable(() -> {
            YouTubeMusicClient.BrowsePage page = null;
            boolean err = false;
            try {
                page = YouTubeMusicClient.browsePage(item.browseId, item, locale);
            } catch (Throwable e) {
                err = true;
            }
            YouTubeMusicClient.BrowsePage finalPage = page;
            boolean finalErr = err;
            AndroidUtilities.runOnUIThread(() -> {
                if (request != onlineSearchId) return;
                onlineLoading = false;
                browsingPage = finalPage;
                onlineTracks = finalPage != null ? new ArrayList<>(finalPage.songs) : new ArrayList<>();
                boolean emptyPage = finalPage == null || (finalPage.songs.isEmpty()
                        && finalPage.albums.isEmpty() && finalPage.singles.isEmpty() && finalPage.relatedArtists.isEmpty());
                onlineError = finalErr && emptyPage;
                rebuildBrowseRows();
                bind();
            });
        });
    }

    private void rebuildBrowseRows() {
        browseRows.clear();
        if (browsingOnline == null) return;
        if (browsingPage == null) {
            browseRows.add(BrowseRow.status());
            return;
        }
        browseRows.add(BrowseRow.hero(browsingPage));
        if (!browsingPage.songs.isEmpty()) {
            if (browsingPage.isArtist) {
                browseRows.add(BrowseRow.section(getString(R.string.MZMusicTopSongs), ""));
            }
            for (OnlineTrack song : browsingPage.songs) {
                browseRows.add(BrowseRow.track(song));
            }
        }
        if (!browsingPage.albums.isEmpty()) {
            browseRows.add(BrowseRow.section(getString(R.string.MZMusicAlbums), ""));
            browseRows.add(BrowseRow.carousel(browsingPage.albums, false));
        }
        if (!browsingPage.singles.isEmpty()) {
            browseRows.add(BrowseRow.section(getString(R.string.MZMusicSinglesEps), ""));
            browseRows.add(BrowseRow.carousel(browsingPage.singles, false));
        }
        if (!browsingPage.relatedArtists.isEmpty()) {
            browseRows.add(BrowseRow.section(getString(R.string.MZMusicSimilarArtists), ""));
            browseRows.add(BrowseRow.carousel(browsingPage.relatedArtists, true));
        }
        if (browseRows.size() <= 1 && onlineError) {
            browseRows.add(BrowseRow.status());
        }
    }

    private String computeHomeSeedSignature() {
        if (listeningStats == null) return "";
        List<String> ids = listeningStats.recentYouTubeIds(2);
        List<String> artists = listeningStats.topArtistNames(2);
        return ids.toString() + "|" + artists.toString();
    }

    private ArrayList<String> collectLocalArtistSeeds() {
        ArrayList<String> out = new ArrayList<>();
        if (music == null) return out;
        try {
            ArrayList<Group> localArtists = music.artists("", getString(R.string.MZMusicUnknownArtist), Locale.getDefault());
            String unknown = getString(R.string.MZMusicUnknownArtist);
            for (Group g : localArtists) {
                if (g.title != null && !g.title.trim().isEmpty() && !g.title.equalsIgnoreCase(unknown)) {
                    out.add(g.title.trim());
                    if (out.size() >= 3) break;
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private void updateSearchHint() {
        if (search == null) return;
        if (!isOnlineTabActive() || onlinePrefs == null) {
            search.setHint(getString(R.string.MZMusicSearch));
            return;
        }
        int src = onlinePrefs.getSource();
        if (src == OnlineMusicPreferences.SOURCE_YOUTUBE) {
            search.setHint(getString(R.string.MZMusicOnlineSearchYt));
        } else if (src == OnlineMusicPreferences.SOURCE_TELEGRAM) {
            search.setHint(getString(R.string.MZMusicOnlineSearchTg));
        } else {
            search.setHint(getString(R.string.MZMusicOnlineSearchAll));
        }
    }

    private void runOnlineSearch() {
        int request = ++onlineSearchId;
        TelegramMusicSearch.cancel(currentAccount, tgSearchReqId);
        tgSearchReqId = -1;
        onlineError = false;

        String query = search == null ? "" : search.getText().toString().trim();
        onlineLastQuery = query;
        browseStack.clear();
        browsingOnline = null;
        browsingPage = null;
        browseRows.clear();
        if (query.isEmpty()) {
            boolean wantRecs = onlinePrefs != null && onlinePrefs.includesYouTube() && onlinePrefs.isYouTubeConsented();
            if (!wantRecs) {
                onlineLoading = false;
                onlineTracks.clear();
                onlineYoutube.clear();
                onlineTelegram.clear();
                bind();
                return;
            }
            // Always restore home cache when returning from search so search results never leak into Quick picks.
            if (!showingHomeGrid || onlineTracks.isEmpty()) {
                ArrayList<OnlineTrack> cached = onlinePrefs.loadHomeCache();
                if (!cached.isEmpty()) {
                    onlineYoutube = cached;
                    onlineTracks = cached;
                    showingHomeGrid = true;
                    RemoteArtwork.preloadThumbs(cached, 18);
                } else if (!showingHomeGrid) {
                    onlineYoutube.clear();
                    onlineTracks.clear();
                }
            }
            if (showingHomeGrid && !onlineTracks.isEmpty() && onlinePrefs.isHomeCacheFresh() && !onlineError) {
                onlineLoading = false;
                bind();
                return;
            }
            onlineLoading = onlineTracks.isEmpty();
            onlineTelegram.clear();
            bind();
            homeSeedSignature = computeHomeSeedSignature();
            List<String> recentIds = listeningStats == null ? Collections.emptyList() : listeningStats.recentYouTubeIds(3);
            List<String> topArtists = listeningStats == null ? Collections.emptyList() : listeningStats.topArtistNames(4);
            ArrayList<String> localArtists = collectLocalArtistSeeds();
            Locale locale = Locale.getDefault();
            Utilities.globalQueue.postRunnable(() -> {
                ArrayList<OnlineTrack> recs = new ArrayList<>();
                boolean err = false;
                try {
                    recs = YouTubeMusicClient.fetchPersonalizedHome(recentIds, topArtists, localArtists, locale, 36);
                } catch (Throwable e) {
                    err = true;
                }
                ArrayList<OnlineTrack> finalRecs = recs;
                if (!finalRecs.isEmpty()) {
                    RemoteArtwork.preloadThumbs(finalRecs, 18);
                }
                boolean finalErr = err;
                AndroidUtilities.runOnUIThread(() -> {
                    if (request != onlineSearchId) return;
                    onlineLoading = false;
                    if (!finalRecs.isEmpty()) {
                        onlineYoutube = finalRecs;
                        onlineTracks = finalRecs;
                        showingHomeGrid = true;
                        if (onlinePrefs != null) onlinePrefs.saveHomeCache(finalRecs);
                    }
                    onlineError = finalErr && onlineTracks.isEmpty();
                    bind();
                });
            });
            return;
        }
        showingHomeGrid = false;

        boolean wantYt = onlinePrefs != null && onlinePrefs.includesYouTube() && onlinePrefs.isYouTubeConsented();
        boolean wantTg = onlinePrefs != null && onlinePrefs.includesTelegram();
        if (!wantYt && !wantTg) {
            onlineLoading = false;
            onlineTracks.clear();
            onlineYoutube.clear();
            onlineTelegram.clear();
            bind();
            return;
        }

        onlineLoading = true;
        onlineYoutube.clear();
        onlineTelegram.clear();
        onlineTracks.clear();
        bind();

        final int[] pending = {(wantYt ? 1 : 0) + (wantTg ? 1 : 0)};
        final boolean[] ytFailed = {false};

        Runnable finishOne = () -> {
            if (request != onlineSearchId) return;
            pending[0]--;
            mergeOnlineResults();
            if (pending[0] <= 0) {
                onlineLoading = false;
                onlineError = ytFailed[0] && onlineTracks.isEmpty();
            }
            bind();
        };

        if (wantYt) {
            Locale locale = Locale.getDefault();
            int filterMode = onlineFilter;
            Utilities.globalQueue.postRunnable(() -> {
                ArrayList<OnlineTrack> ytList = new ArrayList<>();
                boolean err = false;
                try {
                    ytList = YouTubeMusicClient.search(query, filterMode, locale, 20);
                } catch (Throwable e) {
                    err = true;
                }
                ArrayList<OnlineTrack> finalYt = ytList;
                boolean finalErr = err;
                AndroidUtilities.runOnUIThread(() -> {
                    if (request != onlineSearchId) return;
                    onlineYoutube = finalYt;
                    ytFailed[0] = finalErr;
                    finishOne.run();
                });
            });
        }

        if (wantTg && (onlineFilter == YouTubeMusicClient.FILTER_ALL || onlineFilter == YouTubeMusicClient.FILTER_SONGS)) {
            tgSearchReqId = TelegramMusicSearch.search(currentAccount, query, 20, tgList -> {
                if (request != onlineSearchId) return;
                tgSearchReqId = -1;
                onlineTelegram = tgList;
                finishOne.run();
            });
        } else if (wantTg) {
            pending[0]--;
            if (pending[0] <= 0) {
                onlineLoading = false;
                bind();
            }
        }
    }

    private void mergeOnlineResults() {
        ArrayList<OnlineTrack> merged = new ArrayList<>(onlineYoutube.size() + onlineTelegram.size());
        int yi = 0, ti = 0;
        // Interleave YouTube and Telegram smoothly so both sources are visible near the top.
        while (yi < onlineYoutube.size() || ti < onlineTelegram.size()) {
            for (int k = 0; k < 2 && yi < onlineYoutube.size(); k++) {
                merged.add(onlineYoutube.get(yi++));
            }
            if (ti < onlineTelegram.size()) {
                merged.add(onlineTelegram.get(ti++));
            }
        }
        onlineTracks = YouTubeMusicClient.deduplicate(merged);
    }

    private void playOnline(OnlineTrack track) {
        ArrayList<OnlineTrack> followUp = null;
        if (browsingPage != null && !browsingPage.isArtist && !browsingPage.songs.isEmpty()) {
            int idx = browsingPage.songs.indexOf(track);
            if (idx >= 0 && idx + 1 < browsingPage.songs.size()) {
                followUp = new ArrayList<>(browsingPage.songs.subList(idx + 1, browsingPage.songs.size()));
            }
        }
        playOnlineWithFollowUp(track, followUp, followUp == null);
    }

    private void playOnlineList(List<OnlineTrack> listTracks, boolean shuffle, boolean radioAfter) {
        if (listTracks == null || listTracks.isEmpty()) return;
        ArrayList<OnlineTrack> ordered = new ArrayList<>(listTracks);
        if (shuffle) {
            Collections.shuffle(ordered);
        }
        OnlineTrack first = ordered.get(0);
        ArrayList<OnlineTrack> rest = ordered.size() > 1
                ? new ArrayList<>(ordered.subList(1, ordered.size()))
                : new ArrayList<>();
        playOnlineWithFollowUp(first, rest, radioAfter);
    }

    private void playOnlineWithFollowUp(OnlineTrack track, ArrayList<OnlineTrack> followUp, boolean appendRadio) {
        AndroidUtilities.hideKeyboard(search);
        if (track.isTelegram() && track.telegramMessage != null) {
            ArrayList<MessageObject> tgQueue = new ArrayList<>();
            int startIndex = 0;
            for (OnlineTrack t : onlineTracks) {
                if (t.isTelegram() && t.telegramMessage != null) {
                    if (t == track) startIndex = tgQueue.size();
                    tgQueue.add(t.telegramMessage);
                }
            }
            if (tgQueue.isEmpty()) {
                tgQueue.add(track.telegramMessage);
                startIndex = 0;
            }
            if (MediaController.getInstance().setPlaylist(tgQueue, tgQueue.get(startIndex), 0, false, null)) {
                if (listeningStats != null) listeningStats.recordPlay(track.title, track.artist, track.album, "", track.seconds, track.coverUrl, null);
                Md3Player.open(this, null);
            } else {
                bulletin(R.drawable.msg_info, R.string.MZMusicOnlineError);
            }
            return;
        }

        if (!track.isYouTube() || fragmentView == null) return;
        int request = ++playId;
        int account = currentAccount;
        Context appContext = fragmentView.getContext().getApplicationContext();
        ArrayList<OnlineTrack> followUpCopy = followUp == null ? null : new ArrayList<>(followUp);

        Utilities.globalQueue.postRunnable(() -> {
            // Check offline Music/MZGram files off the main thread; otherwise stream progressively.
            File downloaded = YouTubeMusicClient.findDownloadedFile(appContext, track);
            MessageObject msg = DeviceMusic.onlineStreamSong(account, track, downloaded);
            ArrayList<MessageObject> queue = new ArrayList<>();
            queue.add(msg);
            if (followUpCopy != null) {
                for (OnlineTrack next : followUpCopy) {
                    if (next != null && next.isYouTube() && !next.id.isEmpty()) {
                        File nextDl = YouTubeMusicClient.findDownloadedFile(appContext, next);
                        queue.add(DeviceMusic.onlineStreamSong(account, next, nextDl));
                    }
                }
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (request != playId || getParentActivity() == null) return;
                if (MediaController.getInstance().setPlaylist(queue, msg, 0, false, null)) {
                    if (listeningStats != null) {
                        listeningStats.recordPlay(track.title, track.artist, track.album, "", track.seconds, track.coverUrl, track.id);
                    }
                    // Open full-screen player IMMEDIATELY while ExoPlayer buffers the first chunk (~0.3-0.8s)!
                    Md3Player.open(this, null);
                    if (!track.coverUrl.isEmpty() && msg.audioCover == null) {
                        RemoteArtwork.loadFullAsync(track.coverUrl, bmp -> {
                            if (bmp != null && !bmp.isRecycled()) {
                                msg.audioCover = bmp;
                                if (MediaController.getInstance().getPlayingMessageObject() == msg) {
                                    getNotificationCenter().postNotificationName(NotificationCenter.messagePlayingPlayStateChanged, msg.getId());
                                }
                            }
                        });
                    }
                    if (appendRadio) {
                        prefetchOnlineRadioMetadata(request, account, appContext, track);
                    }
                } else {
                    bulletin(R.drawable.msg_info, R.string.MZMusicOnlineError);
                }
            });
        });
    }

    private void prefetchOnlineRadioMetadata(int sessionRequestId, int account, Context appContext, OnlineTrack seed) {
        if (seed == null || !seed.isYouTube() || seed.id.length() != 11) return;
        Locale locale = Locale.getDefault();
        Utilities.globalQueue.postRunnable(() -> {
            ArrayList<OnlineTrack> radio;
            try {
                radio = YouTubeMusicClient.fetchRadioMix(seed.id, locale, 10);
            } catch (Throwable ignored) {
                return;
            }
            if (sessionRequestId != playId || radio.isEmpty()) return;
            ArrayList<MessageObject> toEnqueue = new ArrayList<>(radio.size());
            for (OnlineTrack next : radio) {
                if (next.id.equals(seed.id)) continue;
                File dl = YouTubeMusicClient.findDownloadedFile(appContext, next);
                toEnqueue.add(DeviceMusic.onlineStreamSong(account, next, dl));
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (sessionRequestId != playId) return;
                for (MessageObject nextMsg : toEnqueue) {
                    MediaController.getInstance().enqueueTrack(nextMsg, false);
                }
            });
        });
    }

    private void enqueueOnline(OnlineTrack track, boolean playNext) {
        if (track.isTelegram() && track.telegramMessage != null) {
            if (MediaController.getInstance().enqueueTrack(track.telegramMessage, playNext)) {
                bulletin(playNext ? R.drawable.ic_playinline : R.drawable.msg_list,
                        playNext ? R.string.MZMusicQueuedNext : R.string.MZMusicQueuedEnd);
            } else {
                bulletin(R.drawable.msg_info, R.string.MZMusicOnlineError);
            }
            return;
        }
        if (!track.isYouTube() || fragmentView == null) return;
        int account = currentAccount;
        Context appContext = fragmentView.getContext().getApplicationContext();
        Utilities.globalQueue.postRunnable(() -> {
            File dl = YouTubeMusicClient.findDownloadedFile(appContext, track);
            MessageObject msg = DeviceMusic.onlineStreamSong(account, track, dl);
            AndroidUtilities.runOnUIThread(() -> {
                if (getParentActivity() == null) return;
                if (MediaController.getInstance().enqueueTrack(msg, playNext)) {
                    bulletin(playNext ? R.drawable.ic_playinline : R.drawable.msg_list,
                            playNext ? R.string.MZMusicQueuedNext : R.string.MZMusicQueuedEnd);
                } else {
                    bulletin(R.drawable.msg_info, R.string.MZMusicOnlineError);
                }
            });
        });
    }

    private void downloadOnlineTrack(OnlineTrack track) {
        if (!track.isYouTube() || fragmentView == null) return;
        Context appContext = fragmentView.getContext().getApplicationContext();
        bufferingTrackKey = track.key();
        rows.notifyDataSetChanged();
        Utilities.globalQueue.postRunnable(() -> {
            boolean already = YouTubeMusicClient.findDownloadedFile(appContext, track) != null;
            File saved = null;
            try {
                saved = YouTubeMusicClient.downloadToDevice(appContext, track);
            } catch (Throwable ignored) {
            }
            boolean ok = saved != null;
            AndroidUtilities.runOnUIThread(() -> {
                bufferingTrackKey = "";
                rows.notifyDataSetChanged();
                if (getParentActivity() == null) return;
                if (ok) {
                    bulletin(R.drawable.msg_download, already ? R.string.MZMusicAlreadyDownloaded : R.string.MZMusicDownloaded);
                    load();
                } else {
                    bulletin(R.drawable.msg_info, R.string.MZMusicOnlineError);
                }
            });
        });
    }

    private void shareOnlineTrack(OnlineTrack track) {
        if (!track.isYouTube() || fragmentView == null) return;
        Context appContext = fragmentView.getContext().getApplicationContext();
        bufferingTrackKey = track.key();
        rows.notifyDataSetChanged();
        Utilities.globalQueue.postRunnable(() -> {
            File file = null;
            try {
                file = YouTubeMusicClient.prepareShareFile(appContext, track);
            } catch (Throwable ignored) {
            }
            File finalFile = file;
            AndroidUtilities.runOnUIThread(() -> {
                bufferingTrackKey = "";
                rows.notifyDataSetChanged();
                if (finalFile == null || getParentActivity() == null) {
                    bulletin(R.drawable.msg_info, R.string.MZMusicOnlineError);
                    return;
                }
                try {
                    Uri uri = FileProvider.getUriForFile(getParentActivity(),
                            ApplicationLoader.getApplicationId() + ".provider", finalFile);
                    Intent intent = new Intent(Intent.ACTION_SEND);
                    intent.setType(finalFile.getName().endsWith(".webm") ? "audio/webm" : "audio/mp4");
                    intent.putExtra(Intent.EXTRA_STREAM, uri);
                    intent.putExtra(Intent.EXTRA_TITLE, track.title);
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    getParentActivity().startActivity(Intent.createChooser(intent, track.title));
                } catch (Throwable e) {
                    bulletin(R.drawable.msg_info, R.string.MZMusicOnlineError);
                }
            });
        });
    }

    private void showOnlineTrackMenu(View anchor, OnlineTrack track) {
        if (anchor == null) return;
        ItemOptions options = ItemOptions.makeOptions(this, anchor);
        options.add(R.drawable.ic_playinline, getString(R.string.MZMusicPlayNext), () -> enqueueOnline(track, true));
        options.add(R.drawable.msg_list, getString(R.string.MZMusicAddQueue), () -> enqueueOnline(track, false));
        if (track.isYouTube()) {
            if (!track.artist.isEmpty()) {
                options.add(R.drawable.msg_contacts, getString(R.string.MZMusicArtist) + ": " + track.artist,
                        () -> openOnlineArtistByName(track.artist));
            }
            options.addGap();
            options.add(R.drawable.msg_download, getString(R.string.MZMusicDownload), () -> downloadOnlineTrack(track));
            options.add(R.drawable.msg_share, getString(R.string.MZMusicShare), () -> shareOnlineTrack(track));
        }
        options.addGap();
        options.add(R.drawable.msg_info, getString(R.string.MZMusicTrackInfo), () -> {
            Context context = getParentActivity();
            if (context == null) return;
            StringBuilder sb = new StringBuilder();
            sb.append(getString(R.string.MZMusicOnlineSource)).append(": ")
                    .append(getString(track.isYouTube() ? R.string.MZMusicSourceYouTube : R.string.MZMusicSourceTelegram)).append("\n");
            sb.append(getString(R.string.MZMusicArtist)).append(": ")
                    .append(track.artist.isEmpty() ? getString(R.string.MZMusicUnknownArtist) : track.artist).append("\n");
            if (!track.album.isEmpty()) {
                sb.append(getString(track.isYouTube() ? R.string.MZMusicSortAlbum : R.string.MZMusicOnlineChat))
                        .append(": ").append(track.album).append("\n");
            }
            if (track.seconds > 0) {
                sb.append(getString(R.string.MZMusicSortDuration)).append(": ")
                        .append(MusicLibrary.formatTrackTime(track.seconds));
            }
            showDialog(new AlertDialog.Builder(context, colors.provider(getResourceProvider()))
                    .setTitle(track.title)
                    .setMessage(sb.toString())
                    .setPositiveButton(getString(R.string.OK), null)
                    .create());
        });
        options.show();
    }

    private boolean isAlbumGridActive() {
        return detailMode == DETAIL_NONE && activeTab == TAB_ALBUMS;
    }

    private void bind() {
        if (list == null) return;
        boolean inDetail = detailMode != DETAIL_NONE;

        if (!inDetail) {
            if (isOnlineTabActive() && browsingOnline != null) {
                String hdrTitle = browsingPage != null && !browsingPage.title.isEmpty()
                        ? browsingPage.title : browsingOnline.title;
                String hdrSub = browsingOnline.isArtist()
                        ? getString(R.string.MZMusicArtist)
                        : (browsingPage != null && !browsingPage.artistName.isEmpty()
                            ? browsingPage.artistName : getString(R.string.MZMusicSortAlbum));
                actionBar.setTitle(hdrTitle);
                actionBar.setSubtitle(hdrSub);
            } else {
                actionBar.setTitle(getString(R.string.MZPlayerMusic));
                actionBar.setSubtitle(null);
            }
        } else if (detailMode == DETAIL_FAVORITES) {
            actionBar.setTitle(getString(R.string.MZMusicFavorites));
            actionBar.setSubtitle(formatSummary(tracks));
        } else if (detailMode == DETAIL_PLAYLIST && selectedPlaylist != null) {
            actionBar.setTitle(selectedPlaylist.name);
            actionBar.setSubtitle(formatSummary(tracks));
        } else if (selectedGroup != null) {
            actionBar.setTitle(selectedGroup.title);
            actionBar.setSubtitle(formatSummary(tracks));
        }

        actionBar.setBackButtonImage(inTabs && !inDetail && browsingOnline == null ? 0 : R.drawable.ic_ab_back);
        if (refreshItem != null) {
            refreshItem.setVisibility(!inDetail && (isOnlineTabActive() || DeviceMusic.allowed(list.getContext())) ? View.VISIBLE : View.GONE);
        }
        if (editPlaylistItem != null) {
            editPlaylistItem.setVisibility(detailMode == DETAIL_PLAYLIST && selectedPlaylist != null ? View.VISIBLE : View.GONE);
        }

        boolean granted = DeviceMusic.allowed(list.getContext());
        boolean onlineTab = isOnlineTabActive();
        boolean inOnlineBrowse = onlineTab && browsingOnline != null;
        boolean ready = onlineTab || (granted && music != null && playlists != null && !failed);
        controls.setVisibility(inOnlineBrowse ? View.GONE : View.VISIBLE);
        chipScroll.setVisibility(!inDetail && !inOnlineBrowse ? View.VISIBLE : View.GONE);
        searchPill.setVisibility(ready && !inOnlineBrowse && !(activeTab == TAB_PLAYLISTS && !inDetail) ? View.VISIBLE : View.GONE);
        updateSearchHint();

        int desiredSpan = isAlbumGridActive() ? 2 : 1;
        if (layoutManager.getSpanCount() != desiredSpan) {
            layoutManager.setSpanCount(desiredSpan);
        }
        int hPad = desiredSpan == 2 ? dp(10) : 0;
        list.setPadding(hPad, 0, hPad, computeBottomPadding());

        rows.notifyDataSetChanged();

        boolean hasContent = ready && hasVisibleItems();
        list.setVisibility(hasContent ? View.VISIBLE : View.GONE);
        state.setVisibility(hasContent ? View.GONE : View.VISIBLE);
        if (hasContent) return;

        if (!granted && !onlineTab) {
            stateIcon.setImageResource(R.drawable.search_music_filled);
            stateTitle.setText(getString(R.string.MZPlayerMusic));
            notice.setText(getString(R.string.MZMusicPermission));
            retry.setVisibility(View.VISIBLE);
            retry.setText(getString(goToSettings() ? R.string.MZMusicSettings : R.string.MZMusicAccess));
        } else if (failed) {
            stateIcon.setImageResource(R.drawable.msg_retry);
            stateTitle.setText(getString(R.string.MZPlayerMusic));
            notice.setText(getString(R.string.MZMusicFailure));
            retry.setVisibility(View.VISIBLE);
            retry.setText(getString(R.string.MZMusicRefresh));
        } else if (loading || music == null) {
            stateIcon.setImageResource(R.drawable.search_music_filled);
            stateTitle.setText(getString(R.string.MZMusicLoading));
            notice.setText("");
            retry.setVisibility(View.GONE);
        } else if (search.length() > 0) {
            stateIcon.setImageResource(R.drawable.msg_search);
            stateTitle.setText(getString(R.string.MZMusicNotFound));
            notice.setText("");
            retry.setVisibility(View.GONE);
        } else if (detailMode == DETAIL_FAVORITES) {
            stateIcon.setImageResource(R.drawable.msg_fave);
            stateTitle.setText(getString(R.string.MZMusicFavorites));
            notice.setText(getString(R.string.MZMusicFavoritesEmpty));
            retry.setVisibility(View.GONE);
        } else if (detailMode == DETAIL_PLAYLIST) {
            stateIcon.setImageResource(R.drawable.msg_list);
            stateTitle.setText(selectedPlaylist == null ? "" : selectedPlaylist.name);
            notice.setText(getString(R.string.MZMusicEmptyList));
            retry.setVisibility(View.GONE);
        } else {
            stateIcon.setImageResource(R.drawable.search_music_filled);
            stateTitle.setText(getString(R.string.MZPlayerMusic));
            notice.setText(getString(R.string.MZMusicEmpty));
            retry.setVisibility(View.VISIBLE);
            retry.setText(getString(R.string.MZMusicRefresh));
        }
    }

    private boolean hasVisibleItems() {
        if (isOnlineTabActive()) {
            return true;
        }
        if (detailMode == DETAIL_NONE && activeTab == TAB_PLAYLISTS) {
            return true;
        }
        if (detailMode != DETAIL_NONE) {
            return !tracks.isEmpty();
        }
        if (activeTab == TAB_TRACKS) {
            return !tracks.isEmpty();
        }
        return !groups.isEmpty();
    }

    private String formatSummary(ArrayList<Track> listTracks) {
        int count = listTracks.size();
        int totalSec = MusicLibrary.sumSeconds(listTracks);
        String countText = String.format(getString(R.string.MZMusicCount), count);
        if (totalSec <= 0) return countText;
        return countText + " · " + formatTotalDuration(totalSec);
    }

    private String formatTotalDuration(int totalSeconds) {
        int mins = totalSeconds / 60;
        int hours = mins / 60;
        int remMins = mins % 60;
        if (hours > 0) {
            return String.format(Locale.ROOT, "%d h %02d min", hours, remMins);
        }
        if (mins > 0) {
            return String.format(Locale.ROOT, "%d min", mins);
        }
        return String.format(Locale.ROOT, "%d s", Math.max(1, totalSeconds));
    }

    private void requestOrRetry() {
        if (getParentActivity() == null) return;
        if (DeviceMusic.allowed(getParentActivity())) {
            load();
        } else if (goToSettings()) {
            getParentActivity().startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getParentActivity().getPackageName(), null)));
        } else {
            getParentActivity().requestPermissions(new String[]{DeviceMusic.permission()}, REQUEST_AUDIO);
        }
    }

    private boolean goToSettings() {
        return denied && getParentActivity() != null
                && !getParentActivity().shouldShowRequestPermissionRationale(DeviceMusic.permission());
    }

    @Override
    public void onRequestPermissionsResultFragment(int code, String[] permissions, int[] results) {
        if (code != REQUEST_AUDIO) {
            super.onRequestPermissionsResultFragment(code, permissions, results);
            return;
        }
        denied = !DeviceMusic.allowed(fragmentView.getContext());
        load();
    }

    private void showSortMenu(View anchor) {
        if (playlists == null || anchor == null) return;
        ItemOptions options = ItemOptions.makeOptions(this, anchor);
        for (int i = 0; i < SORT.length; i++) {
            final int sortIndex = i;
            options.addChecked(playlists.order == i, getString(SORT[i]), () -> {
                playlists.sortBy(sortIndex);
                if (list != null) list.scrollToPosition(0);
                filter();
            });
        }
        options.show();
    }

    private void editName(Playlist existing, Track song) {
        Context context = getParentActivity();
        if (context == null) return;
        EditText name = new EditText(context);
        name.setSingleLine();
        name.setHint(getString(R.string.MZMusicName));
        name.setTextSize(16);
        name.setPadding(dp(16), 0, dp(16), 0);
        name.setTextColor(colors.onSurface);
        name.setHintTextColor(colors.onSurfaceVariant);
        name.setBackground(pillDrawable(colors.surfaceHigh, 16, 0, 0));
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(64)});
        if (existing != null) {
            name.setText(existing.name);
            name.selectAll();
        }
        LinearLayout box = new LinearLayout(context);
        box.addView(name, LayoutHelper.createLinear(MATCH_PARENT, 50, 20, 8, 20, 4));
        AlertDialog dialog = new AlertDialog.Builder(context, colors.provider(getResourceProvider()))
                .setTitle(getString(existing == null ? R.string.MZMusicNewList : R.string.IconPackRename))
                .setView(box)
                .setNegativeButton(getString(R.string.MZMusicCancel), null)
                .setPositiveButton(getString(R.string.MZChatsMenuSave), null)
                .create();
        showDialog(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = name.getText().toString().trim();
            if (value.isEmpty() || playlists.nameUsed(value, existing)) {
                name.setError(getString(value.isEmpty() ? R.string.MZMusicName : R.string.MZMusicDuplicate));
                return;
            }
            if (existing == null) {
                Playlist p = new Playlist(value);
                if (song != null) p.paths.add(song.path);
                playlists.lists.add(p);
            } else {
                existing.name = value;
            }
            playlists.save();
            AndroidUtilities.hideKeyboard(name);
            dialog.dismiss();
            if (song != null) bulletin(R.drawable.msg_list, R.string.MZMusicAdded);
            filter();
        });
        name.requestFocus();
        AndroidUtilities.showKeyboard(name);
    }

    private void editMenu(Playlist p) {
        Context context = getParentActivity();
        if (context == null) return;
        showDialog(new AlertDialog.Builder(context, colors.provider(getResourceProvider()))
                .setTitle(p.name)
                .setItems(new CharSequence[]{getString(R.string.IconPackRename), getString(R.string.MZMusicDelete)}, (dialog, index) -> {
                    if (index == 0) {
                        editName(p, null);
                        return;
                    }
                    showDialog(new AlertDialog.Builder(context, colors.provider(getResourceProvider()))
                            .setTitle(String.format(getString(R.string.MZMusicDeleteAsk), p.name))
                            .setMessage(getString(R.string.MZMusicKeepFiles))
                            .setNegativeButton(getString(R.string.MZMusicCancel), null)
                            .setPositiveButton(getString(R.string.MZMusicDelete), (d, which) -> {
                                playlists.lists.remove(p);
                                playlists.save();
                                if (selectedPlaylist == p) {
                                    exitDetail();
                                } else {
                                    filter();
                                }
                            }).create());
                }).create());
    }

    private void showAddToPlaylistDialog(Track song) {
        Context context = getParentActivity();
        if (context == null || playlists == null) return;
        CharSequence[] items = new CharSequence[playlists.lists.size() + 1];
        items[0] = "+ " + getString(R.string.MZMusicNewList);
        for (int i = 1; i < items.length; ++i) {
            Playlist p = playlists.lists.get(i - 1);
            items[i] = p.name + "  (" + (music == null ? p.paths.size() : music.count(p.paths)) + ")";
        }
        showDialog(new AlertDialog.Builder(context, colors.provider(getResourceProvider()))
                .setTitle(getString(R.string.MZMusicAdd))
                .setItems(items, (dialog, index) -> {
                    if (index == 0) {
                        editName(null, song);
                    } else if (playlists.lists.get(index - 1).paths.add(song.path)) {
                        playlists.save();
                        bulletin(R.drawable.msg_list, R.string.MZMusicAdded);
                    } else {
                        bulletin(R.drawable.msg_info, R.string.MZMusicAlready);
                    }
                }).create());
    }

    private void showTrackMenu(View anchor, Track song, int indexInList) {
        if (anchor == null || playlists == null) return;
        ItemOptions options = ItemOptions.makeOptions(this, anchor);
        options.add(R.drawable.ic_playinline, getString(R.string.MZMusicPlayNext), () -> enqueue(song, true));
        options.add(R.drawable.msg_list, getString(R.string.MZMusicAddQueue), () -> enqueue(song, false));

        boolean fav = playlists.isFavorite(song.path);
        options.add(R.drawable.msg_fave, getString(fav ? R.string.MZMusicUnfavorite : R.string.MZMusicFavorite), () -> {
            boolean nowFav = playlists.toggleFavorite(song.path);
            bulletin(R.drawable.msg_fave, nowFav ? R.string.MZMusicFavorited : R.string.MZMusicUnfavorited);
            if (detailMode == DETAIL_FAVORITES) {
                filter();
            } else {
                rows.notifyDataSetChanged();
            }
        });

        options.add(R.drawable.msg_add, getString(R.string.MZMusicAdd), () -> showAddToPlaylistDialog(song));

        if (detailMode == DETAIL_PLAYLIST && selectedPlaylist != null) {
            Playlist p = selectedPlaylist;
            options.addGap();
            if (indexInList > 0) {
                options.add(R.drawable.msg_arrow_back, getString(R.string.MZMusicMoveUp), () -> {
                    if (playlists.move(p, song.path, -1)) filter();
                });
            }
            if (indexInList < tracks.size() - 1) {
                options.add(R.drawable.msg_arrow_forward, getString(R.string.MZMusicMoveDown), () -> {
                    if (playlists.move(p, song.path, +1)) filter();
                });
            }
            options.add(R.drawable.msg_delete, getString(R.string.MZMusicRemove), true, () -> {
                p.paths.remove(song.path);
                playlists.save();
                filter();
            });
        }

        options.addGap();
        options.add(R.drawable.msg_share, getString(R.string.MZMusicShare), () -> shareTrack(song));
        options.add(R.drawable.msg_info, getString(R.string.MZMusicTrackInfo), () -> showTrackInfo(song));
        options.show();
    }

    private void shareTrack(Track song) {
        if (getParentActivity() == null) return;
        try {
            Uri uri = song.id > 0
                    ? ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, song.id)
                    : Uri.fromFile(new File(song.path));
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType(song.mime != null && !song.mime.isEmpty() ? song.mime : "audio/*");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.putExtra(Intent.EXTRA_TITLE, song.title);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            getParentActivity().startActivity(Intent.createChooser(intent, song.title));
        } catch (Throwable e) {
            bulletin(R.drawable.msg_info, R.string.MZMusicMissing);
        }
    }

    private void showTrackInfo(Track song) {
        Context context = getParentActivity();
        if (context == null) return;
        StringBuilder sb = new StringBuilder();
        sb.append(getString(R.string.MZMusicArtist)).append(": ")
                .append(song.artist.isEmpty() ? getString(R.string.MZMusicUnknownArtist) : song.artist).append("\n");
        sb.append(getString(R.string.MZMusicSortAlbum)).append(": ")
                .append(song.album.isEmpty() ? getString(R.string.MZMusicUnknownAlbum) : song.album).append("\n");
        sb.append(getString(R.string.MZMusicSortDuration)).append(": ")
                .append(MusicLibrary.formatTrackTime(song.seconds)).append("\n");
        sb.append(getString(R.string.MZMusicFileSize)).append(": ")
                .append(AndroidUtilities.formatFileSize(song.size)).append("\n");
        if (!song.folderPath.isEmpty()) {
            sb.append(getString(R.string.MZMusicFolders)).append(": ")
                    .append(MusicLibrary.shortenPath(song.folderPath));
        }
        showDialog(new AlertDialog.Builder(context, colors.provider(getResourceProvider()))
                .setTitle(song.title)
                .setMessage(sb.toString())
                .setPositiveButton(getString(R.string.OK), null)
                .create());
    }

    private void enqueue(Track song, boolean playNext) {
        if (!DeviceMusic.allowed(list.getContext())) {
            load();
            return;
        }
        int account = currentAccount;
        Utilities.globalQueue.postRunnable(() -> {
            if (!new File(song.path).canRead()) {
                AndroidUtilities.runOnUIThread(() -> bulletin(R.drawable.msg_info, R.string.MZMusicMissing));
                return;
            }
            MessageObject msg = DeviceMusic.song(account, song);
            AndroidUtilities.runOnUIThread(() -> {
                if (getParentActivity() == null) return;
                boolean ok = MediaController.getInstance().enqueueTrack(msg, playNext);
                if (ok) {
                    bulletin(playNext ? R.drawable.ic_play : R.drawable.msg_list,
                            playNext ? R.string.MZMusicQueuedNext : R.string.MZMusicQueuedEnd);
                } else {
                    bulletin(R.drawable.msg_info, R.string.MZMusicMissing);
                }
            });
        });
    }

    private void playAll(boolean shuffle) {
        if (tracks.isEmpty()) return;
        ArrayList<Track> queue = new ArrayList<>(tracks);
        if (shuffle) {
            Collections.shuffle(queue);
        }
        playQueue(queue, 0);
    }

    private void play(Track song) {
        int index = tracks.indexOf(song);
        if (index < 0) return;
        playQueue(new ArrayList<>(tracks), index);
    }

    private void showStatsDialog() {
        Context context = getParentActivity();
        if (context == null) return;
        if (listeningStats == null) listeningStats = new ListeningStats(context);

        int plays = listeningStats.totalPlays();
        StringBuilder sb = new StringBuilder();
        if (plays == 0) {
            sb.append(getString(R.string.MZMusicStatsEmpty));
        } else {
            sb.append(getString(R.string.MZMusicStatsTime)).append(": ")
                    .append(ListeningStats.formatTotalTime(listeningStats.totalSeconds())).append("\n");
            sb.append(getString(R.string.MZMusicStatsPlays)).append(": ").append(plays).append("\n");
            java.util.List<ListeningStats.Entry> artists = listeningStats.topArtists(4);
            if (!artists.isEmpty()) {
                sb.append("\n").append(getString(R.string.MZMusicStatsTopArtists)).append(":\n");
                for (int i = 0; i < artists.size(); i++) {
                    sb.append(i + 1).append(". ").append(artists.get(i).label)
                            .append(" (").append(artists.get(i).count).append(")\n");
                }
            }
            java.util.List<ListeningStats.Entry> topTracks = listeningStats.topTracks(4);
            if (!topTracks.isEmpty()) {
                sb.append("\n").append(getString(R.string.MZMusicStatsTopTracks)).append(":\n");
                for (int i = 0; i < topTracks.size(); i++) {
                    sb.append(i + 1).append(". ").append(topTracks.get(i).label)
                            .append(" (").append(topTracks.get(i).count).append(")\n");
                }
            }
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(context, colors.provider(getResourceProvider()))
                .setTitle(getString(R.string.MZMusicStatsTitle))
                .setMessage(sb.toString().trim())
                .setPositiveButton(getString(R.string.OK), null);
        if (plays > 0) {
            builder.setNeutralButton(getString(R.string.MZMusicShare), (d, w) -> shareStatsCard());
        }
        showDialog(builder.create());
    }

    private void shareStatsCard() {
        Context context = getParentActivity();
        if (context == null || listeningStats == null) return;
        Context app = context.getApplicationContext();
        PlayerColors c = colors;
        String heading = getString(R.string.MZMusicStatsTitle);
        String timeLbl = getString(R.string.MZMusicStatsTime);
        String playsLbl = getString(R.string.MZMusicStatsPlays);
        String artistsLbl = getString(R.string.MZMusicStatsTopArtists);
        String tracksLbl = getString(R.string.MZMusicStatsTopTracks);
        Utilities.globalQueue.postRunnable(() -> {
            File card = null;
            try {
                card = listeningStats.renderShareCard(app, c, heading, timeLbl, playsLbl, artistsLbl, tracksLbl);
            } catch (Throwable ignored) {
            }
            File finalCard = card;
            AndroidUtilities.runOnUIThread(() -> {
                if (finalCard == null || getParentActivity() == null) return;
                try {
                    Uri uri = FileProvider.getUriForFile(getParentActivity(),
                            ApplicationLoader.getApplicationId() + ".provider", finalCard);
                    Intent intent = new Intent(Intent.ACTION_SEND);
                    intent.setType("image/png");
                    intent.putExtra(Intent.EXTRA_STREAM, uri);
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    getParentActivity().startActivity(Intent.createChooser(intent, heading));
                } catch (Throwable ignored) {
                }
            });
        });
    }

    private void playQueue(ArrayList<Track> queue, int startIndex) {
        if (!DeviceMusic.allowed(list.getContext())) {
            load();
            return;
        }
        if (queue.isEmpty()) return;
        AndroidUtilities.hideKeyboard(search);
        int request = ++playId;
        int account = currentAccount;
        int safeIndex = Math.max(0, Math.min(startIndex, queue.size() - 1));
        Track target = queue.get(safeIndex);

        // Slice a fast window around the tapped track so libraries with 700+ songs start instantaneously.
        ArrayList<Track> window;
        int windowIndex;
        if (queue.size() <= MAX_LOCAL_QUEUE_WINDOW) {
            window = queue;
            windowIndex = safeIndex;
        } else {
            int half = MAX_LOCAL_QUEUE_WINDOW / 2;
            int from = Math.max(0, safeIndex - half);
            int to = Math.min(queue.size(), from + MAX_LOCAL_QUEUE_WINDOW);
            if (to - from < MAX_LOCAL_QUEUE_WINDOW) {
                from = Math.max(0, to - MAX_LOCAL_QUEUE_WINDOW);
            }
            window = new ArrayList<>(queue.subList(from, to));
            windowIndex = safeIndex - from;
        }

        Utilities.globalQueue.postRunnable(() -> {
            if (!new File(target.path).canRead()) {
                AndroidUtilities.runOnUIThread(() -> {
                    if (request != playId || getParentActivity() == null) return;
                    bulletin(R.drawable.msg_info, R.string.MZMusicMissing);
                    load();
                });
                return;
            }
            ArrayList<MessageObject> messages = DeviceMusic.queue(account, window);
            int finalIndex = windowIndex;
            AndroidUtilities.runOnUIThread(() -> {
                if (request != playId || getParentActivity() == null || !list.isShown()) return;
                if (messages.isEmpty() || !DeviceMusic.allowed(list.getContext())) {
                    bulletin(R.drawable.msg_info, R.string.MZMusicMissing);
                    load();
                    return;
                }
                MediaController controller = MediaController.getInstance();
                MessageObject startMsg = messages.get(finalIndex);
                startMsg.resetPlayingProgress();
                if (controller.setPlaylist(messages, startMsg, 0, false, null)) {
                    if (listeningStats != null) listeningStats.recordPlay(target.title, target.artist, target.album, "", target.seconds, target.path, null);
                    Md3Player.open(this, null);
                } else {
                    bulletin(R.drawable.msg_info, R.string.MZMusicMissing);
                }
            });
        });
    }

    private void bulletin(int iconRes, int textRes) {
        if (getParentActivity() == null) return;
        BulletinFactory.of(this).createSimpleBulletin(iconRes, getString(textRes)).show();
    }

    private GradientDrawable pillDrawable(int fillColor, int radiusDp, int strokeWidthPx, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(dp(radiusDp));
        if (strokeWidthPx > 0) {
            d.setStroke(strokeWidthPx, strokeColor);
        }
        return d;
    }

    private void clipRounded(View view, int radiusDp) {
        view.setClipToOutline(true);
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(radiusDp));
            }
        });
    }

    private LinearLayout createActionPill(Context context, int iconRes, int labelRes,
                                          int bgColor, int fgColor, View.OnClickListener onClick) {
        LinearLayout pill = new LinearLayout(context);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER);
        pill.setBackground(Theme.AdaptiveRipple.filledRect(bgColor, 22));
        pill.setOnClickListener(onClick);

        ImageView icon = new ImageView(context);
        icon.setImageResource(iconRes);
        icon.setColorFilter(fgColor);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        pill.addView(icon, LayoutHelper.createLinear(18, 18, 0, 0, 8, 0));

        TextView label = new TextView(context);
        label.setText(getString(labelRes));
        label.setTextSize(14);
        label.setTypeface(AndroidUtilities.bold());
        label.setTextColor(fgColor);
        label.setSingleLine();
        pill.addView(label, LayoutHelper.createLinear(WRAP_CONTENT, WRAP_CONTENT));
        return pill;
    }

    private static final class BrowseRow {
        final int type;
        final YouTubeMusicClient.BrowsePage page;
        final OnlineTrack track;
        final String title;
        final String subtitle;
        final ArrayList<OnlineTrack> carouselItems;
        final boolean isArtistCarousel;

        private BrowseRow(int type, YouTubeMusicClient.BrowsePage page, OnlineTrack track,
                          String title, String subtitle, ArrayList<OnlineTrack> carouselItems,
                          boolean isArtistCarousel) {
            this.type = type;
            this.page = page;
            this.track = track;
            this.title = title;
            this.subtitle = subtitle;
            this.carouselItems = carouselItems;
            this.isArtistCarousel = isArtistCarousel;
        }

        static BrowseRow hero(YouTubeMusicClient.BrowsePage page) {
            return new BrowseRow(VIEW_BROWSE_HERO, page, null, "", "", null, false);
        }

        static BrowseRow section(String title, String subtitle) {
            return new BrowseRow(VIEW_SECTION_TITLE, null, null, title, subtitle, null, false);
        }

        static BrowseRow track(OnlineTrack t) {
            return new BrowseRow(VIEW_ONLINE_TRACK, null, t, "", "", null, false);
        }

        static BrowseRow carousel(ArrayList<OnlineTrack> items, boolean isArtistCarousel) {
            return new BrowseRow(VIEW_BROWSE_CAROUSEL, null, null, "", "", items, isArtistCarousel);
        }

        static BrowseRow status() {
            return new BrowseRow(VIEW_ONLINE_STATUS, null, null, "", "", null, false);
        }
    }

    private final class Rows extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        private boolean showQuickGrid() {
            return isOnlineTabActive() && browsingOnline == null && onlineLastQuery.isEmpty()
                    && !needsYouTubeConsent() && onlineTracks.size() >= 6;
        }

        @Override
        public int getItemCount() {
            if (isOnlineTabActive()) {
                if (browsingOnline != null) {
                    return browseRows.isEmpty() ? 1 : browseRows.size();
                }
                int header = 1; // source + filter pills
                int consent = needsYouTubeConsent() ? 1 : 0;
                if (onlineTracks.isEmpty()) return header + consent + 1;
                if (showQuickGrid()) {
                    int gridCount = Math.min(27, onlineTracks.size());
                    int rest = Math.max(0, onlineTracks.size() - gridCount);
                    int extraSections = rest > 0 ? 2 : 1; // "Quick picks" + optional "Recommended for you"
                    return header + consent + extraSections + 1 + rest;
                }
                return header + consent + onlineTracks.size();
            }
            if (playlists == null || music == null) return 0;
            if (detailMode != DETAIL_NONE) {
                return tracks.isEmpty() ? 0 : 1 + tracks.size();
            }
            if (activeTab == TAB_TRACKS) {
                return tracks.isEmpty() ? 0 : 1 + tracks.size();
            }
            if (activeTab == TAB_PLAYLISTS) {
                return 2 + playlists.lists.size(); // New playlist + Favorites + custom playlists
            }
            return groups.size();
        }

        @Override
        public int getItemViewType(int position) {
            if (isOnlineTabActive()) {
                if (browsingOnline != null) {
                    if (browseRows.isEmpty()) return onlineLoading ? VIEW_ONLINE_SHIMMER : VIEW_ONLINE_STATUS;
                    return browseRows.get(position).type;
                }
                if (position == 0) return VIEW_ONLINE_HEADER;
                int offset = 1;
                if (needsYouTubeConsent()) {
                    if (position == offset) return VIEW_ONLINE_CONSENT;
                    offset++;
                }
                if (onlineTracks.isEmpty()) {
                    return onlineLoading ? VIEW_ONLINE_SHIMMER : VIEW_ONLINE_STATUS;
                }
                if (showQuickGrid()) {
                    if (position == offset) return VIEW_SECTION_TITLE;
                    if (position == offset + 1) return VIEW_ONLINE_QUICK_GRID;
                    if (position == offset + 2) return VIEW_SECTION_TITLE;
                    return VIEW_ONLINE_TRACK;
                }
                return VIEW_ONLINE_TRACK;
            }
            if (detailMode != DETAIL_NONE) {
                return position == 0 ? VIEW_DETAIL_HEADER : VIEW_TRACK;
            }
            if (activeTab == TAB_TRACKS) {
                return position == 0 ? VIEW_TRACKS_HEADER : VIEW_TRACK;
            }
            if (activeTab == TAB_PLAYLISTS) {
                if (position == 0) return VIEW_PLAYLIST_NEW;
                if (position == 1) return VIEW_PLAYLIST_FAV;
                return VIEW_PLAYLIST;
            }
            if (activeTab == TAB_ALBUMS) {
                return VIEW_ALBUM_CARD;
            }
            return VIEW_GROUP_ROW;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            Context c = parent.getContext();
            return switch (type) {
                case VIEW_TRACKS_HEADER -> new TracksHeaderHolder(c);
                case VIEW_DETAIL_HEADER -> new DetailHeaderHolder(c);
                case VIEW_TRACK -> new TrackHolder(c);
                case VIEW_PLAYLIST_NEW -> new NewPlaylistHolder(c);
                case VIEW_PLAYLIST_FAV, VIEW_PLAYLIST -> new PlaylistHolder(c);
                case VIEW_ALBUM_CARD -> new AlbumCardHolder(c);
                case VIEW_ONLINE_HEADER -> new OnlineHeaderHolder(c);
                case VIEW_ONLINE_CONSENT -> new OnlineConsentHolder(c);
                case VIEW_ONLINE_QUICK_GRID -> new OnlineQuickGridHolder(c);
                case VIEW_ONLINE_TRACK -> new OnlineTrackHolder(c);
                case VIEW_ONLINE_STATUS -> new OnlineStatusHolder(c);
                case VIEW_ONLINE_SHIMMER -> new OnlineQuickShimmerHolder(c);
                case VIEW_BROWSE_HERO -> new BrowseHeroHolder(c);
                case VIEW_SECTION_TITLE -> new SectionTitleHolder(c);
                case VIEW_BROWSE_CAROUSEL -> new BrowseCarouselHolder(c);
                default -> new GroupRowHolder(c);
            };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (isOnlineTabActive() && browsingOnline != null) {
                if (browseRows.isEmpty()) {
                    if (holder instanceof OnlineQuickShimmerHolder) {
                        ((OnlineQuickShimmerHolder) holder).bind(true);
                    } else {
                        ((OnlineStatusHolder) holder).bind();
                    }
                    return;
                }
                BrowseRow row = browseRows.get(position);
                if (row.type == VIEW_BROWSE_HERO) {
                    ((BrowseHeroHolder) holder).bind(row.page);
                } else if (row.type == VIEW_SECTION_TITLE) {
                    ((SectionTitleHolder) holder).bind(row.title, row.subtitle);
                } else if (row.type == VIEW_ONLINE_TRACK) {
                    ((OnlineTrackHolder) holder).bind(row.track);
                } else if (row.type == VIEW_BROWSE_CAROUSEL) {
                    ((BrowseCarouselHolder) holder).bind(row.carouselItems, row.isArtistCarousel);
                } else if (row.type == VIEW_ONLINE_STATUS) {
                    ((OnlineStatusHolder) holder).bind();
                }
                return;
            }
            int type = getItemViewType(position);
            if (type == VIEW_TRACKS_HEADER) {
                ((TracksHeaderHolder) holder).bind();
            } else if (type == VIEW_DETAIL_HEADER) {
                ((DetailHeaderHolder) holder).bind();
            } else if (type == VIEW_TRACK) {
                int trackIndex = position - 1;
                ((TrackHolder) holder).bind(tracks.get(trackIndex), trackIndex);
            } else if (type == VIEW_PLAYLIST_NEW) {
                ((NewPlaylistHolder) holder).bind();
            } else if (type == VIEW_PLAYLIST_FAV) {
                ((PlaylistHolder) holder).bindFavorites();
            } else if (type == VIEW_PLAYLIST) {
                ((PlaylistHolder) holder).bindPlaylist(playlists.lists.get(position - 2));
            } else if (type == VIEW_ALBUM_CARD) {
                ((AlbumCardHolder) holder).bind(groups.get(position));
            } else if (type == VIEW_ONLINE_HEADER) {
                ((OnlineHeaderHolder) holder).bind();
            } else if (type == VIEW_ONLINE_CONSENT) {
                ((OnlineConsentHolder) holder).bind();
            } else if (type == VIEW_SECTION_TITLE) {
                int offset = 1 + (needsYouTubeConsent() ? 1 : 0);
                if (position == offset) {
                    String seed = listeningStats == null ? "" : listeningStats.seedArtist();
                    String sub = seed.isEmpty() ? "" : getString(R.string.MZMusicBasedOnListening) + " · " + seed;
                    ((SectionTitleHolder) holder).bind(getString(R.string.MZMusicQuickPicks), sub);
                } else {
                    ((SectionTitleHolder) holder).bind(getString(R.string.MZMusicRecommended), "");
                }
            } else if (type == VIEW_ONLINE_QUICK_GRID) {
                ((OnlineQuickGridHolder) holder).bind();
            } else if (type == VIEW_ONLINE_TRACK) {
                int offset = 1 + (needsYouTubeConsent() ? 1 : 0);
                int idx = showQuickGrid() ? (Math.min(27, onlineTracks.size()) + (position - offset - 3)) : (position - offset);
                ((OnlineTrackHolder) holder).bind(onlineTracks.get(idx));
            } else if (type == VIEW_ONLINE_STATUS) {
                ((OnlineStatusHolder) holder).bind();
            } else if (type == VIEW_ONLINE_SHIMMER) {
                ((OnlineQuickShimmerHolder) holder).bind(!onlineLastQuery.isEmpty());
            } else if (type == VIEW_GROUP_ROW) {
                ((GroupRowHolder) holder).bind(groups.get(position));
            }
        }
    }

    private final class TracksHeaderHolder extends RecyclerView.ViewHolder {
        final TextView summary;
        final TextView sortPill;

        TracksHeaderHolder(Context context) {
            super(new LinearLayout(context));
            LinearLayout root = (LinearLayout) itemView;
            root.setOrientation(LinearLayout.VERTICAL);
            root.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            root.setPadding(dp(16), dp(2), dp(16), dp(8));

            LinearLayout topRow = new LinearLayout(context);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            summary = new TextView(context);
            summary.setTextSize(13.5f);
            summary.setTextColor(colors.onSurfaceVariant);
            summary.setSingleLine();
            topRow.addView(summary, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f, 0, 0, 8, 0));

            sortPill = new TextView(context);
            sortPill.setTextSize(13);
            sortPill.setTypeface(AndroidUtilities.bold());
            sortPill.setTextColor(colors.onSecondaryContainer);
            sortPill.setPadding(dp(12), dp(6), dp(12), dp(6));
            sortPill.setBackground(Theme.AdaptiveRipple.filledRect(colors.surfaceContainer, 14));
            sortPill.setOnClickListener(v -> showSortMenu(v));
            topRow.addView(sortPill, LayoutHelper.createLinear(WRAP_CONTENT, WRAP_CONTENT));
            root.addView(topRow, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 10));

            LinearLayout actions = new LinearLayout(context);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.addView(createActionPill(context, R.drawable.ic_play, R.string.MZMusicPlayAll,
                    colors.primary, colors.onPrimary, v -> playAll(false)),
                    LayoutHelper.createLinear(0, 44, 1f, 0, 0, 5, 0));
            actions.addView(createActionPill(context, R.drawable.player_new_shuffle, R.string.MZMusicShuffle,
                    colors.secondaryContainer, colors.onSecondaryContainer, v -> playAll(true)),
                    LayoutHelper.createLinear(0, 44, 1f, 5, 0, 0, 0));
            root.addView(actions, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
        }

        void bind() {
            summary.setText(formatSummary(tracks));
            sortPill.setText(getString(SORT[playlists.order]) + " ▾");
        }
    }

    private final class DetailHeaderHolder extends RecyclerView.ViewHolder {
        final FrameLayout artWrap;
        final ImageView artImage, artIcon;
        final TextView title, subtitle;

        DetailHeaderHolder(Context context) {
            super(new LinearLayout(context));
            LinearLayout outer = (LinearLayout) itemView;
            outer.setOrientation(LinearLayout.VERTICAL);
            outer.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            outer.setPadding(dp(16), dp(4), dp(16), dp(10));

            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(14), dp(14), dp(14), dp(14));
            card.setBackground(pillDrawable(colors.surfaceLow, 20, dp(1), colors.outlineVariant));

            LinearLayout infoRow = new LinearLayout(context);
            infoRow.setOrientation(LinearLayout.HORIZONTAL);
            infoRow.setGravity(Gravity.CENTER_VERTICAL);

            artWrap = new FrameLayout(context);
            artWrap.setBackground(pillDrawable(colors.primaryContainer, 16, 0, 0));
            clipRounded(artWrap, 16);
            artIcon = new ImageView(context);
            artIcon.setColorFilter(colors.onPrimaryContainer);
            artWrap.addView(artIcon, LayoutHelper.createFrame(32, 32, Gravity.CENTER));
            artImage = new ImageView(context);
            artImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
            artWrap.addView(artImage, LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));
            infoRow.addView(artWrap, LayoutHelper.createLinear(68, 68, 0, 0, 14, 0));

            LinearLayout textCol = new LinearLayout(context);
            textCol.setOrientation(LinearLayout.VERTICAL);
            title = new TextView(context);
            title.setTextSize(17.5f);
            title.setTypeface(AndroidUtilities.bold());
            title.setTextColor(colors.onSurface);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            textCol.addView(title, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

            subtitle = new TextView(context);
            subtitle.setTextSize(13.5f);
            subtitle.setTextColor(colors.onSurfaceVariant);
            subtitle.setSingleLine();
            subtitle.setEllipsize(TextUtils.TruncateAt.END);
            textCol.addView(subtitle, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 4, 0, 0));
            infoRow.addView(textCol, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f));
            card.addView(infoRow, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 14));

            LinearLayout actions = new LinearLayout(context);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.addView(createActionPill(context, R.drawable.ic_play, R.string.MZMusicPlayAll,
                    colors.primary, colors.onPrimary, v -> playAll(false)),
                    LayoutHelper.createLinear(0, 42, 1f, 0, 0, 5, 0));
            actions.addView(createActionPill(context, R.drawable.player_new_shuffle, R.string.MZMusicShuffle,
                    colors.secondaryContainer, colors.onSecondaryContainer, v -> playAll(true)),
                    LayoutHelper.createLinear(0, 42, 1f, 5, 0, 0, 0));
            card.addView(actions, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

            outer.addView(card, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
        }

        void bind() {
            Track cover = tracks.isEmpty() ? null : tracks.get(0);
            int fallbackIcon = R.drawable.search_music_filled;
            if (detailMode == DETAIL_FAVORITES) {
                title.setText(getString(R.string.MZMusicFavorites));
                subtitle.setText(formatSummary(tracks));
                fallbackIcon = R.drawable.msg_fave;
            } else if (detailMode == DETAIL_PLAYLIST && selectedPlaylist != null) {
                title.setText(selectedPlaylist.name);
                subtitle.setText(formatSummary(tracks));
                fallbackIcon = R.drawable.msg_list;
            } else if (selectedGroup != null) {
                title.setText(selectedGroup.title);
                String extra = selectedGroup.subtitle.isEmpty() ? "" : selectedGroup.subtitle + " · ";
                subtitle.setText(extra + formatSummary(tracks));
                cover = selectedGroup.coverTrack;
                fallbackIcon = detailMode == DETAIL_FOLDER ? R.drawable.msg_folders
                        : detailMode == DETAIL_ARTIST ? R.drawable.msg_contacts
                        : R.drawable.search_music_filled;
            }
            artIcon.setImageResource(fallbackIcon);
            if (detailMode == DETAIL_FOLDER) {
                artImage.setVisibility(View.GONE);
                artIcon.setVisibility(View.VISIBLE);
            } else {
                LocalArtwork.bind(artImage, cover, dp(128), () -> {
                    artImage.setVisibility(View.GONE);
                    artIcon.setVisibility(View.VISIBLE);
                }, bmp -> {
                    artImage.setImageBitmap(bmp);
                    artImage.setVisibility(View.VISIBLE);
                    artIcon.setVisibility(View.GONE);
                });
            }
        }
    }

    private final class TrackHolder extends RecyclerView.ViewHolder {
        final LinearLayout container;
        final FrameLayout artWrap, playingOverlay;
        final PlayingWaveView playingWave;
        final ImageView artImage, artPlaceholder, favBadge, more;
        final TextView title, subtitle, duration;

        TrackHolder(Context context) {
            super(new FrameLayout(context));
            FrameLayout outer = (FrameLayout) itemView;
            outer.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            outer.setPadding(dp(8), dp(2), dp(8), dp(2));

            container = new LinearLayout(context);
            container.setOrientation(LinearLayout.HORIZONTAL);
            container.setGravity(Gravity.CENTER_VERTICAL);
            container.setPadding(dp(10), dp(8), dp(4), dp(8));
            outer.addView(container, LayoutHelper.createFrame(MATCH_PARENT, WRAP_CONTENT));

            artWrap = new FrameLayout(context);
            artWrap.setBackground(pillDrawable(colors.surfaceContainer, 12, 0, 0));
            clipRounded(artWrap, 12);

            artPlaceholder = new ImageView(context);
            artPlaceholder.setImageResource(R.drawable.mzgram_notification);
            artPlaceholder.setColorFilter(colors.primary);
            artWrap.addView(artPlaceholder, LayoutHelper.createFrame(24, 24, Gravity.CENTER));

            artImage = new ImageView(context);
            artImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
            artWrap.addView(artImage, LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));

            playingOverlay = new FrameLayout(context);
            playingOverlay.setBackgroundColor(0x88000000);
            playingOverlay.setVisibility(View.GONE);
            playingWave = new PlayingWaveView(context);
            playingWave.setBarColor(0xFFFFFFFF);
            playingOverlay.addView(playingWave, LayoutHelper.createFrame(24, 24, Gravity.CENTER));
            artWrap.addView(playingOverlay, LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));
            container.addView(artWrap, LayoutHelper.createLinear(50, 50, 0, 0, 12, 0));

            LinearLayout labels = new LinearLayout(context);
            labels.setOrientation(LinearLayout.VERTICAL);

            LinearLayout titleRow = new LinearLayout(context);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);

            title = new TextView(context);
            title.setTextSize(15.5f);
            title.setSingleLine();
            title.setEllipsize(TextUtils.TruncateAt.END);
            titleRow.addView(title, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f));

            favBadge = new ImageView(context);
            favBadge.setImageResource(R.drawable.msg_fave);
            favBadge.setColorFilter(colors.primary);
            favBadge.setVisibility(View.GONE);
            titleRow.addView(favBadge, LayoutHelper.createLinear(14, 14, 4, 0, 2, 0));
            labels.addView(titleRow, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

            subtitle = new TextView(context);
            subtitle.setTextSize(13.5f);
            subtitle.setTextColor(colors.onSurfaceVariant);
            subtitle.setSingleLine();
            subtitle.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(subtitle, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 2, 0, 0));
            container.addView(labels, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f, 0, 0, 8, 0));

            duration = new TextView(context);
            duration.setTextSize(12.5f);
            duration.setTextColor(colors.onSurfaceVariant);
            duration.setSingleLine();
            container.addView(duration, LayoutHelper.createLinear(WRAP_CONTENT, WRAP_CONTENT, 0, 0, 2, 0));

            more = new ImageView(context);
            more.setImageResource(R.drawable.ic_ab_other);
            more.setColorFilter(colors.onSurfaceVariant);
            more.setScaleType(ImageView.ScaleType.CENTER);
            more.setBackground(Theme.createSelectorDrawable(colors.ripple(), Theme.RIPPLE_MASK_CIRCLE_20DP));
            container.addView(more, LayoutHelper.createLinear(48, 48));
        }

        void bind(Track song, int index) {
            MessageObject current = MediaController.getInstance().getPlayingMessageObject();
            boolean active = DeviceMusic.isLocal(current) && song.path.equals(current.messageOwner.attachPath);

            if (active) {
                int activeBg = ColorUtils.setAlphaComponent(colors.secondaryContainer, 130);
                container.setBackground(Theme.AdaptiveRipple.filledRect(activeBg, 14));
                title.setTextColor(colors.primary);
                title.setTypeface(AndroidUtilities.bold());
                playingOverlay.setVisibility(View.VISIBLE);
                playingWave.setPlaying(!MediaController.getInstance().isMessagePaused());
            } else {
                container.setBackground(Theme.AdaptiveRipple.filledRect(colors.surface, 14));
                title.setTextColor(colors.onSurface);
                title.setTypeface(AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM));
                playingOverlay.setVisibility(View.GONE);
                playingWave.setPlaying(false);
            }

            title.setText(song.title);
            favBadge.setVisibility(playlists != null && playlists.isFavorite(song.path) ? View.VISIBLE : View.GONE);

            String artistText = song.artist.isEmpty() ? getString(R.string.MZMusicUnknownArtist) : song.artist;
            String sub = song.album.isEmpty() ? artistText : artistText + " · " + song.album;
            subtitle.setText(sub);
            duration.setText(MusicLibrary.formatTrackTime(song.seconds));

            LocalArtwork.bind(artImage, song, dp(96), () -> {
                artImage.setVisibility(View.GONE);
                artPlaceholder.setVisibility(View.VISIBLE);
            }, bmp -> {
                artImage.setImageBitmap(bmp);
                artImage.setVisibility(View.VISIBLE);
                artPlaceholder.setVisibility(View.GONE);
            });

            more.setContentDescription(getString(R.string.AccDescrMoreOptions) + " " + song.title);
            more.setOnClickListener(v -> showTrackMenu(v, song, index));
            container.setOnClickListener(v -> play(song));
            container.setOnLongClickListener(v -> {
                showTrackMenu(more, song, index);
                return true;
            });
        }
    }

    private final class NewPlaylistHolder extends RecyclerView.ViewHolder {
        NewPlaylistHolder(Context context) {
            super(new FrameLayout(context));
            FrameLayout outer = (FrameLayout) itemView;
            outer.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            outer.setPadding(dp(16), dp(4), dp(16), dp(8));

            LinearLayout row = createActionPill(context, R.drawable.msg_add, R.string.MZMusicNewList,
                    colors.primaryContainer, colors.onPrimaryContainer, v -> editName(null, null));
            outer.addView(row, LayoutHelper.createFrame(MATCH_PARENT, 46));
        }

        void bind() {}
    }

    private final class PlaylistHolder extends RecyclerView.ViewHolder {
        final LinearLayout container;
        final FrameLayout artWrap;
        final ImageView artImage, artIcon, more;
        final TextView title, subtitle;

        PlaylistHolder(Context context) {
            super(new FrameLayout(context));
            FrameLayout outer = (FrameLayout) itemView;
            outer.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            outer.setPadding(dp(8), dp(2), dp(8), dp(2));

            container = new LinearLayout(context);
            container.setOrientation(LinearLayout.HORIZONTAL);
            container.setGravity(Gravity.CENTER_VERTICAL);
            container.setPadding(dp(10), dp(8), dp(4), dp(8));
            container.setBackground(Theme.AdaptiveRipple.filledRect(colors.surface, 14));
            outer.addView(container, LayoutHelper.createFrame(MATCH_PARENT, WRAP_CONTENT));

            artWrap = new FrameLayout(context);
            clipRounded(artWrap, 12);
            artIcon = new ImageView(context);
            artWrap.addView(artIcon, LayoutHelper.createFrame(24, 24, Gravity.CENTER));
            artImage = new ImageView(context);
            artImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
            artWrap.addView(artImage, LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));
            container.addView(artWrap, LayoutHelper.createLinear(52, 52, 0, 0, 12, 0));

            LinearLayout labels = new LinearLayout(context);
            labels.setOrientation(LinearLayout.VERTICAL);
            title = new TextView(context);
            title.setTextSize(15.5f);
            title.setTypeface(AndroidUtilities.bold());
            title.setTextColor(colors.onSurface);
            title.setSingleLine();
            title.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(title, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

            subtitle = new TextView(context);
            subtitle.setTextSize(13.5f);
            subtitle.setTextColor(colors.onSurfaceVariant);
            subtitle.setSingleLine();
            subtitle.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(subtitle, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 2, 0, 0));
            container.addView(labels, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f, 0, 0, 6, 0));

            more = new ImageView(context);
            more.setImageResource(R.drawable.ic_ab_other);
            more.setColorFilter(colors.onSurfaceVariant);
            more.setScaleType(ImageView.ScaleType.CENTER);
            more.setBackground(Theme.createSelectorDrawable(colors.ripple(), Theme.RIPPLE_MASK_CIRCLE_20DP));
            container.addView(more, LayoutHelper.createLinear(48, 48));
        }

        void bindFavorites() {
            ArrayList<Track> favTracks = music.resolve(playlists.favorites);
            artWrap.setBackground(pillDrawable(colors.primaryContainer, 12, 0, 0));
            artIcon.setImageResource(R.drawable.msg_fave);
            artIcon.setColorFilter(colors.onPrimaryContainer);
            artImage.setVisibility(View.GONE);
            artIcon.setVisibility(View.VISIBLE);

            title.setText(getString(R.string.MZMusicFavorites));
            subtitle.setText(formatSummary(favTracks));
            more.setVisibility(View.GONE);
            container.setOnClickListener(v -> openFavorites());
        }

        void bindPlaylist(Playlist p) {
            ArrayList<Track> pTracks = music.resolve(p.paths);
            artWrap.setBackground(pillDrawable(colors.secondaryContainer, 12, 0, 0));
            artIcon.setImageResource(R.drawable.msg_list);
            artIcon.setColorFilter(colors.onSecondaryContainer);

            Track cover = pTracks.isEmpty() ? null : pTracks.get(0);
            LocalArtwork.bind(artImage, cover, dp(96), () -> {
                artImage.setVisibility(View.GONE);
                artIcon.setVisibility(View.VISIBLE);
            }, bmp -> {
                artImage.setImageBitmap(bmp);
                artImage.setVisibility(View.VISIBLE);
                artIcon.setVisibility(View.GONE);
            });

            title.setText(p.name);
            subtitle.setText(formatSummary(pTracks));
            more.setVisibility(View.VISIBLE);
            more.setContentDescription(getString(R.string.MZMusicEdit) + " " + p.name);
            more.setOnClickListener(v -> editMenu(p));
            container.setOnClickListener(v -> openPlaylist(p));
        }
    }

    private final class AlbumCardHolder extends RecyclerView.ViewHolder {
        final LinearLayout card;
        final FrameLayout artWrap;
        final ImageView artImage, artIcon;
        final TextView title, subtitle;

        AlbumCardHolder(Context context) {
            super(new FrameLayout(context));
            FrameLayout outer = (FrameLayout) itemView;
            outer.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            outer.setPadding(dp(6), dp(6), dp(6), dp(6));

            card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(8), dp(8), dp(8), dp(10));
            card.setBackground(Theme.AdaptiveRipple.filledRect(colors.surfaceLow, 16));
            outer.addView(card, LayoutHelper.createFrame(MATCH_PARENT, WRAP_CONTENT));

            artWrap = new FrameLayout(context) {
                @Override
                protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                    super.onMeasure(widthMeasureSpec, widthMeasureSpec);
                }
            };
            artWrap.setBackground(pillDrawable(colors.surfaceContainer, 12, 0, 0));
            clipRounded(artWrap, 12);

            artIcon = new ImageView(context);
            artIcon.setImageResource(R.drawable.mzgram_notification);
            artIcon.setColorFilter(colors.primary);
            artWrap.addView(artIcon, LayoutHelper.createFrame(38, 38, Gravity.CENTER));

            artImage = new ImageView(context);
            artImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
            artWrap.addView(artImage, LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));
            card.addView(artWrap, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 8));

            title = new TextView(context);
            title.setTextSize(14.5f);
            title.setTypeface(AndroidUtilities.bold());
            title.setTextColor(colors.onSurface);
            title.setSingleLine();
            title.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(title, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 2, 0, 2, 0));

            subtitle = new TextView(context);
            subtitle.setTextSize(12.5f);
            subtitle.setTextColor(colors.onSurfaceVariant);
            subtitle.setSingleLine();
            subtitle.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(subtitle, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 2, 2, 2, 0));
        }

        void bind(Group group) {
            title.setText(group.title);
            subtitle.setText(group.subtitle + " · " + group.tracks.size());
            LocalArtwork.bind(artImage, group.coverTrack, dp(220), () -> {
                artImage.setVisibility(View.GONE);
                artIcon.setVisibility(View.VISIBLE);
            }, bmp -> {
                artImage.setImageBitmap(bmp);
                artImage.setVisibility(View.VISIBLE);
                artIcon.setVisibility(View.GONE);
            });
            card.setOnClickListener(v -> openGroup(DETAIL_ALBUM, group));
        }
    }

    private final class GroupRowHolder extends RecyclerView.ViewHolder {
        final LinearLayout container;
        final FrameLayout artWrap;
        final ImageView artImage, artIcon;
        final TextView title, subtitle;

        GroupRowHolder(Context context) {
            super(new FrameLayout(context));
            FrameLayout outer = (FrameLayout) itemView;
            outer.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            outer.setPadding(dp(8), dp(2), dp(8), dp(2));

            container = new LinearLayout(context);
            container.setOrientation(LinearLayout.HORIZONTAL);
            container.setGravity(Gravity.CENTER_VERTICAL);
            container.setPadding(dp(10), dp(8), dp(12), dp(8));
            container.setBackground(Theme.AdaptiveRipple.filledRect(colors.surface, 14));
            outer.addView(container, LayoutHelper.createFrame(MATCH_PARENT, WRAP_CONTENT));

            artWrap = new FrameLayout(context);
            artIcon = new ImageView(context);
            artWrap.addView(artIcon, LayoutHelper.createFrame(24, 24, Gravity.CENTER));
            artImage = new ImageView(context);
            artImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
            artWrap.addView(artImage, LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));
            container.addView(artWrap, LayoutHelper.createLinear(50, 50, 0, 0, 12, 0));

            LinearLayout labels = new LinearLayout(context);
            labels.setOrientation(LinearLayout.VERTICAL);
            title = new TextView(context);
            title.setTextSize(15.5f);
            title.setTypeface(AndroidUtilities.bold());
            title.setTextColor(colors.onSurface);
            title.setSingleLine();
            title.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(title, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

            subtitle = new TextView(context);
            subtitle.setTextSize(13.5f);
            subtitle.setTextColor(colors.onSurfaceVariant);
            subtitle.setSingleLine();
            subtitle.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(subtitle, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 2, 0, 0));
            container.addView(labels, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f));
        }

        void bind(Group group) {
            boolean isArtist = activeTab == TAB_ARTISTS;
            int radius = isArtist ? 25 : 14;
            artWrap.setBackground(pillDrawable(colors.secondaryContainer, radius, 0, 0));
            clipRounded(artWrap, radius);
            artIcon.setImageResource(isArtist ? R.drawable.msg_contacts : R.drawable.msg_folders);
            artIcon.setColorFilter(colors.onSecondaryContainer);

            title.setText(group.title);
            if (isArtist) {
                subtitle.setText(formatSummary(group.tracks));
                LocalArtwork.bind(artImage, group.coverTrack, dp(96), () -> {
                    artImage.setVisibility(View.GONE);
                    artIcon.setVisibility(View.VISIBLE);
                }, bmp -> {
                    artImage.setImageBitmap(bmp);
                    artImage.setVisibility(View.VISIBLE);
                    artIcon.setVisibility(View.GONE);
                });
                container.setOnClickListener(v -> openGroup(DETAIL_ARTIST, group));
            } else {
                String summary = formatSummary(group.tracks);
                subtitle.setText(group.subtitle.isEmpty() ? summary : summary + " · " + group.subtitle);
                artImage.setVisibility(View.GONE);
                artIcon.setVisibility(View.VISIBLE);
                container.setOnClickListener(v -> openGroup(DETAIL_FOLDER, group));
            }
        }
    }

    @Override
    public boolean onBackPressed(boolean invoked) {
        if (!super.onBackPressed(invoked)) return false;
        if (browsingOnline != null) {
            if (invoked) {
                if (!browseStack.isEmpty()) {
                    OnlineTrack prev = browseStack.pop();
                    openOnlineBrowseInternal(prev, false);
                } else {
                    browsingOnline = null;
                    browsingPage = null;
                    browseRows.clear();
                    runOnlineSearch();
                }
            }
            return false;
        }
        if (search != null && search.length() != 0) {
            if (invoked) search.setText("");
            return false;
        }
        if (detailMode != DETAIL_NONE) {
            if (invoked) exitDetail();
            return false;
        }
        return true;
    }

    private final class OnlineHeaderHolder extends RecyclerView.ViewHolder {
        final TextView[] pills = new TextView[3];
        final LinearLayout filterRow;
        final TextView[] filterPills = new TextView[4];

        OnlineHeaderHolder(Context context) {
            super(new LinearLayout(context));
            LinearLayout root = (LinearLayout) itemView;
            root.setOrientation(LinearLayout.VERTICAL);
            root.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            root.setPadding(dp(16), dp(2), dp(16), dp(6));

            LinearLayout sourceRow = new LinearLayout(context);
            sourceRow.setOrientation(LinearLayout.HORIZONTAL);
            sourceRow.setGravity(Gravity.CENTER_VERTICAL);
            int[] labels = {
                    R.string.MZMusicSourceAll,
                    R.string.MZMusicSourceYouTube,
                    R.string.MZMusicSourceTelegram
            };
            for (int i = 0; i < 3; i++) {
                final int src = i;
                TextView pill = new TextView(context);
                pill.setText(getString(labels[i]));
                pill.setTextSize(13);
                pill.setTypeface(AndroidUtilities.bold());
                pill.setGravity(Gravity.CENTER);
                pill.setSingleLine();
                pill.setPadding(dp(12), 0, dp(12), 0);
                pill.setOnClickListener(v -> setOnlineSource(src));
                pills[i] = pill;
                sourceRow.addView(pill, LayoutHelper.createLinear(0, 36, 1f, i == 0 ? 0 : 4, 0, i == 2 ? 0 : 4, 0));
            }
            root.addView(sourceRow, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

            filterRow = new LinearLayout(context);
            filterRow.setOrientation(LinearLayout.HORIZONTAL);
            filterRow.setGravity(Gravity.CENTER_VERTICAL);
            int[] filterLabels = {
                    R.string.MZMusicSourceAll,
                    R.string.MZMusicTracks,
                    R.string.MZMusicAlbums,
                    R.string.MZMusicArtists
            };
            for (int i = 0; i < 4; i++) {
                final int f = i;
                TextView fp = new TextView(context);
                fp.setText(getString(filterLabels[i]));
                fp.setTextSize(12.5f);
                fp.setTypeface(AndroidUtilities.bold());
                fp.setGravity(Gravity.CENTER);
                fp.setSingleLine();
                fp.setPadding(dp(10), 0, dp(10), 0);
                fp.setOnClickListener(v -> setOnlineFilter(f));
                filterPills[i] = fp;
                filterRow.addView(fp, LayoutHelper.createLinear(0, 32, 1f, i == 0 ? 0 : 3, 0, i == 3 ? 0 : 3, 0));
            }
            root.addView(filterRow, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 8, 0, 2));
        }

        void bind() {
            int current = onlinePrefs == null ? OnlineMusicPreferences.SOURCE_ALL : onlinePrefs.getSource();
            for (int i = 0; i < pills.length; i++) {
                boolean selected = (i == current);
                if (selected) {
                    pills[i].setBackground(Theme.AdaptiveRipple.filledRect(colors.primaryContainer, 18));
                    pills[i].setTextColor(colors.onPrimaryContainer);
                } else {
                    pills[i].setBackground(pillDrawable(colors.surfaceLow, 18, dp(1), colors.outlineVariant));
                    pills[i].setTextColor(colors.onSurfaceVariant);
                }
            }
            boolean showFilters = browsingOnline == null && !onlineLastQuery.isEmpty()
                    && (onlinePrefs == null || onlinePrefs.includesYouTube());
            filterRow.setVisibility(showFilters ? View.VISIBLE : View.GONE);
            if (showFilters) {
                for (int i = 0; i < filterPills.length; i++) {
                    boolean sel = (i == onlineFilter);
                    if (sel) {
                        filterPills[i].setBackground(Theme.AdaptiveRipple.filledRect(colors.secondaryContainer, 16));
                        filterPills[i].setTextColor(colors.onSecondaryContainer);
                    } else {
                        filterPills[i].setBackground(pillDrawable(colors.surface, 16, dp(1), colors.outlineVariant));
                        filterPills[i].setTextColor(colors.onSurfaceVariant);
                    }
                }
            }
        }
    }

    private final class OnlineQuickShimmerHolder extends RecyclerView.ViewHolder {
        final LinearLayout gridWrap;

        OnlineQuickShimmerHolder(Context context) {
            super(new LinearLayout(context));
            LinearLayout root = (LinearLayout) itemView;
            root.setOrientation(LinearLayout.VERTICAL);
            root.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            root.setPadding(dp(12), dp(8), dp(12), dp(12));

            int base = colors.surfaceContainer;
            int hi = colors.dark
                    ? ColorUtils.blendARGB(colors.surfaceContainer, 0xFFFFFFFF, 0.14f)
                    : ColorUtils.blendARGB(colors.surfaceContainer, 0xFFFFFFFF, 0.55f);

            gridWrap = new LinearLayout(context);
            gridWrap.setOrientation(LinearLayout.VERTICAL);
            gridWrap.addView(new ShimmerBoxView(context, base, hi, dp(8)),
                    LayoutHelper.createLinear(148, 20, 6, 4, 0, 10));
            for (int r = 0; r < 3; r++) {
                LinearLayout row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                for (int c = 0; c < 3; c++) {
                    ShimmerBoxView tile = new ShimmerBoxView(context, base, hi, dp(14)) {
                        @Override
                        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                            super.onMeasure(widthMeasureSpec, widthMeasureSpec);
                        }
                    };
                    row.addView(tile, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f, 4, 4, 4, 4));
                }
                gridWrap.addView(row, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
            }
            root.addView(gridWrap, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 10));

            for (int i = 0; i < 4; i++) {
                LinearLayout skRow = new LinearLayout(context);
                skRow.setOrientation(LinearLayout.HORIZONTAL);
                skRow.setGravity(Gravity.CENTER_VERTICAL);
                skRow.setPadding(dp(6), dp(8), dp(6), dp(8));
                skRow.addView(new ShimmerBoxView(context, base, hi, dp(12)),
                        LayoutHelper.createLinear(50, 50, 0, 0, 12, 0));
                LinearLayout cols = new LinearLayout(context);
                cols.setOrientation(LinearLayout.VERTICAL);
                cols.addView(new ShimmerBoxView(context, base, hi, dp(6)),
                        LayoutHelper.createLinear(180, 14, 0, 0, 0, 8));
                cols.addView(new ShimmerBoxView(context, base, hi, dp(5)),
                        LayoutHelper.createLinear(120, 11));
                skRow.addView(cols, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f));
                root.addView(skRow, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
            }
        }

        void bind(boolean listOnly) {
            gridWrap.setVisibility(listOnly ? View.GONE : View.VISIBLE);
        }
    }

    private final class OnlineQuickGridHolder extends RecyclerView.ViewHolder {
        private final RecyclerView pager;
        private final LinearLayout dotsRow;
        private final ArrayList<View> dots = new ArrayList<>();
        private final QuickPagesAdapter pagesAdapter;
        private int currentPage = 0;

        OnlineQuickGridHolder(Context context) {
            super(new LinearLayout(context));
            LinearLayout root = (LinearLayout) itemView;
            root.setOrientation(LinearLayout.VERTICAL);
            root.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            root.setPadding(0, dp(4), 0, dp(8));

            pager = new RecyclerView(context);
            LinearLayoutManager lm = new LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false);
            pager.setLayoutManager(lm);
            pager.setNestedScrollingEnabled(false);
            pager.setOverScrollMode(View.OVER_SCROLL_NEVER);
            pagesAdapter = new QuickPagesAdapter();
            pager.setAdapter(pagesAdapter);
            new androidx.recyclerview.widget.PagerSnapHelper().attachToRecyclerView(pager);
            pager.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                        int first = lm.findFirstCompletelyVisibleItemPosition();
                        if (first < 0) first = lm.findFirstVisibleItemPosition();
                        if (first >= 0 && first != currentPage) {
                            currentPage = first;
                            updateDots();
                        }
                    }
                }
            });
            root.addView(pager, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

            dotsRow = new LinearLayout(context);
            dotsRow.setOrientation(LinearLayout.HORIZONTAL);
            dotsRow.setGravity(Gravity.CENTER);
            dotsRow.setPadding(0, dp(8), 0, dp(4));
            root.addView(dotsRow, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
        }

        void bind() {
            int totalTiles = Math.min(27, onlineTracks.size());
            int pageCount = Math.max(1, (totalTiles + 8) / 9);
            if (currentPage >= pageCount) currentPage = 0;
            pagesAdapter.pageCount = pageCount;
            pagesAdapter.notifyDataSetChanged();
            rebuildDots(pageCount);
        }

        private void rebuildDots(int count) {
            dotsRow.removeAllViews();
            dots.clear();
            dotsRow.setVisibility(count > 1 ? View.VISIBLE : View.GONE);
            if (count <= 1) return;
            for (int i = 0; i < count; i++) {
                View dot = new View(dotsRow.getContext());
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        i == currentPage ? dp(18) : dp(6), dp(6));
                lp.setMargins(dp(3), 0, dp(3), 0);
                dot.setLayoutParams(lp);
                dot.setBackground(pillDrawable(i == currentPage ? colors.primary : colors.outlineVariant, 3, 0, 0));
                dots.add(dot);
                dotsRow.addView(dot);
            }
        }

        private void updateDots() {
            for (int i = 0; i < dots.size(); i++) {
                View dot = dots.get(i);
                boolean active = i == currentPage;
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) dot.getLayoutParams();
                lp.width = active ? dp(18) : dp(6);
                dot.setLayoutParams(lp);
                dot.setBackground(pillDrawable(active ? colors.primary : colors.outlineVariant, 3, 0, 0));
            }
        }

        private final class QuickPagesAdapter extends RecyclerView.Adapter<QuickPageHolder> {
            int pageCount = 1;

            @NonNull
            @Override
            public QuickPageHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                return new QuickPageHolder(parent.getContext());
            }

            @Override
            public void onBindViewHolder(@NonNull QuickPageHolder holder, int position) {
                holder.bindPage(position);
            }

            @Override
            public int getItemCount() {
                return pageCount;
            }
        }

        private final class QuickPageHolder extends RecyclerView.ViewHolder {
            final FrameLayout[] tiles = new FrameLayout[9];
            final ShimmerBoxView[] shimmers = new ShimmerBoxView[9];
            final ImageView[] images = new ImageView[9];
            final View[] scrims = new View[9];
            final TextView[] badges = new TextView[9];
            final TextView[] titles = new TextView[9];

            QuickPageHolder(Context context) {
                super(new LinearLayout(context));
                LinearLayout root = (LinearLayout) itemView;
                root.setOrientation(LinearLayout.VERTICAL);
                root.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
                root.setPadding(dp(12), 0, dp(12), 0);

                int base = colors.surfaceContainer;
                int hi = colors.dark
                        ? ColorUtils.blendARGB(colors.surfaceContainer, 0xFFFFFFFF, 0.14f)
                        : ColorUtils.blendARGB(colors.surfaceContainer, 0xFFFFFFFF, 0.55f);

                for (int r = 0; r < 3; r++) {
                    LinearLayout row = new LinearLayout(context);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    for (int c = 0; c < 3; c++) {
                        int idx = r * 3 + c;
                        FrameLayout tile = new FrameLayout(context) {
                            @Override
                            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                                super.onMeasure(widthMeasureSpec, widthMeasureSpec);
                            }
                        };
                        tile.setBackground(pillDrawable(colors.surfaceContainer, 14, 0, 0));
                        clipRounded(tile, 14);

                        ShimmerBoxView shimmer = new ShimmerBoxView(context, base, hi, dp(14));
                        tile.addView(shimmer, LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));

                        ImageView img = new ImageView(context);
                        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                        tile.addView(img, LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));

                        View scrim = new View(context);
                        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                                new int[]{0x00000000, 0xCC000000}));
                        tile.addView(scrim, LayoutHelper.createFrame(MATCH_PARENT, 54, Gravity.BOTTOM));

                        TextView badge = new TextView(context);
                        badge.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 10);
                        badge.setTypeface(AndroidUtilities.bold());
                        badge.setTextColor(0xFFFFFFFF);
                        badge.setPadding(dp(6), dp(2), dp(6), dp(2));
                        badge.setBackground(pillDrawable(0x99000000, 6, 0, 0));
                        badge.setVisibility(View.GONE);
                        tile.addView(badge, LayoutHelper.createFrame(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP | Gravity.LEFT, 6, 6, 6, 0));

                        TextView lbl = new TextView(context);
                        lbl.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 12);
                        lbl.setTypeface(AndroidUtilities.bold());
                        lbl.setTextColor(0xFFFFFFFF);
                        lbl.setSingleLine();
                        lbl.setEllipsize(TextUtils.TruncateAt.END);
                        lbl.setPadding(dp(8), 0, dp(8), dp(7));
                        tile.addView(lbl, LayoutHelper.createFrame(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM));

                        tiles[idx] = tile;
                        shimmers[idx] = shimmer;
                        images[idx] = img;
                        scrims[idx] = scrim;
                        badges[idx] = badge;
                        titles[idx] = lbl;
                        row.addView(tile, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f, 4, 4, 4, 4));
                    }
                    root.addView(row, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
                }
            }

            void bindPage(int pageIndex) {
                int start = pageIndex * 9;
                int total = Math.min(27, onlineTracks.size());
                for (int i = 0; i < 9; i++) {
                    int globalIdx = start + i;
                    if (globalIdx >= total) {
                        tiles[i].setVisibility(View.INVISIBLE);
                        shimmers[i].setAnimating(false);
                        continue;
                    }
                    tiles[i].setVisibility(View.VISIBLE);
                    OnlineTrack track = onlineTracks.get(globalIdx);
                    boolean isArtist = track.isArtist();
                    boolean isAlbum = track.isAlbum();

                    // Artists get a circular clip, songs & albums keep 14dp rounded corners
                    if (isArtist) {
                        tiles[i].setBackground(null);
                        tiles[i].setOutlineProvider(new ViewOutlineProvider() {
                            @Override
                            public void getOutline(View view, Outline outline) {
                                outline.setOval(0, 0, view.getWidth(), view.getHeight());
                            }
                        });
                        tiles[i].setClipToOutline(true);
                        titles[i].setGravity(Gravity.CENTER_HORIZONTAL);
                        titles[i].setPadding(dp(10), 0, dp(10), dp(10));
                        badges[i].setVisibility(View.GONE);
                    } else {
                        tiles[i].setBackground(pillDrawable(colors.surfaceContainer, 14, 0, 0));
                        clipRounded(tiles[i], 14);
                        titles[i].setGravity(Gravity.LEFT);
                        titles[i].setPadding(dp(8), 0, dp(8), dp(7));
                        if (isAlbum) {
                            badges[i].setText(getString(R.string.MZMusicSortAlbum));
                            badges[i].setVisibility(View.VISIBLE);
                        } else {
                            badges[i].setVisibility(View.GONE);
                        }
                    }

                    titles[i].setText(track.title);
                    final ImageView img = images[i];
                    final ShimmerBoxView shimmer = shimmers[i];
                    final boolean wasAlreadyCached = RemoteArtwork.getCached(track.coverUrl) != null;
                    RemoteArtwork.bind(img, track.coverUrl, () -> {
                        img.animate().cancel();
                        img.setImageDrawable(null);
                        img.setAlpha(0f);
                        shimmer.setVisibility(View.VISIBLE);
                        shimmer.setAnimating(true);
                    }, bmp -> {
                        img.setImageBitmap(bmp);
                        shimmer.setAnimating(false);
                        shimmer.setVisibility(View.GONE);
                        if (wasAlreadyCached) {
                            img.setAlpha(1f);
                        } else {
                            img.setAlpha(0f);
                            img.animate().alpha(1f).setDuration(160).start();
                        }
                    });
                    tiles[i].setOnClickListener(v -> {
                        if (track.isSong()) playOnline(track);
                        else openOnlineBrowse(track);
                    });
                }
            }
        }
    }

    private final class OnlineConsentHolder extends RecyclerView.ViewHolder {
        OnlineConsentHolder(Context context) {
            super(new FrameLayout(context));
            FrameLayout outer = (FrameLayout) itemView;
            outer.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            outer.setPadding(dp(16), dp(4), dp(16), dp(10));

            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(16), dp(14), dp(16), dp(14));
            card.setBackground(pillDrawable(colors.surfaceLow, 20, dp(1), colors.outlineVariant));

            TextView title = new TextView(context);
            title.setText(getString(R.string.MZMusicYtConsentTitle));
            title.setTextSize(15.5f);
            title.setTypeface(AndroidUtilities.bold());
            title.setTextColor(colors.onSurface);
            card.addView(title, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 6));

            TextView desc = new TextView(context);
            desc.setText(getString(R.string.MZMusicYtConsentBody));
            desc.setTextSize(13.5f);
            desc.setTextColor(colors.onSurfaceVariant);
            card.addView(desc, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 14));

            LinearLayout actions = new LinearLayout(context);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.addView(createActionPill(context, R.drawable.ic_playinline, R.string.MZMusicYtConsentAllow,
                    colors.primary, colors.onPrimary, v -> {
                        if (onlinePrefs != null) {
                            onlinePrefs.setYouTubeConsented(true);
                        }
                        runOnlineSearch();
                    }), LayoutHelper.createLinear(0, 42, 1f, 0, 0, 5, 0));
            actions.addView(createActionPill(context, R.drawable.msg_search, R.string.MZMusicYtConsentTelegramOnly,
                    colors.secondaryContainer, colors.onSecondaryContainer, v -> setOnlineSource(OnlineMusicPreferences.SOURCE_TELEGRAM)),
                    LayoutHelper.createLinear(0, 42, 1f, 5, 0, 0, 0));
            card.addView(actions, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

            outer.addView(card, LayoutHelper.createFrame(MATCH_PARENT, WRAP_CONTENT));
        }

        void bind() {}
    }

    private final class OnlineStatusHolder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView title, subtitle;

        OnlineStatusHolder(Context context) {
            super(new LinearLayout(context));
            LinearLayout root = (LinearLayout) itemView;
            root.setOrientation(LinearLayout.VERTICAL);
            root.setGravity(Gravity.CENTER_HORIZONTAL);
            root.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            root.setPadding(dp(28), dp(40), dp(28), dp(24));

            FrameLayout wrap = new FrameLayout(context);
            wrap.setBackground(pillDrawable(colors.secondaryContainer, 30, 0, 0));
            icon = new ImageView(context);
            icon.setColorFilter(colors.onSecondaryContainer);
            wrap.addView(icon, LayoutHelper.createFrame(28, 28, Gravity.CENTER));
            root.addView(wrap, LayoutHelper.createLinear(60, 60, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 14));

            title = new TextView(context);
            title.setTextSize(16.5f);
            title.setTypeface(AndroidUtilities.bold());
            title.setTextColor(colors.onSurface);
            title.setGravity(Gravity.CENTER);
            root.addView(title, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 6));

            subtitle = new TextView(context);
            subtitle.setTextSize(13.5f);
            subtitle.setTextColor(colors.onSurfaceVariant);
            subtitle.setGravity(Gravity.CENTER);
            root.addView(subtitle, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
        }

        void bind() {
            if (onlineLoading) {
                icon.setImageResource(R.drawable.msg_search);
                title.setText(getString(R.string.MZMusicOnlineSearching));
                subtitle.setText("");
            } else if (onlineLastQuery.isEmpty()) {
                icon.setImageResource(R.drawable.msg_search);
                title.setText(getString(R.string.MZMusicOnlineEmptyTitle));
                subtitle.setText(getString(R.string.MZMusicOnlineEmptyBody));
            } else if (onlineError) {
                icon.setImageResource(R.drawable.msg_retry);
                title.setText(getString(R.string.MZMusicOnlineError));
                subtitle.setText("");
            } else {
                icon.setImageResource(R.drawable.msg_search);
                title.setText(getString(R.string.MZMusicNotFound));
                subtitle.setText("");
            }
        }
    }

    private final class SectionTitleHolder extends RecyclerView.ViewHolder {
        final TextView heading, subheading;

        SectionTitleHolder(Context context) {
            super(new LinearLayout(context));
            LinearLayout root = (LinearLayout) itemView;
            root.setOrientation(LinearLayout.VERTICAL);
            root.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            root.setPadding(dp(18), dp(14), dp(18), dp(6));

            heading = new TextView(context);
            heading.setTextSize(19);
            heading.setTypeface(AndroidUtilities.bold());
            heading.setTextColor(colors.onSurface);
            heading.setSingleLine();
            heading.setEllipsize(TextUtils.TruncateAt.END);
            root.addView(heading, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

            subheading = new TextView(context);
            subheading.setTextSize(12.5f);
            subheading.setTextColor(colors.onSurfaceVariant);
            subheading.setSingleLine();
            subheading.setEllipsize(TextUtils.TruncateAt.END);
            root.addView(subheading, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 2, 0, 0));
        }

        void bind(String titleText, String subText) {
            heading.setText(titleText);
            if (subText == null || subText.isEmpty()) {
                subheading.setVisibility(View.GONE);
            } else {
                subheading.setText(subText);
                subheading.setVisibility(View.VISIBLE);
            }
        }
    }

    private final class BrowseHeroHolder extends RecyclerView.ViewHolder {
        // Artist banner layout
        final LinearLayout artistBox;
        final FrameLayout bannerWrap;
        final ImageView bannerImage, bannerPlaceholder;
        final TextView artistName, artistStats;
        final LinearLayout artistPlayBtn, artistRadioBtn;

        // Album card layout
        final LinearLayout albumCard;
        final FrameLayout albumArtWrap;
        final ImageView albumArtImage, albumArtPlaceholder;
        final TextView albumTitle, albumArtist, albumMeta;
        final LinearLayout albumPlayBtn, albumShuffleBtn;

        BrowseHeroHolder(Context context) {
            super(new FrameLayout(context));
            FrameLayout outer = (FrameLayout) itemView;
            outer.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            outer.setPadding(dp(16), dp(6), dp(16), dp(10));

            // 1. Artist Hero Banner
            artistBox = new LinearLayout(context);
            artistBox.setOrientation(LinearLayout.VERTICAL);

            bannerWrap = new FrameLayout(context);
            bannerWrap.setBackground(pillDrawable(colors.surfaceContainer, 24, 0, 0));
            clipRounded(bannerWrap, 24);

            bannerPlaceholder = new ImageView(context);
            bannerPlaceholder.setImageResource(R.drawable.mzgram_notification);
            bannerPlaceholder.setColorFilter(colors.primary);
            bannerWrap.addView(bannerPlaceholder, LayoutHelper.createFrame(56, 56, Gravity.CENTER));

            bannerImage = new ImageView(context);
            bannerImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
            bannerWrap.addView(bannerImage, LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));

            View scrim = new View(context);
            scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x00000000, 0x66000000, 0xE6000000}));
            bannerWrap.addView(scrim, LayoutHelper.createFrame(MATCH_PARENT, 140, Gravity.BOTTOM));

            LinearLayout bannerTexts = new LinearLayout(context);
            bannerTexts.setOrientation(LinearLayout.VERTICAL);
            bannerTexts.setPadding(dp(18), dp(12), dp(18), dp(16));

            artistName = new TextView(context);
            artistName.setTextSize(26);
            artistName.setTypeface(AndroidUtilities.bold());
            artistName.setTextColor(0xFFFFFFFF);
            artistName.setMaxLines(2);
            artistName.setEllipsize(TextUtils.TruncateAt.END);
            bannerTexts.addView(artistName, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

            artistStats = new TextView(context);
            artistStats.setTextSize(13.5f);
            artistStats.setTextColor(0xDDFFFFFF);
            artistStats.setSingleLine();
            artistStats.setEllipsize(TextUtils.TruncateAt.END);
            bannerTexts.addView(artistStats, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 4, 0, 0));

            bannerWrap.addView(bannerTexts, LayoutHelper.createFrame(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM));
            artistBox.addView(bannerWrap, LayoutHelper.createLinear(MATCH_PARENT, 206, 0, 0, 0, 12));

            LinearLayout artistActions = new LinearLayout(context);
            artistActions.setOrientation(LinearLayout.HORIZONTAL);
            artistPlayBtn = createActionPill(context, R.drawable.ic_play, R.string.MZMusicPlayAll,
                    colors.primary, colors.onPrimary, null);
            artistRadioBtn = createActionPill(context, R.drawable.player_new_shuffle, R.string.MZMusicRadio,
                    colors.secondaryContainer, colors.onSecondaryContainer, null);
            artistActions.addView(artistPlayBtn, LayoutHelper.createLinear(0, 44, 1f, 0, 0, 5, 0));
            artistActions.addView(artistRadioBtn, LayoutHelper.createLinear(0, 44, 1f, 5, 0, 0, 0));
            artistBox.addView(artistActions, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
            outer.addView(artistBox, LayoutHelper.createFrame(MATCH_PARENT, WRAP_CONTENT));

            // 2. Album Hero Card
            albumCard = new LinearLayout(context);
            albumCard.setOrientation(LinearLayout.VERTICAL);
            albumCard.setPadding(dp(16), dp(16), dp(16), dp(16));
            albumCard.setBackground(pillDrawable(colors.surfaceLow, 22, dp(1), colors.outlineVariant));

            LinearLayout albumTop = new LinearLayout(context);
            albumTop.setOrientation(LinearLayout.HORIZONTAL);
            albumTop.setGravity(Gravity.CENTER_VERTICAL);

            albumArtWrap = new FrameLayout(context);
            albumArtWrap.setBackground(pillDrawable(colors.surfaceContainer, 16, 0, 0));
            clipRounded(albumArtWrap, 16);

            albumArtPlaceholder = new ImageView(context);
            albumArtPlaceholder.setImageResource(R.drawable.mzgram_notification);
            albumArtPlaceholder.setColorFilter(colors.primary);
            albumArtWrap.addView(albumArtPlaceholder, LayoutHelper.createFrame(40, 40, Gravity.CENTER));

            albumArtImage = new ImageView(context);
            albumArtImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
            albumArtWrap.addView(albumArtImage, LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));
            albumTop.addView(albumArtWrap, LayoutHelper.createLinear(104, 104, 0, 0, 14, 0));

            LinearLayout albumInfo = new LinearLayout(context);
            albumInfo.setOrientation(LinearLayout.VERTICAL);

            albumTitle = new TextView(context);
            albumTitle.setTextSize(19);
            albumTitle.setTypeface(AndroidUtilities.bold());
            albumTitle.setTextColor(colors.onSurface);
            albumTitle.setMaxLines(2);
            albumTitle.setEllipsize(TextUtils.TruncateAt.END);
            albumInfo.addView(albumTitle, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

            albumArtist = new TextView(context);
            albumArtist.setTextSize(14.5f);
            albumArtist.setTypeface(AndroidUtilities.bold());
            albumArtist.setTextColor(colors.primary);
            albumArtist.setSingleLine();
            albumArtist.setEllipsize(TextUtils.TruncateAt.END);
            albumInfo.addView(albumArtist, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 5, 0, 0));

            albumMeta = new TextView(context);
            albumMeta.setTextSize(13);
            albumMeta.setTextColor(colors.onSurfaceVariant);
            albumMeta.setMaxLines(2);
            albumMeta.setEllipsize(TextUtils.TruncateAt.END);
            albumInfo.addView(albumMeta, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 4, 0, 0));

            albumTop.addView(albumInfo, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f));
            albumCard.addView(albumTop, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 14));

            LinearLayout albumActions = new LinearLayout(context);
            albumActions.setOrientation(LinearLayout.HORIZONTAL);
            albumPlayBtn = createActionPill(context, R.drawable.ic_play, R.string.MZMusicPlayAll,
                    colors.primary, colors.onPrimary, null);
            albumShuffleBtn = createActionPill(context, R.drawable.player_new_shuffle, R.string.MZMusicShuffle,
                    colors.secondaryContainer, colors.onSecondaryContainer, null);
            albumActions.addView(albumPlayBtn, LayoutHelper.createLinear(0, 44, 1f, 0, 0, 5, 0));
            albumActions.addView(albumShuffleBtn, LayoutHelper.createLinear(0, 44, 1f, 5, 0, 0, 0));
            albumCard.addView(albumActions, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
            outer.addView(albumCard, LayoutHelper.createFrame(MATCH_PARENT, WRAP_CONTENT));
        }

        void bind(YouTubeMusicClient.BrowsePage page) {
            if (page == null) return;
            if (page.isArtist) {
                artistBox.setVisibility(View.VISIBLE);
                albumCard.setVisibility(View.GONE);
                artistName.setText(page.title);
                if (page.subtitle.isEmpty()) {
                    artistStats.setVisibility(View.GONE);
                } else {
                    artistStats.setText(page.subtitle);
                    artistStats.setVisibility(View.VISIBLE);
                }
                RemoteArtwork.bindHero(bannerImage, page.coverUrl, () -> {
                    bannerImage.setVisibility(View.GONE);
                    bannerPlaceholder.setVisibility(View.VISIBLE);
                }, bmp -> {
                    bannerImage.setImageBitmap(bmp);
                    bannerImage.setVisibility(View.VISIBLE);
                    bannerPlaceholder.setVisibility(View.GONE);
                });
                artistPlayBtn.setOnClickListener(v -> playOnlineList(page.songs, false, true));
                artistRadioBtn.setOnClickListener(v -> playOnlineList(page.songs, true, true));
            } else {
                artistBox.setVisibility(View.GONE);
                albumCard.setVisibility(View.VISIBLE);
                albumTitle.setText(page.title);
                if (page.artistName.isEmpty()) {
                    albumArtist.setVisibility(View.GONE);
                } else {
                    albumArtist.setText(page.artistName);
                    albumArtist.setVisibility(View.VISIBLE);
                    if (!page.artistBrowseId.isEmpty()) {
                        albumArtist.setOnClickListener(v -> openOnlineBrowse(new OnlineTrack(
                                OnlineTrack.SOURCE_YOUTUBE, OnlineTrack.KIND_ARTIST,
                                "", page.artistBrowseId, page.artistName, "", "", 0, "", null)));
                    } else {
                        albumArtist.setOnClickListener(v -> openOnlineArtistByName(page.artistName));
                    }
                }
                if (page.subtitle.isEmpty()) {
                    albumMeta.setVisibility(View.GONE);
                } else {
                    albumMeta.setText(page.subtitle);
                    albumMeta.setVisibility(View.VISIBLE);
                }
                RemoteArtwork.bindHero(albumArtImage, page.coverUrl, () -> {
                    albumArtImage.setVisibility(View.GONE);
                    albumArtPlaceholder.setVisibility(View.VISIBLE);
                }, bmp -> {
                    albumArtImage.setImageBitmap(bmp);
                    albumArtImage.setVisibility(View.VISIBLE);
                    albumArtPlaceholder.setVisibility(View.GONE);
                });
                albumPlayBtn.setOnClickListener(v -> playOnlineList(page.songs, false, false));
                albumShuffleBtn.setOnClickListener(v -> playOnlineList(page.songs, true, false));
            }
        }
    }

    private final class BrowseCarouselHolder extends RecyclerView.ViewHolder {
        final RecyclerView carousel;
        final CarouselAdapter adapter = new CarouselAdapter();

        BrowseCarouselHolder(Context context) {
            super(new RecyclerView(context));
            carousel = (RecyclerView) itemView;
            carousel.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            carousel.setLayoutManager(new LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false));
            carousel.setClipToPadding(false);
            carousel.setPadding(dp(12), dp(2), dp(12), dp(8));
            carousel.setNestedScrollingEnabled(false);
            carousel.setAdapter(adapter);
        }

        void bind(ArrayList<OnlineTrack> items, boolean artistStyle) {
            adapter.setData(items, artistStyle);
        }
    }

    private final class CarouselAdapter extends RecyclerView.Adapter<CarouselCardHolder> {
        private ArrayList<OnlineTrack> items = new ArrayList<>();
        private boolean artistStyle;

        void setData(ArrayList<OnlineTrack> next, boolean artistStyle) {
            this.items = next == null ? new ArrayList<>() : next;
            this.artistStyle = artistStyle;
            notifyDataSetChanged();
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        @NonNull
        @Override
        public CarouselCardHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new CarouselCardHolder(parent.getContext());
        }

        @Override
        public void onBindViewHolder(@NonNull CarouselCardHolder holder, int position) {
            holder.bind(items.get(position), artistStyle);
        }
    }

    private final class CarouselCardHolder extends RecyclerView.ViewHolder {
        final LinearLayout card;
        final FrameLayout artWrap;
        final ImageView artImage, artPlaceholder;
        final TextView title, subtitle;

        CarouselCardHolder(Context context) {
            super(new LinearLayout(context));
            card = (LinearLayout) itemView;
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(6), dp(6), dp(6), dp(8));
            card.setBackground(Theme.AdaptiveRipple.filledRect(colors.surface, 16));

            artWrap = new FrameLayout(context);
            artPlaceholder = new ImageView(context);
            artWrap.addView(artPlaceholder, LayoutHelper.createFrame(32, 32, Gravity.CENTER));
            artImage = new ImageView(context);
            artImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
            artWrap.addView(artImage, LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));
            card.addView(artWrap, LayoutHelper.createLinear(136, 136, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 8));

            title = new TextView(context);
            title.setTextSize(13.5f);
            title.setTypeface(AndroidUtilities.bold());
            title.setTextColor(colors.onSurface);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(title, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

            subtitle = new TextView(context);
            subtitle.setTextSize(12);
            subtitle.setTextColor(colors.onSurfaceVariant);
            subtitle.setSingleLine();
            subtitle.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(subtitle, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 2, 0, 0));
        }

        void bind(OnlineTrack item, boolean artistStyle) {
            int widthDp = artistStyle ? 116 : 148;
            int artDp = artistStyle ? 98 : 136;
            int radiusDp = artistStyle ? 49 : 16;

            card.setLayoutParams(new RecyclerView.LayoutParams(dp(widthDp), WRAP_CONTENT));
            card.setGravity(artistStyle ? Gravity.CENTER_HORIZONTAL : Gravity.START);
            LinearLayout.LayoutParams artLp = (LinearLayout.LayoutParams) artWrap.getLayoutParams();
            if (artLp.width != dp(artDp)) {
                artLp.width = dp(artDp);
                artLp.height = dp(artDp);
                artWrap.setLayoutParams(artLp);
            }
            artWrap.setBackground(pillDrawable(colors.surfaceContainer, radiusDp, 0, 0));
            clipRounded(artWrap, radiusDp);
            artPlaceholder.setImageResource(artistStyle ? R.drawable.msg_contacts : R.drawable.mzgram_notification);
            artPlaceholder.setColorFilter(artistStyle ? colors.onSecondaryContainer : colors.primary);

            title.setGravity(artistStyle ? Gravity.CENTER_HORIZONTAL : Gravity.START);
            subtitle.setGravity(artistStyle ? Gravity.CENTER_HORIZONTAL : Gravity.START);
            title.setText(item.title);
            String sub = artistStyle ? item.artist : item.album;
            if (sub.isEmpty()) {
                subtitle.setVisibility(View.GONE);
            } else {
                subtitle.setText(sub);
                subtitle.setVisibility(View.VISIBLE);
            }

            RemoteArtwork.bind(artImage, item.coverUrl, () -> {
                artImage.setVisibility(View.GONE);
                artPlaceholder.setVisibility(View.VISIBLE);
            }, bmp -> {
                artImage.setImageBitmap(bmp);
                artImage.setVisibility(View.VISIBLE);
                artPlaceholder.setVisibility(View.GONE);
            });

            card.setOnClickListener(v -> openOnlineBrowse(item));
        }
    }

    private final class OnlineTrackHolder extends RecyclerView.ViewHolder {
        final LinearLayout container;
        final FrameLayout artWrap, loadingOverlay, playingOverlay;
        final PlayingWaveView playingWave;
        final CoverImage tgCover;
        final ImageView artImage, artPlaceholder, more;
        final TextView title, badge, subtitle, duration;

        OnlineTrackHolder(Context context) {
            super(new FrameLayout(context));
            FrameLayout outer = (FrameLayout) itemView;
            outer.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            outer.setPadding(dp(8), dp(2), dp(8), dp(2));

            container = new LinearLayout(context);
            container.setOrientation(LinearLayout.HORIZONTAL);
            container.setGravity(Gravity.CENTER_VERTICAL);
            container.setPadding(dp(10), dp(8), dp(4), dp(8));
            container.setBackground(Theme.AdaptiveRipple.filledRect(colors.surface, 14));
            outer.addView(container, LayoutHelper.createFrame(MATCH_PARENT, WRAP_CONTENT));

            artWrap = new FrameLayout(context);
            artWrap.setBackground(pillDrawable(colors.surfaceContainer, 12, 0, 0));
            clipRounded(artWrap, 12);

            artPlaceholder = new ImageView(context);
            artPlaceholder.setImageResource(R.drawable.mzgram_notification);
            artPlaceholder.setColorFilter(colors.primary);
            artWrap.addView(artPlaceholder, LayoutHelper.createFrame(24, 24, Gravity.CENTER));

            artImage = new ImageView(context);
            artImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
            artWrap.addView(artImage, LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));

            tgCover = new CoverImage(context, 24);
            tgCover.setRadius(dp(12));
            tgCover.setColors(colors.surfaceContainer, colors.primary);
            tgCover.setVisibility(View.GONE);
            artWrap.addView(tgCover, LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));

            playingOverlay = new FrameLayout(context);
            playingOverlay.setBackgroundColor(0x88000000);
            playingOverlay.setVisibility(View.GONE);
            playingWave = new PlayingWaveView(context);
            playingWave.setBarColor(0xFFFFFFFF);
            playingOverlay.addView(playingWave, LayoutHelper.createFrame(24, 24, Gravity.CENTER));
            artWrap.addView(playingOverlay, LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));

            loadingOverlay = new FrameLayout(context);
            loadingOverlay.setBackgroundColor(0x88000000);
            loadingOverlay.setVisibility(View.GONE);
            ProgressBar pb = new ProgressBar(context);
            pb.setIndeterminate(true);
            loadingOverlay.addView(pb, LayoutHelper.createFrame(24, 24, Gravity.CENTER));
            artWrap.addView(loadingOverlay, LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));
            container.addView(artWrap, LayoutHelper.createLinear(50, 50, 0, 0, 12, 0));

            LinearLayout labels = new LinearLayout(context);
            labels.setOrientation(LinearLayout.VERTICAL);

            title = new TextView(context);
            title.setTextSize(15.5f);
            title.setTypeface(AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM));
            title.setTextColor(colors.onSurface);
            title.setSingleLine();
            title.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(title, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

            LinearLayout subRow = new LinearLayout(context);
            subRow.setOrientation(LinearLayout.HORIZONTAL);
            subRow.setGravity(Gravity.CENTER_VERTICAL);

            badge = new TextView(context);
            badge.setTextSize(10.5f);
            badge.setTypeface(AndroidUtilities.bold());
            badge.setPadding(dp(6), dp(1.5f), dp(6), dp(1.5f));
            badge.setSingleLine();
            subRow.addView(badge, LayoutHelper.createLinear(WRAP_CONTENT, WRAP_CONTENT, 0, 0, 6, 0));

            subtitle = new TextView(context);
            subtitle.setTextSize(13f);
            subtitle.setTextColor(colors.onSurfaceVariant);
            subtitle.setSingleLine();
            subtitle.setEllipsize(TextUtils.TruncateAt.END);
            subRow.addView(subtitle, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f));
            labels.addView(subRow, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 3, 0, 0));
            container.addView(labels, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f, 0, 0, 8, 0));

            duration = new TextView(context);
            duration.setTextSize(12.5f);
            duration.setTextColor(colors.onSurfaceVariant);
            duration.setSingleLine();
            container.addView(duration, LayoutHelper.createLinear(WRAP_CONTENT, WRAP_CONTENT, 0, 0, 2, 0));

            more = new ImageView(context);
            more.setImageResource(R.drawable.ic_ab_other);
            more.setColorFilter(colors.onSurfaceVariant);
            more.setScaleType(ImageView.ScaleType.CENTER);
            more.setBackground(Theme.createSelectorDrawable(colors.ripple(), Theme.RIPPLE_MASK_CIRCLE_20DP));
            container.addView(more, LayoutHelper.createLinear(48, 48));
        }

        void bind(OnlineTrack track) {
            boolean isBuffering = track.key().equals(bufferingTrackKey);
            loadingOverlay.setVisibility(isBuffering ? View.VISIBLE : View.GONE);

            MessageObject current = MediaController.getInstance().getPlayingMessageObject();
            boolean isPlayingThis = !isBuffering && track.isSong() && current != null
                    && TextUtils.equals(track.title, current.getMusicTitle())
                    && (track.artist.isEmpty() || TextUtils.equals(track.artist, current.getMusicAuthor()));
            if (isPlayingThis) {
                int activeBg = ColorUtils.setAlphaComponent(colors.secondaryContainer, 130);
                container.setBackground(Theme.AdaptiveRipple.filledRect(activeBg, 14));
                title.setTextColor(colors.primary);
                title.setTypeface(AndroidUtilities.bold());
                playingOverlay.setVisibility(View.VISIBLE);
                playingWave.setPlaying(!MediaController.getInstance().isMessagePaused());
            } else {
                container.setBackground(Theme.AdaptiveRipple.filledRect(colors.surface, 14));
                title.setTextColor(colors.onSurface);
                title.setTypeface(AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM));
                playingOverlay.setVisibility(View.GONE);
                playingWave.setPlaying(false);
            }

            int artRadius = track.isArtist() ? 25 : 12;
            artWrap.setBackground(pillDrawable(colors.surfaceContainer, artRadius, 0, 0));
            clipRounded(artWrap, artRadius);

            title.setText(track.title);
            boolean showSourceBadge = browsingOnline == null
                    && !onlineLastQuery.isEmpty()
                    && onlinePrefs != null
                    && onlinePrefs.getSource() == OnlineMusicPreferences.SOURCE_ALL;
            if (track.isArtist()) {
                badge.setVisibility(View.VISIBLE);
                badge.setText(getString(R.string.MZMusicArtist));
                badge.setTextColor(colors.onSecondaryContainer);
                badge.setBackground(pillDrawable(colors.secondaryContainer, 6, 0, 0));
            } else if (track.isAlbum()) {
                badge.setVisibility(View.VISIBLE);
                badge.setText(getString(R.string.MZMusicSortAlbum));
                badge.setTextColor(colors.onPrimaryContainer);
                badge.setBackground(pillDrawable(colors.primaryContainer, 6, 0, 0));
            } else if (track.isYouTube()) {
                if (showSourceBadge) {
                    badge.setVisibility(View.VISIBLE);
                    badge.setText(getString(R.string.MZMusicSourceYouTube));
                    badge.setTextColor(colors.onSurfaceVariant);
                    badge.setBackground(pillDrawable(colors.surfaceContainer, 6, 0, 0));
                } else {
                    badge.setVisibility(View.GONE);
                }
            } else {
                if (showSourceBadge) {
                    badge.setVisibility(View.VISIBLE);
                    badge.setText(getString(R.string.MZMusicSourceTelegram));
                    int tgFg = colors.primary;
                    int tgBg = ColorUtils.setAlphaComponent(colors.primary, colors.dark ? 45 : 28);
                    badge.setTextColor(tgFg);
                    badge.setBackground(pillDrawable(tgBg, 6, 0, 0));
                } else {
                    badge.setVisibility(View.GONE);
                }
            }

            String sub;
            if (track.isArtist()) {
                sub = track.artist; // e.g. "9.66M monthly audience" or empty
            } else {
                String artist = track.artist.isEmpty() ? getString(R.string.MZMusicUnknownArtist) : track.artist;
                sub = track.album.isEmpty() ? artist : artist + " · " + track.album;
            }
            subtitle.setText(sub);
            duration.setText(track.isSong() && track.seconds > 0 ? MusicLibrary.formatTrackTime(track.seconds) : "");
            more.setVisibility(track.isSong() ? View.VISIBLE : View.GONE);

            if (track.isTelegram() && track.telegramMessage != null) {
                artImage.setTag(null);
                artImage.setVisibility(View.GONE);
                artPlaceholder.setVisibility(View.GONE);
                tgCover.setVisibility(View.VISIBLE);
                tgCover.setColors(colors.surfaceContainer, colors.primary);
                tgCover.setRadius(dp(artRadius));
                MessageObject tgMsg = track.telegramMessage;
                tgCover.setMessage(tgMsg, true);
                if (tgMsg.audioCover == null) {
                    AudioFileCover.loadSmallCover(tgMsg, bmp -> {
                        if (bmp != null && !bmp.isRecycled()) {
                            tgMsg.audioCover = bmp;
                            if (tgCover.getMessage() == tgMsg) {
                                tgCover.setMessage(tgMsg, true);
                            }
                        }
                    });
                }
            } else if (track.isYouTube() && !track.coverUrl.isEmpty()) {
                tgCover.setVisibility(View.GONE);
                tgCover.setMessage(null);
                RemoteArtwork.bind(artImage, track.coverUrl, () -> {
                    artImage.setVisibility(View.GONE);
                    artPlaceholder.setVisibility(View.VISIBLE);
                }, bmp -> {
                    artImage.setImageBitmap(bmp);
                    artImage.setVisibility(View.VISIBLE);
                    artPlaceholder.setVisibility(View.GONE);
                });
            } else {
                tgCover.setVisibility(View.GONE);
                tgCover.setMessage(null);
                artImage.setTag(null);
                artImage.setVisibility(View.GONE);
                artPlaceholder.setVisibility(View.VISIBLE);
            }

            more.setContentDescription(getString(R.string.AccDescrMoreOptions) + " " + track.title);
            more.setOnClickListener(v -> showOnlineTrackMenu(v, track));
            container.setOnClickListener(v -> {
                if (track.isSong()) playOnline(track);
                else openOnlineBrowse(track);
            });
            container.setOnLongClickListener(v -> {
                if (track.isSong()) {
                    showOnlineTrackMenu(more, track);
                    return true;
                }
                return false;
            });
        }
    }

    @Override
    public void setMiniPlayerInset(float inset, int padding) {
        bottomPadding = padding;
        insets();
    }

    @Override
    public void setMiniPlayerTopPadding(int padding) {
        topPadding = padding;
        insets();
    }

    private int computeBottomPadding() {
        int bottom = inTabs ? dp(MainTabsUiHelper.getTabsViewHeightDp()) + bottomPadding : bottomPadding;
        return bottom + dp(12);
    }

    private void insets() {
        if (list == null) return;
        int bottom = computeBottomPadding();
        int hPad = isAlbumGridActive() ? dp(10) : 0;
        list.setPadding(hPad, 0, hPad, bottom);
        controls.setPadding(0, topPadding, 0, 0);
        state.setPadding(dp(28), dp(24), dp(28), bottom);
    }

    @Override
    public boolean canParentTabsSlide(MotionEvent ev, boolean forward) {
        if (search != null && search.hasFocus()) return false;
        if (browsingOnline != null) return false;
        if (chipScroll != null && chipScroll.getVisibility() == View.VISIBLE) {
            int[] loc = new int[2];
            chipScroll.getLocationOnScreen(loc);
            float y = ev.getRawY();
            if (y >= loc[1] && y <= loc[1] + chipScroll.getHeight()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void onParentScrollToTop() {
        if (list != null) list.scrollToPosition(0);
    }
}
