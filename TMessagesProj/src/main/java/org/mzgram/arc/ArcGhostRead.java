/*
 * This is the source code of MZGram for Android,
 * a fork of Telegram for Android.
 */

package org.mzgram.arc;

import org.mzgram.arc.database.ArcData;
import org.mzgram.arc.database.entities.GhostRead;
import org.mzgram.arc.utils.ArcGhostPreferences;
import org.mzgram.core.CoreConfig;
import org.telegram.SQLite.SQLiteCursor;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.NotificationsController;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.RequestDelegate;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_forum;
import org.telegram.tgnet.tl.TL_update;

import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Remembers which messages were read in ghost mode, when the server was not told about it.
 *
 * Without this the chat looks read only until the server sends its own counter again, usually after
 * a restart. The range of such messages is kept (GhostRead), the answers of the server are corrected
 * by it, and the chat list and the messages show a ghost until the chat is really read.
 */
public final class ArcGhostRead {

    private static final int RETRY_DELAY = 10_000;

    private record Key(long userId, long dialogId, long topicId) {
    }

    // guards the order of changes in the index; rows in it are never changed, only replaced
    private static final Object lock = new Object();
    private static final ConcurrentHashMap<Key, GhostRead> index = new ConcurrentHashMap<>();
    private static volatile boolean indexLoaded;
    /** What the server has confirmed as read since the start; a late local mark must not bring the ghost back. */
    private static final ConcurrentHashMap<Key, Integer> confirmed = new ConcurrentHashMap<>();
    /** When the real read of a chat was last requested from an open chat. */
    private static final ConcurrentHashMap<Key, Long> requested = new ConcurrentHashMap<>();

    private ArcGhostRead() {
    }

    // region state

    /** MessagesController constructor. */
    public static void start(int account) {
        Utilities.globalQueue.postRunnable(() -> {
            if (!UserConfig.getInstance(account).isClientActivated()) {
                return;
            }
            loadIndex();
            final long userId = userId(account);
            for (GhostRead row : index.values()) {
                if (row.userId == userId) {
                    notifyChanged(account, 0);
                    break;
                }
            }
        });
    }

