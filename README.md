# Workout

Workout is a native Android workout tracker with local storage. The first implementation supports routines, workout logging, exercise guides, completed history, and local backups.

## Run the project

Open this directory in Android Studio. Install Android SDK Platform 36 and use JDK 17. Sync Gradle, select a device running Android 8 or later, and run the `app` configuration.

To build from a shell with `JAVA_HOME` and the Android SDK configured, run:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
python3 scripts/verify_assets.py
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

This workspace also has project-local build tools under the ignored `.tools` directory. The Gradle wrapper is the portable entry point. `local.properties` contains this machine's SDK path and is not tracked.

## Use the first build

1. Open Plans and create a routine. Add exercises and edit each target set and rest duration.
2. Start the routine from Workout or Plans. Tap weight or reps to open a NumberPicker. Timed and distance exercises show their own fields.
3. Check completed sets. Each exercise starts its own configured rest duration in the single rest timer.
4. Swipe a set left and tap the red trash icon to remove it. The set number button also reveals the delete action. Undo restores the set.
5. Optionally record exercise RPE. Finish the workout and optionally record workout RPE. The summary reports unfinished sets before omitting them.
6. Open Progress to inspect the saved session. Close and reopen the app during a workout to resume it.
7. Use Settings to create a JSON backup. Restore validates the file and previews its contents before replacing local data.

## Current scope

The bank includes 302 exercises and 906 bundled SVG frames. Guides work without internet. Custom exercises support all five tracking kinds. Workout edits persist through Room. Routine changes do not rewrite active or completed sessions.

Rest countdowns are implemented in the app. Background notifications, sounds, and vibration are not implemented. Scheduled plans, Health Connect export, richer analytics, recovery estimates, automatic progression, warm-up generation, and merge restore are later milestones. The current release must not be described as the complete planned app.

The application requests no internet permission and disables Android system cloud backup. User-selected backup destinations can still be cloud-backed document providers. The user chooses the location through Android's file picker.

## Data and verification

Room stores individual exercise occurrences and sets. Weight uses kilograms internally, and distance uses meters. Unit conversion happens at the UI boundary. Backup import validates references, ordering, exercise fields, and completion timestamps before a transactional replacement. A pending preference row preserves the restored unit if its DataStore write fails.

Screen and routine-draft state use SavedStateHandle so asynchronous saves update the current Activity after recreation. Restore cannot be dismissed once replacement is accepted; a failed replacement returns to its preview.

Tests cover unit conversion, movement-kind validation, routine snapshot isolation, duplicate active sessions, field edit merging, delete/add/undo ordering, completion, backup validation, preference-write failure, database reopen, common weight selections, clock adjustments, rebooted timers, Activity recreation during saves, and restore cancellation/rollback. Live device testing remains separate from these tests.

[Implementation contract](docs/implementation-contract.md) records the approved behavior and milestone sequence. [Verification](docs/verification.md) records test results and device-test limitations. [Build plan](docs/build-plan.md) records the current verification scope. [Decision log](docs/decisions.tsv) records implementation decisions and evidence.

## Artwork

Workout Guide artwork is by Bryl Lim and Everkinetic under CC BY-SA 4.0. The app uses revision `aac599224bb9780305239607ef98540b7e0ce389`. Theme recoloring and the looping sequence are adaptations under the same artwork license. The catalog retains original source metadata.

Full notices and the upstream manifest are bundled in `app/src/main/assets/licenses`. The artwork license is available offline from each built-in exercise guide. The artwork license does not assign a license to this application's original code.
