/*
 * This is the source code of MZGram for Android,
 * a fork of Telegram for Android.
 */

package org.mzgram.arc;

import android.text.TextUtils;

import androidx.collection.LongSparseArray;

import org.mzgram.arc.database.ArcData;
import org.mzgram.arc.database.entities.KeptMedia;
import org.mzgram.arc.messages.ArcMessagesController;
import org.mzgram.arc.messages.ArcSavePreferences;
import org.mzgram.arc.proprietary.ArcMessageUtils;
import org.mzgram.ext.ExtConfig;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.DispatchQueue;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * View-once and timed photos, videos and files from other people, outside secret chats.
 *
 * The file is downloaded as soon as the message arrives and copied into Saved Attachments;
 * the media of the message is stored next to its path (KeptMedia). When Telegram empties
 * the message, because it was viewed here or on another device, the chat keeps it, and a
 * copy of the message that the server has already emptied is filled in again.
 *
 * This follows Save Media and does not need Save Deleted Messages. While that one is on,
 * its exceptions and the kinds of chats it keeps apply here too.
 */
public final class ArcViewOnce {

    private static final int MAX_FAILURES = 5;
    private static final int MAX_CANCELS = 20;
    private static final int PENDING_SECONDS = 30 * 24 * 60 * 60;
    private static final int START_DELAY = 5000;

    private static final class Entry {
        final String key;
        final long userId;
        final long dialogId;
        final int messageId;
        /** The kept file; null until it is downloaded and copied. */
        volatile String path;
        /** Telegram asked to empty the message while the file was not here yet. */
        volatile boolean wiped;

        volatile int account = -1;
        volatile TLRPC.Message message;
        volatile String fileName;
        int failures;
        int cancels;
        final int date;

        Entry(long userId, long dialogId, int messageId, int date) {
            this.key = key(userId, dialogId, messageId);
            this.userId = userId;
            this.dialogId = dialogId;
            this.messageId = messageId;
            this.date = date;
        }
    }

    // guards the order of changes in the index and in the table; nothing under it may wait for another queue
    private static final Object lock = new Object();
    private static final ConcurrentHashMap<String, Entry> index = new ConcurrentHashMap<>();
    private static volatile boolean indexLoaded;
    /** Entries whose file is being downloaded. */
    private static final ConcurrentHashMap<String, Entry> loading = new ConcurrentHashMap<>();
    /** Messages whose file the server did not give; they are emptied as in Telegram. */
    private static final Set<String> unavailable = ConcurrentHashMap.newKeySet();
    private static final boolean[] observerAdded = new boolean[UserConfig.MAX_ACCOUNT_COUNT];
    private static final DispatchQueue copyQueue = new DispatchQueue("arcViewOnce");

    private ArcViewOnce() {
    }

    // region hooks

    /** MessagesController constructor: finishes the downloads the last run left. */
    public static void start(int account) {
        Utilities.globalQueue.postRunnable(() -> {
            if (!UserConfig.getInstance(account).isClientActivated()) {
                return;
            }
            final long userId = userId(account);
            loadIndex();
            for (Entry entry : index.values()) {
                if (entry.userId == userId && entry.path == null) {
                    resume(account, entry);
                }
            }
        }, START_DELAY);
    }

    /** New or loaded messages of a chat, on any thread. */
    public static void onMessages(int account, ArrayList<MessageObject> messages) {
        if (messages == null || messages.isEmpty() || !ExtConfig.INSTANCE.getMessageSavingSaveMedia().Bool()) {
            return;
        }
        ArrayList<TLRPC.Message> found = null;
        for (int i = 0; i < messages.size(); i++) {
            final MessageObject object = messages.get(i);
            if (object == null || object.isArcDeleted() || object.scheduled || !isTimed(object.messageOwner) || !hasFile(object.messageOwner.media)) {
                continue;
            }
            if (found == null) {
                found = new ArrayList<>();
            }
            found.add(object.messageOwner);
        }
        if (found == null) {
            return;
        }
        final ArrayList<TLRPC.Message> timed = found;
        Utilities.globalQueue.postRunnable(() -> {
            for (TLRPC.Message message : timed) {
                try {
                    keep(account, message, false);
                } catch (Exception e) {
                    FileLog.e("ArcViewOnce.onMessages", e);
                }
            }
        });
    }