    /** The archive database was cleared. */
    public static void reset() {
        synchronized (lock) {
            index.clear();
        }
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            if (UserConfig.getInstance(account).isClientActivated()) {
                notifyChanged(account, 0);
            }
        }
    }

    public static boolean isReadBlocked(long dialogId) {
        if (CoreConfig.sendReadMessagePackets.Bool()) {
            return false;
        }
        final long id = DialogObject.isEncryptedDialog(dialogId) ? DialogObject.getEncryptedChatId(dialogId) : dialogId;
        return !ArcGhostPreferences.getGhostModeReadExclusion(id);
    }

    /** For the chat list: the chat, or any of its topics, was read in ghost mode. */
    public static boolean isGhostRead(int account, long dialogId) {
        if (index.isEmpty()) {
            return false;
        }
        final long userId = userId(account);
        if (index.containsKey(new Key(userId, dialogId, 0))) {
            return true;
        }
        if (dialogId > 0 && !DialogObject.isEncryptedDialog(dialogId) || DialogObject.isChatDialog(dialogId)) {
            for (GhostRead row : index.values()) {
                if (row.dialogId == dialogId && row.userId == userId) {
                    return true;
                }
            }
        }
        return false;
    }

    /** For the list of topics. */
    public static boolean isTopicGhostRead(int account, long dialogId, long topicId, int topMessage) {
        if (index.isEmpty()) {
            return false;
        }
        final long userId = userId(account);
        return index.containsKey(new Key(userId, dialogId, topicId))
                || !hasOwnTopics(account, dialogId) && covers(index.get(new Key(userId, dialogId, 0)), topMessage);
    }

    /** Topics of an ordinary forum are read one by one, elsewhere they are read together with the chat. */
    private static boolean hasOwnTopics(int account, long dialogId) {
        final TLRPC.Chat chat = dialogId < 0 ? MessagesController.getInstance(account).getChat(-dialogId) : null;
        return chat != null && chat.forum && !chat.forum_tabs && !chat.monoforum;
    }

    /** For a message in the chat. */
    public static boolean isGhostRead(int account, MessageObject message) {
        if (index.isEmpty() || message == null || message.messageOwner == null || message.isOut() || message.scheduled
                || message.isSponsored() || message.isArcDeleted() || message.currentEvent != null) {
            return false;
        }
        final long userId = userId(account);
        final long dialogId = message.getDialogId();
        final int id = message.getRealId();
        if (covers(index.get(new Key(userId, dialogId, 0)), id)) {
            return true;
        }
        if (DialogObject.isEncryptedDialog(dialogId)) {
            return false;
        }
        final long topicId = message.getTopicId();
        return topicId != 0 && covers(index.get(new Key(userId, dialogId, topicId)), id);
    }

    private static boolean covers(GhostRead row, int id) {
        if (row == null) {
            return false;
        }
        if (DialogObject.isEncryptedDialog(row.dialogId)) {
            return id < 0 && id >= row.maxId && (row.fromId == 0 || id < row.fromId);
        }
        return id > row.fromId && id <= row.maxId;
    }

    // endregion

    // region local reads

    /**
     * Messages of a chat became read here.
     *
     * @param oldMaxId the last read message before that
     * @param count    how many messages became read
     * @param date     date of the last one, for secret chats only
     */
    public static void record(int account, long dialogId, long topicId, int oldMaxId, int maxId, int count, int date) {
        if (count <= 0 || maxId == 0 || maxId == Integer.MAX_VALUE || !isReadBlocked(dialogId)) {
            return;
        }
        loadIndex();
        final Key key = new Key(userId(account), dialogId, topicId);
        final boolean encrypted = DialogObject.isEncryptedDialog(dialogId);
        synchronized (lock) {
            final Integer read = encrypted ? null : confirmed.get(key);
            if (read != null && read >= maxId) {
                return;
            }
            final GhostRead old = index.get(key);
            if (old == null && !encrypted && maxId <= oldMaxId) {
                return;
            }
            final GhostRead row = new GhostRead();
            row.userId = key.userId;
            row.dialogId = dialogId;
            row.topicId = topicId;
            if (old != null) {
                row.fromId = old.fromId;
                row.maxId = encrypted ? Math.min(old.maxId, maxId) : Math.max(old.maxId, maxId);
                row.count = old.count + count;
                row.date = Math.max(old.date, date);
            } else {
                row.fromId = read != null ? Math.max(oldMaxId, read) : oldMaxId;
                row.maxId = maxId;
                row.count = count;
                row.date = date;
            }
            put(key, row);
        }
        notifyChanged(account, dialogId);
    }

    /** A topic is about to be marked as read up to maxId, with unread messages left in it. UI thread. */
    public static void recordTopic(int account, long dialogId, long topicId, int maxId, int unread) {
        if (topicId == 0 || !isReadBlocked(dialogId)) {
            return;
        }
        final TLRPC.TL_forumTopic topic = MessagesController.getInstance(account).getTopicsController().findTopic(-dialogId, topicId);
        if (topic != null) {
            record(account, dialogId, topicId, topic.read_inbox_max_id, maxId, topic.unread_count - Math.max(0, unread), 0);
        }
    }

    /**
     * The "show as unread" mode: a chat opened in ghost mode stays unread here as well.
     */
    public static boolean isLeftUnread(long dialogId) {
        return CoreConfig.ghostReadShowUnread.Bool() && isReadBlocked(dialogId);
    }

    /**
     * Instead of marking the chat as read in the "show as unread" mode: only its notifications go away.
     *
     * @return false when the chat has to be marked as read as usual
     */
    public static boolean leaveUnread(int account, long dialogId, long topicId, int maxId, int maxDate) {
        if (!isLeftUnread(dialogId)) {
            return false;
        }
        if (topicId != 0) {
            NotificationsController.getInstance(account).processReadTopic(dialogId, topicId, maxId);
            return true;
        }
        if (DialogObject.isEncryptedDialog(dialogId)) {
            if (maxDate == 0) {
                return true;
            }
            NotificationsController.getInstance(account).processReadMessages(null, dialogId, maxDate, 0, false);
            final TLRPC.EncryptedChat chat = MessagesController.getInstance(account).getEncryptedChat(DialogObject.getEncryptedChatId(dialogId));
            if (chat != null && chat.ttl > 0) {
                final int time = Math.max(ConnectionsManager.getInstance(account).getCurrentTime(), maxDate);
                MessagesStorage.getInstance(account).createTaskForSecretChat(chat.id, maxDate, time, 0, null);
            }
        } else if (maxId > 0 && maxId != Integer.MAX_VALUE) {
            NotificationsController.getInstance(account).processReadMessages(null, dialogId, 0, maxId, false);
            final MessagesStorage storage = MessagesStorage.getInstance(account);
            storage.getStorageQueue().postRunnable(() -> {
                try {
                    storage.getDatabase().executeFast(String.format(Locale.US, "DELETE FROM unread_push_messages WHERE uid = %d AND mid <= %d", dialogId, maxId)).stepThis().dispose();
                } catch (Exception e) {
                    FileLog.e("ArcGhostRead.leaveUnread", e);
                }
            });
        }
        return true;
    }

    public static void onDialogDeleted(int account, long dialogId) {
        if (index.isEmpty()) {
            return;
        }
        final long userId = userId(account);
        boolean changed = false;
        synchronized (lock) {
            for (Key key : index.keySet()) {
                if (key.dialogId == dialogId && key.userId == userId) {
                    remove(key);
                    changed = true;
                }
            }
        }
        if (changed) {
            notifyChanged(account, dialogId);
        }
    }

    // endregion

    // region real reads

    /** A chat with messages read in ghost mode is open while reads are allowed: the server is told now. UI thread. */
    public static void onChatViewed(int account, long dialogId, long topicId) {
        if (index.isEmpty() || isReadBlocked(dialogId)) {
            return;
        }
        final long userId = userId(account);
        final boolean withTopics = topicId == 0 && !hasOwnTopics(account, dialogId);
        for (Key key : index.keySet()) {
            if (key.dialogId == dialogId && key.userId == userId && (key.topicId == topicId || withTopics)) {
                readOnServer(account, key);
            }
        }
    }

    private static void readOnServer(int account, Key key) {
        final GhostRead row = index.get(key);
        if (row == null) {
            return;
        }
        final long dialogId = row.dialogId;
        final long topicId = row.topicId;
        final long now = System.currentTimeMillis();
        final Long last = requested.get(key);
        if (last != null && Math.abs(now - last) < RETRY_DELAY) {
            return;
        }
        requested.put(key, now);

        final MessagesController controller = MessagesController.getInstance(account);
        final TLObject request;
        if (DialogObject.isEncryptedDialog(dialogId)) {
            final TLRPC.EncryptedChat chat = controller.getEncryptedChat(DialogObject.getEncryptedChatId(dialogId));
            if (!(chat instanceof TLRPC.TL_encryptedChat) || chat.auth_key == null || chat.auth_key.length <= 1) {
                return;
            }
            final TLRPC.TL_messages_readEncryptedHistory req = new TLRPC.TL_messages_readEncryptedHistory();
            req.peer = new TLRPC.TL_inputEncryptedChat();
            req.peer.chat_id = chat.id;
            req.peer.access_hash = chat.access_hash;
            req.max_date = row.date;
            request = req;
        } else {
            final TLRPC.InputPeer peer = controller.getInputPeer(dialogId);
            if (topicId != 0 && controller.isMonoForum(dialogId)) {
                final TLRPC.TL_messages_readSavedHistory req = new TLRPC.TL_messages_readSavedHistory();
                req.parent_peer = peer;
                req.peer = controller.getInputPeer(topicId);
                req.max_id = row.maxId;
                request = req;
            } else if (topicId != 0) {
                final TLRPC.TL_messages_readDiscussion req = new TLRPC.TL_messages_readDiscussion();
                req.peer = peer;
                req.msg_id = (int) topicId;
                req.read_max_id = row.maxId;
                request = req;
            } else if (peer instanceof TLRPC.TL_inputPeerChannel) {
                final TLRPC.TL_channels_readHistory req = new TLRPC.TL_channels_readHistory();
                req.channel = controller.getInputChannel(-dialogId);
                req.max_id = row.maxId;
                request = req;
            } else {
                final TLRPC.TL_messages_readHistory req = new TLRPC.TL_messages_readHistory();
                req.peer = peer;
                req.max_id = row.maxId;
                request = req;
            }
        }
        // the mark itself is removed in wrap()
        ConnectionsManager.getInstance(account).sendRequest(request, (response, error) -> {
            if (error == null && response instanceof TLRPC.TL_messages_affectedMessages res) {
                controller.processNewDifferenceParams(-1, res.pts, -1, res.pts_count);
            }
        });
    }

    /** The server counts everything up to maxId as read. */
    private static void onRead(int account, long dialogId, long topicId, int maxId) {
        if (maxId <= 0) {
            return;
        }
        loadIndex();
        final Key key = new Key(userId(account), dialogId, topicId);
        boolean changed;
        synchronized (lock) {
            confirmed.merge(key, maxId, Math::max);
            changed = trim(account, key, maxId);
            if (topicId == 0 && !index.isEmpty() && !hasOwnTopics(account, dialogId)) {
                for (Key other : index.keySet()) {
                    if (other.dialogId == dialogId && other.userId == key.userId && other.topicId != 0) {
                        final GhostRead row = index.get(other);
                        if (row != null && row.maxId <= maxId) {
                            remove(other);
                            changed = true;
                        }
                    }
                }
            }
        }
        if (changed) {
            notifyChanged(account, dialogId);
        }
    }

    private static void onEncryptedRead(int account, long dialogId, int maxDate) {
        loadIndex();
        final Key key = new Key(userId(account), dialogId, 0);
        synchronized (lock) {
            final GhostRead row = index.get(key);
            if (row == null || row.date > maxDate) {
                return;
            }
            remove(key);
        }
        notifyChanged(account, dialogId);
    }

    private static boolean trim(int account, Key key, int maxId) {
        final GhostRead old = index.get(key);
        if (old == null || maxId <= old.fromId) {
            return false;
        }
        if (maxId >= old.maxId) {
            remove(key);
            return true;
        }
        final GhostRead row = copy(old);
        row.fromId = maxId;
        row.count = Math.min(old.count, old.maxId - maxId);
        put(key, row);
        recount(account, key, row);
        return true;
    }

    /** A part of the range was really read; only the local messages can tell how many are left. */
    private static void recount(int account, Key key, GhostRead row) {
        final MessagesStorage storage = MessagesStorage.getInstance(account);
        storage.getStorageQueue().postRunnable(() -> {
            int count = 0;
            SQLiteCursor cursor = null;
            try {
                if (row.topicId == 0) {
                    cursor = storage.getDatabase().queryFinalized(String.format(Locale.US, "SELECT COUNT(mid) FROM messages_v2 WHERE uid = %d AND mid > %d AND mid <= %d AND out = 0", row.dialogId, row.fromId, row.maxId));
                } else {
                    cursor = storage.getDatabase().queryFinalized(String.format(Locale.US, "SELECT COUNT(mid) FROM messages_topics WHERE uid = %d AND topic_id = %d AND mid > %d AND mid <= %d AND out = 0", row.dialogId, row.topicId, row.fromId, row.maxId));
                }
                if (cursor.next()) {
                    count = cursor.intValue(0);
                }
            } catch (Exception e) {
                FileLog.e("ArcGhostRead.recount", e);
                return;
            } finally {
                if (cursor != null) {
                    cursor.dispose();
                }
            }
            synchronized (lock) {
                if (count > 0 && count < row.count && index.get(key) == row) {
                    final GhostRead counted = copy(row);
                    counted.count = count;
                    put(key, counted);
                }
            }
        });
    }

    // endregion

    // region server

    /** Requests that read a chat, and requests whose answers carry read counters. */
    public static RequestDelegate wrap(int account, TLObject request, RequestDelegate delegate) {
        final Runnable onRead = readBy(account, request);
        if (onRead != null) {
            return (response, error) -> {
                if (error == null) {
                    try {
                        onRead.run();
                    } catch (Exception e) {
                        FileLog.e("ArcGhostRead.read", e);
                    }
                }
                if (delegate != null) {
                    delegate.run(response, error);
                }
            };
        }
        if (delegate == null || !hasCounters(request)) {
            return delegate;
        }
        return (response, error) -> {
            try {
                patch(account, request, response);
            } catch (Exception e) {
                FileLog.e("ArcGhostRead.patch", e);
            }
            delegate.run(response, error);
        };
    }

    private static Runnable readBy(int account, TLObject request) {
        if (request instanceof TLRPC.TL_messages_readHistory req) {
            final long dialogId = DialogObject.getPeerDialogId(req.peer);
            final int maxId = req.max_id;
            return () -> onRead(account, dialogId, 0, maxId);
        } else if (request instanceof TLRPC.TL_channels_readHistory req) {
            final long dialogId = -req.channel.channel_id;
            final int maxId = req.max_id;
            return () -> onRead(account, dialogId, 0, maxId);
        } else if (request instanceof TLRPC.TL_messages_readDiscussion req) {
            final long dialogId = DialogObject.getPeerDialogId(req.peer);
            final int topicId = req.msg_id;
            final int maxId = req.read_max_id;
            return () -> onRead(account, dialogId, topicId, maxId);
        } else if (request instanceof TLRPC.TL_messages_readSavedHistory req) {
            final long dialogId = DialogObject.getPeerDialogId(req.parent_peer);
            final long topicId = DialogObject.getPeerDialogId(req.peer);
            final int maxId = req.max_id;
            return () -> onRead(account, dialogId, topicId, maxId);
        } else if (request instanceof TLRPC.TL_messages_readEncryptedHistory req) {
            final long dialogId = DialogObject.makeEncryptedDialogId(req.peer.chat_id);
            final int maxDate = req.max_date;
            return () -> onEncryptedRead(account, dialogId, maxDate);
        }
        return null;
    }

    private static boolean hasCounters(TLObject request) {
        return request instanceof TLRPC.TL_messages_getDialogs ||
                request instanceof TLRPC.TL_messages_getPinnedDialogs ||
                request instanceof TLRPC.TL_messages_getPeerDialogs ||
                request instanceof TLRPC.TL_updates_getChannelDifference ||
                request instanceof TLRPC.TL_channels_getFullChannel ||
                request instanceof TL_forum.TL_messages_getForumTopics ||
                request instanceof TL_forum.TL_messages_getForumTopicsByID ||
                request instanceof TLRPC.TL_messages_getSavedDialogs saved && saved.parent_peer != null ||
                request instanceof TLRPC.TL_messages_getSavedDialogsByID savedById && savedById.parent_peer != null;
    }

    private static void patch(int account, TLObject request, TLObject response) {
        if (response == null) {
            return;
        }
        loadIndex();
        if (index.isEmpty()) {
            return;
        }
        if (response instanceof TLRPC.messages_Dialogs res) {
            patchDialogs(account, res.dialogs, res.messages);
        } else if (response instanceof TLRPC.TL_messages_peerDialogs res) {
            patchDialogs(account, res.dialogs, res.messages);
        } else if (response instanceof TLRPC.TL_updates_channelDifferenceTooLong res) {
            if (res.dialog != null) {
                patchDialog(account, res.dialog, res.messages);
            }
        } else if (response instanceof TLRPC.TL_messages_chatFull res) {
            final TLRPC.ChatFull full = res.full_chat;
            if (full != null) {
                final GhostRead row = readAndFind(account, -full.id, 0, full.read_inbox_max_id);
                if (row != null) {
                    full.read_inbox_max_id = row.maxId;
                    full.unread_count = Math.max(0, full.unread_count - row.count);
                }
            }
        } else if (response instanceof TLRPC.TL_messages_forumTopics res) {
            final TLRPC.InputPeer peer = request instanceof TL_forum.TL_messages_getForumTopics req ? req.peer
                    : request instanceof TL_forum.TL_messages_getForumTopicsByID byId ? byId.peer : null;
            if (peer != null) {
                patchTopics(account, DialogObject.getPeerDialogId(peer), res.topics, res.messages);
            }
        } else if (response instanceof TLRPC.messages_SavedDialogs res) {
            final TLRPC.InputPeer parent = request instanceof TLRPC.TL_messages_getSavedDialogs req ? req.parent_peer
                    : request instanceof TLRPC.TL_messages_getSavedDialogsByID byId ? byId.parent_peer : null;
            if (parent != null) {
                final long dialogId = DialogObject.getPeerDialogId(parent);
                if (res instanceof TLRPC.TL_messages_savedDialogs all) {
                    patchSavedDialogs(account, dialogId, all.dialogs, all.messages);
                } else if (res instanceof TLRPC.TL_messages_savedDialogsSlice slice) {
                    patchSavedDialogs(account, dialogId, slice.dialogs, slice.messages);
                }
            }
        }
    }

    private static void patchSavedDialogs(int account, long dialogId, ArrayList<TLRPC.savedDialog> dialogs, ArrayList<TLRPC.Message> messages) {
        for (int i = 0; dialogs != null && i < dialogs.size(); i++) {
            if (dialogs.get(i) instanceof TLRPC.TL_monoForumDialog topic) {
                final int[] read = patchTopic(account, dialogId, DialogObject.getPeerDialogId(topic.peer), topic.read_inbox_max_id, topic.unread_count, topic.top_message, messages);
                if (read != null) {
                    topic.read_inbox_max_id = read[0];
                    topic.unread_count = read[1];
                }
            }
        }
    }

    private static void patchDialogs(int account, ArrayList<TLRPC.Dialog> dialogs, ArrayList<TLRPC.Message> messages) {
        for (int i = 0; dialogs != null && i < dialogs.size(); i++) {
            final TLRPC.Dialog dialog = dialogs.get(i);
            if (dialog instanceof TLRPC.TL_dialog && dialog.peer != null) {
                patchDialog(account, dialog, messages);
            }
        }
    }

    private static void patchDialog(int account, TLRPC.Dialog dialog, ArrayList<TLRPC.Message> messages) {
        final long dialogId = DialogObject.getPeerDialogId(dialog.peer);
        final GhostRead row = readAndFind(account, dialogId, 0, dialog.read_inbox_max_id);
        if (row != null) {
            dialog.unread_count = unreadAfter(row, dialogId, dialog.unread_count, dialog.top_message, dialog.peer.channel_id != 0, messages);
            dialog.read_inbox_max_id = row.maxId;
        }
        if (dialog.unread_count > 0 && !hasOwnTopics(account, dialogId)) {
            // the counter of the chat includes the topics that were read in ghost mode one by one
            final long userId = userId(account);
            for (GhostRead topic : index.values()) {
                if (topic.dialogId == dialogId && topic.userId == userId && topic.topicId != 0 && topic.maxId > dialog.read_inbox_max_id) {
                    dialog.unread_count = Math.max(0, dialog.unread_count - topic.count);
                }
            }
        }
    }

    private static void patchTopics(int account, long dialogId, ArrayList<TLRPC.TL_forumTopic> topics, ArrayList<TLRPC.Message> messages) {
        for (int i = 0; topics != null && i < topics.size(); i++) {
            final TLRPC.TL_forumTopic topic = topics.get(i);
            if (topic != null && !(topic instanceof TLRPC.TL_forumTopicDeleted)) {
                final int[] read = patchTopic(account, dialogId, topic.id, topic.read_inbox_max_id, topic.unread_count, topic.top_message, messages);
                if (read != null) {
                    topic.read_inbox_max_id = read[0];
                    topic.unread_count = read[1];
                }
            }
        }
    }

    /** Returns the corrected last read message and unread counter, or null when they are right. */
    private static int[] patchTopic(int account, long dialogId, long topicId, int readMaxId, int unread, int topMessage, ArrayList<TLRPC.Message> messages) {
        final GhostRead row = readAndFind(account, dialogId, topicId, readMaxId);
        int[] read = null;
        if (row != null) {
            read = new int[]{row.maxId, unreadAfter(row, dialogId, unread, topMessage, true, messages)};
        }
        // the whole chat was read in ghost mode, together with this topic
        final GhostRead chat = hasOwnTopics(account, dialogId) ? null : index.get(new Key(userId(account), dialogId, 0));
        final int known = read != null ? read[0] : readMaxId;
        if (chat != null && chat.maxId > known) {
            final int left = read != null ? read[1] : unread;
            read = new int[]{chat.maxId, chat.maxId >= topMessage ? 0 : Math.min(left, topMessage - chat.maxId)};
        }
        return read;
    }

    private static int unreadAfter(GhostRead row, long dialogId, int unread, int topMessage, boolean consecutiveIds, ArrayList<TLRPC.Message> messages) {
        if (unread <= 0 || row.maxId >= topMessage) {
            return 0;
        }
        int left = Math.max(0, unread - row.count);
        if (consecutiveIds) {
            left = Math.min(left, topMessage - row.maxId);
        }
        if (left == 0 && isIncoming(dialogId, topMessage, messages)) {
            // the last message came after the ghost read, so at least that one is unread
            left = 1;
        }
        return left;
    }

    private static boolean isIncoming(long dialogId, int messageId, ArrayList<TLRPC.Message> messages) {
        for (int i = 0; messages != null && i < messages.size(); i++) {
            final TLRPC.Message message = messages.get(i);
            if (message.id == messageId && MessageObject.getDialogId(message) == dialogId) {
                return !message.out;
            }
        }
        return false;
    }

    private static GhostRead readAndFind(int account, long dialogId, long topicId, int readMaxId) {
        final Key key = new Key(userId(account), dialogId, topicId);
        if (index.get(key) == null) {
            return null;
        }
        onRead(account, dialogId, topicId, readMaxId);
        return index.get(key);
    }

    /** Another device has read the chat, or a part of it. */
    public static void onUpdate(int account, TL_update.TL_updateReadHistoryInbox update) {
        // updates without pts are made by the client itself from an answer that is already corrected
        if (update.pts != 0) {
            onRead(account, DialogObject.getPeerDialogId(update.peer), update.top_msg_id, update.max_id);
        }
    }

    /** Another device has read the channel, or a part of it; what was read here in ghost mode stays read. */
    public static void onUpdate(int account, TL_update.TL_updateReadChannelInbox update) {
        loadIndex();
        final long dialogId = -update.channel_id;
        final Key key = new Key(userId(account), dialogId, 0);
        final GhostRead before = index.get(key);
        if (update.pts == 0 && (before == null || update.max_id >= before.maxId)) {
            return;
        }
        onRead(account, dialogId, 0, update.max_id);
        final GhostRead row = index.get(key);
        if (row != null) {
            update.max_id = row.maxId;
            update.still_unread_count = Math.max(0, update.still_unread_count - row.count);
        }
    }

    public static void onUpdate(int account, TL_update.TL_updateReadChannelDiscussionInbox update) {
        onRead(account, -update.channel_id, update.top_msg_id, update.read_max_id);
    }

    public static void onUpdate(int account, TL_update.TL_updateReadMonoForumInbox update) {
        onRead(account, -update.channel_id, DialogObject.getPeerDialogId(update.saved_peer_id), update.read_max_id);
    }

    // endregion

    private static void loadIndex() {
        if (indexLoaded) {
            return;
        }
        synchronized (lock) {
            if (indexLoaded) {
                return;
            }
            try {
                for (GhostRead row : ArcData.getGhostReadDao().getAll()) {
                    index.put(new Key(row.userId, row.dialogId, row.topicId), row);
                }
                indexLoaded = true;
            } catch (Exception e) {
                FileLog.e("ArcGhostRead.loadIndex", e);
            }
        }
    }

    // put() and remove() are called under the lock, so the table gets the changes in the same order

    private static void put(Key key, GhostRead row) {
        index.put(key, row);
        Utilities.globalQueue.postRunnable(() -> {
            try {
                ArcData.getGhostReadDao().insert(row);
            } catch (Exception e) {
                FileLog.e("ArcGhostRead.put", e);
            }
        });
    }

    private static void remove(Key key) {
        index.remove(key);
        requested.remove(key);
        Utilities.globalQueue.postRunnable(() -> {
            try {
                ArcData.getGhostReadDao().delete(key.userId, key.dialogId, key.topicId);
            } catch (Exception e) {
                FileLog.e("ArcGhostRead.remove", e);
            }
        });
    }

    private static GhostRead copy(GhostRead row) {
        final GhostRead copy = new GhostRead();
        copy.userId = row.userId;
        copy.dialogId = row.dialogId;
        copy.topicId = row.topicId;
        copy.fromId = row.fromId;
        copy.maxId = row.maxId;
        copy.count = row.count;
        copy.date = row.date;
        return copy;
    }

    private static long userId(int account) {
        return UserConfig.getInstance(account).getClientUserId();
    }

    /** Redraws the chat list and the open chat; dialogId is 0 when any chat could have changed. */
    private static void notifyChanged(int account, long dialogId) {
        AndroidUtilities.runOnUIThread(() -> {
            final NotificationCenter center = NotificationCenter.getInstance(account);
            center.postNotificationName(ArcConstants.GHOST_READ_NOTIFICATION, dialogId);
            center.postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_READ_DIALOG_MESSAGE);
        });
    }
}
