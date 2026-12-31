/*
 * This is the source code of MZGram for Android,
 * a fork of Telegram for Android.
 */

package org.mzgram.arc.utils;

import org.telegram.tgnet.TLRPC;

public class ArcFileLocation extends TLRPC.FileLocation {
    public String path;

    public ArcFileLocation(String path) {
        this.path = path;
    }
}
