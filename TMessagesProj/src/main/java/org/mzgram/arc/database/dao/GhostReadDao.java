package org.mzgram.arc.database.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import org.mzgram.arc.database.entities.GhostRead;

import java.util.List;

@Dao
public interface GhostReadDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insert(GhostRead read);

    @Query("SELECT * FROM GhostRead")
    List<GhostRead> getAll();

    @Query("DELETE FROM GhostRead WHERE userId = :userId AND dialogId = :dialogId AND topicId = :topicId")
    void delete(long userId, long dialogId, long topicId);
}
