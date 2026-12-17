# Bot Coach

Suggests moves and rates yours while you play Chess.com's bots. It only looks at the board and draws on top of it. You make every move.

## Set up (once)
1. Install BotCoach.apk and open Bot Coach.
2. Tap Test the engine. It should say "Working" after about a second.
3. Tap Open Accessibility settings, then Installed apps, then turn on Bot Coach.
   If Android calls it a restricted setting: App info, the three dots, Allow restricted settings, then try again.

Needs Android 14 or newer and a 64-bit phone.

## Use
1. Start a bot game in the Chess.com app, with no time limit.
2. Bot Coach asks if it's a bot. Say yes. It asks again for every new game.
3. The green arrow is the best move. The thin bar above the board shows who is winning (white part = White). Each of your moves gets a mark: star (best), check (good), ?! (inaccuracy), ? (mistake), ?? (blunder).
4. Tap the floating button for the top three lines, your accuracy, less help (which piece only, or ratings only), or to share the game as PGN to an app such as Chessis. Drag the button to move it.

## Bots only
Chess.com allows outside help against its bots and bans it against people. Bot Coach stays off until you say yes, and turns off if it reads a clock or days left beside the board. A game against a person with no clock showing would not be caught, so the answer to the question matters.

## Not checked yet
Tested on drawn boards (900 screens, 5 board styles), not on the real Chess.com app. The engine has not been run on the phone. If it misreads the board, take a screenshot of the game and send it to Claude.

## For Claude
- `Chess.kt` rules and notation, `Vision.kt` board finding, reading and game tracking, `Engine.kt` Stockfish over UCI and move grades, `Guard.kt` clock check, `CoachService.kt` the overlay, `BoardView` in `Board.kt` the drawing.
- Build from this folder with JDK 17: `gradle testReleaseUnitTest assembleRelease`, then copy the APK to `BotCoach.apk`.
- Stockfish 19 (GPL v3) is `app/src/main/jniLibs/arm64-v8a/libstockfish.so`, unchanged from the official `stockfish-android-arm64-universal` file. Its license is in `assets`. The file is not in this repository (about 100 MB): take it from https://github.com/official-stockfish/Stockfish/releases/tag/sf_19, which also has its source.
- Releases: https://github.com/aarianselby2000/bot-coach/releases, tag `b<versionCode>` with BotCoach.apk attached.
