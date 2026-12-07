package io.github.atomik.keyboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

@SuppressLint("ViewConstructor")
class SuggestionStripView(context: Context) : LinearLayout(context) {

    var onPick: ((index: Int, word: String) -> Unit)? = null

    init {
        orientation = HORIZONTAL
        setBackgroundColor(Color.rgb(16, 16, 22))
    }

    fun setSuggestions(items: List<String>, highlight: Int = 0) {
        removeAllViews()
        items.take(MAX_ITEMS).forEachIndexed { i, word ->
            val tv = TextView(context).apply {
                text = word
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
                setTextColor(if (i == highlight) Color.rgb(51, 204, 255) else Color.rgb(220, 220, 220))
                typeface = if (i == highlight) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setOnClickListener { onPick?.invoke(i, word) }
            }
            addView(tv, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }
    }

    fun clear() = removeAllViews()

    companion object {
        const val MAX_ITEMS = 4
    }
}
