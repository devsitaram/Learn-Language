package com.learn.deutsch.features.words.vocabulary

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

data class ImportedVocabularyEntry(
    val word: String,
    val meaning: String = "",
    val nepali: String = "",
    val article: String = "",
    val wordType: String = "",
    val plural: String = "",
    val infinitive: String = "",
    val preterite: String = "",
    val participleII: String = "",
    val example: String = "",
    val exampleEnglish: String = "",
    val exampleNepali: String = "",
    val category: String = "",
    val learningStatus: String = "NEW",
    val favorite: Boolean = false,
    val created: Long? = null,
)

data class ImportProgress(
    val finished: Int,
    val total: Int,
    val filename: String,
    val fraction: Float = finished.toFloat() / total.coerceAtLeast(1),
)

class UnsupportedVocabularyFileException(filename: String, extension: String) :
    IllegalArgumentException("$filename: .$extension files are not supported yet.")

/** Conservative parser: translations are copied only from explicit tabular columns. */
internal object VocabularyImportParser {
    private val stopWords = setOf(
        "aber", "als", "am", "an", "auch", "auf", "aus", "bei", "bin", "bis", "bist", "das",
        "dass", "dem", "den", "der", "des", "die", "dies", "diese", "dieser", "doch", "du",
        "durch", "ein", "eine", "einem", "einen", "einer", "eines", "er", "es", "für", "hat",
        "haben", "hier", "ich", "im", "in", "ist", "ja", "kein", "mit", "nach", "nicht", "noch",
        "oder", "sein", "sich", "sie", "sind", "so", "um", "und", "uns", "von", "vor", "war",
        "was", "wie", "wir", "zu", "zum", "zur",
    )
    private val wordPattern = Regex("[A-Za-zÄÖÜäöüß]{2,40}")

    fun parse(text: String, commaDelimited: Boolean = false): List<ImportedVocabularyEntry> {
        val structured = mutableListOf<ImportedVocabularyEntry>()
        val articleLines = mutableListOf<ImportedVocabularyEntry>()
        val looseText = StringBuilder()
        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim().trimStart('-', '*', '•').trim()
            if (line.isEmpty()) return@forEach
            val columns = when {
                '\t' in line -> line.split('\t').map(String::trim)
                '|' in line -> line.split('|').map(String::trim)
                ';' in line -> line.split(';').map(String::trim)
                commaDelimited -> splitCsvLine(line)
                else -> listOf(line)
            }
            if (columns.size > 1 && columns[0].isNotBlank()) {
                if (columns[0].equals("German", ignoreCase = true) || columns[0].equals("Deutsch", ignoreCase = true)) {
                    return@forEach
                }
                val (article, word) = splitArticle(columns[0])
                structured += ImportedVocabularyEntry(
                    word = word,
                    meaning = columns.getOrElse(1) { "" },
                    nepali = columns.getOrElse(2) { "" },
                    article = columns.getOrElse(4) { "" }.ifBlank { article },
                    wordType = columns.getOrElse(3) { "" },
                    plural = columns.getOrElse(5) { "" },
                    infinitive = columns.getOrElse(6) { "" },
                    preterite = columns.getOrElse(7) { "" },
                    participleII = columns.getOrElse(8) { "" },
                    example = columns.getOrElse(9) { "" },
                    exampleEnglish = columns.getOrElse(10) { "" },
                    exampleNepali = columns.getOrElse(11) { "" },
                    category = columns.getOrElse(12) { "" },
                    learningStatus = columns.getOrElse(13) { "NEW" }.uppercase()
                        .takeIf { it in setOf("NEW", "LEARNING", "LEARNED") } ?: "NEW",
                    favorite = columns.getOrElse(14) { "" }.toBooleanStrictOrNull() ?: false,
                    created = columns.getOrElse(15) { "" }.toLongOrNull(),
                )
            } else {
                val (article, nounOrPhrase) = splitArticle(line)
                if (article.isNotBlank() && nounOrPhrase.split(Regex("\\s+")).size <= 5 && !line.matches(Regex(".*[.!?].*"))) {
                    articleLines += ImportedVocabularyEntry(word = nounOrPhrase, article = article)
                } else {
                    looseText.append(line).append('\n')
                }
            }
        }
        val candidates = structured + articleLines + extractTerms(looseText.toString())
        return candidates
            .asSequence()
            .map { it.copy(word = it.word.trim()) }
            .filter { it.word.isNotBlank() }
            .distinctBy { it.word.lowercase() }
            .toList()
    }

    private fun splitCsvLine(line: String): List<String> {
        val columns = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var index = 0
        while (index < line.length) {
            val character = line[index]
            when {
                character == '"' && quoted && line.getOrNull(index + 1) == '"' -> {
                    field.append('"')
                    index++
                }
                character == '"' -> quoted = !quoted
                character == ',' && !quoted -> {
                    columns += field.toString().trim()
                    field.setLength(0)
                }
                else -> field.append(character)
            }
            index++
        }
        columns += field.toString().trim()
        return columns
    }

    private fun extractTerms(text: String): List<ImportedVocabularyEntry> {
        val tokens = wordPattern.findAll(text).map { it.value }
        return tokens
            .filter { it.length >= 3 && it.lowercase() !in stopWords }
            .distinctBy { it.lowercase() }
            .map { ImportedVocabularyEntry(word = it) }
            .toList()
    }

    private fun splitArticle(value: String): Pair<String, String> {
        val match = Regex("^(der|die|das)\\s+(.+)$", RegexOption.IGNORE_CASE).matchEntire(value)
            ?: return "" to value
        return match.groupValues[1].lowercase() to match.groupValues[2]
    }
}

