# AetherFlow 0.2.0

A native Android home-screen replacement for Android 10 and newer. Package `dev.aetherflow.launcher` targets Android 15. This development build combines a list-based home with a paged grid. See [feature coverage](docs/FEATURE_PARITY_MATRIX.md) and [verification](docs/VERIFICATION.md) before testing.

![Flow, drawer, Theme Studio, Canvas, a folder and custom tabs on Android 15](docs/Launcher-screens.jpg)

These Android 15 test renders use sample entries. On a device the launcher reads installed apps and published shortcuts from Android.

## Install and try

[Download the 0.2.0 test APK in a ZIP](https://github.com/harshsinghal10h/AetherFlow/raw/refs/heads/main/downloads/AetherFlow-0.2.0-install.zip). Extract the APK before installing. This is the same build used in the [Android 10 upgrade test](docs/VERIFICATION.md). The ZIP contains one file. The extracted APK has SHA-256 `9d211b88d6310b52ae95d14965a9dfd61e4701d495c83e4b0efde1c696259169`.

1. Install **AetherFlow-0.2.0.apk**, the optimized APK signed with a temporary Android debug key. With platform tools installed, run `adb install -r AetherFlow-0.2.0.apk` from your download directory. The larger `app-debug.apk` is for debugging. Both use the same test certificate.
2. Open AetherFlow from the current launcher. Use the gear button and **Set default launcher** when ready. To return, use **Android Settings → Apps → Default apps → Home app** and select the previous launcher.
3. Use the bottom menu for Apps. Hold an app to favorite it, edit its label, add it to a dock or place it on a desktop page. In Canvas, hold and drag a tile to move it.
4. Tap the three strokes at bottom right to choose Flow, Canvas or Hybrid. Hybrid reserves the first page for Flow. Put grid apps on page two or later. Hold the strokes for Theme Studio.
5. In Flow, drag down the alphabet. Move inward to select from the floating group or release on a letter to browse the drawer. Use **Settings → Favorites** to reorder pinned items.
6. Open **Settings → Permissions** to enable only the services you want. Start music in an external player and return to Flow. The card appears for a supported active session after notification access is granted. Control availability depends on the session.
7. Try `(125 * 4.5) + sqrt(144)`, `72F to C`, `5km to miles`, `!w Helsinki` or `/` in Search.

The unsigned release APK requires signing with your own key before installation. A differently signed build cannot replace the debug APK in place. Export a backup before changing signing identities. Use your own release key for distribution.

## New controls

- **Flow** — Open Quick layout and choose Reorder favorites, or enable drag handles in Theme Studio. Drag a handle up or down. Hold the first or last app in an alphabet preview to scroll longer groups.
- **Drawer** — Select List or Grid in Drawer settings, turn off Alphabet in every layout and turn on Fast scrollbar. Drag the right edge to see the current letter.
- **Folders** — Open a group’s Folder options. Enter initials or an emoji, or choose a photo. A photo takes priority. Remove it to use the text or preview again. Adjust the crop with position and zoom controls.
- **Notifications** — In Badges, choose Icon for a color sampled from the app. Hold an app with active notifications to choose which channels appear in AetherFlow. These controls leave Android’s notification delivery unchanged.
- **Desktop** — Enable Drop icons to create folders and drag one icon onto another. Place a group from its member editor. Choose a search position and configure its two buttons. The optional dock overlay opens from the bottom edge.
- **Widgets** — Choose a live widget and accept Android’s binding prompt. Open its placement settings to move it from the stack to a page, dock or group. On a page, drag the upper-left handle to move or the lower-right handle to resize.
- **Gestures** — Bind a gesture to a launcher action, installed app, shortcut, exported activity, phone action or Tasker task. Hold an app to edit its three directional actions. Use a Tasker binding only for a task you trust.
- **Theme Studio** — Save named themes, import a font, or choose a badge style. Open an app editor for a photo icon, shape, icon pack or device unlock requirement.
- **Wellbeing** — Choose apps for session reminders, select digest hours and name focus profiles. In Search, type `/focus` followed by a profile name. The digest appears in Flow for selected active notifications.
- **Feed** — Choose Today, News or None for a right swipe. News accepts a direct HTTPS RSS or Atom URL. Choose file folders explicitly for recent screenshots and downloads.
- **Backup** — Type `/backup` for a local snapshot. Settings → Backup lists up to five snapshots. Tap one twice to restore. The portable export can use a password. A forgotten password cannot be recovered.

## Build

Use JDK 17, Android SDK Platform 35, Build Tools 35.0.0, Android platform tools, NDK r27c, Rust 1.89 and cargo-ndk 4.1.2. Set `JAVA_HOME`, `ANDROID_HOME` and `ANDROID_NDK_HOME`. Install the Android Rust targets and run the wrapper from the project root.

```sh
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
cargo install cargo-ndk --version 4.1.2 --locked
cargo test --manifest-path rust-core/Cargo.toml
./gradlew testDebugUnitTest lintDebug
./gradlew assembleDebug assembleRelease
bash scripts/check-packages.sh
```

Gradle builds native libraries for all three targets under `app/src/main/jniLibs`. Dependencies and Robolectric's Android 10 and Android 15 runtimes are downloaded during the first build. The source archive omits build caches, compiled native libraries and signing material.

- Debug output is `app/build/outputs/apk/debug/app-debug.apk`.
- Release output is `app/build/outputs/apk/release/app-release-unsigned.apk`.
- Test renders are written to `app/build/screens/`. UI test entries are local fixtures and are never included in the launcher catalogue on a device.

The included GitHub Actions workflow runs tests, lint, APK builds and binary checks when installed at the root of a repository. It has read-only repository permissions. It uploads debug and unsigned release artifacts. The workflow does not hold a signing key. A local debug build or a fresh CI run will normally have a different test certificate from the download.

To run the installation check against a booted test emulator, use the serial from `adb devices`. The optional previous build must be signed with the same key. The script checks the installed version, opens AetherFlow as Home, verifies the foreground activity and captures a screenshot. It leaves the default Home preference unchanged.

```sh
bash scripts/smoke-emulator.sh emulator-5554 AetherFlow-0.2.0.apk AetherFlow-test.apk
```

## Design sources

The Liquid Glass reference informed separate optical and reading layers. The App Designer and Unslop references informed the type hierarchy, spacing and contrast review. Sakuga informed the animation timing. The Rust reference informed the single request envelope and shared fixtures. The AETHER archive exceeded the file transfer limit, so the session player is an independent implementation. Font and design notices are in `docs/licenses/`.

