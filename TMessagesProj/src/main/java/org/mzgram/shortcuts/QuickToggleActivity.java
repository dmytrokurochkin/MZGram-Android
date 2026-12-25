package org.mzgram.shortcuts;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.LaunchActivity;

import org.mzgram.plugins.PluginsController;
import org.mzgram.core.CoreConfig;

/**
 * The icon's shortcuts: each opens MZGram with its mode on, also when the mode was on already or
 * the app is locked (then its passcode comes first). They never turn a mode off: that is done
 * inside the app. The action names say TOGGLE because launchers keep pinned copies of them.
 */
public class QuickToggleActivity extends Activity {

    public static final String ACTION_GHOST_MODE = "org.mzgram.action.TOGGLE_GHOST_MODE";
    public static final String ACTION_SAFE_MODE = "org.mzgram.action.TOGGLE_SAFE_MODE";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final String action = getIntent() == null ? null : getIntent().getAction();
        if (ACTION_GHOST_MODE.equals(action) || ACTION_SAFE_MODE.equals(action)) {
            try {
                ApplicationLoader.postInitApplication();
                final int message = ACTION_GHOST_MODE.equals(action) ? startGhostMode() : startSafeMode();
                Toast.makeText(getApplicationContext(), LocaleController.getString(message), Toast.LENGTH_SHORT).show();
            } catch (Throwable e) {
                FileLog.e(e);
            }
            startActivity(new Intent(this, LaunchActivity.class).setAction(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
        finish();
    }

    private static int startGhostMode() {
        if (!CoreConfig.isGhostModeActive()) {
            CoreConfig.toggleGhostMode();
        }
        return R.string.GhostModeEnabled;
    }

    private static int startSafeMode() {
        final PluginsController controller = PluginsController.getInstance();
        if (!controller.isSafeMode()) {
            controller.restart(true);
        }
        return R.string.PluginsSafeModeEnabledNow;
    }
}
