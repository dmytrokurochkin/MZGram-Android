package org.mzgram.arc.database.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import org.mzgram.arc.database.entities.KeptMedia;

import java.util.List;

@Dao
public interface KeptMediaDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insert(KeptMedia media);

    /** Every row, without the media itself. */
    @Query("SELECT userId, dialogId, messageId, NULL AS mediaSerialized, mediaPath, wiped, date FROM KeptMedia")
    List<KeptMedia> getIndex();

    @Query("SELECT mediaSerialized FROM KeptMedia WHERE userId = :userId AND dialogId = :dialogId AND messageId = :messageId")
    byte[] getMedia(long userId, long dialogId, int messageId);

    @Query("UPDATE KeptMedia SET mediaPath = :mediaPath WHERE userId = :userId AND dialogId = :dialogId AND messageId = :messageId")
    void updatePath(long userId, long dialogId, int messageId, String mediaPath);

    @Query("UPDATE KeptMedia SET wiped = 1 WHERE userId = :userId AND dialogId = :dialogId AND messageId = :messageId")
    void markWiped(long userId, long dialogId, int messageId);

    @Query("DELETE FROM KeptMedia WHERE userId = :userId AND dialogId = :dialogId AND messageId = :messageId")
    void delete(long userId, long dialogId, int messageId);
}