    /**
     * MessagesStorage.emptyMessagesMedia, on the storage queue: whether the message stays as it is.
     * A file that is not on the device is downloaded first; if the server refuses, the message is emptied then.
     */
    public static boolean keepsOnWipe(int account, long dialogId, int messageId, TLRPC.Message message) {
        try {
            if (!isTimed(message) || !hasFile(message.media) || DialogObject.isEncryptedDialog(dialogId)) {
                return false;
            }
            message.dialog_id = dialogId;
            message.id = messageId;
            return keep(account, message, true);
        } catch (Exception e) {
            FileLog.e("ArcViewOnce.keepsOnWipe", e);
            return false;
        }
    }

    /** Whether the media of the message is kept or is being downloaded to be kept. */
    public static boolean isKept(int account, long dialogId, int messageId) {
        return find(account, dialogId, messageId) != null;
    }

    /** Fills in the media of a message the server has already emptied. */
    public static void restore(int account, TLRPC.Message message) {
        if (!isTimed(message) || hasFile(message.media)) {
            return;
        }
        try {
            final long dialogId = MessageObject.getDialogId(message);
            final Entry entry = find(account, dialogId, message.id);
            if (entry == null) {
                return;
            }
            final TLRPC.MessageMedia media = deserialize(ArcData.getKeptMediaDao().getMedia(entry.userId, dialogId, message.id));
            if (media == null) {
                return;
            }
            if (entry.path == null) {
                markWiped(entry);
            }
            message.media = media;
        } catch (Exception e) {
            FileLog.e("ArcViewOnce.restore", e);
        }
    }

    /**
     * The file of a view-once or timed message: the kept copy, else the one Telegram downloaded.
     * Telegram looks for such files in its cache only, while they are downloaded into the usual folders.
     */
    public static File findFile(int account, TLRPC.Message message, boolean useFileDatabaseQueue) {
        if (!isTimed(message) || !hasFile(message.media)) {
            return null;
        }
        final Entry entry = find(account, MessageObject.getDialogId(message), message.id);
        if (entry != null && entry.path != null) {
            return new File(entry.path);
        }
        if (!TextUtils.isEmpty(message.attachPath)) {
            final File file = new File(message.attachPath);
            if (isReady(file)) {
                return file;
            }
        }
        return findDownloaded(account, message.media, useFileDatabaseQueue);
    }

    /**
     * ArcMessagesController, after the message was deleted and archived: the kept file belongs to the
     * archive from now on. Returns true when the file is still being downloaded; it is added to the archive later.
     */
    public static boolean handOver(ArcSavePreferences prefs, String mediaPath) {
        final Entry entry = find(prefs.getAccountId(), prefs.getDialogId(), prefs.getMessageId());
        if (entry == null) {
            return false;
        }
        if (entry.path == null && TextUtils.isEmpty(mediaPath) && loading.containsKey(entry.key)) {
            return true;
        }
        if (entry.path == null || entry.path.equals(mediaPath)) {
            remove(entry);
        }
        return false;
    }

    /** The user deleted these messages without keeping them in the archive. */
    public static void forget(int account, long dialogId, List<Integer> messageIds) {
        if (messageIds == null || messageIds.isEmpty() || DialogObject.isEncryptedDialog(dialogId)) {
            return;
        }
        final ArrayList<Integer> ids = new ArrayList<>(messageIds);
        Utilities.globalQueue.postRunnable(() -> {
            for (int id : ids) {
                final Entry entry = find(account, dialogId, id);
                if (entry == null) {
                    continue;
                }
                remove(entry);
                if (entry.path != null && !new File(entry.path).delete()) {
                    FileLog.d("ArcViewOnce: could not delete " + entry.path);
                }
            }
        });
    }

