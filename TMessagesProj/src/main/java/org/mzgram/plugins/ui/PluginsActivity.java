package org.mzgram.plugins.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ClickableSpan;
import android.view.View;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.PopupSwipeBackLayout;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.mzgram.plugins.Plugin;
import org.mzgram.plugins.PluginInstallHelper;
import org.mzgram.plugins.PluginSortMode;
import org.mzgram.plugins.PluginsController;
import org.mzgram.plugins.PythonPluginsEngine;
import org.mzgram.plugins.PluginsWatchdog;
import org.mzgram.plugins.ui.components.PluginCell;
import org.mzgram.plugins.ui.components.PluginCellDelegate;
import org.mzgram.plugins.ui.components.PluginPermissionsDelegate;
import org.mzgram.plugins.ui.components.PluginSettingsLinkDelegate;

public class PluginsActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {

    private static final int MENU_SEARCH = 0;
    private static final int MENU_INFO = 1;
    private static final int MENU_OTHER = 10;
    private static final int MENU_EXPORT_LOGS = 3;
    private static final int MENU_CLEAR_LOGS = 4;
    private static final int MENU_EXPORT_PLUGINS = 5;
    private static final int MENU_IMPORT_PLUGINS = 6;
    private static final int MENU_GUIDE = 7;
    private static final int MENU_INSTALL_FROM_FILE = 8;

    private static final int ID_ENGINE_TOGGLE = -1;
    private static final int ID_INSTALL_FILE_ROW = -3;

    private static final int REQUEST_CODE_PICK_PLUGIN = 9781;
    private static final int REQUEST_CODE_IMPORT_PLUGINS = 9782;

