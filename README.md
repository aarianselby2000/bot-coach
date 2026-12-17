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
Chess.com blocks screenshots during games on Android to keep them fair, and as of December 2026 that includes bot games. Bot Coach does not get around the block. It asks if it's a bot, then you tap the moves in on a small board that floats over the game:
1. Answer Yes, I'm White or Yes, I'm Black. Do this at move one.
2. Play Stockfish's move in Chess.com.
3. Tap in the bot's reply: its piece, then its square. Bot Coach takes it that you played Stockfish's move. If you played something else, tap that in first.

To castle, tap the king and then the square it lands on. Undo takes back one move. Size changes the board's size. Tap the floating button to hide or show the board, and drag it to move the board. New game starts over and asks again.

## Bots only
Chess.com allows outside help against its bots and bans it against people. Bot Coach looks for things only bot games have (the Challenge, Friendly and Assisted choices, the Hint and Undo buttons) and things only games against people have (searching for an opponent, offering a draw). With a person it stays off. A clock is ignored, because bots can have one. It can miss a game against a person, so your answer is what counts.

## Not checked yet
Tested on drawn boards (900 screens, 5 board styles), not in the real Chess.com app. The bot and person words come from Chess.com's help pages and best guesses. If something is off, tap the floating button, then Reset to forget the game and start over, or Send a report. A report is two files saved in Downloads, in the Bot Coach folder: a picture of the Chess.com screen and how it was read. A share menu opens too, and the Bot Coach app can share the last report again. Send both files to Claude.

## For Claude
- `Chess.kt` rules and notation, `Vision.kt` board finding, reading and game tracking, `Shapes.kt` naming pieces by outline when joining a game before the piece style is learned, `Engine.kt` Stockfish over UCI and move grades, `Guard.kt` bot or person, `Report.kt` saving and sharing a report, `CoachService.kt` the service.
- Look: `Theme.kt` colors, buttons and piece shapes, `Overlay.kt` floating button and card, `Board.kt` arrow, bar and marks, `TapBoard.kt` the board for tapping moves in, `Settings.kt` the app's screen. `LookTest` draws them all into `app/build/look` on the PC.
- Build from this folder with JDK 17: `gradle testReleaseUnitTest assembleRelease`, then copy the APK to `BotCoach.apk`.
- Stockfish 19 (GPL v3) is `app/src/main/jniLibs/arm64-v8a/libstockfish.so`, unchanged from the official `stockfish-android-arm64-universal` file. Its license is in `assets`. The file is not in this repository (about 100 MB): take it from https://github.com/official-stockfish/Stockfish/releases/tag/sf_19, which also has its source.
- Releases: https://github.com/aarianselby2000/bot-coach/releases, tag `b<versionCode>` with BotCoach.apk attached. Check for update reads the latest one.