    /**
     * Others deleted these messages while Save Deleted Messages is off: they leave the chat, and their files go too.
     * The dialog is 0 for private chats and basic groups, whose message numbers are shared.
     */
    public static void onDeleted(int account, LongSparseArray<ArrayList<Integer>> deleted) {
        Utilities.globalQueue.postRunnable(() -> {
            loadIndex();
            if (index.isEmpty()) {
                return;
            }
            final long userId = userId(account);
            for (int i = 0; i < deleted.size(); i++) {
                final long dialogId = deleted.keyAt(i);
                final ArrayList<Integer> ids = deleted.valueAt(i);
                if (dialogId != 0) {
                    forget(account, dialogId, ids);
                    continue;
                }
                for (Entry entry : index.values()) {
                    if (entry.userId == userId && ids.contains(entry.messageId) && !isChannel(account, entry.dialogId)) {
                        forget(account, entry.dialogId, Collections.singletonList(entry.messageId));
                    }
                }
            }
        });
    }

    /** The archive was cleared together with its files. */
    public static void reset() {
        synchronized (lock) {
            loading.clear();
            index.clear();
            unavailable.clear();
            indexLoaded = false;
        }
    }

    // endregion

    // region index

    private static String key(long userId, long dialogId, int messageId) {
        return userId + ":" + dialogId + ":" + messageId;
    }

    private static long userId(int account) {
        return UserConfig.getInstance(account).getClientUserId();
    }

    private static void loadIndex() {
        if (indexLoaded) {
            return;
        }
        synchronized (lock) {
            if (indexLoaded) {
                return;
            }
            try {
                for (KeptMedia row : ArcData.getKeptMediaDao().getIndex()) {
                    final Entry entry = new Entry(row.userId, row.dialogId, row.messageId, row.date);
                    entry.path = TextUtils.isEmpty(row.mediaPath) ? null : row.mediaPath;
                    entry.wiped = row.wiped;
                    index.put(entry.key, entry);
                }
                indexLoaded = true;
            } catch (Exception e) {
                FileLog.e("ArcViewOnce.loadIndex", e);
            }
        }
    }

    private static Entry find(int account, long dialogId, int messageId) {
        loadIndex();
        final Entry entry = index.get(key(userId(account), dialogId, messageId));
        if (entry != null && entry.path != null && !isReady(new File(entry.path))) {
            // the file was deleted from Saved Attachments
            remove(entry);
            return null;
        }
        return entry;
    }

    private static void remove(Entry entry) {
        synchronized (lock) {
            loading.remove(entry.key, entry);
            if (index.remove(entry.key, entry)) {
                ArcData.getKeptMediaDao().delete(entry.userId, entry.dialogId, entry.messageId);
            }
        }
    }

    private static void markWiped(Entry entry) {
        synchronized (lock) {
            if (!entry.wiped && index.get(entry.key) == entry) {
                entry.wiped = true;
                ArcData.getKeptMediaDao().markWiped(entry.userId, entry.dialogId, entry.messageId);
            }
        }
    }

    // endregion

    // region keeping

    /** Returns false when the message is not to be kept. */
    private static boolean keep(int account, TLRPC.Message message, boolean wiped) {
        final long dialogId = MessageObject.getDialogId(message);
        final long userId = userId(account);
        final String key = key(userId, dialogId, message.id);
        Entry entry = find(account, dialogId, message.id);
        if (entry != null && entry.path != null) {
            return true;
        }
        if (unavailable.contains(key) || !isAllowed(account, dialogId, message)) {
            return false;
        }
        if (entry == null) {
            final byte[] media = serialize(message.media);
            if (media == null) {
                return false;
            }
            synchronized (lock) {
                entry = index.get(key);
                if (entry == null) {
                    entry = new Entry(userId, dialogId, message.id, message.date);
                    entry.wiped = wiped;
                    final KeptMedia row = new KeptMedia();
                    row.userId = userId;
                    row.dialogId = dialogId;
                    row.messageId = message.id;
                    row.mediaSerialized = media;
                    row.wiped = wiped;
                    row.date = message.date;
                    ArcData.getKeptMediaDao().insert(row);
                    index.put(key, entry);
                }
            }
        }
        if (wiped) {
            markWiped(entry);
        }
        if (entry.path == null && !loading.containsKey(key)) {
            entry.failures = 0;
            entry.cancels = 0;
            fetch(account, entry, message);
        }
        return true;
    }

