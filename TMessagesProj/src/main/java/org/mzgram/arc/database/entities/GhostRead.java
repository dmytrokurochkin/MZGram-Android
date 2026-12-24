package org.mzgram.arc.database.entities;

import androidx.room.Entity;

/**
 * Messages read in ghost mode, which the server still counts as unread: (fromId, maxId] of a chat,
 * or of one of its topics. In secret chats the ids are negative and run the other way.
 */
@Entity(primaryKeys = {"userId", "dialogId", "topicId"})
public class GhostRead {
    public long userId;
    public long dialogId;
    /** 0 for the whole chat. */
    public long topicId;
    public int fromId;
    public int maxId;
    public int count;
    /** Date of the last read message, for secret chats only. */
    public int date;
}
