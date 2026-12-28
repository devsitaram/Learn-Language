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
import androidx.room.ColumnInfo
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
    @ColumnInfo(defaultValue = "''") val nepali: String = "",
    @ColumnInfo(defaultValue = "''") val wordType: String = "",
    @ColumnInfo(defaultValue = "''") val infinitive: String = "",
    @ColumnInfo(defaultValue = "''") val preterite: String = "",
    @ColumnInfo(defaultValue = "''") val participleII: String = "",
    @ColumnInfo(defaultValue = "''") val exampleEnglish: String = "",
    @ColumnInfo(defaultValue = "''") val exampleNepali: String = "",
    @ColumnInfo(defaultValue = "''") val category: String = "",
    @ColumnInfo(defaultValue = "'NEW'") val learningStatus: String = "NEW",
    @ColumnInfo(defaultValue = "0") val favorite: Boolean = false,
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
        copy(
            box = next,
            due = now + SRS_DAYS[next - 1].days.inWholeMilliseconds,
            learningStatus = if (next == SRS_DAYS.size) "LEARNED" else "LEARNING",
        )
    } else {
        copy(box = 0, due = now, learningStatus = "NEW")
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

    @Query("SELECT * FROM vocab WHERE word = :word COLLATE NOCASE AND language = :language LIMIT 1")
    suspend fun findWord(word: String, language: Language): VocabCard?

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

/** v2 → v3: adds richer personal vocabulary fields without changing existing cards. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `vocab` ADD COLUMN `nepali` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `vocab` ADD COLUMN `wordType` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `vocab` ADD COLUMN `infinitive` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `vocab` ADD COLUMN `preterite` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `vocab` ADD COLUMN `participleII` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `vocab` ADD COLUMN `exampleEnglish` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `vocab` ADD COLUMN `exampleNepali` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `vocab` ADD COLUMN `category` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `vocab` ADD COLUMN `learningStatus` TEXT NOT NULL DEFAULT 'NEW'")
        db.execSQL("ALTER TABLE `vocab` ADD COLUMN `favorite` INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            "UPDATE `vocab` SET `learningStatus` = CASE " +
                "WHEN `box` >= ${SRS_DAYS.size} THEN 'LEARNED' " +
                "WHEN `box` > 0 THEN 'LEARNING' ELSE 'NEW' END"
        )
    }
}
