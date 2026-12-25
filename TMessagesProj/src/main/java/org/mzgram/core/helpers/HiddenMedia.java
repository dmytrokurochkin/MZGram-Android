package org.mzgram.core.helpers;

import android.media.MediaScannerConnection;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

import java.io.File;
import java.util.UUID;

/**
 * Keeps the files MZGram downloads for itself out of the galleries and players of other apps:
 * a .nomedia in every folder it keeps media in. What the user saves on purpose (Pictures,
 * Movies, Music, Downloads and "Save to Gallery") does not go through here and stays visible.
 */
public final class HiddenMedia {

    private static final String MARKER = ".nomedia";

    private HiddenMedia() {
    }

    /**
     * Creates the folder when it is not there yet and hides it. Cheap to call before every
     * write: cleaner apps like to delete empty files, and the marker is one.
     *
     * @return whether the folder is there
     */
    public static synchronized boolean hide(File folder) {
        try {
            if (!folder.isDirectory() && !folder.mkdirs() && !folder.isDirectory()) {
                return false;
            }
            final File marker = new File(folder, MARKER);
            if (marker.exists()) {
                return true;
            }
            AndroidUtilities.createEmptyFile(marker);
            if (!marker.exists()) { // some phones refuse the name for a new file, but not for a renamed one
                final File other = new File(folder, UUID.randomUUID().toString().substring(0, 8));
                AndroidUtilities.createEmptyFile(other);
                if (!other.renameTo(marker)) {
                    other.delete();
                    FileLog.e("HiddenMedia: no marker in " + folder);
                    return true;
                }
            }
            final String[] files = folder.list();
            if (files != null && files.length > 1) {
                // files the system has already listed leave its list only after a new look at the folder
                MediaScannerConnection.scanFile(ApplicationLoader.applicationContext, new String[]{folder.getPath()}, null, null);
            }
            return true;
        } catch (Throwable e) {
            FileLog.e(e);
            return folder.isDirectory();
        }
    }
}
