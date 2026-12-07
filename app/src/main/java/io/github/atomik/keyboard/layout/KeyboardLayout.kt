package io.github.atomik.keyboard.layout

import io.github.atomik.keyboard.geom.P

enum class KeyKind { LETTER, SPACE, DIGIT, PUNCT, FUNCTION, NAV, SYSTEM }

sealed interface KeyAction {
    data class Text(val text: String) : KeyAction
    data object Space : KeyAction
    data object Backspace : KeyAction
    data object Enter : KeyAction
    data object Tab : KeyAction
    data object Shift : KeyAction
    data object CapsLock : KeyAction
    data object Cycle : KeyAction
    data object ToggleStroke : KeyAction
    data object SwitchIme : KeyAction
    data object HideKeyboard : KeyAction
    data object Settings : KeyAction
    data object ToggleSymbols : KeyAction
    data class Arrow(val direction: Direction) : KeyAction

    enum class Direction { LEFT, RIGHT, UP, DOWN }
}

/**
 * A pointy-top hexagonal key centered at ([x], [y]) in layout units. Split keys
 * (such as "+ -") carry a second action for the lower-right half of the hexagon.
 */
class Key(
    val id: Int,
    val x: Float,
    val y: Float,
    val label: String,
    val action: KeyAction,
    val kind: KeyKind,
    val altLabel: String? = null,
    val altAction: KeyAction? = null,
) {
    val center: P get() = P(x, y)
    val isSplit: Boolean get() = altAction != null
    val letter: Char? = if (kind == KeyKind.LETTER) label[0].lowercaseChar() else null
    val repeatable: Boolean get() = action == KeyAction.Backspace || action is KeyAction.Arrow
}

class KeyboardLayout(val name: String, val keys: List<Key>) {
    val minX: Float = keys.minOf { it.x } - HALF_WIDTH
    val maxX: Float = keys.maxOf { it.x } + HALF_WIDTH
    val minY: Float = keys.minOf { it.y } - HEX_RADIUS
    val maxY: Float = keys.maxOf { it.y } + HEX_RADIUS
    val width: Float get() = maxX - minX
    val height: Float get() = maxY - minY

    val letterKeys: Map<Char, Key> = keys.filter { it.letter != null }.associateBy { it.letter!! }

    /** Nearest-center lookup; on a hex lattice this is exactly the hexagon containing the point. */
    fun keyAt(p: P): Key? {
        var best: Key? = null
        var bestD = Float.MAX_VALUE
        for (k in keys) {
            val dx = k.x - p.x
            val dy = k.y - p.y
            val d = dx * dx + dy * dy
            if (d < bestD) {
                bestD = d; best = k
            }
        }
        return if (bestD <= MAX_HIT_DIST * MAX_HIT_DIST) best else null
    }

    fun nearestLetter(p: P): Key? = letterKeys.values.minByOrNull { it.center.dist(p) }

    /** Split keys divide along the "/" diagonal; the lower-right half selects the alternate. */
    fun isSecondHalf(key: Key, p: P): Boolean =
        key.isSplit && (p.y - key.y) + SPLIT_SLOPE * (p.x - key.x) > 0f

    companion object {
        const val ROW_SPACING = 0.8660254f
        const val HEX_RADIUS = 0.57735026f
        const val HALF_WIDTH = 0.5f
        private const val MAX_HIT_DIST = 0.8f
        private const val SPLIT_SLOPE = 0.57735026f
    }
}
