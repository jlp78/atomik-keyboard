package io.github.atomik.keyboard.layout

import io.github.atomik.keyboard.layout.KeyAction.Direction

/**
 * Layouts are written as rows of tokens. Each row has a starting x (rows alternate
 * by half a key to form the hex grid). A token containing a space ("+ -") is a split
 * key. Function keys use the symbols in [FUNCTION_TOKENS].
 */
object Layouts {

    /** The ATOMIK skin shipped with myKbd for Palm T3/T5/TX/LifeDrive. */
    val MYKBD_ATOMIK: KeyboardLayout by lazy {
        build(
            "ATOMIK (myKbd)",
            0.0f to listOf("{ }", "B", "K", "D", "G", ".", ",", "?", "!", "7", "8", "9"),
            -0.5f to listOf("~", "⇥", "C", "A", "N", "I", "M", "Q", "⌫", "4", "5", "6", "$"),
            0.0f to listOf("( )", "F", "L", "E", "␣", "S", "Y", "X", "⏎", "1", "2", "3"),
            -0.5f to listOf("\\", "[ ]", "J", "H", "T", "O", "P", "V", "'", "+ -", "0", "* /", "="),
            0.0f to listOf("⇪", "✎", "⟳", "⇧", "R", "U", "W", "Z", "\"", "; :", "& %", "< >"),
            -0.5f to listOf("①", "⌨", "←", "→", "↑", "↓", "`", "@", "#", "^", "|", "_", "②"),
        )
    }

    /**
     * Portrait layout: the myKbd letter block with every letter at the same position,
     * but without the number pad and the less common symbols (they live on [COMPACT_SYMBOLS]).
     * 9.5 keys wide instead of 13.
     */
    val COMPACT_LETTERS: KeyboardLayout by lazy {
        build(
            "ATOMIK compact",
            0.0f to listOf("123", "B", "K", "D", "G", ".", ",", "?", "!"),
            0.5f to listOf("⇥", "C", "A", "N", "I", "M", "Q", "⌫", "; :"),
            0.0f to listOf("( )", "F", "L", "E", "␣", "S", "Y", "X", "⏎"),
            0.5f to listOf("[ ]", "J", "H", "T", "O", "P", "V", "'", "+ -"),
            0.0f to listOf("⇪", "✎", "⟳", "⇧", "R", "U", "W", "Z", "\""),
            0.5f to listOf("①", "⌨", "←", "→", "↑", "↓", "@", "#", "②"),
        )
    }

    /** Portrait symbols layer, laid out on the same grid with the myKbd number pad in the middle. */
    val COMPACT_SYMBOLS: KeyboardLayout by lazy {
        build(
            "ATOMIK symbols",
            0.0f to listOf("abc", "{ }", "~", "`", "7", "8", "9", "$", "^"),
            0.5f to listOf("⇥", "[ ]", "\\", "4", "5", "6", "#", "⌫", "|"),
            0.0f to listOf("( )", "< >", "& %", "_", "1", "2", "3", "⏎", "@"),
            0.5f to listOf("' \"", "; :", "=", "+ -", "0", "* /", ".", ",", "?"),
            0.0f to listOf("①", "⌨", "←", "→", "␣", "⟳", "!", "↑", "↓"),
        )
    }

    private data class Spec(val label: String, val action: KeyAction, val kind: KeyKind)

    private val FUNCTION_TOKENS: Map<String, Spec> = mapOf(
        "⇥" to Spec("⇥", KeyAction.Tab, KeyKind.FUNCTION),
        "⌫" to Spec("⌫", KeyAction.Backspace, KeyKind.FUNCTION),
        "⏎" to Spec("⏎", KeyAction.Enter, KeyKind.FUNCTION),
        "␣" to Spec("", KeyAction.Space, KeyKind.SPACE),
        "⇪" to Spec("caps", KeyAction.CapsLock, KeyKind.FUNCTION),
        "⇧" to Spec("⇧", KeyAction.Shift, KeyKind.FUNCTION),
        "⟳" to Spec("⟳", KeyAction.Cycle, KeyKind.FUNCTION),
        "✎" to Spec("✎", KeyAction.ToggleStroke, KeyKind.FUNCTION),
        "⌨" to Spec("⌨", KeyAction.SwitchIme, KeyKind.NAV),
        "①" to Spec("▾", KeyAction.HideKeyboard, KeyKind.SYSTEM),
        "②" to Spec("⚙", KeyAction.Settings, KeyKind.SYSTEM),
        "123" to Spec("123", KeyAction.ToggleSymbols, KeyKind.FUNCTION),
        "abc" to Spec("abc", KeyAction.ToggleSymbols, KeyKind.FUNCTION),
        "←" to Spec("←", KeyAction.Arrow(Direction.LEFT), KeyKind.NAV),
        "→" to Spec("→", KeyAction.Arrow(Direction.RIGHT), KeyKind.NAV),
        "↑" to Spec("↑", KeyAction.Arrow(Direction.UP), KeyKind.NAV),
        "↓" to Spec("↓", KeyAction.Arrow(Direction.DOWN), KeyKind.NAV),
    )

    fun build(name: String, vararg rows: Pair<Float, List<String>>): KeyboardLayout {
        val keys = ArrayList<Key>()
        rows.forEachIndexed { r, (startX, tokens) ->
            val y = r * KeyboardLayout.ROW_SPACING
            tokens.forEachIndexed { c, token ->
                keys += makeKey(keys.size, startX + c, y, token)
            }
        }
        return KeyboardLayout(name, keys)
    }

    private fun makeKey(id: Int, x: Float, y: Float, token: String): Key {
        FUNCTION_TOKENS[token]?.let { return Key(id, x, y, it.label, it.action, it.kind) }
        val parts = token.split(" ")
        if (parts.size == 2) {
            return Key(
                id, x, y, parts[0], KeyAction.Text(parts[0]), KeyKind.PUNCT,
                altLabel = parts[1], altAction = KeyAction.Text(parts[1]),
            )
        }
        val kind = when {
            token.length == 1 && token[0] in 'A'..'Z' -> KeyKind.LETTER
            token.length == 1 && token[0].isDigit() -> KeyKind.DIGIT
            else -> KeyKind.PUNCT
        }
        val text = if (kind == KeyKind.LETTER) token.lowercase() else token
        return Key(id, x, y, token, KeyAction.Text(text), kind)
    }
}
