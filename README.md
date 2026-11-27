# BlackBox

Tiny, fast vault for Android (Samsung S20, Android 13). Pure Android framework: no AndroidX, no libraries.

## Build
1. Android Studio -> File -> Open -> select this `BlackBox` folder.
2. Let Gradle sync (it downloads Gradle 8.7 and the Android Gradle Plugin itself). If Android Studio offers a plugin upgrade, accept it.
3. Debug build: Run on your phone.
   Small release APK: Build -> Build Bundle(s)/APK(s) -> Build APK(s) after switching Build Variant to `release`
   (R8 shrinking is on; it is signed with the debug key so it installs directly).

## First run
1. Open BlackBox -> "Grant access" -> turn on "Allow access to manage all files".
2. Set your own PIN (4-8 digits, typed twice). After that BlackBox unlocks with your fingerprint, or your PIN if there is no biometric or you tap "Use PIN".
3. Share any file from Gallery / My Files / Downloads -> choose BlackBox. It hides instantly, no screen opens.

## Tips
- Folders / Photos / Videos / Others tabs: the last three show every matching file from all folders.
- View button (top right): small / medium / large grid, list, details, and a 2-6 column slider.
- Long-press a tile to select it (also works on folders), keep dragging to range-select.
- Hold a video tile for 3 seconds (without moving) to play a muted preview; let go to stop.

## App lock (Menu -> App lock)
1. Turn ON the BlackBox accessibility service.
   Android 13 blocks this for sideloaded apps at first: Settings -> Apps -> BlackBox -> three dots -> "Allow restricted settings", then enable the service.
2. Allow unrestricted battery so Samsung doesn't kill it.
3. Tap apps to lock them. Long-press an app for its own re-lock time.

## Notes
- Hidden files live in `/storage/emulated/0/.BlackBox` (hidden, `.nomedia`). They stay there if you uninstall: use Settings -> Restore everything first.
- Originals are removed only when the sharing app exposes a real file path (Gallery, My Files, Downloads). Apps that share through a private provider (WhatsApp, Telegram, Google Photos) get imported as a copy; delete the original yourself.