    /** Copies the file when it is on the device, else downloads it. */
    private static void fetch(int account, Entry entry, TLRPC.Message message) {
        entry.account = account;
        entry.message = message;
        entry.fileName = attachName(message.media);
        if (entry.fileName == null) {
            return;
        }
        loading.put(entry.key, entry);
        final File file = findDownloaded(account, message.media, true);
        if (file != null) {
            copyQueue.postRunnable(() -> store(entry, file));
        } else {
            AndroidUtilities.runOnUIThread(() -> load(entry));
        }
    }

    private static void resume(int account, Entry entry) {
        try {
            if (loading.containsKey(entry.key)) {
                return;
            }
            final TLRPC.MessageMedia media = deserialize(ArcData.getKeptMediaDao().getMedia(entry.userId, entry.dialogId, entry.messageId));
            if (media == null) {
                remove(entry);
                return;
            }
            final MessagesController controller = MessagesController.getInstance(account);
            final TLRPC.TL_message message = new TLRPC.TL_message();
            message.id = entry.messageId;
            message.dialog_id = entry.dialogId;
            message.peer_id = controller.getPeer(entry.dialogId);
            if (entry.dialogId > 0) {
                message.from_id = controller.getPeer(entry.dialogId);
                message.flags |= TLRPC.MESSAGE_FLAG_HAS_FROM_ID;
            }
            message.date = entry.date;
            message.message = "";
            message.media = media;
            message.flags |= TLRPC.MESSAGE_FLAG_HAS_MEDIA;
            if (entry.date < System.currentTimeMillis() / 1000 - PENDING_SECONDS || !isAllowed(account, entry.dialogId, message)) {
                entry.account = account;
                giveUp(entry, true);
                return;
            }
            fetch(account, entry, message);
        } catch (Exception e) {
            FileLog.e("ArcViewOnce.resume", e);
        }
    }

    private static void load(Entry entry) {
        final TLRPC.Message message = entry.message;
        if (message == null || loading.get(entry.key) != entry || userId(entry.account) != entry.userId) {
            return;
        }
        try {
            addObserver(entry.account);
            final FileLoader loader = FileLoader.getInstance(entry.account);
            final MessageObject parent = new MessageObject(entry.account, message, false, false);
            final TLRPC.MessageMedia media = message.media;
            if (media instanceof TLRPC.TL_messageMediaPhoto) {
                loader.loadFile(ImageLocation.getForPhoto(photoSize(media.photo), media.photo), parent, "jpg", FileLoader.PRIORITY_HIGH, 0);
            } else {
                loader.loadFile(media.document, parent, FileLoader.PRIORITY_HIGH, 0);
            }
        } catch (Exception e) {
            FileLog.e("ArcViewOnce.load", e);
        }
    }

    private static void addObserver(int account) {
        if (account < 0 || account >= observerAdded.length || observerAdded[account]) {
            return;
        }
        observerAdded[account] = true;
        final NotificationCenter.NotificationCenterDelegate delegate = ArcViewOnce::onFileEvent;
        NotificationCenter.getInstance(account).addObserver(delegate, NotificationCenter.fileLoaded);
        NotificationCenter.getInstance(account).addObserver(delegate, NotificationCenter.fileLoadFailed);
    }

