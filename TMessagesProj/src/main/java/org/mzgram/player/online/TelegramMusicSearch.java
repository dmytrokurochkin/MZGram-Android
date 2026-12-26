package org.mzgram.player.online;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.function.Consumer;

/** Searches audio tracks across Telegram chats and channels using MTProto global music search. */
public final class TelegramMusicSearch {
    private TelegramMusicSearch() {}

    public static int search(int account, String query, int limit, Consumer<ArrayList<OnlineTrack>> callback) {
        if (query == null || query.trim().isEmpty()) {
            AndroidUtilities.runOnUIThread(() -> callback.accept(new ArrayList<>()));
            return -1;
        }
        final TLRPC.TL_messages_searchGlobal req = new TLRPC.TL_messages_searchGlobal();
        req.filter = new TLRPC.TL_inputMessagesFilterMusic();
        req.q = query.trim();
        req.limit = Math.max(1, Math.min(limit, 30));
        req.offset_rate = 0;
        req.offset_id = 0;
        req.offset_peer = new TLRPC.TL_inputPeerEmpty();

        final MessagesController mc = MessagesController.getInstance(account);
        return ConnectionsManager.getInstance(account).sendRequestTyped(req, AndroidUtilities::runOnUIThread, (res, err) -> {
            ArrayList<OnlineTrack> out = new ArrayList<>();
            if (res != null) {
                mc.putUsers(res.users, false);
                mc.putChats(res.chats, false);
                for (TLRPC.Message message : res.messages) {
                    MessageObject msg = new MessageObject(account, message, false, true);
                    TLRPC.Document doc = msg.getDocument();
                    if (doc == null) continue;
                    TLRPC.TL_documentAttributeAudio audio = null;
                    String fileName = "";
                    for (int i = 0; i < doc.attributes.size(); i++) {
                        TLRPC.DocumentAttribute a = doc.attributes.get(i);
                        if (a instanceof TLRPC.TL_documentAttributeAudio) {
                            audio = (TLRPC.TL_documentAttributeAudio) a;
                        } else if (a instanceof TLRPC.TL_documentAttributeFilename) {
                            fileName = a.file_name == null ? "" : a.file_name;
                        }
                    }
                    if (audio == null || audio.voice) continue;
                    String title = audio.title == null ? "" : audio.title.trim();
                    if (title.isEmpty()) title = fileName;
                    if (title.isEmpty()) continue;
                    String artist = audio.performer == null ? "" : audio.performer.trim();
                    String sourceName = resolvePeerTitle(mc, MessageObject.getPeerId(message.peer_id));
                    String id = MessageObject.getPeerId(message.peer_id) + "_" + message.id;
                    out.add(new OnlineTrack(
                            OnlineTrack.SOURCE_TELEGRAM,
                            id,
                            title,
                            artist,
                            sourceName,
                            (int) Math.max(0, audio.duration),
                            "",
                            msg
                    ));
                }
            }
            callback.accept(out);
        });
    }

    public static void cancel(int account, int requestId) {
        if (requestId >= 0) {
            ConnectionsManager.getInstance(account).cancelRequest(requestId, true);
        }
    }

    private static String resolvePeerTitle(MessagesController mc, long dialogId) {
        if (dialogId < 0) {
            TLRPC.Chat chat = mc.getChat(-dialogId);
            if (chat != null && chat.title != null) return chat.title;
        } else if (dialogId > 0) {
            TLRPC.User user = mc.getUser(dialogId);
            if (user != null) {
                String name = (user.first_name == null ? "" : user.first_name)
                        + (user.last_name == null || user.last_name.isEmpty() ? "" : " " + user.last_name);
                return name.trim();
            }
        }
        return "";
    }
}
