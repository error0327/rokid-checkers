# Rokid Checkers

Call out a move, watch your checker slide into place, and see what the computer does next. Rokid Checkers brings single-player American checkers to display-equipped Rokid Glasses. Play a quick match with the side touchpad or speak board coordinates in English.

<img src="docs/images/undo-easy.png" width="230" alt="Easy mode midway through a match with Undo 3 selected"> <img src="docs/images/game-over-player-wins.png" width="230" alt="Game Over showing You won, Restart and Exit"> 

*Game screenshots from v0.2.15 in a 480 × 640 Android emulator.*

**[Download Rokid-Checkers.apk](https://github.com/error0327/rokid-checkers/releases/latest/download/Rokid-Checkers.apk)** · [Release notes](https://github.com/error0327/rokid-checkers/releases/latest)

## Install on your glasses

You need display-equipped Rokid Glasses paired with the [Hi Rokid app](https://store.rokid.com/pages/apps-download) and access to Toolbox. Menu labels can vary with the app and firmware version.

The screenshots below show the relevant parts of the Hi Rokid app on Android.

1. **Download the APK on your phone.** Tap [Download Rokid-Checkers.apk](https://github.com/error0327/rokid-checkers/releases/latest/download/Rokid-Checkers.apk) and save it in Downloads.
2. **Open Toolbox.** With the glasses connected, open Hi Rokid and go to **Home** → **App Services** → **Toolbox**. Some versions show **Toolbox** right on Home. [Rokid Toolbox help](https://global.rokid.com/pages/faq)
   <img src="docs/images/hi-rokid-toolbox.png" width="430" alt="Hi Rokid Toolbox showing the Glasses app management card">

3. **Install to the glasses.** Tap **Glasses app management** → **Install a new app**, select **Rokid-Checkers.apk** from Downloads, and follow the prompts.

   <img src="docs/images/hi-rokid-install-app.png" width="430" alt="Install a new app button in Hi Rokid Glasses app management">

4. **Start a match.** In the glasses launcher, swipe to **Rokid Checkers** and tap. Swipe between **Easy**, **Normal**, and **Hard**, then tap to play.

   <img src="docs/images/undo-easy.png" width="210" alt="Rokid Checkers running on the Android emulator with an Easy match in progress">

## How to play

- **Swipe to move.** Swipe through legal moves and tap to confirm. The board has columns A–H and rows 1–8. Your pieces are solid and the computer's are outlined.
- **Speak a move.** Select **Mic**, grant microphone permission when prompted, and say “C three to D four.” You can speak both squares together or wait for the first square to appear before saying the second. Either letter-first or number-first works. Try “Charlie three to Delta four” if a letter gets misheard. English recognition uses a bundled Vosk model and runs on-device.
- **Try another take in Easy.** Swipe backward from **Mic** to **Undo** when it is your turn. Tap to take back your last move and the computer's reply. You get three undos per match.
- **Finish and play again.** The rules include mandatory captures, chained jumps, and kings. After the result appears, swipe to **Restart** for another match at the same difficulty or choose **Exit**.

In **Settings**, adjust vertical board position with a live preview, set how long the display stays awake, and choose the delay before the microphone reopens. When voice mode is active, the countdown appears beside the board. Select **Cancel mic** or double-tap to stop listening.

## Build and test

Install **JDK 17** and **Android SDK Platform 35**. The project uses the included Gradle 8.13 wrapper. Open the folder in Android Studio or run the following from the repo root.

On Windows

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

On macOS or Linux

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

The APK is at `app/build/outputs/apk/debug/app-debug.apk`. The minimum Android version is Android 12 (API 31). The release APK is a signed build of the debug variant. Switching to an APK signed by a different key can require removing the existing installation. Local app settings are removed when the app is uninstalled.

For an emulator preview, use an Android device at 480 × 640. Left and right arrow keys simulate swipes, and Enter simulates a tap. The published build was checked in the emulator. Touchpad behavior, microphone performance, and readability through the lenses still need verification on physical glasses.

Rokid Checkers is an independent community project. The bundled [Vosk English model](https://alphacephei.com/vosk/models) retains its [Apache 2.0 license](app/src/main/assets/vosk-model-small-en-us-0.15/LICENSE).