class VocabularyFileImporter(private val context: Context) {
    suspend fun extract(
        uris: List<Uri>,
        onProgress: (ImportProgress) -> Unit,
    ): Pair<List<ImportedVocabularyEntry>, List<String>> = withContext(Dispatchers.IO) {
        val entries = mutableListOf<ImportedVocabularyEntry>()
        val errors = mutableListOf<String>()
        uris.forEachIndexed { index, uri ->
            val name = displayName(uri)
            val extension = name.substringAfterLast('.', "").lowercase()
            onProgress(ImportProgress(index, uris.size, name, index.toFloat() / uris.size))
            try {
                val content = extractText(uri, extension) { fileFraction ->
                    onProgress(ImportProgress(index, uris.size, name, (index + fileFraction) / uris.size))
                }
                entries += VocabularyImportParser.parse(content, commaDelimited = extension == "csv")
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: UnsupportedVocabularyFileException) {
                errors += exception.message ?: name
            } catch (exception: Exception) {
                errors += "$name: ${exception.localizedMessage ?: "Could not read this file."}"
            }
            onProgress(ImportProgress(index + 1, uris.size, name, (index + 1f) / uris.size))
        }
        entries.distinctBy { it.word.lowercase() } to errors
    }

    private suspend fun extractText(uri: Uri, extension: String, onProgress: (Float) -> Unit): String = when (extension) {
        "txt", "csv", "tsv" -> readText(uri)
        "docx" -> readZipEntry(uri, "word/document.xml")
            .replace(Regex("<w:tab[^>]*/>"), "\t")
            .replace(Regex("</w:p>"), "\n")
            .replace(Regex("<[^>]+>"), "")
            .xmlUnescape()
        "xlsx" -> readSpreadsheet(uri)
        "pdf" -> readPdf(uri, onProgress)
        "jpg", "jpeg", "png", "webp" -> recognizeImage(uri).also { onProgress(1f) }
        "doc", "xls" -> throw UnsupportedVocabularyFileException(displayName(uri), extension)
        else -> throw UnsupportedVocabularyFileException(displayName(uri), extension.ifBlank { "unknown" })
    }

    private fun readText(uri: Uri): String =
        context.contentResolver.openInputStream(uri)?.use { String(it.readLimited(MAX_FILE_BYTES), Charsets.UTF_8) }
            ?: error("The selected file could not be opened.")

