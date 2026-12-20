# First implementation verification

Verified on December 20, 2026 with JDK 17, Gradle 8.11.1, and Android SDK 36.

## Build and automated checks

`./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --no-daemon` completed successfully using the project-local toolchain.

- 12 tests passed. There were no failures, errors, or skipped tests. RepositoryTest contains 9 tests and TrainingTest contains 3.
- Android lint reported no errors. Its 11 warnings concern newer Android Gradle plugin or dependency versions.
- `python3 scripts/verify_assets.py` verified 302 exercises, 906 offline SVG frames, bundled attribution, and the offline manifest.
- Inspection of the generated APK confirmed that its assets contain 302 catalog records and 906 SVG frames.

The tests exercise catalog seeding, custom exercise preservation, routine snapshots, independent repeated exercise occurrences, single active workout enforcement, field edit merging, delete/add/undo ordering, finish behavior, backup validation, preference projection failure, unit conversion, and database reopening.

An independent read-only review found two UI defects. The distance picker now offers multiples of 10 meters while preserving the current value. Opening a new custom exercise clears the previous form's saved fields. The reviewer rechecked both fixes and found no remaining material issue within the bounded review. The parent rebuilt the APK and reran all checks after these fixes. The review used an inherited model; model diversity was not verified.

Generated evidence is available at these paths after building.

- `app/build/test-results/testDebugUnitTest/TEST-com.wei.workout.RepositoryTest.xml`
- `app/build/test-results/testDebugUnitTest/TEST-com.wei.workout.TrainingTest.xml`
- `app/build/reports/lint-results-debug.html`
- `app/build/outputs/apk/debug/app-debug.apk`

The local final build transcript is `.tools/build-final.log`. Build outputs and the local toolchain are ignored by version control.

## Device verification still required

ADB reported no connected device or emulator. The APK has not been launched on a device. Touch interaction, rendering, rotation, accessibility, system file picker behavior, and Android process eviction have not been verified live. The database reopen test verifies stored state, not the entire Android process lifecycle.

Before distributing this build, run the README's complete first-workout flow on a device. Check NumberPickers, swipe-to-reveal deletion and Undo, independent exercise rest settings, both RPE levels, offline guides, routine editing, backup and restore, dark mode, and resuming after process termination.

Background rest alerts, scheduled plans, Health Connect, and richer analytics are not implemented in this milestone.
