# Progressive Overload for Android and iOS

An offline training log for Android, iPhone and iPad, built with Kotlin Multiplatform and Compose Multiplatform. Both apps use the same Log, Calendar, Timer and Settings screens and training model. Each platform handles local storage, file selection and clipboard transfers.

<img src="screenshots/android-log.png" width="220" alt="Android Log showing barbell squat, bench press and pull-up entries"> <img src="screenshots/log.png" width="220" alt="iPhone Log showing the same three exercises"> <img src="screenshots/calendar.png" width="220" alt="iPhone Calendar showing the workout day with three entries and confirmed attendance">

The Android 16 emulator and iPhone SE simulator show the same synthetic training log, originally exported by the web app.

## Run on Android

Open this `mobile` directory in Android Studio. Use JDK 17 and install Android SDK Platform 36 through the SDK Manager. Select **androidApp** and an emulator or connected device running Android 8.0 (API 26) or later. For command-line builds, set `ANDROID_HOME` to your SDK directory or set `sdk.dir` in `mobile/local.properties`.

Run these commands from this directory to build a debug APK and install it on a connected device.

```sh
./gradlew :androidApp:assembleDebug
adb install -r androidApp/build/outputs/apk/debug/androidApp-debug.apk
```

The debug APK uses the local Android debug key. Installing an update over an existing copy requires the same application ID and signing key. You can export a portable backup in Settings before changing installations.

To run the Android UI tests, connect a disposable emulator and run `./gradlew :androidApp:connectedDebugAndroidTest`. The tests create and repeat synthetic workouts, change the timer and attendance, and exercise Android Back, the clipboard and the document picker.

## Run on iOS

Use an Apple Silicon Mac with Xcode, an installed iOS simulator runtime, and an arm64 JDK 17. The first build downloads the Gradle distribution and Kotlin/Compose dependencies. Open `iosApp/iosApp.xcodeproj`, select **ProgressiveOverload** and an iPhone simulator, and run. Xcode builds the shared Kotlin framework as part of the app build.

To build from this directory, run the following command.

```sh
xcodebuild -project iosApp/iosApp.xcodeproj -scheme ProgressiveOverload \
  -configuration Debug -destination 'generic/platform=iOS Simulator' build
```

Run the shared data and timer tests with `./gradlew :shared:jvmTest`. Run the iPhone UI tests with **Product → Test** in Xcode on a disposable simulator. The tests create, export and replace synthetic training data, then check the calendar, timer and clipboard. For a personal iPhone or iPad, choose your Apple development team in Signing & Capabilities and select the connected device as the run destination.

## App Store release assets

For the next update or a first submission on another app, see the [iOS release guide and 1.0 lessons](app-store/README.md).

Xcode bundles two privacy manifests in the iOS archive. The app manifest declares no tracking, collected data types or direct use of required-reason APIs. The Skiko SDK manifest declares file timestamp reason `0A2A.1` for the `stat` and `fstat` calls in Compose's rendering library. App Store Connect also has a separate **App Privacy** questionnaire for the public product page. [App manifest](iosApp/iosApp/PrivacyInfo.xcprivacy) · [Skiko SDK manifest](iosApp/iosApp/SkikoPrivacy.bundle/PrivacyInfo.xcprivacy) · [JetBrains guidance](https://kotlinlang.org/docs/multiplatform/multiplatform-privacy-manifest.html#compose-multiplatform)

In the app version's **Previews and Screenshots** section, use the three portrait PNGs for each display in filename order. They show the training log, a repeat workout draft and the calendar with synthetic training data. [Apple screenshot specifications](https://developer.apple.com/help/app-store-connect/reference/app-information/screenshot-specifications/)

| Simulator | App Store display | Native pixels |
| --- | --- | --- |
| [iPhone 17 Pro](app-store/screenshots/iphone/) | Dynamic Island, medium | 1206 × 2622 |
| [iPad Pro 13-inch (M5)](app-store/screenshots/ipad/) | 13-inch iPad | 2064 × 2752 |

## Move a log between devices

