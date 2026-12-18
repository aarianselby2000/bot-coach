# Bot Coach

Suggests moves and rates yours while you play Chess.com's bots. It watches the board if Chess.com allows it. If not, you tap the moves in. You make every move.

## Set up (once)
1. Install BotCoach.apk and open Bot Coach.
2. Tap Test the engine. It should say it works after about a second.
3. Tap Open Accessibility settings, then Installed apps, then turn on Bot Coach.
   If Android calls it a restricted setting: App info, the three dots, Allow restricted settings, then try again.

Needs Android 14 or newer and a 64-bit phone.

## Use
1. Start a bot game in the Chess.com app, with or without a clock.
2. Bot Coach asks if it's a bot. Tap yes if it is. It asks again for every new game. You can also join a game that's already going: tap the button, then I'm playing a bot.
3. Bot Coach passes the whole game to Stockfish and the arrow shows its move. It avoids repeating moves into a draw when you're winning. To see more, open the Bot Coach app and turn off Just Stockfish's move. Then the bar above the board shows who is winning (white part = White). Each of your moves gets a mark: star (best), check (good), ?! (inaccuracy), ? (mistake), ?? (blunder).
4. Tap the floating button to see the move, stop, or share the game as PGN to an app such as Chessis. Drag the button to move it.
5. With Just Stockfish's move off, the button also shows the top three moves, your accuracy and less help. In the Bot Coach app you can change the amount of help and the marker color, or turn off the bar and the marks. The small board there shows how it will look. Check for update is there too.

## When Chess.com blocks screenshots
Chess.com blocks screenshots and screen recording during games on Android to keep them fair, and as of December 2026 that includes bot games. Bot Coach does not get around the block. It asks if it's a bot, then works on Chess.com's own board:
1. Answer Yes, I'm White or Yes, I'm Black. Do this at move one.
2. The first time, line up the board: drag and pinch the grid until its squares sit on Chess.com's, then tap Done. Full width snaps it to the screen's width. Bot Coach remembers it, so you only do this again if the layout changes (an app update, a new display size, or turning the phone sideways).
3. Your turn: Stockfish's arrow is drawn on Chess.com's board, in your pieces' color, with the bot's last move as a see-through arrow in its color (Arrows in each side's color, in the app; turn it off to use the marker color). Play that move in Chess.com as usual; the arrow lets your taps through.
4. Bot's turn: tap Bot moved, the green button just under Chess.com's board on the right, styled like Chess.com's own buttons. If it covers something, hold it and drag it once; it stays where you leave it. Then tap the two squares of the bot's move, in either order (Chess.com lights them up). The frame around the board takes the color of the side whose move it's waiting for. To castle, tap the king and where it lands, or the king and its rook. Played something other than the arrow? Tap your own move first; Bot Coach notices and then waits for the bot's.

While you tap, ghost pieces show where Bot Coach thinks every piece is, drawn in Chess.com's own piece set (pick yours in the app; the pictures load from Chess.com the first time and stay on the phone). Over a matching piece a ghost almost disappears, so only gaps show. Any ghost besides the bot's moved piece means it lost track: use Undo, or Unlock.

The menu (tap the floating button to open or close it) always has the same six buttons in the same places: Undo, Unlock board, Line up board (1-pixel lines; the arrows nudge the grid 1 pixel at a time), Small board, New game and Share. It never opens by itself. Bot moved always says the same thing and stays in the same spot; tapping it again while it waits starts the taps over. A pawn that reaches the end becomes a queen.

Unlock board lets you move pieces anywhere, for a bot with a custom start position, a different promotion, or to fix a mistake. Bot Coach's pieces show small in each square's corner. Tap a piece, then the square it goes to; hold a square to empty it. Below the board, choose White next or Black next, then Lock: that becomes the game. Castling is allowed where king and rook are on their starting squares.

Small board (also a switch in the app, under When Chess.com blocks the screen): a board of Bot Coach's own that floats over the game, for tapping both sides' moves in. Undo takes back one move, Size changes its size, tapping the floating button hides or shows it, and dragging the button moves it.

## Bots only
Chess.com allows outside help against its bots and bans it against people. Bot Coach looks for things only bot games have (the Challenge, Friendly and Assisted choices, the Hint and Undo buttons) and things only games against people have (searching for an opponent, offering a draw). With a person it stays off. A clock is ignored, because bots can have one. It can miss a game against a person, so your answer is what counts.

## Not checked yet
Tested on drawn boards (900 screens, 5 board styles), not in the real Chess.com app. The bot and person words come from Chess.com's help pages and best guesses. If something is off, tap the floating button, then Reset to forget the game and start over, or Send a report. A report is two files saved in Downloads, in the Bot Coach folder: a picture of the Chess.com screen and how it was read. A share menu opens too, and the Bot Coach app can share the last report again. Send both files to Claude.

## For Claude
- `Chess.kt` rules and notation, `Vision.kt` board finding, reading and game tracking, `Shapes.kt` naming pieces by outline when joining a game before the piece style is learned, `Engine.kt` Stockfish over UCI and move grades, `Guard.kt` bot or person, `Report.kt` saving and sharing a report, `CoachService.kt` the service.
- Look: `Theme.kt` colors, buttons and piece shapes, `Overlay.kt` floating button and card, `Board.kt` arrow, bar and marks, `TapBoard.kt` the small board for tapping moves in, `OnBoard.kt` the line-up grid, the tap catcher, the unlock bar and the card for Chess.com's own board, `Sprites.kt` Chess.com's piece pictures (fetched on the phone, not stored in this repo), `Settings.kt` the app's screen. `LookTest` draws them all into `app/build/look` on the PC.
- Build from this folder with JDK 17: `gradle testReleaseUnitTest assembleRelease`, then copy the APK to `BotCoach.apk`.
- Stockfish 19 (GPL v3) is `app/src/main/jniLibs/arm64-v8a/libstockfish.so`, unchanged from the official `stockfish-android-arm64-universal` file. Its license is in `assets`. The file is not in this repository (about 100 MB): take it from https://github.com/official-stockfish/Stockfish/releases/tag/sf_19, which also has its source.
- Releases: https://github.com/aarianselby2000/bot-coach/releases, tag `b<versionCode>` with BotCoach.apk attached. Check for update reads the latest one.
