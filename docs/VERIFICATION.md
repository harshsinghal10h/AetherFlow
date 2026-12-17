# AetherFlow 0.2.0 · build and test report

The installable file is **AetherFlow-0.2.0.apk**, version code 2, package `dev.aetherflow.launcher`. It targets API 35 and supports API 29 and newer. It is the optimized release build signed with the same Android debug certificate as the earlier 0.1 test APK. Use a private distribution key for production.

## Installation

Run `adb install -r AetherFlow-0.2.0.apk` or open the APK on an Android device and follow Android’s installation prompts. Open the app first. Select **Settings → Set default launcher** to use it as Home. Keep your existing launcher available. You can switch back under **Android Settings → Apps → Default apps → Home app**. Export a layout backup before trying another signing identity.

## Gradle outputs

- `app/build/outputs/apk/debug/app-debug.apk` is the debuggable package.
- `app/build/outputs/apk/release/app-release-unsigned.apk` is the minified release before test signing.
- `AetherFlow-0.2.0.apk` is the optimized package after signing. Verify the SHA-256 below after download.

For the Gradle checks, the build host used cached dependencies, JDK 17, the Gradle wrapper and local Robolectric runtimes. The project README includes fresh build instructions.

## Test results

| Check | Observed result |
| --- | --- |
| Cargo | 13 passing tests. Includes deterministic fixtures, native search, variable-span placement, alphabet rail, cryptographic backup validation and synthetic Nova archives. |
| Kotlin and Android | 18 tests passed, zero failed or skipped. Includes two JNI bridge tests with a fresh native build, eight Android logic tests and eight tests in native-graphics Robolectric suites for Android 10 and Android 15. |
| Gradle | Debug and release assembled. R8 minification and resource shrinking ran on release. All 12 modules completed debug lint. |
| Lint | Zero errors, 2 warnings. The Android 13 back-callback flag is ignored on older systems. Android 12 data extraction rules have no legacy fullBackupContent counterpart. The application sets allowBackup to false. |
| APKs | ZIP integrity, 16 KB zip alignment, Home category, application ID, API levels, JNI library bytes and exported symbol checked in all three APKs. Both installable APKs passed signature verification. The unsigned release needs signing. |
| Native targets | arm64-v8a, armeabi-v7a and x86_64. Both 64-bit libraries have 16 KB load segment alignment. |

## Android 10 emulator installation

The signed APK passed an in-place upgrade and Home launch on a 360 × 740 Android 10 x86_64 emulator. Android first installed 0.1.0 (version code 1) and then installed 0.2.0 (version code 2) with the replace flag, without uninstalling or clearing data. The package manager reported the expected version after each step.

An explicit MAIN intent with the HOME category opened `dev.aetherflow.launcher/.LauncherActivity`. Android reported it as the resumed activity and returned a live process ID. The [emulator screenshot](Android-10.png) shows the six installed apps, clock, alphabet and bottom controls. The test left the default Home selection unchanged. It did not check preservation of a customized layout. The first software emulator restarted during boot, so the successful run used a single emulated CPU. Its timing is unsuitable for performance claims.


## UI coverage

Android 15 runs at 412 × 892 dp and 800 × 720 dp. Android 10 runs at 360 × 740 dp. Both use test-only app labels. The Android 15 suite loads the runtime shader, exercises Flow, Canvas, Hybrid, drawer filtering, calculator conversion, app groups, folder pages, an integrated dock, action assignment, theme saving, profile filtering and favorite reordering. It checks light, dark and black settings. Additional tests dispatch directional swipes, verify hidden shortcuts stay hidden, place a tile next to a multi-cell widget and make sure the layout lock prevents movement. Other cases check the Android 10 fallback, a separate wide layout, a draggable scrollbar, folder initials, channel privacy, badge color sampling and crop bounds. For Android 10, the test verified that the merged manifest requests the AndroidX receiver permission and supplied the install-time grant in Robolectric. The render files in the source archive come from these tests. They do not measure physical GPU performance.

## Search measurements

Each run makes 200 exact-name queries against 1,000 synthetic entries using optimized Rust on the build host. JNI and screen drawing are excluded. The emulator was running concurrently. Median times were below 1 ms. Slower queries exceeded that threshold in two runs.

| Run | Median µs | 95th percentile µs |
| --- | ---: | ---: |
| 1 | 205 | 589 |
| 2 | 221 | 5882 |
| 3 | 236 | 3009 |

## Limits

No physical phone was connected. The suite does not certify 120 Hz, all OEM gesture behavior, live third-party widgets, private or managed profiles, a user’s real Nova backup, biometric hardware, notification replies, Tasker, battery consumption or complete commercial parity. These results come from local runs. The source archive includes a GitHub Actions workflow for repeat builds. See [the feature matrix](FEATURE_PARITY_MATRIX.md) for individual gaps.

## File identity

- APK SHA-256 `9d211b88d6310b52ae95d14965a9dfd61e4701d495c83e4b0efde1c696259169`
- Signing certificate SHA-256 `25cbd218512a12e063ebaf883c4ab4d67537261850b225096474762be8149ab1`
