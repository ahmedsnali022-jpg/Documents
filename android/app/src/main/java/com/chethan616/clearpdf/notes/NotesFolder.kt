package com.chethan616.clearpdf.notes

import android.content.ContentValues
import android.content.Context
import android.provider.MediaStore
import java.io.File

/**
 * The notes as files he can find: every note is written into `Documents/FileBox Notes` on the phone,
 * as Markdown, one file per note. The app keeps its own index and its own copy (that is what it
 * reads), so the folder is a place he can open, copy from or back up, not the app's working state.
 */
internal object NotesFolder {
    const val NAME = "FileBox Notes"

    /** Where they are, as the note's menu shows it. */
    val shown: String get() = "Documents/$NAME"

    private const val RelPath = "${android.os.Environment.DIRECTORY_DOCUMENTS}/$NAME/"

    /** Write [notes] into the folder, each as `<name>.md`, and take away the ones no longer there. */
    fun sync(context: Context, notes: List<Note>) {
        runCatching {
            val resolver = context.contentResolver
            val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val wanted = LinkedHashMap<String, String>()
            for (n in notes) wanted[fileName(n)] = markdown(n)

            // what is in the folder now
            val present = HashMap<String, android.net.Uri>()
            resolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
                "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
                arrayOf("$RelPath%"),
                null,
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                while (c.moveToNext()) {
                    present[c.getString(nameCol)] = android.content.ContentUris.withAppendedId(collection, c.getLong(idCol))
                }
            }

            for ((name, text) in wanted) {
                val bytes = text.toByteArray()
                val uri = present[name]
                if (uri != null) {
                    resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
                } else {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                        put(MediaStore.MediaColumns.MIME_TYPE, "text/markdown")
                        put(MediaStore.MediaColumns.RELATIVE_PATH, RelPath)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    val made = resolver.insert(collection, values) ?: continue
                    resolver.openOutputStream(made, "wt")?.use { it.write(bytes) }
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(made, values, null, null)
                }
            }

            // a note deleted in the app goes from the folder too
            for ((name, uri) in present) if (name !in wanted) runCatching { resolver.delete(uri, null, null) }
        }
    }

    /** The note as a Markdown file: its title, its words, and its items as ticks. */
    private fun markdown(n: Note): String = buildString {
        if (n.title.isNotBlank()) append("# ").append(n.title.trim()).append("\n\n")
        if (n.body.isNotBlank()) append(n.body.trimEnd()).append("\n")
        if (n.items.isNotEmpty()) {
            if (isNotEmpty()) append('\n')
            for (it in n.items) append(if (it.done) "- [x] " else "- [ ] ").append(it.text).append('\n')
        }
    }

    /** A file name from the note's title: readable, safe, and the same every time for the same note. */
    private fun fileName(n: Note): String {
        val base = n.title.trim().ifBlank { n.body.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty() }
            .removePrefix("# ")
            .replace(Regex("""[\\/:*?"<>|\n\r\t]"""), " ")
            .trim()
            .take(60)
            .ifBlank { "Note" }
        return "${base}-${n.id.takeLast(6)}.md"
    }

    /** Where a note's file is, for a screen that wants to show it. */
    fun fileFor(n: Note): String = "$shown/${fileName(n)}"

    /** Whether the folder can be written at all (a phone with no shared storage cannot). */
    fun available(context: Context): Boolean = runCatching {
        File(context.filesDir).exists()
    }.getOrDefault(false)
}
