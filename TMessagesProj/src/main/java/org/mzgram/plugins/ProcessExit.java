package org.mzgram.plugins;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.os.Build;

import androidx.annotation.RequiresApi;

import org.telegram.messenger.FileLog;

/**
 * How the previous process of the app ended. Closing the app, updating it or taking a permission away
 * while a plugin loads leaves the same mark on disk as a crash, only the system knows the difference.
 */
public final class ProcessExit {

    /** Whoever closes the app after this long has most likely closed a hung one. */
    private static final long HUNG_AFTER_MS = 5000L;
    private static final int RECORDS_TO_READ = 16;

    private ProcessExit() {
    }

    /**
     * @param markedAt when the mark was left, System.currentTimeMillis()
     * @return true only when the system says for sure that it was not a crash
     */
    public static boolean wasHarmless(Context context, long markedAt) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || context == null || markedAt <= 0) {
            return false;
        }
        try {
            ApplicationExitInfo exit = lastExit(context);
            return exit != null && isHarmless(exit.getReason(), exit.getTimestamp() - markedAt);
        } catch (Throwable t) {
            FileLog.e("ProcessExit: cannot read how the app ended", t);
            return false;
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private static ApplicationExitInfo lastExit(Context context) {
        ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (manager == null) {
            return null;
        }
        final String mainProcess = context.getPackageName();
        for (ApplicationExitInfo exit : manager.getHistoricalProcessExitReasons(mainProcess, 0, RECORDS_TO_READ)) {
            if (mainProcess.equals(exit.getProcessName())) {
                return exit;
            }
        }
        return null;
    }

    /** @param afterMark time from the mark to the exit; a negative one belongs to an older process */
    static boolean isHarmless(int reason, long afterMark) {
        if (afterMark < 0) {
            return false;
        }
        switch (reason) {
            case ApplicationExitInfo.REASON_PACKAGE_UPDATED:
            case ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE:
            case ApplicationExitInfo.REASON_PERMISSION_CHANGE:
            case ApplicationExitInfo.REASON_USER_STOPPED:
                return true;
            case ApplicationExitInfo.REASON_USER_REQUESTED:
                return afterMark < HUNG_AFTER_MS;
            default:
                return false;
        }
    }
}
