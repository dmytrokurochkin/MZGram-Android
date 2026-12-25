package org.mzgram.notifications;

import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;

import org.mzgram.ext.ExtConfig;

/**
 * Reliable Delivery: one switch for every account. A permanent quiet notification keeps the app and its
 * connection running, so messages and calls come on time on phones that stop apps in the background.
 * It works next to Google's, UnifiedPush's or microG's delivery and does not replace it.
 */
public final class ReliableDelivery {

    private ReliableDelivery() {
    }

    public static boolean isOn() {
        if (ExtConfig.INSTANCE.getReliableDelivery().Bool()) {
            return true;
        }
        if (ApplicationLoader.hasRemotePush()) {
            return false;
        }
        // Without a remote push the same service is on by its own setting
        SharedPreferences preferences = MessagesController.getNotificationsSettings(UserConfig.selectedAccount);
        if (!preferences.contains("pushService")) {
            preferences = MessagesController.getGlobalNotificationsSettings();
        }
        return preferences.getBoolean("pushService", false);
    }

    public static void set(boolean on) {
        ExtConfig.INSTANCE.getReliableDelivery().setConfigBool(on);
        if (!on && !ApplicationLoader.hasRemotePush()) {
            for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
                MessagesController.getNotificationsSettings(a).edit().remove("pushService").apply();
            }
            MessagesController.getGlobalNotificationsSettings().edit().putBoolean("pushService", false).apply();
        }
        PushDiagnostics.event("Reliable Delivery turned " + (on ? "on" : "off"));
        updateConnections();
        ApplicationLoader.startPushService();
    }

    /** The phone stops MZGram in the background, and nothing holds the connection. */
    public static boolean isSuggested() {
        return !isOn() && DeviceCheck.battery() == DeviceCheck.State.NO;
    }

    /** Every account's push connection again by its settings. */
    public static void updateConnections() {
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (UserConfig.getInstance(a).isClientActivated()) {
                final ConnectionsManager manager = ConnectionsManager.getInstance(a);
                manager.setPushConnectionEnabled(manager.isPushConnectionEnabled());
            }
        }
    }
}
