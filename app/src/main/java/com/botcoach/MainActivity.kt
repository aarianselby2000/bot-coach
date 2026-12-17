package com.botcoach

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.concurrent.thread

/** Setup: turn the service on, check the engine runs, open Chess.com. */
class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var result: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val d = resources.displayMetrics.density; fun dp(v: Int) = (v * d).toInt()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(22), dp(22), dp(40)) }
        fun text(s: String, size: Float = 15f, color: Int = 0xFFCFD3D6.toInt(), bold: Boolean = false) = TextView(this).apply {
            text = s; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(8), 0, dp(4))
        }.also(col::addView)
        fun button(s: String, go: () -> Unit) = col.addView(Button(this).apply { text = s; isAllCaps = false; setOnClickListener { go() } })

        text("Bot Coach", 28f, Color.WHITE, true)
        text("Suggests moves and rates yours in games against Chess.com's bots. It only looks and draws: you make every move.")
        status = text("", 16f, Color.WHITE, true)
        button("Open Accessibility settings") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        text("Turn on Bot Coach under Installed apps. If Android says it's a restricted setting, open App info below, tap \u22EE, then Allow restricted settings, and try again.", 13f)
        button("Open App info") { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
        button("Test the engine") {
            result.text = "Thinking\u2026"
            thread {
                val e = Engine(applicationInfo.nativeLibraryDir + "/libstockfish.so")
                val s = try {
                    val v = e.search(Pos.START, 1000)
                    "Working. Best first move: ${v.best?.pv?.firstOrNull()?.let { Pos.START.find(it) }?.let { Pos.START.san(it) }} (looked ${v.depth} moves deep)."
                } catch (x: Exception) { "The engine didn't start: ${x.message}" }
                e.close(); runOnUiThread { result.text = s }
            }
        }
        result = text("", 14f)
        text("How to use it", 18f, Color.WHITE, true)
        text("1. Open Chess.com and start a game against a bot, with no time limit.\n" +
            "2. Bot Coach asks if it's a bot. Say yes.\n" +
            "3. Follow the green arrow, or don't. The bar above the board shows who's winning, and each of your moves gets a mark.\n" +
            "4. Tap the floating button for other good moves, your accuracy, less help, or to share the game to Chessis. Drag it to move it.")
        button("Open Chess.com") { packageManager.getLaunchIntentForPackage("com.chess")?.let(::startActivity) ?: run { result.text = "Chess.com isn't installed." } }
        text("Bots only", 18f, Color.WHITE, true)
        text("It asks before every game and turns itself off if a clock is showing. Help against a person is cheating and can get your account closed.")
        text("Uses Stockfish 19, free software under the GNU GPL v3. Source: github.com/official-stockfish/Stockfish", 12f)
        setContentView(ScrollView(this).apply {
            setBackgroundColor(0xFF17191B.toInt()); fitsSystemWindows = true; addView(col, -1, -2); visibility = View.VISIBLE
        })
    }

    override fun onResume() {
        super.onResume()
        val on = (Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "")
            .split(':').any { ComponentName.unflattenFromString(it) == ComponentName(this, CoachService::class.java) }
        status.text = if (on) "\u2713 Bot Coach is on" else "Bot Coach is off"
        status.setTextColor(if (on) 0xFF7CFC6A.toInt() else 0xFFFFB74D.toInt())
    }
}
