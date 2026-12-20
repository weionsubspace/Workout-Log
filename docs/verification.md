# Implementation verification

Verified on December 20, 2026 with JDK 17, Gradle 8.11.1, and Android SDK 36.

## Build and automated checks

`./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --no-daemon` completed successfully using the project-local toolchain.

- 22 tests passed. There were no failures, errors, or skipped tests. RepositoryTest contains 13 tests, TrainingTest contains 3, NumericPickerTest contains 2, and WorkoutViewModelTest contains 4.
- Android lint reported no errors. Its 11 warnings concern newer Android Gradle plugin or dependency versions.
- `python3 scripts/verify_assets.py` verified 302 exercises, 906 offline SVG frames, bundled attribution, and the offline manifest.
- Inspection of the generated APK confirmed that its assets contain 302 catalog records and 906 SVG frames.

The tests exercise catalog seeding, custom exercise preservation, routine snapshots, independent repeated exercise occurrences, single active workout enforcement, field edit merging, delete/add/undo ordering, finish behavior, backup validation, preference projection failure, unit conversion, and database reopening. New regression coverage checks common weight selections, backup round trips across backward clock adjustments, timer controls after reboot, Activity recreation during workout/routine saves, restore cancellation and duplicate confirmation, and rollback after a failed restore.

The initial independent review corrected distance picker increments and stale custom-exercise forms. A subsequent full review found five issues, all now fixed. Weight wheels include quarter-unit values. Backup validation preserves positive wall-clock timestamps without assuming chronological order. Timer controls pair new deadlines with the current boot identity. Restore becomes non-dismissible synchronously when accepted. Screen and routine-draft state belong to the saved ViewModel rather than queued composition callbacks. Independent review of these fixes found no remaining material issue within its scope. The review used an inherited model; model diversity was not verified.

Generated evidence is available at these paths after building.

- `app/build/test-results/testDebugUnitTest/TEST-com.wei.workout.RepositoryTest.xml`
- `app/build/test-results/testDebugUnitTest/TEST-com.wei.workout.TrainingTest.xml`
- `app/build/test-results/testDebugUnitTest/TEST-com.wei.workout.NumericPickerTest.xml`
- `app/build/test-results/testDebugUnitTest/TEST-com.wei.workout.WorkoutViewModelTest.xml`
- `app/build/reports/lint-results-debug.html`
- `app/build/outputs/apk/debug/app-debug.apk`

The latest local build transcript is `.tools/review-fixes-final.log`. The preceding review's failing clock and reboot checks are preserved in `.tools/code-review-regression-results.xml`. Build outputs and the local toolchain are ignored by version control.

## Device verification still required

ADB reported no connected device or emulator. The APK has not been launched on a physical device or emulator. Robolectric tests now recreate MainActivity during blocked database work and verify the retained ViewModel's destination and stored result. Touch interaction, rendering, physical-device rotation, accessibility, system file picker behavior, and Android process eviction remain unverified live. These simulated lifecycle tests do not prove the entire Android process lifecycle.

Before distributing this build, run the README's complete first-workout flow on a device. Check NumberPickers, swipe-to-reveal deletion and Undo, independent exercise rest settings, both RPE levels, offline guides, routine editing, backup and restore, dark mode, and resuming after process termination.

Background rest alerts, scheduled plans, Health Connect, and richer analytics are not implemented in this milestone.
