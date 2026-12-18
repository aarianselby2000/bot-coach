package com.botcoach

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Watches the Chess.com app's window while it's in front and, once you confirm a game is against a bot, suggests moves.
 * It only looks and draws: it never taps or moves a piece. It asks again for every game and stays off when the screen
 * says it's a person, because help in a game against a person is cheating. A clock doesn't matter: bots can have one.
 */
class CoachService : AccessibilityService(), SavedStateRegistryOwner {
    private val life = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = life
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("coach").apply { start() }
    internal val h = Handler(thread.looper)                       // looking and game tracking happen here only
    private val think = Executors.newSingleThreadExecutor()      // the engine
    private val reader by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val engine by lazy { Engine(applicationInfo.nativeLibraryDir + "/libstockfish.so") }
    private val prefs by lazy { Prefs(this) }
    private val changed = SharedPreferences.OnSharedPreferenceChangeListener { _, k ->
        if (k == "pieces") Sprites.load(this, prefs.pieces)
        if (k == "help" || k == "bar" || k == "badges" || k == "arrow" || k == "simple" || k == "sides" || k == "pieces") h.post { setHelp(); if (state == State.ON) show(rect != null) }
    }

    private var running = false
    private var idle = 0
    @Volatile internal var state = State.OFF
    internal var note = ""
    private var failed = false                                   // the last yes didn't lead to coaching
    private var rect: Board? = null
    private var onScreen: RectF? = null
    private var seen: Array<Seen>? = null
    private var lastKey = ""
    private var steady = 0
    private var noBoard = 0
    private var lost = 0
    private var asked = false                                    // this game was already asked about
    private var wantAsk = false                                  // you tapped the button
    private var wantBegin = false                                // you said it's a bot
    private var tries = 0                                        // looks spent on reading the board after your yes
    private var because = ""                                     // words that say it's a person
    private var asks = 0                                         // looks spent on finding the board after your tap
    private var wantReport = false
    private var said = ""                                        // the card's note when you asked for a report
    private var kept: Bitmap? = null                             // the last picture it couldn't read
    private var keptAt = 0L
    private var hand = false                                     // moves are tapped in: no pictures are taken
    private var forced = false                                   // you chose that yourself
    private var pick = -1                                        // the piece you tapped, or -1
    private var promo: List<Int> = emptyList()                   // a pawn reached the end: the moves to pick from
    private var real = false                                     // tapped in on Chess.com's own board, not the small one
    private var catching = false                                 // your next taps on the board are a move
    private var own = false                                      // ...and the first one is yours, not Stockfish's
    private var first = -1                                       // the square tapped first
    private var lining = false                                   // the line-up grid is up
    private var assumed = false                                  // Stockfish's move was put in for you when you tapped Bot moved
    private var edit = false                                     // unlocked: you place Bot Coach's pieces anywhere
    private var ed = ByteArray(64)                               // the board while unlocked
    private var brush = 0                                        // a piece to place with each tap, or Real.ERASE
    private var editWhite = true                                 // who moves next once it's locked
    private var blind = 0                                        // screenshots Android refused in a row
    private var early: Tracker? = null                           // follows the moves made before you answer
    private var foe: String? = null
    private var sign = Sign.NONE                                 // what the screen says about who you're playing
    private var botSeenAt = 0L                                   // when the bot setup screen was last up
    private var personSeenAt = 0L                                // when it was last looking for a person
    private var readAt = 0L
    internal var track: Tracker? = null
    private var looks = Looks()
    private var help = Help.ARROW
    private var simple = true
    private fun setHelp() { simple = prefs.simple; help = if (simple) Help.ARROW else prefs.help }
    private val grades = sortedMapOf<Int, Pair<Grade, Double>>()
    private val better = mutableMapOf<Int, String>()
    @Volatile private var jobs: List<Pair<String, Pos>> = emptyList()
    private var buf = IntArray(0)

    override fun onCreate() {
        super.onCreate()
        saved.performRestore(null); life.currentState = Lifecycle.State.RESUMED
        prefs.p.registerOnSharedPreferenceChangeListener(changed)
    }

