package io.github.atomik.keyboard

import android.content.Intent
import android.content.SharedPreferences
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.Toast
import io.github.atomik.keyboard.decoder.Dictionary
import io.github.atomik.keyboard.decoder.StrokeDecoder
import io.github.atomik.keyboard.geom.TimedPoint
import io.github.atomik.keyboard.gesture.StrokeAnalyzer
import io.github.atomik.keyboard.layout.Key
import io.github.atomik.keyboard.layout.KeyAction
import io.github.atomik.keyboard.layout.KeyKind
import io.github.atomik.keyboard.layout.KeyboardLayout
import io.github.atomik.keyboard.layout.Layouts
import io.github.atomik.keyboard.text.CharCycle
import io.github.atomik.keyboard.ui.HexKeyboardView
import io.github.atomik.keyboard.ui.ShiftState
import io.github.atomik.keyboard.ui.SuggestionStripView

class AtomikIme : InputMethodService(), HexKeyboardView.Listener {

    /** The last word entered by a stroke, kept so a suggestion tap or backspace can replace it. */
    private class StrokeCommit(
        var word: String,
        val alternatives: List<String>,
        val addedSpace: Boolean,
    )

    private lateinit var prefs: Prefs
    private var keyboardView: HexKeyboardView? = null
    private var strip: SuggestionStripView? = null

    private val composing = StringBuilder()
    private var shift = ShiftState.OFF
    private var lastStroke: StrokeCommit? = null
    private var lastWasSpace = false
    private var plainField = false
    private var noLearning = false
    private var symbols = false

