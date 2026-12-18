package com.botcoach

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Setup and choices. The coaching itself is CoachService. */
class MainActivity : ComponentActivity() {
    private val prefs by lazy { Prefs(this) }
    private var on by mutableStateOf(false)
    private var engine by mutableStateOf("Stockfish 19 runs on the phone, so it works without internet.")
    private var update by mutableStateOf("")
    private var checking by mutableStateOf(false)
    private var saved by mutableStateOf(0)         // goes up after a change, so the screen re-reads the choices

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        update = Updater.installed(this).let { (n, c) -> "Version $n (build $c)" }
        setContent {
            val s = saved.let { Setup(on, engine, update, checking, prefs.help, prefs.bar, prefs.badges, prefs.arrow, prefs.simple, prefs.report.isNotEmpty(), prefs.onBoard, prefs.spot.isNotEmpty(), prefs.sides, prefs.pieces) }
            SettingsScreen(s, SetupActs(
                access = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                info = { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) },
                test = ::test, chess = ::chess, update = ::update,
                help = { prefs.help = it; saved++ }, bar = { prefs.bar = it; saved++ }, badges = { prefs.badges = it; saved++ }, arrow = { prefs.arrow = it; saved++ },
                simple = { prefs.simple = it; saved++ },
                onBoard = { prefs.onBoard = it; saved++ }, sides = { prefs.sides = it; saved++ }, pieces = { prefs.pieces = it; saved++ }, forget = { prefs.spot = ""; saved++ },
                report = { Report.share(this)?.let(::startActivity) },
            ))
        }
    }

    override fun onResume() {
        super.onResume()
        saved++
        on = (Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "")
            .split(':').any { ComponentName.unflattenFromString(it) == ComponentName(this, CoachService::class.java) }
    }

    private fun chess() {
        val i = packageManager.getLaunchIntentForPackage("com.chess")
        if (i != null) startActivity(i) else engine = "The Chess.com app isn't installed."
    }

    private fun test() {
        engine = "Thinking…"
        lifecycleScope.launch {
            engine = withContext(Dispatchers.IO) {
                val e = Engine(applicationInfo.nativeLibraryDir + "/libstockfish.so")
                try {
                    val v = e.search("position startpos", Pos.START, 1000)
                    val m = v.best?.pv?.firstOrNull()?.let { Pos.START.find(it) }?.let { Pos.START.san(it) }
                    "It works. Best first move: $m, looking ${v.depth} moves ahead."
                } catch (x: Exception) { "The engine didn't start: ${x.message}" } finally { e.close() }
            }
        }
    }

    private fun update() {
        checking = true; update = "Checking…"
        lifecycleScope.launch {
            var apk: File? = null
            update = Updater.check(this@MainActivity) { apk = it }
            apk?.let { f -> Updater.install(this@MainActivity, f)?.let { update += "\n\n$it" } }
            checking = false
        }
    }
}