    private fun readZipEntry(uri: Uri, entryName: String): String {
        val stream = context.contentResolver.openInputStream(uri) ?: error("The selected file could not be opened.")
        return stream.use { input ->
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.name == entryName) {
                        val output = ByteArrayOutputStream()
                        zip.readLimitedInto(output, MAX_FILE_BYTES)
                        return output.toString(Charsets.UTF_8.name())
                    }
                }
                error("This document does not contain readable text.")
            }
        }
    }

    private fun readSpreadsheet(uri: Uri): String {
        val stream = context.contentResolver.openInputStream(uri) ?: error("The selected file could not be opened.")
        val entries = mutableMapOf<String, String>()
        stream.use { input ->
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.name == "xl/sharedStrings.xml" || entry.name == "xl/worksheets/sheet1.xml") {
                        val output = ByteArrayOutputStream()
                        zip.readLimitedInto(output, MAX_FILE_BYTES)
                        entries[entry.name] = output.toString(Charsets.UTF_8.name())
                    }
                }
            }
        }
        val shared = Regex("<si\\b[^>]*>(.*?)</si>", setOf(RegexOption.DOT_MATCHES_ALL))
            .findAll(entries["xl/sharedStrings.xml"].orEmpty())
            .map { match ->
                Regex("<t\\b[^>]*>(.*?)</t>", setOf(RegexOption.DOT_MATCHES_ALL))
                    .findAll(match.groupValues[1]).joinToString("") { it.groupValues[1].xmlUnescape() }
            }.toList()
        val sheet = entries["xl/worksheets/sheet1.xml"] ?: error("This spreadsheet has no readable first sheet.")
        val rows = sortedMapOf<Int, MutableMap<Int, String>>()
        Regex("<c\\b([^>]*)>(.*?)</c>", setOf(RegexOption.DOT_MATCHES_ALL)).findAll(sheet).forEach { cell ->
            val address = Regex("\\br=\"([A-Z]+)(\\d+)\"").find(cell.groupValues[1]) ?: return@forEach
            val row = address.groupValues[2].toIntOrNull() ?: return@forEach
            val column = address.groupValues[1].fold(0) { acc, c -> acc * 26 + (c - 'A' + 1) } - 1
            val raw = Regex("<v\\b[^>]*>(.*?)</v>", setOf(RegexOption.DOT_MATCHES_ALL))
                .find(cell.groupValues[2])?.groupValues?.get(1)?.xmlUnescape().orEmpty()
            val value = if (Regex("\\bt=\"s\"").containsMatchIn(cell.groupValues[1])) {
                shared.getOrNull(raw.toIntOrNull() ?: -1).orEmpty()
            } else if (raw.isNotBlank()) raw
            else Regex("<t\\b[^>]*>(.*?)</t>", setOf(RegexOption.DOT_MATCHES_ALL))
                .findAll(cell.groupValues[2]).joinToString("") { it.groupValues[1].xmlUnescape() }
            rows.getOrPut(row) { sortedMapOf() }[column] = value
        }
        return rows.values.joinToString("\n") { row ->
            val lastColumn = row.keys.maxOrNull() ?: return@joinToString ""
            (0..lastColumn).joinToString("\t") { row[it].orEmpty() }
        }
    }

    private suspend fun readPdf(uri: Uri, onProgress: (Float) -> Unit): String {
        val descriptor = context.contentResolver.openFileDescriptor(uri, "r")
            ?: error("The selected PDF could not be opened.")
        return descriptor.use { fd ->
            PdfRenderer(fd).use { renderer ->
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                try {
                    buildString {
                        for (index in 0 until renderer.pageCount) {
                            renderer.openPage(index).use { page ->
                                val scale = minOf(1f, 1600f / maxOf(page.width, page.height))
                                val width = (page.width * scale).toInt().coerceAtLeast(1)
                                val height = (page.height * scale).toInt().coerceAtLeast(1)
                                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                                try {
                                    val matrix = Matrix().apply { setScale(scale, scale) }
                                    page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    append(recognizer.process(InputImage.fromBitmap(bitmap, 0)).await().text).append('\n')
                                } finally {
                                    bitmap.recycle()
                                }
                            }
                            onProgress((index + 1f) / renderer.pageCount.coerceAtLeast(1))
                        }
                    }
                } finally {
                    recognizer.close()
                }
            }
        }
    }

    private suspend fun recognizeImage(uri: Uri): String {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            val image = InputImage.fromFilePath(context, uri)
            recognizer.process(image).await().text
        } finally {
            recognizer.close()
        }
    }

    private fun displayName(uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: uri.lastPathSegment ?: "Vocabulary file"

    private fun String.xmlUnescape(): String = replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&amp;", "&")

    private fun java.io.InputStream.readLimited(maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        readLimitedInto(output, maxBytes)
        return output.toByteArray()
    }

    private fun java.io.InputStream.readLimitedInto(output: ByteArrayOutputStream, maxBytes: Int) {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            total += read
            require(total <= maxBytes) { "The selected document is larger than 20 MB." }
            output.write(buffer, 0, read)
        }
    }

    private companion object {
        const val MAX_FILE_BYTES = 20 * 1024 * 1024
    }
}
