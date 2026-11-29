package org.mzgram.settings.info;

import java.util.HashMap;

/**
 * What one setting does: a short explanation and, when it has one, a picture of the place in the
 * app it changes (see {@link InfoScene} for the picture format). The list is in
 * {@link SettingInfoRegistry}, which Tools/setting-info/build.py makes from Tools/setting-info/*.txt.
 */
public final class SettingInfo {

    final int textRes;
    final String scene;
    /** Labels for the two pictures when they are not plain off and on, or 0. */
    final int offLabelRes;
    final int onLabelRes;

    SettingInfo(int textRes, String scene) {
        this(textRes, scene, 0, 0);
    }

    SettingInfo(int textRes, String scene, int offLabelRes, int onLabelRes) {
        this.textRes = textRes;
        this.scene = scene;
        this.offLabelRes = offLabelRes;
        this.onLabelRes = onLabelRes;
    }

    private static HashMap<String, SettingInfo> all;

    /** The explanation for a settings row, by the row's key, or null when the row has none. */
    public static SettingInfo find(String key) {
        if (key == null || key.isEmpty()) {
            return null;
        }
        if (all == null) {
            HashMap<String, SettingInfo> map = new HashMap<>(1024);
            SettingInfoRegistry.fill(map);
            all = map;
        }
        return all.get(key);
    }
}
