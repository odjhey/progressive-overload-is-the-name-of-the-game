# Progressive Overload for iOS

An offline training log for iPhone and iPad, built with Kotlin Multiplatform and Compose Multiplatform. Log, Calendar, Timer and Settings share the Kotlin UI and training model. A small Swift host presents the app. UIKit handles the Files picker and system clipboard.

<img src="screenshots/log.png" width="240" alt="iPhone Log with barbell squat, bench press and pull-up entries"> <img src="screenshots/calendar.png" width="240" alt="Calendar showing the same workout day with three entries and confirmed attendance">

Captured on an iPhone SE simulator after restoring a synthetic backup exported by the web app.

## Run on a simulator

Use an Apple Silicon Mac with Xcode, an installed iOS simulator runtime, and an arm64 JDK 17. The first build downloads the Gradle distribution and Kotlin/Compose dependencies. Open `iosApp/iosApp.xcodeproj`, select **ProgressiveOverload** and an iPhone simulator, and run. Xcode builds the shared Kotlin framework as part of the app build.

To build from this directory, run the following command.

```sh
xcodebuild -project iosApp/iosApp.xcodeproj -scheme ProgressiveOverload \
  -configuration Debug -destination 'generic/platform=iOS Simulator' build
```

Run the shared data and timer tests with `./gradlew :shared:jvmTest`. Run the iPhone UI tests with **Product → Test** in Xcode on a disposable simulator. The tests create, export and replace synthetic training data, then check the calendar, timer and clipboard. For a personal iPhone or iPad, choose your Apple development team in Signing & Capabilities and select the connected device as the run destination.

## Move a log between the web app and iPhone

1. In the source app, open Settings and export a complete JSON backup. Keep the file in Files or transfer it to the other device.
2. In the destination app, choose Restore backup and select that file. Review the incoming and current counts and the training dates. Save the destination safety backup when prompted.
3. Confirm replacement, then check the log and calendar. The complete backup carries training and saved filters. Each device keeps its own timer and defaults.

For a few exercises, use **Copy exercises** on the iPhone or **Copy to clipboard** on the web. On the other device, open **Paste import**, preview what will be added, and confirm the merge. A repeated paste skips entries already on the destination. To bring over pre-version-2 exports, use **Import original app files** and review the written/local date interpretation.

If the native app cannot read its current history, Settings offers **Export raw history**. That file preserves the original bytes, including damage that prevents JSON decoding. Keep it separately. A valid complete backup can be inspected in the web app or another installation while the original stays available for recovery.

## Port decisions

The existing web app and its approved design are the product reference. The native port shares its civil training dates, per-group units, stable IDs, attendance and silent deadline timer. A repeat creates a new entry with blank notes. Closing a changed draft offers Keep editing or Discard. Save the entry before force-quitting the app. The user explicitly starts rest after saving.

The native app has its own sandbox. Export/import is the bridge to browser data. Training and saved filters are replaced together in one UTF-8 JSON file under Application Support. The app rechecks the destination and reads the file back before it confirms a change. The timer and device preferences use their own files. Regular iOS device-backup settings apply to Application Support. Users can keep a separate portable backup in a location of their choice.

Historical records can carry fields from older versions of the web app. The port preserves those fields through a complete backup round trip. Turning off attendance keeps a workout that still has notes, metadata or linked entries. Clipboard import keeps the destination’s copy of an existing entry and reports differences in the preview. If conflicting identifiers make a match ambiguous, import stops before writing.

The Apple targets support arm64 iPhones and iPads and the Apple Silicon simulator. The JVM target runs the shared tests. The iOS deployment target is 15.0.

## Verification

On 8 December 2026, all 12 shared tests passed on the JVM and on Kotlin/Native in an iPhone SE (3rd generation) simulator. All five iPhone UI tests passed, covering record and repeat across relaunch, calendar attendance and rest, clipboard merging, Files cancellation and restore after saving a safety backup. An 11-inch iPad Air simulator also recorded and repeated an exercise, recovered both entries after relaunch and kept its controls centered after rotation. [iPad landscape capture](screenshots/ipad-landscape.png)

A synthetic three-exercise history traveled from the web app through iOS Files and back into a fresh web log. The two logs matched across exercise and entry IDs, kg/lb/quantity groups, workouts, filters and historical metadata. Separate iPhone checks covered all three original-format imports and byte-for-byte recovery of a damaged history file.

Xcode 26.2 built the simulator app and both Debug and optimized Release apps for arm64 hardware. The device builds used `CODE_SIGNING_ALLOWED=NO`. Runtime checks used iOS and iPadOS 26.2. The simulator linker reports an iOS 17.2 build stamp on Skiko’s ICU data object. Testing on iOS 15 and on a physical device remains open.
