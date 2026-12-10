package com.learn.deutsch.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.learn.deutsch.utils.core.Language
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration.Companion.days

/**
 * A saved word or phrase with its details (filled in by the AI after saving; empty until then).
 * [box] is the Leitner box: 0 = new or forgotten, each "Know" moves it up one. [due] is when the
 * card should be reviewed next (epoch ms).
 */
@Entity(tableName = "vocab", indices = [Index(value = ["word", "language"], unique = true)])
data class VocabCard(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val word: String,
    val language: Language,
    val meaning: String = "",
    val article: String = "",
    val plural: String = "",
    val pronunciation: String = "",
    val example: String = "",
    val box: Int = 0,
    val due: Long,
    val created: Long,
)

/** Days until the next review after "Know" in box 1, 2, 3, … (the last one repeats). */
val SRS_DAYS = intArrayOf(1, 2, 4, 8, 16, 32, 64)

/**
 * Spaced repetition (Leitner): "Know" moves the card up a box and schedules it SRS_DAYS later;
 * "Don't know" sends it back to box 0, due again right away.
 */
fun VocabCard.reviewed(known: Boolean, now: Long): VocabCard =
    if (known) {
        val next = (box + 1).coerceAtMost(SRS_DAYS.size)
        copy(box = next, due = now + SRS_DAYS[next - 1].days.inWholeMilliseconds)
    } else {
        copy(box = 0, due = now)
    }

@Dao
interface VocabDao {
    @Query("SELECT * FROM vocab ORDER BY created DESC")
    fun all(): Flow<List<VocabCard>>

    /** Cards to review now, longest overdue first. */
    @Query("SELECT * FROM vocab WHERE due <= :now ORDER BY due")
    suspend fun due(now: Long): List<VocabCard>

    @Query("SELECT COUNT(*) FROM vocab WHERE due <= :now")
    suspend fun countDue(now: Long): Int

    /** Returns -1 when the same word (same language) is already saved. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(card: VocabCard): Long

    @Update
    suspend fun update(card: VocabCard)

    @Query("SELECT * FROM vocab WHERE id = :id")
    suspend fun get(id: Long): VocabCard?

    @Query("DELETE FROM vocab WHERE id = :id")
    suspend fun delete(id: Long)
}

/** v1 → v2: adds the vocab table; history is kept. Must match what Room generates for [VocabCard]. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `vocab` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`word` TEXT NOT NULL, `language` TEXT NOT NULL, `meaning` TEXT NOT NULL, `article` TEXT NOT NULL, " +
                "`plural` TEXT NOT NULL, `pronunciation` TEXT NOT NULL, `example` TEXT NOT NULL, " +
                "`box` INTEGER NOT NULL, `due` INTEGER NOT NULL, `created` INTEGER NOT NULL)"
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_vocab_word_language` ON `vocab` (`word`, `language`)")
    }
}