    private static void onFileEvent(int id, int account, Object... args) {
        if (loading.isEmpty() || args.length == 0 || !(args[0] instanceof String)) {
            return;
        }
        final String fileName = (String) args[0];
        for (Entry entry : loading.values()) {
            if (entry.account != account || !fileName.equals(entry.fileName)) {
                continue;
            }
            if (id == NotificationCenter.fileLoaded) {
                final File file = args.length > 1 && args[1] instanceof File ? (File) args[1] : null;
                copyQueue.postRunnable(() -> store(entry, file));
            } else {
                onFailed(entry, args.length > 1 && args[1] instanceof Integer ? (Integer) args[1] : 0);
            }
        }
    }

    /** reason: 1 - canceled, for example the chat was closed; -1 - no space left; else an error of the server. */
    private static void onFailed(Entry entry, int reason) {
        final boolean canceled = reason == 1;
        final int count = canceled ? ++entry.cancels : ++entry.failures;
        if (count < (canceled ? MAX_CANCELS : MAX_FAILURES)) {
            AndroidUtilities.runOnUIThread(() -> load(entry), canceled ? 1000 : 4000L * count);
            return;
        }
        loading.remove(entry.key, entry);
        if (!canceled && reason != -1) {
            Utilities.globalQueue.postRunnable(() -> giveUp(entry, false));
        }
    }

    /** Without force, a message Telegram has not emptied waits for the next start or the next opening of its chat. */
    private static void giveUp(Entry entry, boolean force) {
        if (index.get(entry.key) != entry || entry.path != null || !entry.wiped && !force) {
            return;
        }
        remove(entry);
        unavailable.add(entry.key);
        if (entry.wiped && userId(entry.account) == entry.userId) {
            MessagesStorage.getInstance(entry.account).emptyMessagesMedia(entry.dialogId, new ArrayList<>(Collections.singletonList(entry.messageId)));
        }
    }

    /** On copyQueue. */
    private static void store(Entry entry, File file) {
        final TLRPC.Message message = entry.message;
        if (message == null || entry.path != null || index.get(entry.key) != entry) {
            return;
        }
        File target = null;
        try {
            final File source = isReady(file) ? file : findDownloaded(entry.account, message.media, true);
            if (source == null) {
                AndroidUtilities.runOnUIThread(() -> onFailed(entry, 0));
                return;
            }
            ArcMessagesController.getInstance(); // creates the folder
            target = new File(ArcMessagesController.attachmentsPath, ArcUtils.getFilename(message, source));
            final File part = new File(target.getPath() + ".part");
            if (!AndroidUtilities.copyFile(source, part) || part.length() != source.length() || !part.renameTo(target)) {
                part.delete();
                loading.remove(entry.key, entry);
                FileLog.e("ArcViewOnce: could not copy " + source);
                return;
            }
        } catch (Exception e) {
            loading.remove(entry.key, entry);
            if (target != null) {
                new File(target.getPath() + ".part").delete();
            }
            FileLog.e("ArcViewOnce.store", e);
            return;
        }
        synchronized (lock) {
            loading.remove(entry.key, entry);
            if (index.get(entry.key) != entry) { // deleted by the user meanwhile
                target.delete();
                return;
            }
            ArcData.getKeptMediaDao().updatePath(entry.userId, entry.dialogId, entry.messageId, target.getPath());
            entry.path = target.getPath();
        }
        entry.message = null;
        giveToArchive(entry);
    }

    /** The message was deleted while its file was being downloaded. */
    private static void giveToArchive(Entry entry) {
        Utilities.globalQueue.postRunnable(() -> {
            try {
                final ArcMessagesController archive = ArcMessagesController.getInstance();
                if (archive.getExistingMessageIds(entry.userId, entry.dialogId, Collections.singletonList(entry.messageId)).isEmpty()
                        || !TextUtils.isEmpty(archive.getMediaPath(entry.userId, entry.dialogId, entry.messageId))) {
                    return;
                }
                archive.updateMediaPath(entry.userId, entry.dialogId, entry.messageId, entry.path);
                remove(entry);
            } catch (Exception e) {
                FileLog.e("ArcViewOnce.giveToArchive", e);
            }
        });
    }

    // endregion

    // region media

