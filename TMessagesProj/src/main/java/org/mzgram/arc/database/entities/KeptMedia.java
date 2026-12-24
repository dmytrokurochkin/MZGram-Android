package org.mzgram.arc.database.entities;

import androidx.room.ColumnInfo;
import androidx.room.Entity;

/** View-once or timed media kept by ArcViewOnce; mediaPath is empty until the file is downloaded. */
@Entity(primaryKeys = {"userId", "dialogId", "messageId"})
public class KeptMedia {
    public long userId;
    public long dialogId;
    public int messageId;
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB)
    public byte[] mediaSerialized;
    public String mediaPath;
    /** The media had to be removed from the chat while its file was still loading. */
    public boolean wiped;
    public int date;
}
