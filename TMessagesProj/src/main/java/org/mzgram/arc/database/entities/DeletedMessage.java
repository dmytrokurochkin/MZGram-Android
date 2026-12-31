/*
 * This is the source code of MZGram for Android,
 * a fork of Telegram for Android.
 */

package org.mzgram.arc.database.entities;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        indices = {
                @Index(value = {"userId", "dialogId", "messageId"}),
                @Index(value = {"userId", "dialogId", "topicId", "messageId"}),
                @Index(value = {"userId", "dialogId", "replyMessageId", "messageId"}),
                @Index(value = {"userId", "dialogId", "groupedId", "messageId"}),
                @Index(value = {"dialogId"})
        }
)
public class DeletedMessage extends ArcMessageBase {
    @PrimaryKey(autoGenerate = true)
    public long fakeId;
}