    private UniversalRecyclerView listView;
    private final List<Plugin> plugins = new ArrayList<>();
    private PluginsEmptyCell emptyCell;
    private String searchQuery;
    private final Map<PluginSortMode, ActionBarMenuSubItem> sortItems = new EnumMap<>(PluginSortMode.class);
    private ActionBarMenuSubItem reverseOrderItem;
    private ActionBarMenuItem otherMenu;
    private final Set<String> deletingPlugins = new HashSet<>();

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(getString(R.string.MZGramPlugins));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == MENU_INFO) {
                    presentFragment(new PluginsInfoActivity());
                } else if (id == MENU_GUIDE) {
                    org.mzgram.guide.GuideController.startSection(org.mzgram.guide.SectionGuides.PLUGINS, PluginsActivity.this);
                } else if (id == MENU_EXPORT_LOGS) {
                    exportPluginLogs();
                } else if (id == MENU_EXPORT_PLUGINS) {
                    exportPlugins();
                } else if (id == MENU_IMPORT_PLUGINS) {
                    openImportPicker();
                } else if (id == MENU_INSTALL_FROM_FILE) {
                    openPluginPicker(PluginsActivity.this);
                } else if (id == MENU_CLEAR_LOGS) {
                    org.mzgram.plugins.PluginLog.clear();
                    BulletinFactory.of(PluginsActivity.this)
                            .createSimpleBulletin(R.raw.done, getString(R.string.PluginsLogsCleared))
                            .show();
                }
            }
        });

        org.telegram.ui.ActionBar.ActionBarMenuItem search =
                actionBar.createMenu().addItem(MENU_SEARCH, R.drawable.ic_ab_search_solar)
                        .setIsSearchField(true)
                        .setActionBarMenuItemSearchListener(
                                new org.telegram.ui.ActionBar.ActionBarMenuItem.ActionBarMenuItemSearchListener() {
                                    @Override
                                    public void onSearchCollapse() {
                                        searchQuery = null;
                                        updateRows();
                                    }

                                    @Override
                                    public void onTextChanged(android.widget.EditText editText) {
                                        searchQuery = editText.getText().toString();
                                        updateRows();
                                    }
                                });
        search.setSearchFieldHint(getString(R.string.Search));
        actionBar.createMenu().addItem(MENU_INFO, R.drawable.msg_info);
        // MZGram: the guide to this screen in sight, like on the other MZGram screens
        actionBar.createMenu().addItem(MENU_GUIDE, R.drawable.msg_help)
                .setContentDescription(getString(R.string.MZGuideScreenGuide));
        otherMenu = actionBar.createMenu().addItem(MENU_OTHER, R.drawable.ic_ab_other);
        otherMenu.addSubItem(MENU_INSTALL_FROM_FILE, R.drawable.msg_add, getString(R.string.PluginsInstallFromFile));
        addSortSubmenu(otherMenu);
        otherMenu.addSubItem(MENU_EXPORT_PLUGINS, R.drawable.msg_shareout, getString(R.string.PluginsExportAll));
        otherMenu.addSubItem(MENU_IMPORT_PLUGINS, R.drawable.msg_download, getString(R.string.PluginsImportAll));
        otherMenu.addSubItem(MENU_EXPORT_LOGS, R.drawable.msg_share, getString(R.string.PluginsExportLogs));
        otherMenu.addSubItem(MENU_CLEAR_LOGS, R.drawable.msg_delete, getString(R.string.PluginsClearLogs));
        updateDevMenuItems();

        FrameLayout contentView = new FrameLayout(context);
        contentView.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));

        refreshPlugins(false);
        emptyCell = new PluginsEmptyCell(context, getCurrentAccount());
        listView = new UniversalRecyclerView(this, this::fillItems, this::onItemClick,
                this::onItemLongClick) {
            @Override
            protected boolean canHighlightChildAt(View child, float x, float y) {
                return !(child instanceof PluginCell)
                        && super.canHighlightChildAt(child, x, y);
            }
        };
        listView.setSections();
        listView.adapter.setApplyBackground(false);
        contentView.addView(listView,
                LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        actionBar.setAdaptiveBackground(listView);

        fragmentView = contentView;
        return fragmentView;
    }


    private void refreshPlugins(boolean rescan) {
        PluginsController controller = PluginsController.getInstance();
        if (rescan && controller.isEngineEnabled()) {
            controller.rescanPlugins(() -> {
                if (!isFinished && fragmentView != null) {
                    refreshPlugins(false);
                    updateRows();
                }
            });
        }
        plugins.clear();
        plugins.addAll(controller.getPluginsSnapshot());
        final Set<String> pinnedIds = new HashSet<>();
        for (Plugin plugin : plugins) {
            if (controller.isPluginPinned(plugin.id)) {
                pinnedIds.add(plugin.id);
            }
        }
        final Comparator<Plugin> order = controller.getSortMode().comparator(plugins, controller.isSortReversed());
        plugins.sort((a, b) -> {
            boolean pinnedA = pinnedIds.contains(a.id);
            boolean pinnedB = pinnedIds.contains(b.id);
            if (pinnedA != pinnedB) {
                return pinnedA ? -1 : 1;
            }
            return order.compare(a, b);
        });
    }

    @Override
    public void onTransitionAnimationEnd(boolean isOpen, boolean backward) {
        super.onTransitionAnimationEnd(isOpen, backward);
        if (isOpen && !backward) {
            org.mzgram.guide.GuideController.maybeOfferSection(this, org.mzgram.guide.SectionGuides.PLUGINS);
        }
    }

    /** Whether the guide to this screen has a part of this kind to point at. */
    public boolean mzGuideHas(String what) {
        PluginsController controller = PluginsController.getInstance();
        if ("install".equals(what)) {
            return controller.isEngineEnabled() && TextUtils.isEmpty(searchQuery);
        } else if ("plugin".equals(what)) {
            return controller.isEngineEnabled() && !visiblePlugins().isEmpty();
        }
        return true;
    }

    /**
     * The view the guide to this screen points at, once it is fully on screen. A plugin card
     * that is cut off at the bottom is scrolled up first.
     */
    public View mzGuideView(String what) {
        if (actionBar == null || listView == null) {
            return null;
        }
        if ("search".equals(what)) {
            return actionBar.createMenu().getItem(MENU_SEARCH);
        } else if ("info".equals(what)) {
            return actionBar.createMenu().getItem(MENU_INFO);
        } else if ("more".equals(what)) {
            return actionBar.createMenu().getItem(MENU_OTHER);
        } else if ("guide".equals(what)) {
            return actionBar.createMenu().getItem(MENU_GUIDE);
        }
        int bottom = listView.getHeight() - listView.getPaddingBottom();
        for (int i = 0; i < listView.getChildCount(); i++) {
            View child = listView.getChildAt(i);
            int position = listView.getChildAdapterPosition(child);
            if (position < 0) {
                continue;
            }
            UItem item = listView.adapter.getItem(position);
            boolean match;
            if ("plugin".equals(what)) {
                match = child instanceof PluginCell;
            } else if ("engine".equals(what)) {
                match = item != null && item.id == ID_ENGINE_TOGGLE;
            } else if ("install".equals(what)) {
                match = item != null && item.id == ID_INSTALL_FILE_ROW;
            } else {
                match = false;
            }
            if (!match) {
                continue;
            }
            if (child.getTop() >= 0 && child.getBottom() <= bottom) {
                return child;
            }
            if (listView.getScrollState() == androidx.recyclerview.widget.RecyclerView.SCROLL_STATE_IDLE) {
                int dy = child.getTop() < 0 ? child.getTop() - dp(8) : Math.min(child.getTop() - dp(8), child.getBottom() - bottom + dp(16));
                listView.smoothScrollBy(0, dy);
            }
            return null;
        }
        return null;
    }

    private void addSortSubmenu(ActionBarMenuItem menu) {
        final PopupSwipeBackLayout swipeBack = menu.getPopupLayout().getSwipeBack();
        final ActionBarPopupWindow.ActionBarPopupWindowLayout sortLayout =
                new ActionBarPopupWindow.ActionBarPopupWindowLayout(menu.getContext(), 0, getResourceProvider());
        sortLayout.setFitItems(true);
        ActionBarMenuItem.addItem(sortLayout, R.drawable.msg_arrow_back, getString(R.string.Back), false, getResourceProvider())
                .setOnClickListener(view -> swipeBack.closeForeground());
        ActionBarMenuItem.addColoredGap(sortLayout, getResourceProvider());
        for (PluginSortMode mode : PluginSortMode.values()) {
            if (mode == PluginSortMode.AUTHOR) {
                continue; // MZGram: plugins show no authors, so there is nothing to sort by
            }
            sortItems.put(mode, addSortAction(menu, sortLayout, mode.titleRes, () -> selectSortMode(mode)));
        }
        ActionBarMenuItem.addColoredGap(sortLayout, getResourceProvider());
        reverseOrderItem = addSortAction(menu, sortLayout, R.string.ReverseOrder, this::toggleSortReversed);
        updateSortChecks();
        menu.addSwipeBackItem(R.drawable.msg_contacts_name, null, getString(R.string.PluginsSort), sortLayout);
    }

    private ActionBarMenuSubItem addSortAction(ActionBarMenuItem menu, ActionBarPopupWindow.ActionBarPopupWindowLayout layout, int titleRes, Runnable action) {
        final ActionBarMenuSubItem item = ActionBarMenuItem.addItem(layout, 0, getString(titleRes), true, getResourceProvider());
        item.setOnClickListener(view -> {
            action.run();
            menu.closeSubMenu();
        });
        return item;
    }

    private void updateSortChecks() {
        final PluginsController controller = PluginsController.getInstance();
        final PluginSortMode current = controller.getSortMode();
        for (Map.Entry<PluginSortMode, ActionBarMenuSubItem> entry : sortItems.entrySet()) {
            entry.getValue().setChecked(entry.getKey() == current);
        }
        reverseOrderItem.setChecked(controller.isSortReversed());
    }

    private void selectSortMode(PluginSortMode mode) {
        PluginsController.getInstance().setSortMode(mode);
        applySort();
    }

    private void toggleSortReversed() {
        final PluginsController controller = PluginsController.getInstance();
        controller.setSortReversed(!controller.isSortReversed());
        applySort();
    }

    private void applySort() {
        updateSortChecks();
        refreshPlugins(false);
        updateRows();
    }

    private List<Plugin> visiblePlugins() {
        if (TextUtils.isEmpty(searchQuery)) {
            return plugins;
        }
        String query = searchQuery.toLowerCase(Locale.ROOT);
        List<Plugin> filtered = new ArrayList<>();
        for (Plugin plugin : plugins) {
            if (plugin.getDisplayName().toLowerCase(Locale.ROOT).contains(query)
                    || (plugin.id != null && plugin.id.toLowerCase(Locale.ROOT).contains(query))) {
                filtered.add(plugin);
            }
        }
        return filtered;
    }

    private void exportPlugins() {
        final android.app.Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
            final File file = org.mzgram.plugins.PluginsBackup.export();
            AndroidUtilities.runOnUIThread(() -> {
                if (file == null) {
                    BulletinFactory.of(this).createErrorBulletin(getString(R.string.PluginsNotFound)).show();
                    return;
                }
                org.mzgram.core.utils.ShareUtil.shareFile(activity, file);
            });
        });
    }

    private void openImportPicker() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, REQUEST_CODE_IMPORT_PLUGINS);
        } catch (Exception e) {
            FileLog.e("PluginsActivity: no document picker", e);
        }
    }

    private void importPluginsFromUri(Uri uri) {
        Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        File archive = new File(activity.getCacheDir(), "plugins_backup.zip");
        try (InputStream in = activity.getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(archive)) {
            byte[] buffer = new byte[8192];
            int read;
            while (in != null && (read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
        } catch (Exception e) {
            FileLog.e("PluginsActivity: cannot read backup", e);
            BulletinFactory.of(this).createErrorBulletin(getString(R.string.PluginsImportInvalid)).show();
            return;
        }
        List<org.mzgram.plugins.PluginsBackup.Entry> entries = org.mzgram.plugins.PluginsBackup.read(archive);
        if (entries == null || entries.isEmpty()) {
            BulletinFactory.of(this).createErrorBulletin(getString(R.string.PluginsImportInvalid)).show();
            return;
        }
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < entries.size() && i < 12; i++) {
            names.append("\n• ").append(entries.get(i).name);
        }
        if (entries.size() > 12) {
            names.append("\n…");
        }
        showDialog(new AlertDialog.Builder(activity)
                .setTitle(getString(R.string.PluginsImportAll))
                .setMessage(LocaleController.formatString(R.string.PluginsImportConfirm, entries.size()) + "\n" + names)
                .setPositiveButton(getString(R.string.Import), (d, w) -> org.mzgram.plugins.PluginsBackup.importAll(archive, entries, (imported, total) -> {
                    archive.delete();
                    refreshPlugins(false);
                    updateRows();
                    BulletinFactory.of(this).createSimpleBulletin(imported > 0 ? R.raw.contact_check : R.raw.error,
                            LocaleController.formatString(R.string.PluginsImportDone, imported, total)).show();
                }))
                .setNegativeButton(getString(R.string.Cancel), null)
                .create());
    }

    private void exportPluginLogs() {
        final android.app.Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
            final File file = org.mzgram.plugins.PluginLog.export();
            AndroidUtilities.runOnUIThread(() -> {
                if (file == null) {
                    BulletinFactory.of(this).createErrorBulletin(getString(R.string.ErrorOccurred)).show();
                    return;
                }
                org.mzgram.core.utils.ShareUtil.shareFile(activity, file);
            });
        });
    }

    private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        PluginsController controller = PluginsController.getInstance();
        boolean engineEnabled = controller.isEngineEnabled();

        items.add(PluginUiItem.engineToggle(ID_ENGINE_TOGGLE,
                getString(R.string.EnablePluginsEngine), engineEnabled));
        if (!engineEnabled) {
            return;
        }
        final boolean searching = !TextUtils.isEmpty(searchQuery);
        if (searching) {
            items.add(UItem.asSpace(dp(8)));
        } else {
            // Plugins come only from the user's own files: there is no catalog to pick from.
            items.add(UItem.asShadow(null));
            items.add(UItem.asHeader(getString(R.string.MZPluginsGet)));
            items.add(UItem.asButton(ID_INSTALL_FILE_ROW, getString(R.string.PluginsInstallFromFile))
                    .accent()
                    .setIcon(R.drawable.msg_filehq));
            items.add(UItem.asShadow(getString(R.string.MZPluginsOwnInfo)));
        }

        List<Plugin> visible = visiblePlugins();
        if (visible.isEmpty()) {
            emptyCell.setState(engineEnabled,
                    searching ? null : getString(R.string.MZPluginsEmptyTitle),
                    getString(searching ? R.string.PluginsNotFound : R.string.MZPluginsEmptyBody),
                    listView != null);
            items.add(UItem.asCustomShadow(emptyCell, searching ? 120 : 260));
            return;
        }
        for (Plugin plugin : visible) {
            items.add(PluginCell.Factory.asPlugin(plugin, new PluginRowDelegate(plugin)));
        }
    }

    private CharSequence withUsernameLink(String text) {
        SpannableStringBuilder builder = new SpannableStringBuilder(text);
        Matcher matcher = Pattern.compile("@([A-Za-z][A-Za-z0-9_]{3,31})").matcher(text);
        while (matcher.find()) {
            final String username = matcher.group(1);
            builder.setSpan(new ClickableSpan() {
                @Override
                public void onClick(View widget) {
                    Browser.openUrl(getParentActivity(), "https://t.me/" + username);
                }

                @Override
                public void updateDrawState(android.text.TextPaint ds) {
                    super.updateDrawState(ds);
                    ds.setUnderlineText(false);
                }
            }, matcher.start(), matcher.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return builder;
    }



    private final class PluginRowDelegate implements PluginCellDelegate, PluginPermissionsDelegate, PluginSettingsLinkDelegate {

        private final Plugin plugin;

        PluginRowDelegate(Plugin plugin) {
            this.plugin = plugin;
        }

        @Override
        public void togglePlugin(View view) {
            PluginsActivity.this.togglePlugin(plugin);
        }

        @Override
        public void sharePlugin() {
            PluginsActivity.this.sharePlugin(plugin);
        }

        @Override
        public void pinPlugin(View view) {
            PluginsController controller = PluginsController.getInstance();
            boolean pinned = !controller.isPluginPinned(plugin.id);
            controller.setPluginPinned(plugin.id, pinned);
            refreshPlugins(false);
            updateRows();
            if (getContext() != null) {
                org.telegram.ui.Components.BulletinFactory.of(PluginsActivity.this)
                        .createSimpleBulletin(pinned ? R.raw.ic_pin : R.raw.ic_unpin,
                                getString(pinned ? R.string.PluginsPinned : R.string.PluginsUnpinned))
                        .show();
            }
        }

        @Override
        public void openPluginSettings() {
            PythonPluginsEngine.getInstance().openPluginSettings(plugin, PluginsActivity.this);
        }

        @Override
        public void copyPluginSettingsLink() {
            AndroidUtilities.addToClipboard(PluginsController.settingsLink(plugin.id, null));
            if (AndroidUtilities.shouldShowClipboardToast()) {
                org.telegram.ui.Components.BulletinFactory.of(PluginsActivity.this).createCopyLinkBulletin().show();
            }
        }

        @Override
        public void openPluginPermissions() {
            presentFragment(new PluginPermissionsActivity(plugin.id));
        }

        @Override
        public void deletePlugin() {
            showDeleteDialog(plugin);
        }

        @Override
        public void openInExternalApp() {
        }

        @Override
        public boolean canOpenInExternalApp() {
            return false;
        }
    }

    private void sharePlugin(Plugin plugin) {
        Activity activity = getParentActivity();
        if (activity == null || plugin == null || plugin.path == null) {
            return;
        }
        try {
            File source = new File(plugin.path);
            if (!source.exists()) {
                return;
            }
            File dir = new File(activity.getCacheDir(), "share");
            dir.mkdirs();
            String ext = source.getName().contains(".")
                    ? source.getName().substring(source.getName().lastIndexOf('.'))
                    : ".plugin";
            if (ext.equalsIgnoreCase(".py")) {
                ext = ".plugin";
            }
            File copy = new File(dir, plugin.id + ext);
            try (InputStream in = new java.io.FileInputStream(source);
                 FileOutputStream out = new FileOutputStream(copy)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    out.write(buffer, 0, read);
                }
            }
            Uri uri = androidx.core.content.FileProvider.getUriForFile(activity,
                    org.telegram.messenger.ApplicationLoader.getApplicationId() + ".provider", copy);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(Intent.createChooser(intent,
                    getString(R.string.PluginsShare)));
        } catch (Exception e) {
            FileLog.e("PluginsActivity: cannot share plugin", e);
        }
    }

    private void togglePlugin(Plugin plugin) {
        PluginsController controller = PluginsController.getInstance();
        if (!controller.isEngineEnabled() || deletingPlugins.contains(plugin.id)) {
            return;
        }
        controller.setPluginEnabled(plugin.id, !plugin.enabled, failedId -> {
            Plugin updated = controller.getPlugin(plugin.id);
            boolean enabled = updated != null && updated.enabled;
            updateRows();
            if (enabled && updated.loadError != null && getParentActivity() != null) {
                showPluginInfo(updated);
            }
        });
    }

    private void updateRows() {
        if (listView != null) {
            listView.adapter.update(true);
        }
    }


    private void onItemClick(UItem item, View view, int position, float x, float y) {
        PluginsController controller = PluginsController.getInstance();
        if (item.id == ID_ENGINE_TOGGLE) {
            boolean enabling = !controller.isEngineEnabled();
            controller.setEngineEnabled(enabling);
            updateRows();
            if (enabling) {
                PythonPluginsEngine.getInstance().ensureStarted(
                        org.telegram.messenger.ApplicationLoader.applicationContext,
                        ok -> AndroidUtilities.runOnUIThread(() -> {
                            if (getParentActivity() != null) {
                                refreshPlugins(true);
                                updateRows();
                            }
                        }));
            }
            return;
        }
        if (item.id == ID_INSTALL_FILE_ROW) {
            openPluginPicker(this);
            return;
        }
    }

    private boolean onItemLongClick(UItem item, View view, int position, float x, float y) {
        Plugin plugin = pluginOf(item);
        if (plugin == null) {
            return false;
        }
        showPluginMenu(plugin);
        return true;
    }

    private Plugin pluginOf(UItem item) {
        if (!(item.object instanceof Plugin)) {
            return null;
        }
        return PluginsController.getInstance().getPlugin(((Plugin) item.object).id);
    }


    private void showPluginInfo(Plugin plugin) {
        Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        SpannableStringBuilder message = new SpannableStringBuilder();
        final String description = plugin.getDisplayDescription();
        if (!TextUtils.isEmpty(description)) {
            message.append(org.mzgram.sdk.utils.text.LocaleUtils
                    .fullyFormatText(description)).append("\n\n");
        }
        message.append(plugin.getSubtitle());
        if (plugin.requirements != null && !plugin.requirements.isEmpty()) {
            message.append('\n').append(getString(R.string.PluginsInfoRequirements))
                    .append(": ").append(TextUtils.join(", ", plugin.requirements));
        }
        if (plugin.loadError != null) {
            message.append('\n').append(plugin.loadError);
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setTitle(plugin.getDisplayName())
                .setMessage(message)
                .setPositiveButton(getString(R.string.OK), null);
        final String report = plugin.loadDebug != null ? plugin.loadDebug : plugin.loadError;
        if (report != null && !report.isEmpty()) {
            builder.setNeutralButton(getString(R.string.PluginsInstallCopyReport),
                    (dialog, which) -> {
                        AndroidUtilities.addToClipboard(report);
                        BulletinFactory.of(this).createCopyBulletin(
                                getString(R.string.TextCopied)).show();
                    });
        }
        showDialog(builder.create());
    }

    private void showPluginMenu(Plugin plugin) {
        Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        PluginsController controller = PluginsController.getInstance();
        ArrayList<CharSequence> labels = new ArrayList<>();
        ArrayList<Integer> actions = new ArrayList<>();
        if (plugin.hasSettings && plugin.loaded) {
            labels.add(getString(R.string.PluginsMenuOpenSettings));
            actions.add(0);
        }
        if (controller.isDeveloperMode()) {
            labels.add(getString(R.string.PluginsMenuReload));
            actions.add(1);
            labels.add(getString(R.string.PluginsMenuCopyId));
            actions.add(2);
        }
        labels.add(getString(R.string.PluginPermissions));
        actions.add(4);
        labels.add(getString(R.string.PluginsMenuInfo));
        actions.add(5);
        labels.add(getString(R.string.Delete));
        actions.add(3);

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle(plugin.getDisplayName());
        builder.setItems(labels.toArray(new CharSequence[0]), (dialog, which) -> {
            int action = actions.get(which);
            if (action == 0) {
                PythonPluginsEngine.getInstance().openPluginSettings(plugin, this);
            } else if (action == 1) {
                controller.reloadPlugin(plugin.id, () -> {
                    refreshPlugins(false);
                    updateRows();
                });
            } else if (action == 2) {
                AndroidUtilities.addToClipboard(plugin.id);
            } else if (action == 3) {
                showDeleteDialog(plugin);
            } else if (action == 4) {
                presentFragment(new PluginPermissionsActivity(plugin.id));
            } else if (action == 5) {
                showPluginInfo(plugin);
            }
        });
        showDialog(builder.create());
    }

    private void showDeleteDialog(Plugin plugin) {
        Activity activity = getParentActivity();
        if (activity == null || deletingPlugins.contains(plugin.id)) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle(getString(R.string.Delete));
        builder.setMessage(LocaleController.formatString(R.string.PluginsDeleteConfirm,
                plugin.getDisplayName()));
        builder.setPositiveButton(getString(R.string.Delete), (dialog, which) -> {
            if (!deletingPlugins.add(plugin.id)) {
                return;
            }
            PluginsController.getInstance().uninstallPlugin(plugin.id, () -> {
                deletingPlugins.remove(plugin.id);
                refreshPlugins(false);
                updateRows();
            });
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        AlertDialog dialog = builder.create();
        showDialog(dialog);
        View button = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (button instanceof android.widget.TextView) {
            ((android.widget.TextView) button).setTextColor(Theme.getColor(Theme.key_text_RedBold));
        }
    }


    static void openPluginPicker(BaseFragment fragment) {
        Activity activity = fragment.getParentActivity();
        if (activity == null) {
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            fragment.startActivityForResult(intent, REQUEST_CODE_PICK_PLUGIN);
        } catch (Exception e) {
            FileLog.e("PluginsActivity: no document picker", e);
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQUEST_CODE_IMPORT_PLUGINS) {
            if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null) {
                importPluginsFromUri(data.getData());
            }
            return;
        }
        onPluginPicked(this, requestCode, resultCode, data);
    }

    static void onPluginPicked(BaseFragment fragment, int requestCode, int resultCode, Intent data) {
        if (requestCode != REQUEST_CODE_PICK_PLUGIN || resultCode != Activity.RESULT_OK
                || data == null || data.getData() == null) {
            return;
        }
        installFromUri(fragment, data.getData());
    }

    private static void installFromUri(BaseFragment fragment, Uri uri) {
        Activity activity = fragment.getParentActivity();
        if (activity == null) {
            return;
        }
        String name = resolveFileName(activity, uri);
        String ext = ".py";
        for (String candidate : new String[]{".mzpack", ".eaf", ".plugin", ".py"}) {
            if (name != null && name.toLowerCase(Locale.ROOT).endsWith(candidate)) {
                ext = candidate;
                break;
            }
        }
        File tmp = new File(activity.getCacheDir(), "plugin_upload" + ext);
        boolean copied = false;
        try (InputStream in = activity.getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(tmp)) {
            byte[] buffer = new byte[8192];
            int read;
            while (in != null && (read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            copied = true;
        } catch (Exception e) {
            FileLog.e("PluginsActivity: cannot read picked file", e);
        }
        if (!copied) {
            fragment.showDialog(new AlertDialog.Builder(activity)
                    .setTitle(getString(R.string.PluginsInstallError))
                    .setMessage(getString(R.string.PluginsInstallReadError))
                    .setPositiveButton(getString(R.string.OK), null)
                    .create());
            return;
        }
        PluginsController.getInstance().showInstallDialog(fragment, tmp.getAbsolutePath(), false);
    }

    private static String resolveFileName(Activity activity, Uri uri) {
        try (android.database.Cursor cursor = activity.getContentResolver()
                .query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (index >= 0) {
                    return cursor.getString(index);
                }
            }
        } catch (Exception e) {
            FileLog.e("PluginsActivity: cannot resolve file name", e);
        }
        return uri.getLastPathSegment();
    }

    @Override
    public boolean onFragmentCreate() {
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.pluginsUpdated);
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.pluginsUpdated);
        super.onFragmentDestroy();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.pluginsUpdated && fragmentView != null) {
            refreshPlugins(false);
            updateRows();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        PluginsWatchdog watchdog = PluginsController.getInstance().getWatchdog();
        if (watchdog != null && getParentActivity() != null && watchdog.consumeAutoSafeMode()) {
            showDialog(new AlertDialog.Builder(getParentActivity())
                    .setTitle(getString(R.string.PluginsSafeMode))
                    .setMessage(getString(R.string.PluginsAutoSafeMode))
                    .setPositiveButton(getString(R.string.OK), null)
                    .create());
        } else {
            String crashed = watchdog != null ? watchdog.consumeCrashedPlugin() : null;
            if (crashed != null && getParentActivity() != null) {
                showDialog(new AlertDialog.Builder(getParentActivity())
                        .setTitle(getString(R.string.PluginsCrashedTitle))
                        .setMessage(LocaleController.formatString(R.string.PluginsCrashedMessage, watchdog.displayNameOf(crashed)))
                        .setPositiveButton(getString(R.string.OK), null)
                        .create());
            }
        }
        updateDevMenuItems();
        refreshPlugins(false);
        updateRows();
        if (PluginsController.getInstance().isEngineEnabled()) {
            PluginsController.getInstance().rescanPlugins(() -> {
                if (isFinished || fragmentView == null) {
                    return;
                }
                refreshPlugins(false);
                updateRows();
            });
        }
    }

    private void updateDevMenuItems() {
        if (otherMenu == null) {
            return;
        }
        boolean devMode = PluginsController.getInstance().isDeveloperMode();
        otherMenu.setSubItemShown(MENU_EXPORT_LOGS, devMode);
        otherMenu.setSubItemShown(MENU_CLEAR_LOGS, devMode);
    }

    private void clearNewBadges() {
        for (Plugin plugin : plugins) {
            PluginsController.setPluginNew(plugin.id, false);
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        clearNewBadges();
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    public void onInsets(int left, int top, int right, int bottom) {
        if (listView != null) {
            listView.setPadding(0, 0, 0, bottom);
            listView.setClipToPadding(false);
        }
    }
}
