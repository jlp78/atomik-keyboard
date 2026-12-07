package io.github.atomik.keyboard.decoder

import java.io.InputStream
import kotlin.math.ln
import kotlin.math.min

/**
 * Word list with frequencies, indexed by first+last letter (for stroke decoding)
 * and sorted by letters (for prefix completion). Not thread-safe: mutate from one thread.
 */
class Dictionary private constructor() {

    class Entry(val word: String, val letters: String, var freq: Double)

    private val byKey = HashMap<String, Entry>()
    private val byEnds = HashMap<Int, MutableList<Entry>>()
    private val sorted = ArrayList<Entry>()
    var maxFreq = 1.0
        private set
    private var learnedBase = 1.0

    val size: Int get() = byKey.size

    fun lookup(word: String): Entry? = byKey[word.lowercase()]

    fun byEnds(first: Char, last: Char): List<Entry> = byEnds[endsKey(first, last)] ?: emptyList()

    fun logPrior(e: Entry): Double = ln(e.freq / maxFreq)

    fun completions(prefix: String, limit: Int): List<Entry> {
        val p = lettersOf(prefix)
        if (p.isEmpty()) return emptyList()
        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid].letters < p) lo = mid + 1 else hi = mid
        }
        val best = ArrayList<Entry>(limit + 1)
        var i = lo
        var scanned = 0
        while (i < sorted.size && scanned < MAX_PREFIX_SCAN && sorted[i].letters.startsWith(p)) {
            val e = sorted[i]
            if (best.size < limit || e.freq > best.last().freq) {
                val at = best.indexOfFirst { it.freq < e.freq }.let { if (it < 0) best.size else it }
                best.add(at, e)
                if (best.size > limit) best.removeAt(best.size - 1)
            }
            i++
            scanned++
        }
        return best
    }

    /** Boosts a word the user committed, adding it if unknown. */
    fun learn(word: String) {
        val letters = lettersOf(word)
        if (letters.isEmpty()) return
        val e = byKey[word.lowercase()]
        if (e != null) {
            e.freq = maxOf(e.freq, min(maxFreq * 0.25, e.freq * 1.5 + learnedBase * 0.1))
        } else {
            insert(Entry(word, letters, learnedBase))
        }
    }

    private fun add(e: Entry) {
        byKey[e.word.lowercase()] = e
        byEnds.getOrPut(endsKey(e.letters.first(), e.letters.last())) { ArrayList() }.add(e)
        if (e.freq > maxFreq) maxFreq = e.freq
    }

    private fun insert(e: Entry) {
        add(e)
        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid].letters < e.letters) lo = mid + 1 else hi = mid
        }
        sorted.add(lo, e)
    }

    companion object {
        private const val MAX_PREFIX_SCAN = 20000
        private const val LEARNED_RANK = 8000

        fun lettersOf(word: String): String =
            buildString { for (c in word.lowercase()) if (c in 'a'..'z') append(c) }

        private fun endsKey(first: Char, last: Char) = (first - 'a') * 32 + (last - 'a')

        fun load(input: InputStream): Dictionary = parse(input.bufferedReader().lineSequence())

        fun parse(lines: Sequence<String>): Dictionary {
            val d = Dictionary()
            for (line in lines) {
                if (line.isEmpty() || line.startsWith("#")) continue
                val tab = line.indexOf('\t')
                if (tab <= 0) continue
                val word = line.substring(0, tab)
                val freq = line.substring(tab + 1).trim().toDoubleOrNull() ?: continue
                val letters = lettersOf(word)
                if (letters.isEmpty() || d.byKey.containsKey(word.lowercase())) continue
                val e = Entry(word, letters, freq)
                d.add(e)
                d.sorted.add(e)
            }
            d.sorted.sortBy { it.letters }
            val byFreq = d.byKey.values.map { it.freq }.sortedDescending()
            d.learnedBase = byFreq.getOrElse(min(LEARNED_RANK, byFreq.size - 1)) { 1.0 }
            return d
        }
    }
}