    private static boolean isTimed(TLRPC.Message message) {
        return message != null && !message.out && message.id > 0 && message.media != null && message.media.ttl_seconds != 0
                && (message.media instanceof TLRPC.TL_messageMediaPhoto || message.media instanceof TLRPC.TL_messageMediaDocument)
                && !(message instanceof TLRPC.TL_message_secret) && !DialogObject.isEncryptedDialog(message.dialog_id);
    }

    private static boolean hasFile(TLRPC.MessageMedia media) {
        if (media instanceof TLRPC.TL_messageMediaPhoto) {
            return media.photo != null && !(media.photo instanceof TLRPC.TL_photoEmpty) && photoSize(media.photo) != null;
        }
        return media instanceof TLRPC.TL_messageMediaDocument && media.document != null && !(media.document instanceof TLRPC.TL_documentEmpty);
    }

    private static boolean isAllowed(int account, long dialogId, TLRPC.Message message) {
        return ArcMessageUtils.savesMediaIn(account, dialogId)
                && (!ExtConfig.INSTANCE.getEnableSaveDeletedMessages().Bool()
                || ArcSavePreferences.saveDeletedMessageFor(account, dialogId, message.from_id != null ? message.from_id.user_id : 0));
    }

    /** Also true for a chat that is not known. */
    private static boolean isChannel(int account, long dialogId) {
        if (!DialogObject.isChatDialog(dialogId)) {
            return false;
        }
        final TLRPC.Chat chat = MessagesController.getInstance(account).getChat(-dialogId);
        return chat == null || ChatObject.isChannel(chat);
    }

    private static boolean isReady(File file) {
        return file != null && file.exists() && file.length() > 0;
    }

    /** The size FileLoader.getPathToMessage looks for. */
    private static TLRPC.PhotoSize photoSize(TLRPC.Photo photo) {
        return FileLoader.getClosestPhotoSizeWithSize(photo.sizes, AndroidUtilities.getPhotoSize(true), false, null, true);
    }

    private static String attachName(TLRPC.MessageMedia media) {
        final String name = media instanceof TLRPC.TL_messageMediaPhoto
                ? FileLoader.getAttachFileName(photoSize(media.photo))
                : FileLoader.getAttachFileName(media.document);
        return TextUtils.isEmpty(name) ? null : name;
    }

    private static File findDownloaded(int account, TLRPC.MessageMedia media, boolean useFileDatabaseQueue) {
        final FileLoader loader = FileLoader.getInstance(account);
        final org.telegram.tgnet.TLObject file = media instanceof TLRPC.TL_messageMediaPhoto ? photoSize(media.photo) : media.document;
        File path = loader.getPathToAttach(file, null, false, useFileDatabaseQueue);
        if (isReady(path)) {
            return path;
        }
        path = loader.getPathToAttach(file, null, true, useFileDatabaseQueue);
        return isReady(path) ? path : null;
    }

    private static byte[] serialize(TLRPC.MessageMedia media) {
        NativeByteBuffer data = null;
        try {
            data = new NativeByteBuffer(media.getObjectSize());
            media.serializeToStream(data);
            data.rewind();
            final byte[] bytes = new byte[data.buffer.remaining()];
            data.buffer.get(bytes);
            return bytes;
        } catch (Exception e) {
            FileLog.e("ArcViewOnce.serialize", e);
            return null;
        } finally {
            if (data != null) {
                data.reuse();
            }
        }
    }

    private static TLRPC.MessageMedia deserialize(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        NativeByteBuffer data = null;
        try {
            data = new NativeByteBuffer(bytes.length);
            data.put(ByteBuffer.wrap(bytes));
            data.rewind();
            final TLRPC.MessageMedia media = TLRPC.MessageMedia.TLdeserialize(data, data.readInt32(false), false);
            return hasFile(media) ? media : null;
        } catch (Exception e) {
            FileLog.e("ArcViewOnce.deserialize", e);
            return null;
        } finally {
            if (data != null) {
                data.reuse();
            }
        }
    }

    // endregion
}