1. In the source app, open Settings and export a complete JSON backup. Keep the file in Files or transfer it to the other device.
2. In the destination app, choose Restore backup and select that file. Review the incoming and current counts and the training dates. Save the destination safety backup when prompted.
3. Confirm replacement, then check the log and calendar. The complete backup carries training and saved filters. Each device keeps its own timer and defaults.

For a few exercises, use **Copy exercises** in the mobile apps or **Copy to clipboard** on the web. Move the copied text to the destination clipboard, open **Paste import**, preview what will be added, and confirm the merge. A repeated paste skips entries already on the destination. To bring over pre-version-2 exports, use **Import original app files** and review the written/local date interpretation.

If the native app cannot read its current history, Settings offers **Export raw history**. That file preserves the original bytes, including damage that prevents JSON decoding. Keep it separately. A valid complete backup can be inspected in the web app or another installation while the original stays available for recovery.

## Port decisions

The existing web app and its approved design are the product reference. The native port shares its civil training dates, per-group units, stable IDs, attendance and silent deadline timer. A repeat creates a new entry with blank notes. Closing a changed draft offers Keep editing or Discard. Save the entry before force-quitting the app. The user explicitly starts rest after saving.

Each installation keeps its own log. A complete backup moves it between platforms. Training and saved filters are replaced together in one UTF-8 JSON file in Android’s private app storage or iOS Application Support. The app rechecks the destination and reads the file back before confirming a change. The timer and device preferences use their own files. Regular device-backup settings apply. Settings also lets you save a portable backup in a location you choose.

Historical records can carry fields from older versions of the web app. The port preserves those fields through a complete backup round trip. Turning off attendance keeps a workout that still has notes, metadata or linked entries. Clipboard import keeps the destination’s copy of an existing entry and reports differences in the preview. If conflicting identifiers make a match ambiguous, import stops before writing.

The Apple targets support arm64 iPhones and iPads and the Apple Silicon simulator. The JVM target runs the shared tests. The iOS deployment target is 15.0.

## Verification

An Android 8.0 emulator (API 26) recorded a workout, reopened its history after a force-stop and preserved an edited load through rotation. When a private storage write failed, the editor kept the draft and the previous log. A retry saved the new entry once. Killing the app while the system picker was open preserved the destination during import and allowed a staged export to finish. A damaged, non-UTF-8 log also exported byte-for-byte.

An Android 16 emulator (API 36) used the system document picker to restore the iPhone’s three-exercise backup. Before confirming replacement, it exported its existing log to Downloads. It then exported its restored log and a fresh browser profile loaded the file. Exercise and entry IDs, kg/lb/quantity groups, attendance, filters and historical metadata matched after a browser reload. The web app also recovered a workout and its saved search from the interrupted Android 8 export.

All four Android device UI tests and all 12 shared JVM tests passed. Android lint reported zero errors and three SDK or dependency version advisories. Both debug and unsigned release APKs built successfully. The iOS simulator app also rebuilt and reopened its existing log after installing the update. Android testing used emulators.

On 8 December 2026, all 12 shared tests passed on the JVM and on Kotlin/Native in an iPhone SE (3rd generation) simulator. All five iPhone UI tests passed, covering record and repeat across relaunch, calendar attendance and rest, clipboard merging, Files cancellation and restore after saving a safety backup. An 11-inch iPad Air simulator also recorded and repeated an exercise, recovered both entries after relaunch and kept its controls centered after rotation. [iPad landscape capture](screenshots/ipad-landscape.png)

A synthetic three-exercise history traveled from the web app through iOS Files and back into a fresh web log. The two logs matched across exercise and entry IDs, kg/lb/quantity groups, workouts, filters and historical metadata. Separate iPhone checks covered all three original-format imports and byte-for-byte recovery of a damaged history file.

Xcode 26.2 built the simulator app and unsigned Debug and optimized Release apps for arm64 hardware with `CODE_SIGNING_ALLOWED=NO`. A physical iPhone 11 Pro Max installed and launched the development-signed version 1.0 (build 1) from commit `157133d`. The workout and backup tests ran on simulators using iOS and iPadOS 26.2. The simulator linker reports an iOS 17.2 build stamp on Skiko’s ICU data object. Testing on iOS 15 remains open.
