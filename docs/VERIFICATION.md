# AetherFlow 0.2.0 · build and test report

The installable file is **AetherFlow-0.2.0.apk**, version code 2, package `dev.aetherflow.launcher`. It targets API 35 and supports API 29 and newer. It is the optimized release build signed with the same Android debug certificate as the earlier 0.1 test APK. Use a private distribution key for production.

## Installation

Run `adb install -r AetherFlow-0.2.0.apk` or open the APK on an Android device and follow Android’s installation prompts. Open the app first. Select **Settings → Set default launcher** to use it as Home. Keep your existing launcher available. You can switch back under **Android Settings → Apps → Default apps → Home app**. Export a layout backup before trying another signing identity.

## Test results

| Check | Observed result |
| --- | --- |
| Cargo | 13 passing tests. Includes deterministic fixtures, native search, variable-span placement, alphabet rail, cryptographic backup validation and synthetic Nova archives. |
| Kotlin and Android | 13 tests passed, zero failed or skipped. Includes two JNI bridge tests with a fresh native build, eight Android logic tests and three Compose UI tests on Robolectric with Android 15 native graphics. |
| Gradle | Debug and release assembled. R8 minification and resource shrinking ran on release. All 12 modules completed debug lint. |
| Lint | Zero errors, 2 warnings. The Android 13 back-callback flag is ignored on older systems. Android 12 data extraction rules have no legacy fullBackupContent counterpart. The application sets allowBackup to false. |
| Compiler | The Android notification priority property used by the optional quiet filter is deprecated. The filter cannot classify every notification channel accurately. |
| APKs | ZIP integrity, 16 KB zip alignment, Home category, application ID, API levels, JNI library bytes and exported symbol checked in all three APKs. Both installable APKs passed signature verification. The unsigned release needs signing. |
| Native targets | arm64-v8a, armeabi-v7a and x86_64. Both 64-bit libraries have 16 KB load segment alignment. |

## Android 10 device test

The Android 10 emulator run has not been verified.

## UI coverage

The Android 15 suite uses 412 × 892 dp with test-only app labels. It loads the runtime shader, exercises Flow, Canvas, Hybrid, drawer filtering, calculator conversion, app groups, folder pages, an integrated dock, action assignment, theme saving, profile filtering and favorite reordering. It checks light, dark and black settings. Additional tests dispatch directional swipes, verify hidden shortcuts stay hidden, place a tile next to a multi-cell widget and make sure the layout lock prevents movement. The render files in the source archive come from these tests. They do not measure physical GPU performance.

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

- APK SHA-256 `8efdfef057b9e99ca2237879d28d114cc0f2e674e1dae16e78a32fa62bcfee03`
- Signing certificate SHA-256 `25cbd218512a12e063ebaf883c4ab4d67537261850b225096474762be8149ab1`
