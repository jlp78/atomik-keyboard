package io.github.atomik.keyboard

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        val pad = dp(16)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        col.addView(TextView(this).apply {
            setText(R.string.settings_intro)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        })
        col.addView(button(R.string.enable_keyboard) { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) })
        col.addView(button(R.string.choose_keyboard) {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        })

        col.addView(EditText(this).apply {
            setHint(R.string.try_it)
            minLines = 2
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = pad })

        col.addView(switch(R.string.pref_stroke, prefs.strokeEnabled) { prefs.strokeEnabled = it })
        col.addView(switch(R.string.pref_full_layout, prefs.fullLayoutOnWide) { prefs.fullLayoutOnWide = it })
        col.addView(switch(R.string.pref_suggestions, prefs.suggestions) { prefs.suggestions = it })
        col.addView(switch(R.string.pref_learn, prefs.learnWords) { prefs.learnWords = it })
        col.addView(switch(R.string.pref_double_space, prefs.doubleSpacePeriod) { prefs.doubleSpacePeriod = it })
        col.addView(switch(R.string.pref_trail, prefs.showTrail) { prefs.showTrail = it })
        col.addView(switch(R.string.pref_haptics, prefs.haptics) { prefs.haptics = it })

        col.addView(TextView(this).apply { setText(R.string.pref_height); setPadding(0, pad, 0, 0) })
        col.addView(SeekBar(this).apply {
            max = 60
            progress = ((prefs.heightScale - 0.6f) * 100).toInt().coerceIn(0, 60)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                    if (fromUser) prefs.heightScale = 0.6f + p / 100f
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        })

        col.addView(button(R.string.clear_learned) {
            DictionaryRepo.clearLearned(this)
            Toast.makeText(this, R.string.cleared, Toast.LENGTH_SHORT).show()
        })

        col.addView(TextView(this).apply {
            setText(R.string.credits)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, pad, 0, 0)
        })

        val scroll = ScrollView(this).apply { addView(col) }
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            val bars = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                    .let { intArrayOf(it.left, it.top, it.right, it.bottom) }
            } else {
                @Suppress("DEPRECATION")
                intArrayOf(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            v.setPadding(bars[0], bars[1], bars[2], bars[3])
            insets
        }
        setContentView(scroll)
    }

    private fun button(text: Int, onClick: () -> Unit) = Button(this).apply {
        setText(text)
        setOnClickListener { onClick() }
    }

    @Suppress("DEPRECATION")
    private fun switch(text: Int, checked: Boolean, onChange: (Boolean) -> Unit) = Switch(this).apply {
        setText(text)
        isChecked = checked
        setPadding(0, dp(8), 0, dp(8))
        setOnCheckedChangeListener { _, v -> onChange(v) }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
