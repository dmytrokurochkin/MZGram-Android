/*
 * This is the source code of MZGram for Android, a fork of Telegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 */

package org.mzgram.arc;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.text.TextUtils;

import org.mzgram.arc.proprietary.ArcMessageUtils;
import org.mzgram.core.helpers.MessageHelper;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.BulletinFactory;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

/**
 * Saves view-once, timed and deleted media: photos, videos, GIFs and video messages into the gallery,
 * voice messages and other files into Downloads. A file that is not on the device is downloaded first.
 */
public final class ArcMediaSave {

    private ArcMediaSave() {
    }

    /** Whether Telegram's own menu leaves saving out for this message: view-once, timed or deleted media. */
    public static boolean isNeeded(MessageObject message) {
        if (!canSave(message)) {
            return false;
        }
        return needsSave(message.isArcDeleted(), message.messageOwner.ttl, media(message));
    }

    static boolean needsSave(boolean arcDeleted, int messageTtl, TLRPC.MessageMedia media) {
        return canSaveMedia(media) && (arcDeleted || messageTtl > 0 || media.ttl_seconds != 0);
    }

    public static boolean canSave(MessageObject message) {
        if (message == null || message.messageOwner == null || message.isAnyKindOfSticker()) {
            return false;
        }
        return canSaveMedia(media(message));
    }

    static boolean canSaveMedia(TLRPC.MessageMedia media) {
        if (media instanceof TLRPC.TL_messageMediaPhoto) {
            return media.photo != null && !(media.photo instanceof TLRPC.TL_photoEmpty);
        }
        return media instanceof TLRPC.TL_messageMediaDocument && media.document != null && !(media.document instanceof TLRPC.TL_documentEmpty);
    }

    public static boolean goesToGallery(MessageObject message) {
        return isPhoto(message) || message.isVideo() || message.isRoundVideo() || message.isGif();
    }

    /** screen gives the place for the confirmation, or null when that screen is closed already. */
    public static void save(MessageObject message, Activity activity, Supplier<BulletinFactory> screen) {
        save(Collections.singletonList(message), activity, screen);
    }

