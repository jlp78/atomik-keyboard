package io.github.atomik.keyboard

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import io.github.atomik.keyboard.decoder.Dictionary
import java.io.File
import kotlin.concurrent.thread

/**
 * Loads the bundled word list off the main thread and keeps the user's learned
 * words in filesDir/user_words.tsv as "word<TAB>count" lines.
 */
object DictionaryRepo {
    private const val TAG = "AtomikDict"
    private const val ASSET = "en_words.tsv"
    private const val USER_FILE = "user_words.tsv"
    private const val MAX_REPLAY = 12

    @Volatile
    var dictionary: Dictionary? = null
        private set

    private var loading = false
    private val learned = LinkedHashMap<String, Int>()
    private var userFile: File? = null
    private var dirty = false

    fun ensureLoaded(context: Context) {
        synchronized(this) {
            if (dictionary != null || loading) return
            loading = true
        }
        val app = context.applicationContext
        thread(name = "atomik-dict") {
            try {
                val d = app.assets.open(ASSET).use { Dictionary.load(it) }
                val file = File(app.filesDir, USER_FILE)
                val counts = readUserFile(file)
                for ((w, n) in counts) repeat(minOf(n, MAX_REPLAY)) { d.learn(w) }
                Handler(Looper.getMainLooper()).post {
                    learned.putAll(counts)
                    userFile = file
                    dictionary = d
                }
                Log.i(TAG, "loaded ${d.size} words, ${counts.size} learned")
            } catch (e: Exception) {
                Log.e(TAG, "dictionary load failed", e)
                synchronized(this) { loading = false }
            }
        }
    }

    /** Call on the main thread. */
    fun learn(word: String) {
        val d = dictionary ?: return
        if (Dictionary.lettersOf(word).length < 2) return
        d.learn(word)
        learned[word] = (learned[word] ?: 0) + 1
        dirty = true
    }

    fun clearLearned(context: Context) {
        learned.clear()
        File(context.applicationContext.filesDir, USER_FILE).delete()
        dirty = false
        synchronized(this) {
            dictionary = null
            loading = false
        }
        ensureLoaded(context)
    }

    fun save() {
        val file = userFile ?: return
        if (!dirty) return
        val snapshot = learned.entries.joinToString("") { "${it.key}\t${it.value}\n" }
        dirty = false
        thread(name = "atomik-dict-save") {
            try {
                val tmp = File(file.parentFile, "$USER_FILE.tmp")
                tmp.writeText(snapshot)
                tmp.renameTo(file)
            } catch (e: Exception) {
                Log.e(TAG, "saving learned words failed", e)
            }
        }
    }

    private fun readUserFile(file: File): Map<String, Int> {
        if (!file.exists()) return emptyMap()
        val out = LinkedHashMap<String, Int>()
        file.forEachLine { line ->
            val tab = line.indexOf('\t')
            if (tab > 0) line.substring(tab + 1).toIntOrNull()?.let { out[line.substring(0, tab)] = it }
        }
        return out
    }
}
