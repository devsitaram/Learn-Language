package com.learn.deutsch.database

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import com.learn.deutsch.core.Language
import kotlinx.coroutines.flow.Flow

/**
 * One saved translation: what the user entered ([original] in [sourceLang]) plus the text in
 * all three languages. Room stores [sourceLang] by its enum name.
 */
@Entity(tableName = "history")
data class HistoryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val original: String,
    val sourceLang: Language,
    val english: String,
    val german: String,
    val nepali: String,
    val timestamp: Long,
    val favorite: Boolean = false,
) {
    fun textFor(lang: Language) = when (lang) {
        Language.ENGLISH -> english
        Language.GERMAN -> german
        Language.NEPALI -> nepali
    }
}

/** History queries. The Flow re-emits by itself whenever the table changes. */
@Dao
interface HistoryDao {
    /** Searches every text column (SQLite LIKE: case-insensitive for ASCII letters), newest first. */
    @Query(
        """SELECT * FROM history
           WHERE (:query = '' OR original LIKE '%' || :query || '%' OR english LIKE '%' || :query || '%'
                  OR german LIKE '%' || :query || '%' OR nepali LIKE '%' || :query || '%')
             AND (:favoritesOnly = 0 OR favorite = 1)
           ORDER BY timestamp DESC"""
    )
    fun search(query: String, favoritesOnly: Boolean): Flow<List<HistoryEntry>>

    @Insert
    suspend fun insert(entry: HistoryEntry): Long

    @Query("UPDATE history SET original = :original, english = :english, german = :german, nepali = :nepali, timestamp = :timestamp WHERE id = :id")
    suspend fun updateTexts(id: Long, original: String, english: String, german: String, nepali: String, timestamp: Long)

    @Query("UPDATE history SET favorite = NOT favorite WHERE id = :id")
    suspend fun toggleFavorite(id: Long)

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM history")
    suspend fun deleteAll()
}

/** Schema version 1. When [HistoryEntry] changes, bump the version and add a Migration. */
@Database(entities = [HistoryEntry::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun historyDao(): HistoryDao
}