    /** Several messages end in one confirmation. */
    public static void save(List<MessageObject> messages, Activity activity, Supplier<BulletinFactory> screen) {
        final ArrayList<MessageObject> media = new ArrayList<>();
        for (MessageObject message : messages) {
            if (canSave(message)) {
                media.add(message);
            }
        }
        if (activity == null || media.isEmpty()) {
            return;
        }
        if ((Build.VERSION.SDK_INT <= 28 || BuildVars.NO_SCOPED_STORAGE) && activity.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 4);
            return;
        }
        final Report report = new Report(screen, media.size());
        for (MessageObject message : media) {
            Utilities.globalQueue.postRunnable(() -> {
                final File file = find(message);
                AndroidUtilities.runOnUIThread(() -> {
                    if (file != null) {
                        write(message, file, activity, report);
                    } else {
                        download(message, activity, report);
                    }
                });
            });
        }
    }

    /** Counts the files that are done and tells about them once, after the last one. */
    private static final class Report {
        private final Supplier<BulletinFactory> screen;
        private int left;
        private int photos, videos, files, missing;
        private boolean downloading;

        Report(Supplier<BulletinFactory> screen, int left) {
            this.screen = screen;
            this.left = left;
        }

        void onDownloading() {
            if (!downloading) {
                downloading = true;
                factory().createSimpleBulletin(R.raw.ic_download, LocaleController.getString(R.string.ArcSaveMediaDownloading)).show();
            }
        }

        void onMissing() {
            missing++;
            onDone();
        }

        void onWritten(MessageObject message, boolean written) {
            if (written) {
                if (isPhoto(message)) {
                    photos++;
                } else if (goesToGallery(message)) {
                    videos++;
                } else {
                    files++;
                }
            }
            onDone();
        }

        private void onDone() {
            if (--left > 0) {
                return;
            }
            final BulletinFactory factory = factory();
            final int gallery = photos + videos;
            if (gallery + files == 0) {
                factory.createErrorBulletin(LocaleController.getString(missing > 0 ? R.string.ArcSaveMediaMissing : R.string.ErrorOccurred)).show();
            } else if (gallery > 0 && files > 0) {
                factory.createSimpleBulletin(R.raw.ic_save_to_gallery, LocaleController.formatPluralString("MediaSavedHint", gallery),
                        LocaleController.formatPluralString("FilesSavedHintLinked", files).replace("**", "")).show();
            } else if (files > 0) {
                show(factory, files == 1 ? BulletinFactory.FileType.UNKNOWN : BulletinFactory.FileType.UNKNOWNS, files);
            } else if (photos == 0) {
                show(factory, videos == 1 ? BulletinFactory.FileType.VIDEO : BulletinFactory.FileType.VIDEOS, videos);
            } else if (videos == 0) {
                show(factory, photos == 1 ? BulletinFactory.FileType.PHOTO : BulletinFactory.FileType.PHOTOS, photos);
            } else {
                show(factory, BulletinFactory.FileType.MEDIA, gallery);
            }
        }

        private static void show(BulletinFactory factory, BulletinFactory.FileType type, int count) {
            factory.createDownloadBulletin(type, count, 0, 0).show();
        }

        private BulletinFactory factory() {
            final BulletinFactory factory = screen.get();
            return factory != null ? factory : BulletinFactory.global();
        }
    }

    /** The file of the message wherever it is: kept, archived or downloaded by Telegram. */
    private static File find(MessageObject message) {
        try {
            final String path = MessageHelper.getPathToMessage(message, message.currentAccount);
            if (!TextUtils.isEmpty(path) && isReady(new File(path))) {
                return new File(path);
            }
            // secret chats of older versions
            final File file = FileLoader.getInstance(message.currentAccount).getPathToMessage(message.messageOwner);
            final File encrypted = new File(file.getPath() + ".enc");
            if (isReady(encrypted)) {
                final File decrypted = ArcMessageUtils.decryptMedia(file.getName(), encrypted, message);
                return isReady(decrypted) ? decrypted : null;
            }
        } catch (Exception e) {
            FileLog.e("ArcMediaSave.find", e);
        }
        return null;
    }

    private static void write(MessageObject message, File file, Activity activity, Report report) {
        if (message.isLivePhoto() && message.getDocument() != null) {
            final File video = FileLoader.getInstance(message.currentAccount).getPathToAttach(message.getDocument(), null, false);
            if (isReady(video)) {
                MediaController.saveFile(file.getPath(), video.getPath(), activity, uri -> report.onWritten(message, uri != null));
                return;
            }
        }
        final int type = isPhoto(message) ? 0 : goesToGallery(message) ? 1 : 2;
        final String documentName = type == 2 ? FileLoader.getDocumentFileName(message.getDocument()) : null;
        final String name = type == 2 && TextUtils.isEmpty(documentName) ? file.getName() : documentName;
        if (Build.VERSION.SDK_INT >= 29) {
            new Thread(() -> {
                final Uri uri = MediaController.saveFileInternal(type, file, name, message);
                AndroidUtilities.runOnUIThread(() -> report.onWritten(message, uri != null));
            }, "arcMediaSave").start();
        } else {
            final String mime = message.getDocument() != null ? message.getDocument().mime_type : null;
            MediaController.saveFile(message, file.getPath(), activity, type, name, TextUtils.isEmpty(mime) ? "application/octet-stream" : mime, uri -> report.onWritten(message, true));
        }
    }

    private static void download(MessageObject message, Activity activity, Report report) {
        final TLRPC.MessageMedia media = media(message);
        final TLRPC.PhotoSize size = isPhoto(message) ? FileLoader.getClosestPhotoSizeWithSize(media.photo.sizes, AndroidUtilities.getPhotoSize(true), false, null, true) : null;
        final String fileName = isPhoto(message) ? (size != null ? FileLoader.getAttachFileName(size) : null) : FileLoader.getAttachFileName(media.document);
        if (TextUtils.isEmpty(fileName)) {
            report.onMissing();
            return;
        }
        final NotificationCenter center = NotificationCenter.getInstance(message.currentAccount);
        final NotificationCenter.NotificationCenterDelegate[] observer = new NotificationCenter.NotificationCenterDelegate[1];
        observer[0] = (id, account, args) -> {
            if (args.length == 0 || !fileName.equals(args[0])) {
                return;
            }
            center.removeObserver(observer[0], NotificationCenter.fileLoaded);
            center.removeObserver(observer[0], NotificationCenter.fileLoadFailed);
            if (id != NotificationCenter.fileLoaded) {
                report.onMissing();
                return;
            }
            final File loaded = args.length > 1 && args[1] instanceof File ? (File) args[1] : null;
            Utilities.globalQueue.postRunnable(() -> {
                final File file = isReady(loaded) ? loaded : find(message);
                AndroidUtilities.runOnUIThread(() -> {
                    if (file != null) {
                        write(message, file, activity, report);
                    } else {
                        report.onMissing();
                    }
                });
            });
        };
        center.addObserver(observer[0], NotificationCenter.fileLoaded);
        center.addObserver(observer[0], NotificationCenter.fileLoadFailed);
        report.onDownloading();
        if (size != null) {
            FileLoader.getInstance(message.currentAccount).loadFile(ImageLocation.getForPhoto(size, media.photo), message, "jpg", FileLoader.PRIORITY_HIGH, 0);
        } else {
            FileLoader.getInstance(message.currentAccount).loadFile(media.document, message, FileLoader.PRIORITY_HIGH, 0);
        }
    }

    private static TLRPC.MessageMedia media(MessageObject message) {
        return MessageObject.getMedia(message.messageOwner);
    }

    private static boolean isPhoto(MessageObject message) {
        return media(message) instanceof TLRPC.TL_messageMediaPhoto;
    }

    private static boolean isReady(File file) {
        return file != null && file.exists() && file.length() > 0;
    }
}