    private var decoder: StrokeDecoder? = null
    private var decoderDict: Dictionary? = null
    private var decoderLayout: KeyboardLayout? = null
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        applyViewPrefs()
        applyLayout()
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        prefs.registerListener(prefsListener)
        DictionaryRepo.ensureLoaded(this)
    }

    override fun onDestroy() {
        prefs.unregisterListener(prefsListener)
        super.onDestroy()
    }

    /**
     * Wide screens (tablets, phones in landscape) get the full myKbd layout when the
     * setting allows it; narrow screens use the compact letters/symbols layers.
     */
    private fun applyLayout() {
        val kv = keyboardView ?: return
        val wide = prefs.fullLayoutOnWide && resources.configuration.screenWidthDp >= WIDE_SCREEN_DP
        kv.measureLayout = if (wide) Layouts.MYKBD_ATOMIK else Layouts.COMPACT_LETTERS
        kv.layout = when {
            wide -> Layouts.MYKBD_ATOMIK
            symbols -> Layouts.COMPACT_SYMBOLS
            else -> Layouts.COMPACT_LETTERS
        }
    }

    private fun applyViewPrefs() {
        keyboardView?.apply {
            strokeEnabled = prefs.strokeEnabled
            heightScale = prefs.heightScale
            haptics = prefs.haptics
            showTrail = prefs.showTrail
        }
    }

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val s = SuggestionStripView(this).also { it.onPick = ::onSuggestionPicked }
        val kv = HexKeyboardView(this).also { it.listener = this }
        keyboardView = kv
        applyLayout()
        root.addView(s, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)))
        root.addView(kv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(0, 0, 0, navigationBarHeight(insets))
            insets
        }
        strip = s
        applyViewPrefs()
        return root
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        DictionaryRepo.ensureLoaded(this)
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        val password = cls == InputType.TYPE_CLASS_TEXT && variation in PASSWORD_VARIATIONS ||
            cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        plainField = cls != InputType.TYPE_CLASS_TEXT || password || variation in PLAIN_VARIATIONS
        noLearning = password || !prefs.learnWords ||
            (info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0

        composing.clear()
        lastStroke = null
        lastWasSpace = false
        if (shift != ShiftState.CAPS) shift = ShiftState.OFF
        symbols = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE ||
            cls == InputType.TYPE_CLASS_DATETIME
        applyLayout()
        applyViewPrefs()
        setStrip(emptyList())
        updateAutoShift()
    }

    override fun onFinishInput() {
        super.onFinishInput()
        composing.clear()
        lastStroke = null
        DictionaryRepo.save()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (composing.isNotEmpty() &&
            (candidatesStart == -1 || newSelStart != candidatesEnd || newSelEnd != candidatesEnd)
        ) {
            composing.clear()
            currentInputConnection?.finishComposingText()
            setStrip(emptyList())
        }
    }

    // ---- key handling ----

    override fun onKeyTap(key: Key, secondHalf: Boolean) {
        val action = if (secondHalf) key.altAction ?: key.action else key.action
        val wasSpace = lastWasSpace
        lastWasSpace = false
        when (action) {
            is KeyAction.Text ->
                if (key.kind == KeyKind.LETTER) typeLetter(action.text[0]) else typeSymbol(action.text)
            KeyAction.Space -> typeSpace(wasSpace)
            KeyAction.Backspace -> backspace(allowWordDelete = true)
            KeyAction.Enter -> enter()
            KeyAction.Tab -> { commitComposing(); sendDownUpKeyEvents(KeyEvent.KEYCODE_TAB) }
            KeyAction.Shift -> setShift(if (shift == ShiftState.OFF) ShiftState.SHIFT else ShiftState.OFF)
            KeyAction.CapsLock -> setShift(if (shift == ShiftState.CAPS) ShiftState.OFF else ShiftState.CAPS)
            KeyAction.Cycle -> cycle()
            is KeyAction.Arrow -> arrow(action.direction)
            KeyAction.ToggleStroke -> toggleStroke()
            KeyAction.SwitchIme -> switchIme()
            KeyAction.HideKeyboard -> requestHideSelf(0)
            KeyAction.ToggleSymbols -> {
                symbols = !symbols
                applyLayout()
            }
            KeyAction.Settings -> startActivity(
                Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    override fun onKeyRepeat(key: Key) {
        when (val a = key.action) {
            KeyAction.Backspace -> backspace(allowWordDelete = false)
            is KeyAction.Arrow -> arrow(a.direction)
            else -> {}
        }
    }

    private fun typeLetter(c: Char) {
        val ic = currentInputConnection ?: return
        if (composing.isEmpty() && strokeStillBeforeCursor(ic)) ic.commitText(" ", 1)
        lastStroke = null
        val ch = if (shift != ShiftState.OFF) c.uppercaseChar() else c
        if (plainField || !prefs.suggestions) {
            ic.commitText(ch.toString(), 1)
        } else {
            composing.append(ch)
            ic.setComposingText(composing, 1)
            showCompletions()
        }
        if (shift == ShiftState.SHIFT) setShift(ShiftState.OFF)
    }

    private fun typeSymbol(text: String) {
        val ic = currentInputConnection ?: return
        commitComposing()
        lastStroke = null
        ic.commitText(text, 1)
        setStrip(emptyList())
        updateAutoShift()
    }

    private fun typeSpace(previousWasSpace: Boolean) {
        val ic = currentInputConnection ?: return
        lastStroke = null
        if (composing.isNotEmpty()) {
            commitComposing()
            ic.commitText(" ", 1)
        } else if (previousWasSpace && prefs.doubleSpacePeriod && !plainField) {
            val before = ic.getTextBeforeCursor(2, 0)
            if (before != null && before.length == 2 && before[1] == ' ' && before[0].isLetterOrDigit()) {
                ic.deleteSurroundingText(1, 0)
                ic.commitText(". ", 1)
            } else {
                ic.commitText(" ", 1)
            }
        } else {
            ic.commitText(" ", 1)
        }
        lastWasSpace = true
        setStrip(emptyList())
        updateAutoShift()
    }

    private fun backspace(allowWordDelete: Boolean) {
        val ic = currentInputConnection ?: return
        if (composing.isNotEmpty()) {
            composing.deleteCharAt(composing.length - 1)
            ic.setComposingText(composing, 1)
            if (composing.isEmpty()) {
                ic.finishComposingText()
                setStrip(emptyList())
            } else {
                showCompletions()
            }
        } else {
            val stroke = lastStroke
            if (allowWordDelete && stroke != null && strokeStillBeforeCursor(ic)) {
                ic.deleteSurroundingText(stroke.word.length + if (stroke.addedSpace) 1 else 0, 0)
                setStrip(emptyList())
            } else {
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            }
            lastStroke = null
        }
        updateAutoShift()
    }

    private fun enter() {
        val ic = currentInputConnection ?: return
        commitComposing()
        lastStroke = null
        setStrip(emptyList())
        val info = currentInputEditorInfo
        val action = info?.let { it.imeOptions and EditorInfo.IME_MASK_ACTION } ?: EditorInfo.IME_ACTION_NONE
        val noEnterAction = info != null && (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        if (!noEnterAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action)
        } else {
            sendKeyChar('\n')
        }
        updateAutoShift()
    }

    private fun cycle() {
        val ic = currentInputConnection ?: return
        lastStroke = null
        if (composing.isNotEmpty()) {
            val next = CharCycle.next(composing.last()) ?: return
            composing.setCharAt(composing.length - 1, next)
            ic.setComposingText(composing, 1)
            showCompletions()
            return
        }
        val before = ic.getTextBeforeCursor(1, 0)
        if (before.isNullOrEmpty()) return
        val next = CharCycle.next(before[0]) ?: return
        ic.beginBatchEdit()
        ic.deleteSurroundingText(1, 0)
        ic.commitText(next.toString(), 1)
        ic.endBatchEdit()
    }

    private fun arrow(direction: KeyAction.Direction) {
        commitComposing()
        lastStroke = null
        setStrip(emptyList())
        sendDownUpKeyEvents(
            when (direction) {
                KeyAction.Direction.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
                KeyAction.Direction.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
                KeyAction.Direction.UP -> KeyEvent.KEYCODE_DPAD_UP
                KeyAction.Direction.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
            },
        )
    }

    private fun toggleStroke() {
        prefs.strokeEnabled = !prefs.strokeEnabled
        val msg = if (prefs.strokeEnabled) R.string.stroke_on else R.string.stroke_off
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun switchIme() {
        if (!switchToNextInputMethod(false)) {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        }
    }

    // ---- strokes ----

    override fun onStroke(points: List<TimedPoint>, passed: List<Key>) {
        lastWasSpace = false
        val dict = DictionaryRepo.dictionary
        if (!prefs.strokeEnabled || plainField || dict == null) {
            // myKbd behaviour: every letter the stroke passes through is typed.
            for (k in passed) k.letter?.let { typeLetter(it) }
            return
        }
        val ic = currentInputConnection ?: return
        val layout = keyboardView?.layout ?: return
        val dec = decoder?.takeIf { decoderDict === dict && decoderLayout === layout } ?: StrokeDecoder(layout, dict).also {
            decoder = it
            decoderDict = dict
            decoderLayout = layout
        }
        val features = StrokeAnalyzer.analyze(points)
        val words = dec.decode(features, SuggestionStripView.MAX_ITEMS).map { it.word }.toMutableList()
        val literal = buildString {
            for (a in features.anchors) {
                val c = layout.nearestLetter(a.p)?.letter ?: continue
                if (isEmpty() || last() != c) append(c)
            }
        }
        if (literal.isNotEmpty() && words.none { Dictionary.lettersOf(it) == literal }) {
            if (words.size >= SuggestionStripView.MAX_ITEMS) words.removeAt(words.size - 1)
            words += literal
        }
        if (words.isEmpty()) return

        commitComposing()
        val caseMode = shift
        val cased = words.map { applyCase(it, caseMode) }
        val before = ic.getTextBeforeCursor(1, 0)
        val needSpace = !before.isNullOrEmpty() && !before[0].isWhitespace() && before[0] !in NO_SPACE_AFTER
        ic.beginBatchEdit()
        if (needSpace) ic.commitText(" ", 1)
        ic.commitText(cased[0], 1)
        ic.endBatchEdit()
        lastStroke = StrokeCommit(cased[0], cased, needSpace)
        learn(words[0])
        setStrip(cased, 0)
        if (shift == ShiftState.SHIFT) setShift(ShiftState.OFF)
    }

    private fun strokeStillBeforeCursor(ic: InputConnection): Boolean {
        val s = lastStroke ?: return false
        val before = ic.getTextBeforeCursor(s.word.length, 0) ?: return false
        return before.toString() == s.word
    }

    // ---- suggestions ----

    private fun showCompletions() {
        val dict = DictionaryRepo.dictionary
        if (composing.isEmpty()) return setStrip(emptyList())
        val typed = composing.toString()
        val items = ArrayList<String>()
        items += typed
        if (dict != null) {
            for (e in dict.completions(typed, SuggestionStripView.MAX_ITEMS)) {
                val w = matchCase(e.word, typed)
                if (w != typed && items.size < SuggestionStripView.MAX_ITEMS) items += w
            }
        }
        setStrip(items, 0)
    }

    private fun onSuggestionPicked(index: Int, word: String) {
        val ic = currentInputConnection ?: return
        val stroke = lastStroke
        if (composing.isNotEmpty()) {
            ic.commitText(word, 1)
            composing.clear()
            ic.commitText(" ", 1)
            learn(word)
            setStrip(emptyList())
            updateAutoShift()
        } else if (stroke != null && strokeStillBeforeCursor(ic)) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(stroke.word.length, 0)
            ic.commitText(word, 1)
            ic.endBatchEdit()
            stroke.word = word
            learn(word)
            setStrip(stroke.alternatives, index)
        }
    }

    private fun setStrip(items: List<String>, highlight: Int = 0) {
        strip?.setSuggestions(items, highlight)
    }

    // ---- helpers ----

    private fun commitComposing() {
        if (composing.isEmpty()) return
        currentInputConnection?.finishComposingText()
        val word = composing.toString()
        composing.clear()
        if (DictionaryRepo.dictionary?.lookup(word) != null) learn(word)
    }

    private fun learn(word: String) {
        if (!noLearning) DictionaryRepo.learn(word)
    }

    private fun setShift(s: ShiftState) {
        shift = s
        keyboardView?.shiftState = s
    }

    private fun updateAutoShift() {
        if (shift == ShiftState.CAPS) return
        val ic = currentInputConnection
        val info = currentInputEditorInfo
        val caps = if (ic == null || info == null || composing.isNotEmpty()) 0 else ic.getCursorCapsMode(info.inputType)
        setShift(if (caps != 0) ShiftState.SHIFT else ShiftState.OFF)
    }

    private fun applyCase(word: String, mode: ShiftState): String = when (mode) {
        ShiftState.CAPS -> word.uppercase()
        ShiftState.SHIFT -> word.replaceFirstChar { it.uppercaseChar() }
        ShiftState.OFF -> word
    }

    private fun matchCase(word: String, typed: String): String = when {
        typed.length > 1 && typed.all { !it.isLetter() || it.isUpperCase() } -> word.uppercase()
        typed.first().isUpperCase() -> word.replaceFirstChar { it.uppercaseChar() }
        else -> word
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    @Suppress("DEPRECATION")
    private fun navigationBarHeight(insets: WindowInsets): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            insets.getInsets(WindowInsets.Type.navigationBars()).bottom
        } else {
            insets.systemWindowInsetBottom
        }

    companion object {
        private const val WIDE_SCREEN_DP = 600
        private const val NO_SPACE_AFTER = "([{\"'¿¡/@#-_\n\t"

        private val PASSWORD_VARIATIONS = setOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        )
        private val PLAIN_VARIATIONS = setOf(
            InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
        )
    }
}
