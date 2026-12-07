package io.github.atomik.keyboard.text

/** The myKbd "Cycle" key: replaces the character before the cursor with its next variant. */
object CharCycle {
    private val groups = listOf(
        "aàáâäãåāæ", "AÀÁÂÄÃÅĀÆ",
        "cçć", "CÇĆ",
        "eèéêëē", "EÈÉÊËĒ",
        "iìíîïī", "IÌÍÎÏĪ",
        "nñ", "NÑ",
        "oòóôöõøōœ", "OÒÓÔÖÕØŌŒ",
        "uùúûüū", "UÙÚÛÜŪ",
        "yýÿ", "YÝŸ",
        "sßš", "SŠ",
        "zž", "ZŽ",
        "?¿", "!¡",
        "$€£¥¢",
        "-–—",
        "'‘’",
        "\"“”«»",
        ".…",
    )

    private val next: Map<Char, Char> = buildMap {
        for (g in groups) for (i in g.indices) put(g[i], g[(i + 1) % g.length])
    }

    fun next(c: Char): Char? = next[c]
}