    override fun onServiceConnected() {
        h.post {
            looks = try { Looks.load(prefs.p.getString("looks", "") ?: "").apply { loadShapes(prefs.p.getString("shapes", "") ?: "") } } catch (_: Exception) { Looks() }
            setHelp()
        }
        Sprites.load(this, prefs.pieces)
        wake()
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) = wake()
    override fun onInterrupt() {}
    override fun onDestroy() {
        prefs.p.unregisterOnSharedPreferenceChangeListener(changed)
        hide(); life.currentState = Lifecycle.State.DESTROYED
        h.removeCallbacksAndMessages(null); thread.quitSafely(); think.shutdownNow(); engine.close()
        super.onDestroy()
    }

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
            if (hand && state == State.ON) {                             // only the app's words, in case this turns out to be a person
                val t = words(win); if (Guard.sign(t) == Sign.PERSON) { because = Guard.why(t) ?: ""; person() }
                show(false); again(1500); return
            }
            val area = Rect().also { win.getBoundsInScreen(it) }
            // Only Chess.com's own window, so Bot Coach's arrows are never in the picture.
            takeScreenshotOfWindow(win.id, { h.post(it) }, object : TakeScreenshotCallback {
                override fun onSuccess(r: ScreenshotResult) {
                    blind = 0
                    try {
                        val hard = Bitmap.wrapHardwareBuffer(r.hardwareBuffer, r.colorSpace)
                        var b = hard?.copy(Bitmap.Config.ARGB_8888, false)
                        hard?.recycle(); r.hardwareBuffer.close()
                        if (b != null && b.width > 1100) { val big = b; b = Bitmap.createScaledBitmap(big, 1080, big.height * 1080 / big.width, true); big.recycle() }
                        if (b != null) { look(b, area, win); b.recycle() }
                    } catch (e: Exception) {
                        Log.w(TAG, "look failed", e)
                        if (wantBegin || wantAsk) { cant("Reading the screen failed ($e)."); show(false) }
                    }
                    again(if (wantBegin || wantAsk) 350 else if (state == State.ON) 450 else 800)
                }
                override fun onFailure(code: Int) { 
                    Log.w(TAG, "screenshot failed $code")
                    refused(code, win)
                    again(if (blind < 4 || wantAsk) 400 else 1000)
                }
            })
        }
    }

    private fun again(ms: Long) { h.removeCallbacks(tick); h.postDelayed(tick, ms) }

    /**
     * Android wouldn't give a picture. Chess.com protects its game screens, to keep games fair. Bot Coach doesn't get around
     * that: it asks whether it's a bot, and if so you tap the moves in.
     */
    internal fun refused(code: Int, win: AccessibilityWindowInfo? = null) {
        blind++
        if (code == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW) {
            if (blind < (if (wantAsk) 2 else 3)) return
            when {
                state == State.ON -> { hand = true; pick = -1; goReal(); note = "Chess.com stopped letting me see the game. Tap the moves in from here."; show(false) }
                state == State.ASK -> if (!hand) { hand = true; wantBegin = false; show(false) }
                wantAsk || (state == State.OFF && !asked) -> byHand(win)
            }
        } else if (blind >= 4 && (wantBegin || wantAsk)) { cant("Android isn't letting me see the screen (error $code)."); show(false) }
    }

    /** Asks about a game that can't be seen, going by the app's own words only. */
    private fun byHand(win: AccessibilityWindowInfo?) {
        wantAsk = false; asked = true; foe = null
        val t = text?.joinToString("\n") ?: words(win)
        sign = judge(Guard.sign(t), t)
        if (sign == Sign.PERSON) person() else { state = State.ASK; hand = true; note = ""; failed = false; wantBegin = false }
        show(false)
    }

    /** You said it's a bot and which colour you are. */
    private fun startByHand(white: Boolean) {
        if (state != State.ASK || !hand) return
        track = Tracker(white, 128f, Pos.START, emptyList(), looks)
        state = State.ON; note = ""; failed = false; pick = -1; promo = emptyList(); early = null; goReal()
        grades.clear(); better.clear(); engine.newGame(); ponder(); show(false)
    }

    /** Where Chess.com's board is, if you lined it up on this screen size. */
    private fun spot(): RectF? = screen().let { Spot.load(prefs.spot, it.width(), it.height()) }
    /** The whole screen, in the pixels the overlay windows use. */
    private fun screen(): Rect = wm.maximumWindowMetrics.bounds.takeIf { !it.isEmpty } ?: resources.displayMetrics.let { Rect(0, 0, it.widthPixels, it.heightPixels) }
    private fun goReal() { real = prefs.onBoard; catching = false; own = false; first = -1; lining = real && spot() == null }

    /** The floating button, on Chess.com's board: you played Stockfish's move, so the next taps are the bot's reply. Again: never mind. */
    private fun catchStart() {
        val t = track ?: return; if (!hand || !real || state != State.ON || t.now.over || edit) return
        note = ""; first = -1
        if (catching) { show(false); return }                    // already waiting for the move: start the taps over
        assumed = false
        if (lining || spot() == null) { lining = true; show(false); return }
        if (t.yourTurn && !own) {
            val m = if (help != Help.RATE) best(t) else null
            if (m == null) { own = true }                         // no move of Stockfish's to assume: yours comes first
            else { t.play(m); assumed = true; ponder() }
        }
        catching = true; show(false)
    }

    /** A tap on Chess.com's board while catching. Two squares make a move, in either order. */
    private fun realTap(q: Int) {
        val t = track ?: return; if (!hand || !real || state != State.ON) return
        if (edit) { editTap(q); return }
        if (!catching || t.now.over) return
        note = ""; promo = emptyList()
        if (first < 0 || first == q) { first = if (first == q) -1 else q; show(false); return }
        val ms = Spot.moves(t.now, first, q); val a = first; first = -1
        if (ms.isEmpty() && assumed && t.moves.isNotEmpty()) {
            // Not a move for the bot after Stockfish's: then you played something else. Take that instead.
            val mine = Spot.moves(t.pos[t.moves.size - 1], a, q)
            if (mine.isNotEmpty()) { t.undo(); assumed = false; val m = mine.firstOrNull { it.promo == 5 } ?: mine[0]; enter(t, m); note = "Got it, you played ${t.pos[t.moves.size - 1].san(m)}. Now the bot's move."; show(false); return }
        }
        when {
            ms.isEmpty() -> note = "That isn't a move ${if (t.yourTurn) "you" else "the bot"} can make. Tap the two squares again."
            else -> enter(t, ms.firstOrNull { it.promo == 5 } ?: ms[0])      // a pawn at the end becomes a queen; Unlock board for anything else
        }
        show(false)
    }

    /** Unlocked: a tap places the chosen piece, or picks a piece up and puts it down where you tap next. */
    private fun editTap(q: Int) {
        note = ""
        when {
            brush == Real.ERASE -> ed[q] = 0
            brush != 0 -> ed[q] = brush.toByte()
            first < 0 -> if (ed[q].toInt() != 0) first = q
            first == q -> first = -1
            else -> { ed[q] = ed[first]; ed[first] = 0; first = -1 }
        }
        show(false)
    }

    private fun unlock() {
        val t = track ?: return; if (!hand || !real || state != State.ON) return
        if (spot() == null) { lining = true; show(false); return }
        edit = true; ed = t.now.b.copyOf(); editWhite = t.now.white; brush = 0; first = -1; catching = false; own = false; promo = emptyList(); note = ""; show(false)
    }

    /** Lock: the board you set up becomes the game, with whoever you chose to move next. */
    private fun lock() {
        val t = track ?: return; if (!edit) return
        val b = ed.copyOf(); val v = { i: Int -> b[i].toInt() }
        note = when {
            b.count { it.toInt() == 6 } != 1 || b.count { it.toInt() == -6 } != 1 -> "Each side needs exactly one king."
            (0..7).any { abs(v(it)) == 1 } || (56..63).any { abs(v(it)) == 1 } -> "Pawns can't stand on the first or last row."
            else -> ""
        }
        var cs = 0
        if (v(4) == 6) { if (v(7) == 4) cs = cs or 1; if (v(0) == 4) cs = cs or 2 }
        if (v(60) == -6) { if (v(63) == -4) cs = cs or 4; if (v(56) == -4) cs = cs or 8 }
        val p = Pos(b, editWhite, cs, -1)
        if (note.isEmpty() && p.attackedKing(!editWhite)) note = "${if (editWhite) "Black" else "White"}'s king can't be in check when ${if (editWhite) "White" else "Black"} moves next."
        if (note.isNotEmpty()) { show(false); return }
        val n = Tracker(t.whiteBottom, t.split, p, emptyList(), looks); track = n
        edit = false; brush = 0; first = -1; grades.clear(); better.clear(); engine.newGame()
        catching = !n.yourTurn; own = false; assumed = false
        ponder(); show(false)
    }

    private fun best(t: Tracker): Int? = if (!t.yourTurn) null else engine.known[t.game()]?.let { t.order(it.lines).firstOrNull() }?.pv?.firstOrNull()?.let { t.now.find(it) }

    /** A tap on the small board: a piece, then where it goes. Tapping the bot's piece on your turn means you played Stockfish's move. */
    private fun square(q: Int) {
        val t = track ?: return; if (!hand || state != State.ON || t.now.over) return
        val p = t.now; val was = pick; val side = p.occ[q].toInt() * (if (p.white) 1 else -1)
        promo = emptyList(); note = ""
        if (was >= 0) {
            val ms = p.legal.filter { it.from == was && it.to == q }
            if (ms.size == 1) { enter(t, ms[0]); return }
            if (ms.size > 1) { promo = ms; show(false); return }
        }
        pick = if (side > 0 && q != was) q else -1
        if (was < 0 && side < 0 && t.yourTurn) {
            val m = if (help == Help.ARROW) best(t) else null
            if (m != null) { enter(t, m); if (t.now.occ[q].toInt() * (if (t.now.white) 1 else -1) > 0) pick = q }
            else note = if (help == Help.ARROW) "Stockfish is still thinking. Wait a moment, or tap in your own move." else "It's your turn. Tap in your own move first."
        }
        show(false)
    }

    private fun enter(t: Tracker, m: Int) {
        t.play(m); pick = -1; promo = emptyList(); note = ""; first = -1; assumed = false
        if (t.yourTurn || t.now.over) { catching = false; own = false }           // the bot's reply is in: back to the arrow
        ponder(); show(false)
    }

    internal fun look(b: Bitmap, area: Rect, win: AccessibilityWindowInfo?) {
        if (buf.size != b.width * b.height) buf = IntArray(b.width * b.height)
        b.getPixels(buf, 0, b.width, 0, 0, b.width, b.height)
        if (wantReport) { report(b); return }
        val img = Img(b.width, b.height, buf)
        asks = if (wantAsk) asks + 1 else 0
        val found = Vision.find(img, rect, wantAsk || state != State.OFF || noBoard % 5 == 0)
        if (found == null) {
            rect = null; lastKey = ""
            if (++noBoard == (if (wantBegin) 10 else 4)) {
                // Left the board before the game got going: the next one could be anyone, so ask again.
                if (state == State.ON && (track?.moves?.size ?: 0) <= 1) { stop(); track = null; asked = false }
                val yes = wantBegin
                if (state == State.OFF) asked = false
                if (state == State.PERSON || (state == State.ASK && !forced)) { hand = false;  state = State.OFF; asked = false; wantBegin = false }
                note = ""; failed = false
                if (yes) { keep(b); cant("The board went out of sight.") }
            }
            between(b, win)
            if (asks >= 8) { keep(b); cant("I can't see the board. Close anything covering it.") }
            show(false); return
        }
        noBoard = 0; rect = found
        val k = area.width().toFloat() / b.width
        onScreen = RectF(area.left + found.x * k, area.top + found.y * k, area.left + (found.x + found.size) * k, area.top + (found.y + found.size) * k)
        onScreen?.let { o -> if (spot()?.let { abs(it.left - o.left) + abs(it.top - o.top) + abs(it.width() - o.width()) > 3 } != false && steady > 2) saveSpot(o) }
        val s = Vision.read(img, found); seen = s
        val split = track?.split ?: Vision.split(s) ?: 140f
        val key = Vision.occ(s, split, true).joinToString("")
        if (key != lastKey) { lastKey = key; steady = 0; if (asks < 8) return }       // pieces still moving: wait for the next look
        steady++

        when (state) {
            State.OFF, State.PERSON -> {
                val start = Start.match(s)
                if (start == null) asked = false
                if (wantAsk || (start != null && !asked && state == State.OFF)) {
                    wantAsk = false; asked = true
                    sign = who(b, found, win)
                    if (sign == Sign.PERSON) person() else { state = State.ASK; note = ""; failed = false; wantBegin = false; early = start?.let { fresh(it, img, found, s) } }
                }
            }
            State.ASK -> {
                val c = early?.update(s)
                if (c == Change.LOST || c == Change.NEW_GAME) early = null
                if (early == null) early = Start.match(s)?.let { fresh(it, img, found, s) }
                if (wantBegin) { begin(img, found, s); if (failed) keep(b) }
            }
            State.ON -> { follow(img, found, s); if (failed) keep(b) }
        }
        show(true)
    }

    private fun person() {
        stop(); track = null; state = State.PERSON
        note = "The screen says \"$because\", which only games against people have, so Bot Coach stays off. " +
            "If this really is a bot, wait 20 seconds and tap Check again, or send a report so it can be fixed."
    }

    /** On screens without a board: setting up a bot game, or looking for a person to play. */
    private fun between(b: Bitmap, win: AccessibilityWindowInfo?) {
        var t = words(win)
        val now = System.currentTimeMillis()
        if (t.length < 30 && now - readAt > 1500) { readAt = now; t += "\n" + read(b, 0, b.height).joinToString("\n") }
        when (Guard.sign(t)) {
            Sign.BOT -> { botSeenAt = now; personSeenAt = 0 }
            Sign.PERSON -> { because = Guard.why(t) ?: ""; personSeenAt = now; botSeenAt = 0; if (state == State.ON) { stop(); track = null; asked = false } }
            Sign.NONE -> {}
        }
    }

    /** Who this game is against, going by the words around the board and the screen you came from. */
    private fun who(b: Bitmap, r: Board, win: AccessibilityWindowInfo?): Sign {
        val y0 = (r.y - r.s * 1.4f).toInt().coerceAtLeast((b.height * 0.04f).toInt())
        val above = read(b, y0, r.y.toInt())
        foe = Guard.name(above)
        val t = (listOf(words(win)) + above + read(b, (r.y + r.size).toInt(), b.height)).joinToString("\n")
        return judge(Guard.sign(t), t)
    }

    /** The words on screen now, plus what was seen in the last 20 seconds. */
    private fun judge(here: Sign, t: String): Sign {
        if (here == Sign.PERSON) because = Guard.why(t) ?: ""
        val now = System.currentTimeMillis()
        return when {
            here == Sign.BOT -> here
            now - personSeenAt < 20000 -> Sign.PERSON
            now - botSeenAt < 20000 -> Sign.BOT
            else -> here
        }
    }

    /** The app's own text, the way a screen reader gets it. */
    private fun words(win: AccessibilityWindowInfo?): String {
        val out = StringBuilder(); var n = 0
        fun walk(v: AccessibilityNodeInfo?) {
            if (v == null || ++n > 500) return
            v.text?.let { out.append(it).append('\n') }; v.contentDescription?.let { out.append(it).append('\n') }
            for (i in 0 until v.childCount) walk(v.getChild(i))
        }
        try { walk(win?.root) } catch (e: Exception) { Log.w(TAG, "words", e) }
        return out.toString()
    }

    internal val known get() = engine.known                      // for tests
    internal var text: List<String>? = null                      // stands in for the text reader in tests

    /** Reads the text in part of the picture. Empty if there is none or the reader isn't ready. */
    private fun read(b: Bitmap, y0: Int, y1: Int): List<String> {
        if (y1 - y0 < 32) return emptyList()
        val crop = Bitmap.createBitmap(b, 0, y0, b.width, y1 - y0)
        text?.let { return it }
        return try { Tasks.await(reader.process(InputImage.fromBitmap(crop, 0)), 4, TimeUnit.SECONDS).textBlocks.flatMap { it.lines }.map { it.text } }
        catch (e: Exception) { Log.w(TAG, "no text", e); emptyList() }
    }

    // ---------- the game ----------

    private fun fresh(st: Start, g: Img, r: Board, s: Array<Seen>) = Tracker(st.whiteBottom, st.split, Pos.START, st.plies, looks).also {
        looks.learn(s, it.now, st.whiteBottom, g, r)
        prefs.p.edit().putString("looks", looks.save()).putString("shapes", looks.saveShapes()).apply()
    }

    /** You said it's a bot: carry on from the start that was seen, or read a game under way. */
    private fun begin(g: Img, r: Board, s: Array<Seen>) {
        val t = early ?: join(g, r, s)
        if (t == null) {
            if (++tries < 6) return                              // something may be in the way for a moment: look again
            cant(if (Vision.split(s) == null) "I can see the board, but can't tell the white pieces from the black ones."
                else "I can see the board, but can't tell which piece is which.")
            return
        }
        wantBegin = false; early = null
        track = t; state = State.ON; note = ""; lost = 0; failed = false
        grades.clear(); better.clear(); engine.newGame()
        ponder()
    }

    /** The yes didn't lead to coaching: say why in the card. */
    private fun cant(why: String) {
        stop(); wantAsk = false; asked = true; failed = true
        note = "$why Tap Try again, or send a report so it can be fixed."
    }

    /** Reads a game that's already under way. */
    private fun join(g: Img, r: Board, s: Array<Seen>, old: Tracker? = null): Tracker? {
        val split = Vision.split(s) ?: return null
        // You're at the bottom: whichever colour has its pieces lower down, on average. If that makes no sense, the other way.
        val w = (0..63).filter { s[it].full && s[it].lum > split }; val b = (0..63).filter { s[it].full && s[it].lum <= split }
        val low = old?.whiteBottom ?: (w.map { it shr 3 }.average() >= b.map { it shr 3 }.average())
        for (wb in if (old != null) listOf(low) else listOf(low, !low)) Start.midGame(s, looks, wb, g, r)?.let { p ->
            // Same pieces as before a missed move: keep counting towards the 50-move draw.
            val same = old != null && old.now.b.sorted() == p.b.sorted()
            return Tracker(wb, split, if (same) Pos(p.b, p.white, p.castle, p.ep, old!!.now.half + 2) else p, emptyList(), looks, old?.past() ?: emptyList())
        }
        return null
    }

    private fun stop() { edit = false; brush = 0; assumed = false; real = false; catching = false; own = false; first = -1; lining = false; wantBegin = false; early = null; jobs = emptyList(); engine.hurry(); state = State.OFF; lost = 0; hand = false; forced = false; pick = -1; promo = emptyList() }

    private fun follow(g: Img, r: Board, s: Array<Seen>) {
        val t = track ?: return
        when (t.update(s)) {
            Change.SAME -> lost = 0
            Change.MOVED -> { lost = 0; note = ""; ponder() }
            Change.TAKEBACK -> { lost = 0; grades.keys.removeAll { it >= t.moves.size }; ponder() }
            Change.NEW_GAME -> { stop(); track = null; asked = false; note = "" }
            Change.LOST -> {
                if (++lost >= 3) join(g, r, s, t)?.let { j ->
                    // Missed a move: read the board again, but only if it's clearly the same game.
                    if (j.whiteBottom == t.whiteBottom && (0..63).count { j.now.b[it] != t.now.b[it] } <= 10) { track = j; lost = 0; grades.clear(); better.clear(); ponder(); return }
                }
                if (lost >= 10) { stop(); asked = true; failed = true; note = "I lost track of the game. If it's still the bot game, tap Try again to carry on." }
            }
        }
    }

    /** Asks the engine about the position now, then whatever is needed to rate your last move. */
    private fun ponder() {
        val t = track ?: return
        val list = mutableListOf(t.game() to t.now)
        val i = lastYours(t)
        if (!simple && i >= 0 && i !in grades) for (k in intArrayOf(i + 1, i)) list += t.game(k) to t.pos[k]
        jobs = list; engine.hurry()
        think.execute {
            for ((n, p) in list.withIndex()) {
                if (jobs !== list) return@execute
                try { engine.search(p.first, p.second, if (n == 0) 1200 else 400) } catch (e: Exception) {
                    if (jobs !== list) return@execute                // it was reset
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
        val i = lastYours(t); if (simple || i < 0 || i in grades) return
        val a = engine.known[t.game(i)]?.let { t.order(it.lines, i).firstOrNull() } ?: return
        val z = engine.known[t.game(i + 1)]?.best ?: return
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
            State.OFF, State.PERSON -> Shown(state, note, failed = failed, busy = wantAsk)
            State.ASK -> Shown(state, foe = foe, sign = sign, busy = wantBegin, byHand = hand)
            State.ON -> if (t == null) return else coaching(t, if (board) area else null)
        }.let { if (lining && state == State.ON) it.copyLining(spot() ?: onScreen ?: screen().let { b -> Spot.guess(b.width(), b.height()) }) else it }
        main.post { draw(v) }
    }

    private fun coaching(t: Tracker, area: RectF?): Shown {
        val lines = engine.known[t.game()]?.let { t.order(it.lines) } ?: emptyList(); val top = lines.firstOrNull(); val white = t.now.white; val low = t.whiteBottom
        fun ahead(l: Line) = (Score.win(l) >= 50) == white
        val i = lastYours(t); val g = if (simple) null else grades[i]?.first
        val m = if (help != Help.RATE) best(t) else null
        val win = top?.let { val w = Score.win(it); (if (white) w else 100 - w).toFloat() / 100 }
        val score = if (top == null || t.now.over) "" else Score.text(top, !white)        // from White's side, like Chess.com
        val (mine, theirs) = Prefs.colors(prefs, low)
        return Shown(
            State.ON, note, foe, score = score, whiteAhead = top == null || ahead(top), yours = t.yourTurn,
            move = m?.let { t.now.san(it) }, piece = m?.let { abs(t.now.b[it.from].toInt()) } ?: 0,
            result = if (!t.now.over) null else if (!t.now.mate) "Draw" else if (t.yourTurn) "Checkmate" else "You won!",
            options = if (m == null || help != Help.ARROW) emptyList() else lines.filter { it.pv.isNotEmpty() }.take(if (simple) 1 else 3).map { l ->
                val w = line(t.now, l.pv, 5); Option(Score.text(l, !white), ahead(l), w.substringBefore(' '), w.substringAfter(' ', ""))
            },
            last = if (g != null) t.pos[i].san(t.moves[i]) else null, grade = g, better = if (g != null && g > Grade.GOOD) better[i] else null,
            simple = simple, accuracy = if (simple || grades.isEmpty()) null else grades.values.map { Score.accuracy(it.second) }.average().toInt(),
            counts = grades.values.groupingBy { it.first }.eachCount(), help = help,
            hand = if (!hand) null else Hand(t.now.b, low, m?.from, if (help == Help.ARROW) m?.to else null, t.moves.lastOrNull(), pick,
                if (pick < 0) emptyList() else t.now.legal.filter { it.from == pick }.map { it.to }, promo.isNotEmpty(), t.moves.isNotEmpty(), prefs.mini, mine, theirs),
            real = if (!hand || !real) null else spot()?.let { sp -> Real(sp, catching, own, if (first >= 0) Vision.screen(first, low) else null, low,
                if (edit) ed.copyOf() else if (catching) t.now.b.copyOf() else null, t.now.white, edit, brush, editWhite) },
            marks = (if (hand && real && !catching && !lining && !edit) spot() else area)?.let { r ->
                Marks(r, m?.let { Vision.screen(it.from, low) }, if (help == Help.ARROW) m?.let { Vision.screen(it.to, low) } else null,
                    if (g != null && prefs.badges) Vision.screen(t.moves[i].to, low) else null, g, if (prefs.bar && !simple) win else null, score, mine,
                    t.moves.lastOrNull()?.takeIf { t.yourTurn }?.let { b -> mv(Vision.screen(b.from, low), Vision.screen(b.to, low)) }, theirs)
            },
        )
    }

    // Everything below runs on the main thread.
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private var layer: BoardView? = null
    private var box: ComposeView? = null
    private val ui = Ui()
    private var drawn: State? = null
    private var board = false                                    // the tap-in board is up
    private var catcher: ComposeView? = null                     // takes your taps on Chess.com's board
    private var caught: RectF? = null
    private var grid: ComposeView? = null                        // the line-up grid
    private var bar: ComposeView? = null                         // the tray while unlocked
    private var dock: ComposeView? = null                        // Bot moved, under Chess.com's board
    private var dockAt: WindowManager.LayoutParams? = null
    private val at by lazy {
        params(-2, -2, WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL).apply { x = prefs.p.getInt("x", dp(8)); y = prefs.p.getInt("y", dp(40)) }
    }
    internal val acts by lazy {
        Acts(
            tap = { ui.open = !ui.open },
            hold = { ui.open = !ui.open },
            catch = { h.post { catchStart() } },
            real = { q -> h.post { realTap(q) } },
            other = { ui.open = false; h.post { track?.let { t -> if (real && t.yourTurn) { own = true; catching = true; first = -1; note = ""; show(false) } } } },
            line = { ui.open = false; h.post { if (real) { lining = true; catching = false; first = -1; show(false) } } },
            mini = { ui.open = false; h.post { prefs.onBoard = false; real = false; catching = false; lining = false; show(false) } },
            lined = { r -> h.post { saveSpot(r); lining = false; show(false) } },
            unlock = { ui.open = false; h.post { unlock() } },
            lock = { h.post { lock() } },
            relock = { h.post { edit = false; brush = 0; first = -1; note = ""; show(false) } },
            brush = { k -> h.post { brush = k; first = -1; show(false) } },
            setup = { h.post { if (edit) { ed = Pos.START.b.copyOf(); editWhite = true; first = -1; show(false) } } },
            next = { w -> h.post { editWhite = w; show(false) } },
            dock = { dx, dy ->
                prefs.p.edit().putInt("dockX", prefs.p.getInt("dockX", 0) + dx.toInt()).putInt("dockY", prefs.p.getInt("dockY", 0) + dy.toInt()).apply()
                dockAt?.let { p -> p.x += dx.toInt(); p.y += dy.toInt(); dock?.let { wm.updateViewLayout(it, p) } }
            },
            erase = { q -> h.post { if (edit) { ed[q] = 0; first = -1; show(false) } } },
            unline = { h.post { lining = false; if (spot() == null) { real = false; note = "Using the small board. Line up Chess.com's board from Settings any time." }; show(false) } },
            drag = { dx, dy ->
                val m = wm.maximumWindowMetrics.bounds
                at.x = (at.x + dx).toInt().coerceIn(0, m.width() - dp(80)); at.y = (at.y + dy).toInt().coerceIn(0, m.height() - dp(60))
                box?.let { wm.updateViewLayout(it, at) }
                prefs.p.edit().putInt("x", at.x).putInt("y", at.y).apply()
            },
            yes = { h.post { if (state == State.ASK) { wantBegin = true; tries = 0; show(false); again(0) } } },
            no = { ui.open = false; h.post { stop(); asked = true; failed = false; note = "Off for this game."; show(true) } },
            start = { h.post { search() } },
            reset = { h.post { stop(); track = null; grades.clear(); better.clear(); foe = null; engine.close(); engine.newGame(); search() } },
            stop = { ui.open = false; h.post { stop(); asked = true; note = "Stopped. Tap below to carry on."; show(true) } },
            share = { ui.open = false; h.post { track?.let { t -> share(pgn(t)) } } },
            help = { v -> h.post { prefs.help = v } },
            hand = { h.post { stop(); track = null; byHand(null); forced = hand } },
            color = { w -> h.post { startByHand(w) } },
            square = { q -> h.post { square(q) } },
            promote = { k -> h.post { track?.let { t -> promo.firstOrNull { it.promo == k }?.let { enter(t, it) } } } },
            undo = { h.post { if (hand) track?.let { t ->
                if (edit) return@let
                if (pick < 0 && promo.isEmpty() && first < 0) { t.undo(); grades.keys.removeAll { it >= t.moves.size }; ponder(); if (real) { catching = !t.yourTurn; own = false } }
                pick = -1; promo = emptyList(); first = -1; note = ""; show(false)
            } } },
            size = { h.post { prefs.mini = (prefs.mini + 1) % 3; show(false) } },
            report = { h.post {
                said = note; wantReport = true; note = "Making the report\u2026"; show(rect != null); again(0)
                h.postDelayed({ if (wantReport) report(null) }, 4000)          // no new picture came: send what there is
            } },
        )
    }

    /** Looks for the board from scratch, then asks who you're playing. */
    private fun saveSpot(r: RectF) = screen().let { prefs.spot = Spot.save(r, it.width(), it.height()) }

    private fun search() { wantAsk = true; asks = 0; blind = 0; rect = null; onScreen = null; lastKey = ""; failed = false; note = ""; show(false); again(0) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun params(w: Int, hh: Int, flags: Int) = WindowManager.LayoutParams(w, hh, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or flags,
        PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0
    }

    private fun hide() {
        layer?.let { try { wm.removeView(it) } catch (_: Exception) {} }; layer = null
        box?.let { try { wm.removeView(it) } catch (_: Exception) {} }; box = null
        catcher?.let { try { wm.removeView(it) } catch (_: Exception) {} }; catcher = null; caught = null
        grid?.let { try { wm.removeView(it) } catch (_: Exception) {} }; grid = null
        bar?.let { try { wm.removeView(it) } catch (_: Exception) {} }; bar = null
        dock?.let { try { wm.removeView(it) } catch (_: Exception) {} }; dock = null; dockAt = null
        drawn = null
    }

    private fun draw(v: Shown) {
        if (layer == null) layer = BoardView(this).also { wm.addView(it, params(-1, -1, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)) }
        if (v.state == State.ASK && drawn != State.ASK) ui.open = true          // the question opens by itself
        if (v.state != State.ASK && v.state != drawn && drawn != null) ui.open = v.state == State.OFF && (v.failed || v.busy)   // say why it went off
        if (v.lining != null) ui.open = false
        val card = v.hand != null && v.lining == null && v.real == null                                  // on Chess.com's board the menu opens only when you tap
        if (card && !board) ui.open = true
        board = card
        drawn = v.state; ui.shown = v; layer?.marks = v.marks
        if (box == null) box = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@CoachService); setViewTreeSavedStateRegistryOwner(this@CoachService)
            setContent { Overlay(ui, acts) }
            wm.addView(this, at)
        }
        val r = v.real?.takeIf { it.catching || it.edit }?.board
        if (r != caught) {
            catcher?.let { try { wm.removeView(it) } catch (_: Exception) {} }; catcher = null; caught = r
            if (r != null) catcher = view { Catcher(ui.shown.real, acts.real, acts.erase) }.also {
                wm.addView(it, params(r.width().toInt(), r.height().toInt(), 0).apply { x = r.left.toInt(); y = r.top.toInt() })
            }
        }
        val d = v.real?.takeIf { v.state == State.ON && v.lining == null }?.board
        if (d == null) { dock?.let { try { wm.removeView(it) } catch (_: Exception) {} }; dock = null; dockAt = null }
        else {
            val w = (d.width() * 0.42f).toInt()
            val x = (d.right - w - dp(6)).toInt() + prefs.p.getInt("dockX", 0); val y = (d.bottom + dp(4)).toInt() + prefs.p.getInt("dockY", 0)
            val p = dockAt
            if (dock == null || p == null) { val n = params(w, -2, 0).apply { this.x = x; this.y = y }; dockAt = n; dock = view { Dock(acts) }.also { wm.addView(it, n) } }
            else if (p.x != x || p.y != y || p.width != w) { p.x = x; p.y = y; p.width = w; wm.updateViewLayout(dock, p) }
        }
        val e = v.real?.takeIf { it.edit }
        if (e == null) { bar?.let { try { wm.removeView(it) } catch (_: Exception) {} }; bar = null }
        else if (bar == null) bar = view { ui.shown.real?.let { EditBar(it, ui.shown.note, acts) } }.also { wm.addView(it, params(-1, -2, 0).apply { gravity = Gravity.BOTTOM }) }
        val l = v.lining
        if (l == null) { grid?.let { try { wm.removeView(it) } catch (_: Exception) {} }; grid = null }
        else if (grid == null) {
            val full = screen().width().toFloat()
            grid = view { LineUp(l, full, acts.lined, acts.unline) }.also { wm.addView(it, params(-1, -1, 0)) }
        }
    }

    private fun view(content: @androidx.compose.runtime.Composable () -> Unit) = ComposeView(this).apply {
        setViewTreeLifecycleOwner(this@CoachService); setViewTreeSavedStateRegistryOwner(this@CoachService); setContent(content)
    }

    /** Saves a picture of the Chess.com screen and how it was read, then offers to share it. Only when you tap Send a report. */
    private fun report(now: Bitmap?) {
        wantReport = false
        val old = kept?.takeIf { failed && System.currentTimeMillis() - keptAt < 300000 }        // what it couldn't read beats what's there now
        val b = old ?: now
        note = try {
            Report.save(this, b, buildString {
                append("Bot Coach ${packageManager.getPackageInfo(packageName, 0).versionName} on Android ${android.os.Build.VERSION.RELEASE}, ${android.os.Build.MODEL}\n")
                append("state $state, board $rect, said $sign $because, learned ${looks.of.size} of 12 pieces, screenshot errors $blind, note: $said\n")
                track?.let { append("position ${it.now.fen()}\n${it.game()}\n") }
                if (b == null) append("no picture\n") else {
                    append("picture ${b.width} x ${b.height}, ${if (old != null) "from when it failed" else "taken now"}\n")
                    val g = Img(b.width, b.height, IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) })
                    val r = Vision.find(g)
                    if (r == null) append("no board found, ${Vision.nearest(g)}\n") else {
                        val s = Vision.read(g, r)
                        append("board $r, light/dark split ${Vision.split(s)}, start ${Start.match(s) != null}\n")
                        for (y in 0..7) append((0..7).joinToString("  ") { c -> s[y * 8 + c].let { q -> "%s%3d/%3d".format(if (q.full) "#" else ".", (q.cover * 100).toInt(), q.lum.toInt()) } }).append('\n')
                    }
                }
            })
            try { Report.share(this)?.let(::startActivity) } catch (e: Exception) { Log.w(TAG, "report", e) }
            "Report saved in Downloads, in the ${Report.FOLDER} folder. If no share menu opened, send the files from there or from the Bot Coach app."
        } catch (e: Exception) { Log.w(TAG, "report", e); "Couldn't save the report: ${e.message ?: e}" }
        show(rect != null)
    }

    private fun keep(b: Bitmap) { kept = b.copy(Bitmap.Config.ARGB_8888, false); keptAt = System.currentTimeMillis() }

    private fun share(pgn: String) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, pgn)
        try { startActivity(Intent.createChooser(i, "Open game in").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { Log.w(TAG, "share", e) }
    }

    companion object {
        private const val TAG = "BotCoach"
        private const val CHESS = "com.chess"
    }
}
