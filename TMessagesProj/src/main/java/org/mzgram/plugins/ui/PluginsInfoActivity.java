package org.mzgram.plugins.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;

import java.util.ArrayList;

import org.mzgram.plugins.PluginsConstants;
import org.mzgram.plugins.PluginsController;

public class PluginsInfoActivity extends BaseFragment {

    private static final int ID_DEVELOPER_MODE = 1;
    private static final int ID_COMPACT_VIEW = 2;
    private static final int ID_COMPATIBILITY = 3;
    private static final int ID_SAFE_MODE = 4;
    private static final int ID_SDK_VERSION = 5;
    private static final int ID_UNSAFE_MODE = 9;
    private static final int ID_RETRY_HOOKS = 10;


    private UniversalRecyclerView listView;

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(getString(R.string.PluginsEngineTitle));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        FrameLayout contentView = new FrameLayout(context);
        contentView.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));

        listView = new UniversalRecyclerView(this, this::fillItems, this::onItemClick, null);
        listView.setSections();
        listView.adapter.setApplyBackground(false);
        contentView.addView(listView,
                LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        actionBar.setAdaptiveBackground(listView);

        fragmentView = contentView;
        return fragmentView;
    }

    private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        PluginsController controller = PluginsController.getInstance();
        boolean engineOn = controller.isEngineEnabled();
        boolean safeMode = controller.isSafeMode();
        boolean devMode = controller.isDeveloperMode();
        boolean showCompat = devMode || controller.isCompatibilityMode();
        boolean showUnsafe = devMode || controller.isUnsafeMode();

        if (org.mzgram.plugins.xposed.XposedHooks.isNativeHooksBroken()) {
            items.add(UItem.asButton(ID_RETRY_HOOKS, R.drawable.msg_retry, getString(R.string.PluginsRetryHooks)).red());
            items.add(UItem.asShadow(getString(R.string.PluginsHooksBrokenInfo)));
        }
        items.add(UItem.asHeader(getString(R.string.Settings)));
        items.add(PluginUiItem.check(ID_DEVELOPER_MODE,
                        getString(R.string.PluginsDeveloperMode),
                        R.drawable.msg_settings)
                .setChecked(devMode)
                .setEnabled(engineOn && !safeMode));
        items.add(PluginUiItem.check(ID_COMPACT_VIEW,
                        getString(R.string.PluginsCompactView),
                        R.drawable.msg_topics)
                .setChecked(controller.isCompactView())
                .setEnabled(engineOn));
        items.add(PluginUiItem.check(ID_SAFE_MODE, getString(R.string.PluginsSafeMode),
                        R.drawable.msg_secret)
                .setChecked(safeMode));
        items.add(UItem.asShadow(getString(R.string.PluginsSafeModeSummary)));

        if (showCompat || showUnsafe) {
            items.add(UItem.asHeader(getString(R.string.PluginsDeveloperMode)));
            if (showCompat) {
                items.add(PluginUiItem.check(ID_COMPATIBILITY,
                                getString(R.string.PluginsCompatibilityMode),
                                R.drawable.msg_link2)
                        .setChecked(controller.isCompatibilityMode())
                        .setValue(getString(R.string.PluginsCompatibilityModeInfo))
                        .setMultiline(true)
                        .setEnabled(engineOn));
            }
            if (showUnsafe) {
                items.add(PluginUiItem.check(ID_UNSAFE_MODE, getString(R.string.PluginsUnsafeMode),
                                R.drawable.msg_warning)
                        .setChecked(controller.isUnsafeMode())
                        .setEnabled(engineOn && !safeMode));
                items.add(UItem.asShadow(getString(R.string.PluginsUnsafeModeSummary)));
            } else {
                items.add(UItem.asShadow(null));
            }
        }

        items.add(UItem.asHeader(getString(R.string.PluginsPythonSdk)));
        items.add(UItem.asSettingsCell(ID_SDK_VERSION, getString(R.string.PluginsPythonSdk),
                "v" + PluginsConstants.SDK_VERSION).setEnabled(false));
        items.add(UItem.asShadow(getString(R.string.PluginsPythonSdkInfo)));
    }

    private void onItemClick(UItem item, View view, int position, float x, float y) {
        if (!item.enabled) {
            return;
        }
        PluginsController controller = PluginsController.getInstance();
        if (item.id == ID_DEVELOPER_MODE) {
            controller.setDeveloperMode(!controller.isDeveloperMode());
        } else if (item.id == ID_COMPACT_VIEW) {
            controller.setCompactView(!controller.isCompactView());
        } else if (item.id == ID_COMPATIBILITY) {
            boolean enabled = !controller.isCompatibilityMode();
            controller.setCompatibilityMode(enabled);
            BulletinFactory.of(this)
                    .createSimpleBulletin(R.raw.contact_check, getString(R.string.RestartRequired))
                    .show();
        } else if (item.id == ID_SAFE_MODE) {
            controller.setSafeMode(!controller.isSafeMode());
            BulletinFactory.of(this)
                    .createSimpleBulletin(R.raw.contact_check, getString(R.string.RestartRequired))
                    .show();
        } else if (item.id == ID_UNSAFE_MODE) {
            if (controller.isUnsafeMode()) {
                controller.setUnsafeMode(false);
            } else {
                confirmUnsafeMode();
                return;
            }
        } else if (item.id == ID_RETRY_HOOKS) {
            org.mzgram.plugins.xposed.XposedHooks.resetNativeHooksBroken();
            BulletinFactory.of(this)
                    .createSimpleBulletin(R.raw.contact_check, getString(R.string.RestartRequired))
                    .show();
        } else {
            return;
        }
        if (listView != null) {
            listView.adapter.update(true);
        }
    }

    private void confirmUnsafeMode() {
        if (getParentActivity() == null) {
            return;
        }
        new org.telegram.ui.ActionBar.AlertDialog.Builder(getParentActivity())
                .setTitle(getString(R.string.PluginsUnsafeMode))
                .setMessage(getString(R.string.PluginsUnsafeModeConfirm))
                .setPositiveButton(getString(R.string.PluginsUnsafeModeEnable), (dialog, which) -> {
                    PluginsController.getInstance().setUnsafeMode(true);
                    if (listView != null) {
                        listView.adapter.update(true);
                    }
                    BulletinFactory.of(this)
                            .createSimpleBulletin(R.raw.chats_infotip,
                                    getString(R.string.PluginsUnsafeModeOn))
                            .show();
                })
                .setNegativeButton(getString(R.string.Cancel), null)
                .makeRed(org.telegram.ui.ActionBar.AlertDialog.BUTTON_POSITIVE)
                .show();
    }

    private void openUrl(String url) {
        try {
            Browser.openUrl(getParentActivity(), url);
        } catch (Throwable t) {
            FileLog.e("PluginsInfoActivity: cannot open " + url, t);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (listView != null) {
            listView.adapter.update(false);
        }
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
