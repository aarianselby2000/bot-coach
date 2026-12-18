package com.botcoach

import android.content.Context
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Chess.com's own piece pictures, so ghost pieces match the board under them. They are fetched on the phone the first time a
 * set is chosen and kept in the app's files; they are not part of Bot Coach. Until then the plain drawn pieces stand in.
 */
object Sprites {
    val SETS = listOf(
        "neo", "classic", "wood", "glass", "alpha", "game_room", "icy_sea", "neo_wood", "metal", "8_bit", "bases", "book", "bubblegum", "cases", "club",
        "condal", "dash", "graffiti", "light", "lolz", "marble", "maya", "modern", "nature", "neon", "newspaper", "ocean", "sky", "space", "tigers", "tournament", "vintage",
    )
    var images by mutableStateOf<Map<Int, ImageBitmap>>(emptyMap())
    private var loading = ""
    private val main = Handler(Looper.getMainLooper())

    /** Loads [set] in the background: from the app's files, or from Chess.com the first time. */
    fun load(c: Context, set: String) {
        if (set == loading) return
        loading = set
        Thread {
            val out = mutableMapOf<Int, ImageBitmap>()
            for (t in 1..6) for (white in listOf(true, false)) {
                val name = (if (white) "w" else "b") + " pnbrqk"[t]
                val f = File(c.filesDir, "pieces/$set/$name.png")
                try {
                    if (!f.exists()) {
                        f.parentFile?.mkdirs()
                        val u = URL("https://images.chesscomfiles.com/chess-themes/pieces/$set/150/$name.png").openConnection() as HttpURLConnection
                        u.connectTimeout = 10000; u.readTimeout = 10000
                        u.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36")
                        u.setRequestProperty("Referer", "https://www.chess.com/")
                        if (u.responseCode != 200) throw Exception("HTTP ${u.responseCode}")
                        val tmp = File(f.path + ".part"); u.inputStream.use { i -> tmp.outputStream().use { i.copyTo(it) } }; tmp.renameTo(f)
                    }
                    BitmapFactory.decodeFile(f.path)?.let { out[if (white) t else -t] = it.asImageBitmap() } ?: f.delete()
                } catch (e: Exception) { Log.w("BotCoach", "pieces $set/$name", e) }
            }
            main.post { if (loading == set) { images = if (out.size == 12) out else emptyMap(); if (out.size < 12) loading = "" } }
        }.start()
    }

    /** One piece filling a square at [at], see-through by [alpha]. The drawn shapes stand in while there are no pictures. */
    fun DrawScope.square(t: Int, at: Offset, side: Float, alpha: Float = 1f) {
        val img = images[t]
        if (img != null) drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset(at.x.roundToInt(), at.y.roundToInt()), IntSize(side.roundToInt(), side.roundToInt()), alpha)
        else with(Pieces) {
            val a = (alpha * 255).toInt() shl 24
            piece(abs(t), at + Offset(side * 0.06f, side * 0.06f), side * 0.88f,
                Color((if (t > 0) 0xF9F9F9 else 0x565352) or a), Color((if (t > 0) 0x6B6966 else 0x2E2C2A) or a))
        }
    }
}
