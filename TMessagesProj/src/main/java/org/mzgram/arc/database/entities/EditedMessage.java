
package org.mzgram.arc.database.entities;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        indices = {
                @Index(value = {"userId", "dialogId", "messageId", "entityCreateDate"}),
                @Index(value = {"userId", "entityCreateDate"}),
                @Index(value = {"dialogId", "messageId"})
        }
)
public class EditedMessage extends ArcMessageBase {
    @PrimaryKey(autoGenerate = true)
    public long fakeId;
}
