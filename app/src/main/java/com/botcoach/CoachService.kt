package com.botcoach

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs

enum class State { OFF, ASK, ON, CLOCK }
enum class Help(val label: String) { ARROW("Best move arrow"), PIECE("Only which piece"), RATE("Only rate my moves") }

/** What the floating button and its card show. Made on the worker, drawn on the main thread. */
class Shown(val state: State, val pill: String, val title: String = "", val lines: List<String> = emptyList(), val marks: Marks? = null)

/**
 * Watches the Chess.com app's window while it's in front and, once you confirm a game is against a bot, suggests moves.
 * It only looks and draws: it never taps or moves a piece. It asks again for every game and turns itself off when a
 * clock shows beside the board, because help in a game against a person is cheating.
 */
class CoachService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("coach").apply { start() }
    private val h = Handler(thread.looper)                       // looking and game tracking happen here only
    private val think = Executors.newSingleThreadExecutor()      // the engine
    private val reader by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val engine by lazy { Engine(applicationInfo.nativeLibraryDir + "/libstockfish.so") }
    private val prefs by lazy { getSharedPreferences("coach", MODE_PRIVATE) }

    private var running = false
    private var idle = 0
    @Volatile private var state = State.OFF
    private var note = ""
    private var rect: Board? = null
    private var onScreen: RectF? = null
    private var seen: Array<Seen>? = null
    private var lastKey = ""
    private var steady = 0
    private var noBoard = 0
    private var lost = 0
    private var asked = false                                    // this game was already asked about
    private var wantAsk = false                                  // you tapped the button
    private var foe: String? = null
    private var clockAt = 0L
    private var clockHits = 0
    private var track: Tracker? = null
    private var looks = Looks()
    private var help = Help.ARROW
    private val grades = sortedMapOf<Int, Pair<Grade, Double>>()
    private val better = mutableMapOf<Int, String>()
    @Volatile private var jobs: List<Pos> = emptyList()
    private var buf = IntArray(0)

    override fun onServiceConnected() {
        h.post {
            looks = try { Looks.load(prefs.getString("looks", "") ?: "") } catch (_: Exception) { Looks() }
            help = Help.entries[prefs.getInt("help", 0).coerceIn(0, 2)]
        }
        wake()
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) = wake()
    override fun onInterrupt() {}
    override fun onDestroy() { hide(); h.removeCallbacksAndMessages(null); thread.quitSafely(); think.shutdownNow(); engine.close(); super.onDestroy() }

    private fun wake() { h.post { idle = 0; if (!running) { running = true; h.post(tick) } } }

    // ---------- looking ----------

    private val tick = object : Runnable {
        override fun run() {
            val win = try { windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.root?.packageName == CHESS } } catch (_: Exception) { null }
            if (win == null) {
                main.post { hide() }
                if (++idle < 20) h.postDelayed(this, 1000) else running = false
                return
            }
            idle = 0
            val area = Rect().also { win.getBoundsInScreen(it) }
            // Only Chess.com's own window, so Bot Coach's arrows are never in the picture.
            takeScreenshotOfWindow(win.id, { h.post(it) }, object : TakeScreenshotCallback {
                override fun onSuccess(r: ScreenshotResult) {
                    try {
                        val hard = Bitmap.wrapHardwareBuffer(r.hardwareBuffer, r.colorSpace)
                        var b = hard?.copy(Bitmap.Config.ARGB_8888, false)
                        hard?.recycle(); r.hardwareBuffer.close()
                        if (b != null && b.width > 1100) { val big = b; b = Bitmap.createScaledBitmap(big, 1080, big.height * 1080 / big.width, true); big.recycle() }
                        if (b != null) { look(b, area); b.recycle() }
                    } catch (e: Exception) { Log.w(TAG, "look failed", e) }
                    again(if (state == State.ON) 450 else 800)
                }
                override fun onFailure(code: Int) { Log.w(TAG, "screenshot failed $code"); again(1000) }
            })
        }
    }

    private fun again(ms: Long) { h.removeCallbacks(tick); h.postDelayed(tick, ms) }

    private fun look(b: Bitmap, area: Rect) {
        if (buf.size != b.width * b.height) buf = IntArray(b.width * b.height)
        b.getPixels(buf, 0, b.width, 0, 0, b.width, b.height)
        val img = Img(b.width, b.height, buf)
        val found = Vision.find(img, rect)
        if (found == null) {
            rect = null; lastKey = ""
            if (++noBoard == 4) {
                // Left the board before the game got going: the next one could be anyone, so ask again.
                if (state == State.ON && (track?.moves?.size ?: 0) <= 1) { stop(); track = null; asked = false }
                if (state == State.CLOCK || state == State.ASK) { state = State.OFF; asked = false }; note = "" }
            if (wantAsk) { wantAsk = false; note = "I can't see a board on this screen." }
            show(false); return
        }
        noBoard = 0; rect = found
        val k = area.width().toFloat() / b.width
        onScreen = RectF(area.left + found.x * k, area.top + found.y * k, area.left + (found.x + found.size) * k, area.top + (found.y + found.size) * k)
        val s = Vision.read(img, found); seen = s
        val split = track?.split ?: Vision.split(s) ?: 140f
        val key = Vision.occ(s, split, true).joinToString("")
        if (key != lastKey) { lastKey = key; steady = 0; return }       // pieces still moving: wait for the next look
        steady++

        when (state) {
            State.OFF, State.CLOCK -> {
                val start = Start.match(s)
                if (start == null) asked = false
                if (wantAsk || (start != null && !asked && state == State.OFF)) {
                    val tapped = wantAsk; wantAsk = false; asked = true
                    val clock = clock(b, found)
                    when {
                        clock == null -> { state = State.OFF; note = "The text reader isn't ready yet, so I can't check for a clock. Try again in a minute."; if (!tapped) asked = false }
                        clock.isNotEmpty() -> blocked(clock)
                        else -> { state = State.ASK; note = "" }
                    }
                }
            }
            State.ASK -> {}
            State.ON -> follow(b, found, s)
        }
        show(true)
    }

    private fun blocked(clock: String) {
        stop(); state = State.CLOCK
        note = "There's a clock beside the board ($clock), so this looks like a game against a person. Bot Coach stays off."
    }

    /** The clock beside the board, "" if there is none, null if the text couldn't be read. */
    private fun clock(b: Bitmap, r: Board): String? {
        clockAt = System.currentTimeMillis()
        val pad = (r.s * 1.4f).toInt(); val bar = (b.height * 0.04f).toInt()
        val top = (r.y.toInt() - pad).coerceAtLeast(bar); val end = (r.y + r.size).toInt()
        val parts = listOf(top to r.y.toInt(), end to (end + pad).coerceAtMost(b.height))
        var first: List<String>? = null; var all = ""
        for ((y0, y1) in parts) {
            if (y1 - y0 < 32) { if (first == null) first = emptyList(); continue }
            val crop = Bitmap.createBitmap(b, 0, y0, b.width, y1 - y0)
            val t = try { Tasks.await(reader.process(InputImage.fromBitmap(crop, 0)), 4, TimeUnit.SECONDS) } catch (e: Exception) { Log.w(TAG, "no text", e); return null }
            val lines = t.textBlocks.flatMap { it.lines }.map { it.text }
            if (first == null) first = lines
            all += lines.joinToString("\n") + "\n"
        }
        foe = Guard.name(first ?: emptyList())
        return Guard.clock(all) ?: ""
    }

    // ---------- the game ----------

    /** You said it's a bot: start from the starting position, or read a game under way. */
    private fun begin() {
        val s = seen ?: return
        val st = Start.match(s)
        val t = if (st != null) {
            Tracker(st.whiteBottom, st.split, Pos.START, st.plies, looks).also {
                looks.learn(s, it.now, st.whiteBottom)
                prefs.edit().putString("looks", looks.save()).apply()
            }
        } else {
            val old = track; val split = Vision.split(s)
            val sides = if (old != null) listOf(old.whiteBottom) else {
                // Whose pieces are nearer the bottom: pawns and king give it away in all but odd endgames.
                val low = (0..63).filter { s[it].full && split != null && s[it].lum > split }.map { it shr 3 }.average()
                val high = (0..63).filter { s[it].full && split != null && s[it].lum <= split }.map { it shr 3 }.average()
                listOf(low >= high)
            }
            sides.firstNotNullOfOrNull { wb -> Start.midGame(s, looks, wb)?.let { p -> Tracker(wb, split!!, p, emptyList(), looks) } }
        }
        if (t == null) { state = State.OFF; note = "I can't read this position. Start a new bot game and I'll learn your pieces from the starting position."; show(true); return }
        track = t; state = State.ON; note = ""; lost = 0; clockHits = 0
        grades.clear(); better.clear()
        ponder(); show(true)
    }

    private fun stop() { jobs = emptyList(); engine.hurry(); state = State.OFF; lost = 0 }

    private fun follow(b: Bitmap, r: Board, s: Array<Seen>) {
        val t = track ?: return
        if (System.currentTimeMillis() - clockAt > 4000) {
            val c = clock(b, r)
            clockHits = if (c.isNullOrEmpty()) 0 else clockHits + 1
            if (clockHits >= 2) { blocked(c!!); return }
        }
        when (t.update(s)) {
            Change.SAME -> lost = 0
            Change.MOVED -> { lost = 0; ponder() }
            Change.TAKEBACK -> { lost = 0; grades.keys.removeAll { it >= t.moves.size }; ponder() }
            Change.NEW_GAME -> { stop(); track = null; asked = false; note = "" }
            Change.LOST -> if (++lost >= 5) { stop(); asked = true; note = "I lost track of the game. If it's still the bot game, tap the button to carry on." }
        }
    }

    /** Asks the engine about the position now, then whatever is needed to rate your last move. */
    private fun ponder() {
        val t = track ?: return
        val list = mutableListOf(t.now)
        val i = lastYours(t)
        if (i >= 0 && i !in grades) { list += t.pos[i + 1]; list += t.pos[i] }
        jobs = list; engine.hurry()
        think.execute {
            for ((n, p) in list.withIndex()) {
                if (jobs !== list) return@execute
                try { engine.search(p, if (n == 0) 1200 else 400) } catch (e: Exception) {
                    Log.w(TAG, "engine", e); engine.close()
                    h.post { note = "The engine stopped (${e.message})."; show(true) }
                    return@execute
                }
                h.post { rate(); show(true) }
            }
        }
    }

    private fun lastYours(t: Tracker): Int { for (i in t.moves.indices.reversed()) if (t.pos[i].white == t.whiteBottom) return i; return -1 }

    private fun rate() {
        val t = track ?: return
        val i = lastYours(t); if (i < 0 || i in grades) return
        val a = engine.known[t.pos[i].fen()]?.best ?: return
        val z = engine.known[t.pos[i + 1].fen()]?.best ?: return
        val loss = (Score.win(a) - (100 - Score.win(z))).coerceAtLeast(0.0)
        val best = a.pv.firstOrNull() == uci(t.moves[i])
        grades[i] = Grade.of(best, loss) to (if (best) 0.0 else loss)
        a.pv.firstOrNull()?.let { u -> t.pos[i].find(u)?.let { better[i] = t.pos[i].san(it) } }
    }

    private fun line(p: Pos, pv: List<String>, n: Int): String {
        var q = p; val out = mutableListOf<String>()
        for (u in pv.take(n)) { val m = q.find(u) ?: break; out += q.san(m); q = q.play(m) }
        return out.joinToString(" ")
    }

    private fun pgn(t: Tracker): String {
        val f = t.pos[0]; val you = "You"; val bot = foe ?: "Bot"
        val res = if (t.now.mate) (if (t.now.white) "0-1" else "1-0") else if (t.now.over) "1/2-1/2" else "*"
        val sb = StringBuilder("[Event \"Chess.com bot game\"]\n[White \"${if (t.whiteBottom) you else bot}\"]\n[Black \"${if (t.whiteBottom) bot else you}\"]\n[Result \"$res\"]\n")
        if (f.fen() != Pos.START.fen()) sb.append("[SetUp \"1\"]\n[FEN \"${f.fen()}\"]\n")
        sb.append('\n')
        for ((i, m) in t.moves.withIndex()) {
            val p = t.pos[i]
            if (p.white) sb.append("${p.full}. ") else if (i == 0) sb.append("${p.full}... ")
            sb.append(p.san(m)).append(' ')
        }
        return sb.append(res).toString()
    }

    // ---------- showing it ----------

    private fun show(board: Boolean) {
        val t = track; val area = onScreen
        val v = when (state) {
            State.OFF -> Shown(state, "Coach off", "Bot Coach is off", listOf(note.ifEmpty { "Start a bot game, or tap below if you're already in one." }))
            State.CLOCK -> Shown(state, "Off: clock", "Off: this game has a clock", listOf(note))
            State.ASK -> Shown(state, "Bot game?", if (foe != null) "Is “$foe” a bot?" else "Is this a game against a bot?",
                listOf("Only say yes for Chess.com's computer bots. Using help against a person is cheating and can get your account closed."))
            State.ON -> if (t == null) return else {
                val e = engine.known[t.now.fen()]; val top = e?.best
                val lines = mutableListOf<String>(); var pill = "Thinking…"
                val i = lastYours(t); val g = grades[i]
                if (g != null) lines += "Your ${t.pos[i].san(t.moves[i])}: ${g.first.label}" + (if (g.first > Grade.GOOD) better[i]?.let { ". Better was $it" } ?: "" else "")
                if (t.now.over) {
                    pill = if (t.now.mate) (if (t.yourTurn) "Checkmate" else "You won!") else "Draw"
                } else if (top != null) {
                    val sc = Score.text(top, !t.yourTurn)
                    pill = if (!t.yourTurn) "$sc  bot's move" else if (help == Help.ARROW) "$sc  ${line(t.now, top.pv, 1)}" else "$sc  your move"
                    if (t.yourTurn && help == Help.ARROW) e.lines.forEachIndexed { n, l -> lines += "${n + 1}.  ${Score.text(l, false)}   ${line(t.now, l.pv, 5)}" }
                }
                if (grades.isNotEmpty()) lines += "Accuracy ${grades.values.map { Score.accuracy(it.second) }.average().toInt()}%  ·  " +
                    "${grades.values.count { it.first == Grade.MISTAKE }} mistakes, ${grades.values.count { it.first == Grade.BLUNDER }} blunders"
                if (note.isNotEmpty()) lines += note
                val m = if (t.yourTurn && help != Help.RATE) top?.pv?.firstOrNull()?.let { t.now.find(it) } else null
                val white = top?.let { val w = Score.win(it); (if (t.now.white) w else 100 - w).toFloat() / 100 }
                Shown(state, pill, "Coaching: ${help.label.lowercase()}", lines, if (!board || area == null) null else Marks(area,
                    m?.let { Vision.screen(it.from, t.whiteBottom) }, if (help == Help.ARROW) m?.let { Vision.screen(it.to, t.whiteBottom) } else null,
                    if (g != null) Vision.screen(t.moves[i].to, t.whiteBottom) else null, g?.first, white))
            }
        }
        main.post { draw(v) }
    }

    // Everything below runs on the main thread.
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private var layer: BoardView? = null
    private var box: LinearLayout? = null
    private lateinit var pill: TextView
    private lateinit var card: LinearLayout
    private lateinit var at: WindowManager.LayoutParams
    private var open = false
    private var drawn: State? = null
    private var now: Shown? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun round(color: Int, r: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }

    private fun params(w: Int, hh: Int, flags: Int) = WindowManager.LayoutParams(w, hh, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or flags,
        PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0
    }

    private fun hide() {
        layer?.let { try { wm.removeView(it) } catch (_: Exception) {} }; layer = null
        box?.let { try { wm.removeView(it) } catch (_: Exception) {} }; box = null
        drawn = null
    }

    private fun draw(v: Shown) {
        if (layer == null) {
            val full = WindowManager.LayoutParams.MATCH_PARENT
            layer = BoardView(this).also { wm.addView(it, params(full, full, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)) }
        }
        if (box == null) makeBox()
        layer?.marks = v.marks
        if (v.state == State.ASK && drawn != State.ASK) open = true          // the question opens by itself
        if (v.state != State.ASK && drawn == State.ASK) open = false
        drawn = v.state; now = v
        pill.text = v.pill
        pill.background = round(when (v.state) { State.ON -> 0xF01F5A3A.toInt(); State.ASK -> 0xF0B26A00.toInt(); State.CLOCK -> 0xF07A2E2E.toInt(); else -> 0xE0333333.toInt() }, 20)
        fill(v)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun makeBox() {
        pill = TextView(this).apply { setTextColor(Color.WHITE); textSize = 14f; typeface = Typeface.DEFAULT_BOLD; setPadding(dp(14), dp(8), dp(14), dp(8)) }
        card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = round(0xF5202124.toInt(), 14); setPadding(dp(14), dp(10), dp(14), dp(10)) }
        val b = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(pill, LinearLayout.LayoutParams(-2, -2))
            addView(card, LinearLayout.LayoutParams(dp(290), -2).apply { topMargin = dp(6) })
        }
        at = params(-2, -2, WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL).apply { x = prefs.getInt("x", dp(12)); y = prefs.getInt("y", dp(44)) }
        var x0 = 0f; var y0 = 0f; var sx = 0; var sy = 0; var moved = false
        pill.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { x0 = e.rawX; y0 = e.rawY; sx = at.x; sy = at.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - x0) + abs(e.rawY - y0) > dp(8)) moved = true
                    if (moved) {
                        val m = wm.maximumWindowMetrics.bounds
                        at.x = (sx + e.rawX - x0).toInt().coerceIn(0, m.width() - dp(80)); at.y = (sy + e.rawY - y0).toInt().coerceIn(0, m.height() - dp(60))
                        wm.updateViewLayout(b, at)
                    }
                }
                MotionEvent.ACTION_UP -> if (moved) prefs.edit().putInt("x", at.x).putInt("y", at.y).apply() else { open = !open; now?.let(::fill) }
            }
            true
        }
        box = b
        wm.addView(b, at)
    }

    private var filled = ""

    private fun fill(v: Shown) {
        card.visibility = if (open) View.VISIBLE else View.GONE
        if (!open) { filled = ""; return }
        val key = "${v.state}|${v.title}|${v.lines}"
        if (key == filled) return                                 // don't rebuild under a finger
        filled = key
        card.removeAllViews()
        fun text(s: String, size: Float, color: Int, bold: Boolean = false) = card.addView(TextView(this).apply {
            text = s; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(2), 0, dp(4))
        })
        fun button(s: String, color: Int = 0xFF3C4043.toInt(), go: () -> Unit) = card.addView(TextView(this).apply {
            text = s; textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; background = round(color, 10); setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { filled = ""; go() }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        text(v.title, 16f, Color.WHITE, true)
        v.lines.forEach { text(it, 13.5f, 0xFFD0D3D6.toInt()) }
        when (v.state) {
            State.ASK -> {
                button("Yes, it's a bot", 0xFF2E7D4F.toInt()) { open = false; h.post { if (state == State.ASK) begin() } }
                button("No, it's a person") { open = false; h.post { state = State.OFF; asked = true; note = "Off for this game."; show(true) } }
            }
            State.ON -> {
                button("Help: ${help.label}") { h.post { help = Help.entries[(help.ordinal + 1) % 3]; prefs.edit().putInt("help", help.ordinal).apply(); show(true) } }
                button("Share this game (PGN)") { open = false; fill(v); h.post { track?.let { t -> share(pgn(t)) } } }
                button("Stop coaching") { open = false; h.post { stop(); asked = true; note = "Stopped. Tap below to start again."; show(true) } }
            }
            State.OFF, State.CLOCK -> button(if (v.state == State.OFF) "I'm playing a bot" else "Check again") { h.post { wantAsk = true; lastKey = ""; again(0) } }
        }
    }

    private fun share(pgn: String) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, pgn)
        try { startActivity(Intent.createChooser(i, "Open game in").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { Log.w(TAG, "share", e) }
    }

    companion object {
        private const val TAG = "BotCoach"
        private const val CHESS = "com.chess"
    }
}
