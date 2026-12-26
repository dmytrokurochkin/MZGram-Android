package org.mzgram.player.local;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.ui.Components.LayoutHelper.MATCH_PARENT;
import static org.telegram.ui.Components.LayoutHelper.WRAP_CONTENT;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONException;
import org.mzgram.appearance.MainTabsUiHelper;
import org.mzgram.player.Md3Player;
import org.mzgram.player.local.MusicLibrary.Track;
import org.mzgram.player.local.MusicPlaylists.Playlist;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.MainTabsActivity;

import java.io.File;
import java.util.ArrayList;
import java.util.Locale;

public final class MusicLibraryActivity extends BaseFragment implements MainTabsActivity.TabFragmentDelegate,
        NotificationCenter.NotificationCenterDelegate {
    private static final int REQUEST_AUDIO = 7341;
    private static final int[] SORT = {R.string.MZMusicTitle, R.string.MZMusicArtist, R.string.MZMusicNewest};

    private final boolean inTabs;
    private MusicPlaylists playlists;
    private MusicLibrary music;
    private ArrayList<Track> tracks = new ArrayList<>();
    private boolean showLists, loading, denied, failed;
    private Playlist selected;
    private int loadId, filterId, playId, bottomPadding, topPadding;

    private LinearLayout controls, state;
    private TextView songsButton, listsButton, action, notice, retry;
    private EditText search;
    private RecyclerView list;
    private final Rows rows = new Rows();
    private final Runnable filter = this::filter;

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

    @Override
    public boolean onFragmentCreate() {
        getNotificationCenter().addObserver(this, NotificationCenter.messagePlayingDidStart);
        getNotificationCenter().addObserver(this, NotificationCenter.messagePlayingDidReset);
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        ++loadId;
        ++filterId;
        ++playId;
        AndroidUtilities.cancelRunOnUIThread(filter);
        getNotificationCenter().removeObserver(this, NotificationCenter.messagePlayingDidStart);
        getNotificationCenter().removeObserver(this, NotificationCenter.messagePlayingDidReset);
        if (list != null) list.setAdapter(null);
        super.onFragmentDestroy();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (list != null) rows.notifyDataSetChanged();
    }

    @Override
    public View createView(Context context) {
        actionBar.setAddToContainer(false);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1 && onBackPressed(true)) finishFragment();
            }
        });
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
        fragmentView = root;
        AndroidUtilities.removeFromParent(actionBar);
        root.addView(actionBar, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));

        controls = new LinearLayout(context);
        controls.setOrientation(LinearLayout.VERTICAL);
        root.addView(controls, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
        LinearLayout tabs = new LinearLayout(context);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        songsButton = button(context, R.string.MZMusicDevice, v -> display(false, null));
        listsButton = button(context, R.string.MZMusicLists, v -> display(true, null));
        tabs.addView(songsButton, LayoutHelper.createLinear(0, 48, 1f));
        tabs.addView(listsButton, LayoutHelper.createLinear(0, 48, 1f));
        controls.addView(tabs, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 12, 8, 12, 4));

        search = field(context, R.string.MZMusicSearch);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v, id, event) -> {
            AndroidUtilities.hideKeyboard(v);
            return true;
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                ++filterId;
                AndroidUtilities.cancelRunOnUIThread(filter);
                AndroidUtilities.runOnUIThread(filter, 160);
            }
        });
        controls.addView(search, LayoutHelper.createLinear(MATCH_PARENT, 48, 16, 8, 16, 0));
        action = button(context, R.string.MZMusicNewList, v -> {
            if (selected != null) editMenu(selected);
            else if (showLists) editName(null, null);
            else sortMenu();
        });
        action.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        controls.addView(action, LayoutHelper.createLinear(MATCH_PARENT, 48, 12, 0, 12, 0));

        state = new LinearLayout(context);
        state.setOrientation(LinearLayout.VERTICAL);
        state.setGravity(Gravity.CENTER);
        notice = label(context, 16, Theme.key_windowBackgroundWhiteGrayText);
        notice.setGravity(Gravity.CENTER);
        state.addView(notice, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 24, 0, 24, 12));
        retry = button(context, R.string.MZMusicAccess, v -> requestOrRetry());
        retry.setBackground(Theme.AdaptiveRipple.filledRect(getThemedColor(Theme.key_featuredStickers_addButton), 24));
        retry.setTextColor(getThemedColor(Theme.key_featuredStickers_buttonText));
        state.addView(retry, LayoutHelper.createLinear(WRAP_CONTENT, 48));
        root.addView(state, LayoutHelper.createLinear(MATCH_PARENT, 0, 1f));

        list = new RecyclerView(context);
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setClipToPadding(false);
        list.setAdapter(rows);
        root.addView(list, LayoutHelper.createLinear(MATCH_PARENT, 0, 1f));
        insets();
        bind();
        return root;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (fragmentView == null) return;
        try {
            String name = selected == null ? null : selected.name;
            playlists = new MusicPlaylists(fragmentView.getContext());
            selected = null;
            for (Playlist p : playlists.lists) if (p.name.equals(name)) selected = p;
        } catch (JSONException e) {
            playlists = null;
            failed = true;
            bind();
            return;
        }
        load();
    }

    private void load() {
        int request = ++loadId;
        ++filterId;
        failed = false;
        Context context = fragmentView.getContext().getApplicationContext();
        if (!DeviceMusic.allowed(context)) {
            music = null;
            tracks.clear();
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
                if (failed) bind();
                else filter();
            });
        });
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

    private void display(boolean lists, Playlist playlist) {
        showLists = lists;
        selected = playlist;
        AndroidUtilities.hideKeyboard(search);
        search.setText("");
        search.clearFocus();
        AndroidUtilities.cancelRunOnUIThread(filter);
        list.scrollToPosition(0);
        filter();
    }

    private void filter() {
        int request = ++filterId;
        if (playlists == null || music == null || loading || (showLists && selected == null)) {
            bind();
            return;
        }
        MusicLibrary source = music;
        ArrayList<String> paths = selected == null ? null : new ArrayList<>(selected.paths);
        String query = search.getText().toString();
        int order = playlists.order;
        Utilities.globalQueue.postRunnable(() -> {
            ArrayList<Track> result = source.select(paths, query, order, Locale.getDefault());
            AndroidUtilities.runOnUIThread(() -> {
                if (request != filterId) return;
                tracks = result;
                bind();
            });
        });
    }

    private void bind() {
        if (list == null) return;
        actionBar.setTitle(selected == null ? getString(R.string.MZPlayerMusic) : selected.name);
        actionBar.setBackButtonImage(inTabs && selected == null ? 0 : R.drawable.ic_ab_back);
        boolean granted = DeviceMusic.allowed(list.getContext());
        boolean ready = granted && music != null && playlists != null && !failed;
        boolean folders = showLists && selected == null;
        controls.setVisibility(ready ? View.VISIBLE : View.GONE);
        search.setVisibility(folders ? View.GONE : View.VISIBLE);
        highlight(songsButton, !showLists);
        highlight(listsButton, showLists);
        if (ready) {
            action.setText(selected != null ? getString(R.string.MZMusicEdit)
                    : folders ? getString(R.string.MZMusicNewList)
                    : String.format(getString(R.string.MZMusicSort), getString(SORT[playlists.order])));
        }
        rows.notifyDataSetChanged();
        boolean empty = !ready || rows.getItemCount() == 0;
        list.setVisibility(empty ? View.GONE : View.VISIBLE);
        state.setVisibility(empty ? View.VISIBLE : View.GONE);
        if (!empty) return;
        notice.setText(getString(!granted ? R.string.MZMusicPermission : failed ? R.string.MZMusicFailure
                : loading || music == null ? R.string.MZMusicLoading : folders ? R.string.MZMusicNoLists
                : search.length() != 0 ? R.string.MZMusicNotFound : selected == null ? R.string.MZMusicEmpty : R.string.MZMusicEmptyList));
        retry.setVisibility(!granted || failed || (!loading && !showLists && search.length() == 0) ? View.VISIBLE : View.GONE);
        retry.setText(getString(granted ? R.string.MZMusicRefresh : goToSettings() ? R.string.MZMusicSettings : R.string.MZMusicAccess));
    }

    private void sortMenu() {
        CharSequence[] labels = new CharSequence[SORT.length];
        for (int i = 0; i < SORT.length; ++i) labels[i] = getString(SORT[i]);
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider()).setTitle(action.getText())
                .setItems(labels, (dialog, index) -> {
                    playlists.sortBy(index);
                    list.scrollToPosition(0);
                    filter();
                }).create());
    }

    private void editName(Playlist existing, Track song) {
        Context context = getParentActivity();
        EditText name = field(context, R.string.MZMusicName);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(64)});
        if (existing != null) {
            name.setText(existing.name);
            name.selectAll();
        }
        LinearLayout box = new LinearLayout(context);
        box.addView(name, LayoutHelper.createLinear(MATCH_PARENT, 52, 20, 0, 20, 0));
        AlertDialog dialog = new AlertDialog.Builder(context, getResourceProvider())
                .setTitle(getString(existing == null ? R.string.MZMusicNewList : R.string.IconPackRename))
                .setView(box).setNegativeButton(getString(R.string.MZMusicCancel), null)
                .setPositiveButton(getString(R.string.MZChatsMenuSave), null).create();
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
            if (song != null) toast(R.string.MZMusicAdded);
            filter();
        });
        name.requestFocus();
        AndroidUtilities.showKeyboard(name);
    }

    private void editMenu(Playlist p) {
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider()).setTitle(p.name)
                .setItems(new CharSequence[]{getString(R.string.IconPackRename), getString(R.string.MZMusicDelete)}, (dialog, index) -> {
                    if (index == 0) {
                        editName(p, null);
                        return;
                    }
                    showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                            .setTitle(String.format(getString(R.string.MZMusicDeleteAsk), p.name))
                            .setMessage(getString(R.string.MZMusicKeepFiles))
                            .setNegativeButton(getString(R.string.MZMusicCancel), null)
                            .setPositiveButton(getString(R.string.MZMusicDelete), (d, which) -> {
                                playlists.lists.remove(p);
                                playlists.save();
                                display(true, null);
                            }).create());
                }).create());
    }

    private void songMenu(Track song) {
        if (selected != null) {
            Playlist p = selected;
            showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                    .setTitle(song.title).setMessage(getString(R.string.MZMusicKeepFiles))
                    .setNegativeButton(getString(R.string.MZMusicCancel), null)
                    .setPositiveButton(getString(R.string.MZMusicRemove), (d, which) -> {
                        p.paths.remove(song.path);
                        playlists.save();
                        filter();
                    }).create());
            return;
        }
        CharSequence[] items = new CharSequence[playlists.lists.size() + 1];
        items[0] = getString(R.string.MZMusicNewList);
        for (int i = 1; i < items.length; ++i) items[i] = playlists.lists.get(i - 1).name;
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider()).setTitle(getString(R.string.MZMusicAdd))
                .setItems(items, (dialog, index) -> {
                    if (index == 0) {
                        editName(null, song);
                    } else if (playlists.lists.get(index - 1).paths.add(song.path)) {
                        playlists.save();
                        toast(R.string.MZMusicAdded);
                    } else {
                        toast(R.string.MZMusicAlready);
                    }
                }).create());
    }

    private void play(Track song) {
        if (!DeviceMusic.allowed(list.getContext())) {
            load();
            return;
        }
        AndroidUtilities.hideKeyboard(search);
        int request = ++playId;
        int account = currentAccount;
        ArrayList<Track> queue = new ArrayList<>(tracks);
        Utilities.globalQueue.postRunnable(() -> {
            queue.removeIf(t -> !new File(t.path).canRead());
            int index = queue.indexOf(song);
            ArrayList<MessageObject> messages = index < 0 ? null : DeviceMusic.queue(account, queue);
            AndroidUtilities.runOnUIThread(() -> {
                if (request != playId || getParentActivity() == null || !list.isShown()) return;
                if (messages == null || !DeviceMusic.allowed(list.getContext())) {
                    toast(R.string.MZMusicMissing);
                    load();
                    return;
                }
                MediaController controller = MediaController.getInstance();
                if (controller.setPlaylist(messages, messages.get(index), 0, false, null)) {
                    Md3Player.open(this, null);
                } else {
                    toast(R.string.MZMusicMissing);
                }
            });
        });
    }

    private void toast(int text) {
        Toast.makeText(list.getContext(), getString(text), Toast.LENGTH_SHORT).show();
    }

    private final class Rows extends RecyclerView.Adapter<Row> {
        @Override public int getItemCount() {
            return showLists && selected == null ? playlists == null ? 0 : playlists.lists.size() : tracks.size();
        }

        @Override public Row onCreateViewHolder(ViewGroup parent, int type) {
            return new Row(new LinearLayout(parent.getContext()));
        }

        @Override public void onBindViewHolder(Row row, int position) {
            boolean folder = showLists && selected == null;
            Playlist p = folder ? playlists.lists.get(position) : null;
            Track song = folder ? null : tracks.get(position);
            MessageObject current = MediaController.getInstance().getPlayingMessageObject();
            boolean active = !folder && DeviceMusic.isLocal(current) && song.path.equals(current.messageOwner.attachPath);
            row.icon.setImageResource(folder ? R.drawable.msg_list : R.drawable.search_music_filled);
            row.title.setText(folder ? p.name : song.title);
            row.title.setTextColor(getThemedColor(active ? Theme.key_windowBackgroundWhiteBlueText : Theme.key_windowBackgroundWhiteBlackText));
            if (folder) row.subtitle.setText(String.format(getString(R.string.MZMusicCount), music.count(p.paths)));
            else {
                String time = String.format(Locale.ROOT, "%d:%02d", song.seconds / 60, song.seconds % 60);
                String artist = song.artist.isEmpty() ? song.album : song.artist;
                row.subtitle.setText(artist.isEmpty() ? time : artist + "  " + time);
            }
            row.more.setImageResource(folder ? R.drawable.ic_ab_other : selected == null ? R.drawable.msg_add : R.drawable.msg_delete);
            row.more.setContentDescription(getString(folder ? R.string.MZMusicEdit : selected == null ? R.string.MZMusicAdd : R.string.MZMusicRemove)
                    + " " + row.title.getText());
            row.more.setOnClickListener(v -> { if (folder) editMenu(p); else songMenu(song); });
            row.itemView.setOnClickListener(v -> { if (folder) display(true, p); else play(song); });
        }
    }

    private final class Row extends RecyclerView.ViewHolder {
        final TextView title, subtitle;
        final ImageView icon, more;
        Row(LinearLayout root) {
            super(root);
            Context context = root.getContext();
            root.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, dp(68)));
            root.setGravity(Gravity.CENTER_VERTICAL);
            root.setBackground(Theme.getSelectorDrawable(false));
            root.setPadding(dp(12), 0, dp(12), 0);
            icon = new ImageView(context);
            icon.setColorFilter(getThemedColor(Theme.key_windowBackgroundWhiteBlueText));
            icon.setBackground(Theme.createRoundRectDrawable(dp(12), getThemedColor(Theme.key_windowBackgroundGray)));
            icon.setScaleType(ImageView.ScaleType.CENTER);
            root.addView(icon, LayoutHelper.createLinear(44, 44));
            LinearLayout labels = new LinearLayout(context);
            labels.setOrientation(LinearLayout.VERTICAL);
            title = label(context, 16, Theme.key_windowBackgroundWhiteBlackText);
            subtitle = label(context, 14, Theme.key_windowBackgroundWhiteGrayText);
            for (TextView line : new TextView[]{title, subtitle}) {
                line.setSingleLine();
                line.setEllipsize(TextUtils.TruncateAt.END);
                labels.addView(line, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
            }
            root.addView(labels, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f, 12, 0, 4, 0));
            more = new ImageView(context);
            more.setColorFilter(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
            more.setScaleType(ImageView.ScaleType.CENTER);
            more.setBackground(Theme.getSelectorDrawable(false));
            root.addView(more, LayoutHelper.createLinear(48, 48));
        }
    }

    private TextView label(Context context, int size, int color) {
        TextView v = new TextView(context);
        v.setTextSize(size);
        v.setTextColor(getThemedColor(color));
        return v;
    }

    private TextView button(Context context, int id, View.OnClickListener onClick) {
        TextView v = label(context, 15, Theme.key_windowBackgroundWhiteBlueText);
        v.setText(getString(id));
        v.setTypeface(AndroidUtilities.bold());
        v.setPadding(dp(12), 0, dp(12), 0);
        v.setGravity(Gravity.CENTER);
        v.setOnClickListener(onClick);
        v.setBackground(Theme.getSelectorDrawable(false));
        return v;
    }

    private void highlight(TextView button, boolean selected) {
        button.setSelected(selected);
        button.setBackground(Theme.AdaptiveRipple.filledRect(getThemedColor(selected
                ? Theme.key_windowBackgroundGray : Theme.key_windowBackgroundWhite), 24));
        button.setTextColor(getThemedColor(selected ? Theme.key_windowBackgroundWhiteBlueText : Theme.key_windowBackgroundWhiteBlackText));
    }

    private EditText field(Context context, int hint) {
        EditText field = new EditText(context);
        field.setSingleLine();
        field.setHint(getString(hint));
        field.setTextSize(16);
        field.setPadding(dp(16), 0, dp(16), 0);
        field.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        field.setHintTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        field.setBackground(Theme.createRoundRectDrawable(dp(24), getThemedColor(Theme.key_windowBackgroundGray)));
        return field;
    }

    @Override public boolean onBackPressed(boolean invoked) {
        if (!super.onBackPressed(invoked)) return false;
        if (search != null && search.length() != 0) {
            if (invoked) search.setText("");
            return false;
        }
        if (selected != null) {
            if (invoked) display(true, null);
            return false;
        }
        return true;
    }

    @Override public void setMiniPlayerInset(float inset, int padding) {
        bottomPadding = padding;
        insets();
    }

    @Override public void setMiniPlayerTopPadding(int padding) {
        topPadding = padding;
        insets();
    }

    private void insets() {
        if (list == null) return;
        int bottom = inTabs ? dp(MainTabsUiHelper.getTabsViewHeightDp()) + bottomPadding : 0;
        list.setPadding(0, 0, 0, bottom + dp(12));
        controls.setPadding(0, topPadding, 0, 0);
        state.setPadding(0, 0, 0, bottom);
    }

    @Override public boolean canParentTabsSlide(MotionEvent ev, boolean forward) {
        return search == null || !search.hasFocus();
    }

    @Override public void onParentScrollToTop() {
        if (list != null) list.scrollToPosition(0);
    }
}
