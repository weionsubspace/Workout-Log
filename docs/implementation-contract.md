## Architecture

Implementation contract (20 December 2026)
Delivery sequence
Milestone 1 implements an offline Android app with a bundled exercise bank, custom exercises, routine editing, active workout logging, optional exercise/workout RPE, session restoration, completed workout history, unit settings, and versioned backup/replace restore. Milestone 2 adds scheduled plans, background rest alerts, richer analytics and Health Connect export with retry and duplicate prevention. Milestone 3 adds tested progression suggestions, warm-up generation, supersets/drop/failure sets, recovery estimates, and merge restore. BLE rep-to-heart-rate mapping remains the first optional feature after MVP. The broader feature sections below describe the roadmap; they are not all first-build deliverables.
Platform and storage
Use Kotlin, Jetpack Compose and Material 3 with Room, coroutines and StateFlow. Keep a single module with UI, domain and data boundaries. minSdk 26; compileSdk and targetSdk at least 36. Health Connect is optional and availability-gated on supported Android 9+ devices. No login, backend or INTERNET permission for the released core app. Keep Android system cloud backup disabled; migration uses explicit user-selected local files.
Exercise content
Bundle the pinned Workout Guide catalog (302 exercises) and all 906 SVG frames from revision aac599224bb9780305239607ef98540b7e0ce389. Frames total approximately 24.7 MiB before packaging. Preserve stable source IDs, source/version metadata and artwork credits/licenses. Animate three poses with play/pause, reduced-motion support and an accessible still frame. No network is required. Written instructions are absent from this catalog: show available animation/muscle metadata and mark written cues as unavailable until reviewed content is authored; never synthesize generic cues as exercise-specific instructions.
Input and measurement conventions
Support weight/reps, bodyweight reps, assisted-bodyweight reps, duration, and distance/duration. Store mass in kilograms and distance in meters; display lb/kg using explicit rounding only at input boundaries. Dumbbell load is per dumbbell and unilateral reps are per side; labels must say so. Assisted load is assistance, not added resistance. Do not mix bodyweight/assistance or timed sets into external-load volume or estimated 1RM charts.
Calculation rules and release gates
For eligible completed weighted working sets, volume is entered external load × reps (no inferred doubling), and estimated 1RM is weight × (1 + reps / 30), limited to 1–12 reps. Warm-ups and incomplete sets do not count toward PRs. Recompute derived metrics after editing/deleting history. Progression defaults to double progression: after all prescribed working sets reach the top of a rep range at the target load, suggest one equipment-specific increment next time; missing history or incomplete sets yields no increase. Suggestions are opt-in and never silently change a set.
Recovery percentages remain deferred until a versioned, example-tested model is implemented. Initial history may show time since last training; do not display invented readiness scores. Exercise RPE is optional; missing RPE must not become zero effort. Workout RPE is a separate session rating. Future recovery estimates must disclose uncertainty and must not claim to prevent injury or overtraining.
Required verification
Unit, database and integration checks are required for unit conversion, session restoration, per-exercise rest, workout completion, migrations, backup/restore and derived statistics. Test Android screen-off/background timing, denied permissions, process death, clock changes and repeated intervals on devices before enabling background alert claims. shortService is not a general fallback for rests longer than about three minutes; choose the supported alarm/service mechanism through a dedicated device test.

## Schema

Implementation schema v1 (20 December 2026)
Authoritative changes to the entity design
Apply this contract when implementing the conceptual tables below. IDs are strings throughout Room, routes, repositories and backups: stable source IDs for built-in exercises, UUIDs for user records. Do not use numeric navigation IDs. Use canonical kilograms/meters, preserve enough precision for round trips, and format only at display boundaries.
New exercise occurrence and planned-set entities
workout_exercises: id PK, workoutId FK CASCADE, exerciseId FK RESTRICT, orderIndex, nameSnapshot, kindSnapshot, equipmentSnapshot, restSeconds, exerciseRpe nullable 1–10, notes, sourceRoutineExerciseId nullable. workout_sets references workoutExerciseId FK CASCADE rather than deriving grouping from workoutId + exerciseId. This supports repeated occurrences of the same exercise without sharing sets or RPE.
routine_sets: id PK, routineExerciseId FK CASCADE, orderIndex, type, targetWeightKg nullable, targetReps nullable, targetRepsMin/Max nullable, targetDurationSeconds nullable, targetDistanceMeters nullable. The old targetSets/targetWeight aggregate columns are derived display summaries, not the authoritative prescription. Each routine exercise retains its own restSeconds.
Revised sessions and set values
workouts adds status (ACTIVE, COMPLETED), workoutRpe nullable 1–10, updatedAt and elapsed/session timestamps. Discard deletes only the selected active session after confirmation. Enforce at most one active session transactionally.
workout_sets contains id, workoutExerciseId, orderIndex, type, weightKg nullable, reps nullable, durationSeconds nullable, distanceMeters nullable, completed, completedAt nullable. Remove per-set rpe. Exercise RPE belongs only to workout_exercises; workout RPE belongs only to workouts. Validate required/nonnegative fields by exercise kind; completed reps/duration/distance must be positive. Assistance and added load are distinct kinds. Previous values and suggested values are derived or explicit snapshots, never mutable history references.
Exercise catalog and provenance
exercises adds sourceId, sourceRevision, movementKind, muscleGroup/category mapping, defaultRestSeconds, animationSlug, attribution/source/license metadata and archivedAt nullable. Built-in IDs never change across catalog upgrades. User-created records use UUIDs and survive seed upgrades. Archived exercises remain available to existing workout history. Custom exercises may select every supported movement kind and equipment category.
Rest and historical isolation
Rest precedence: session occurrence override, routine occurrence default, exercise default (initial default 90 seconds). Editing rest inside a workout changes that session only. Editing a routine changes future sessions and every schedule entry referencing that routine; duplication is offered for day-specific variants. A workout snapshots its routine exercises and prescribed sets at start, so later routine changes cannot rewrite history.
Transactions, backup and synchronization
Persist active edits immediately and complete workouts in one transaction. On finish, retain completed sets and omit incomplete sets after showing their count; never mark unchecked sets complete implicitly. Reject finishing a session with no completed sets. Units and preferences use DataStore. Schema export and explicit migration tests are mandatory; never use destructive migrations.
Versioned backup includes custom exercises, routines/plans, sessions/sets and settings plus catalog revision references. Built-in frames ship in the app rather than being duplicated into each backup. Validate size, schema version, IDs, relationships, enum values and numeric limits before replacing anything. Replace is transactional after preview/confirmation; merge is a later milestone with UUID conflict rules. Export/restore must leave the existing database unchanged on failure.
Health Connect exports use a stable client record ID based on workout UUID and a monotonically increasing record version. Queue retries after local completion; failed export never loses a workout. History changes invalidate derived metrics and enqueue updates/deletions only for records written by this app. Restoring a backup does not automatically export all restored sessions.

## Interactions

Interaction contract (20 December 2026)
Numeric entry and set removal
Tapping weight or reps opens an Android NumberPicker modal with Cancel and Apply. Rest duration opens a two-column minutes/seconds NumberPicker. Do not use sliders or inline up/down steppers. Weight increments respect the selected unit and equipment; time/distance exercises show their applicable fields.
Swipe a set left to reveal a red trash-can button. Swiping alone never deletes it. Tapping trash removes only that set and offers Undo. Provide an accessible labeled delete action for keyboard/TalkBack users.
Effort and finish
No per-set RPE field. A quiet optional exercise-level RPE control sits below each exercise. Finish displays optional workout RPE (1–10) and the exercise ratings, completed-set count and eligible volume. It warns how many unfinished sets will be omitted, offers return to logging, and only saves completed sets. At least one completed set is required. Canceling Finish leaves the active workout and timer unchanged.
Rest behavior
Every exercise has its own editable rest duration. In-session changes affect only that exercise occurrence in the active workout; routine edits establish future defaults. Completing a set starts/replaces the single active rest timer using that exercise's duration. Zero duration disables rest. Pause/resume, +/-15 seconds, Skip and expiry operate on the same persisted timer state. Removing its source set/exercise or completing/discarding its workout cancels the timer. Background sound/notification support is gated by the Android device validation milestone.
Plans and routines
Tapping a scheduled workout such as Monday Upper body A opens its routine for viewing/editing exercises and individual target sets. Save updates the reusable routine and all schedule entries using it, with that scope stated in the editor. Offer duplicate-for-this-day when separate prescriptions are needed. Active sessions are snapshots and remain unchanged. Weekly schedules follow local calendar weekdays; rotating plans advance on completion of the assigned workout, with an explicit Skip day action for rest/missed days.
Exercise bank and guide
Keep the exercise bank inside Add Exercise and the routine builder. Include all 302 Workout Guide exercises, searchable by name/muscle/equipment, and custom exercise creation with name, kind, muscle, equipment and optional notes. Detail offers the bundled three-pose animation with Play/Pause, secondary muscles and attribution. Custom exercises without artwork show notes and a clear no-animation state. Returning from a guide preserves the workout, scroll position, set edits and timer.
Persistence and edge states
Resume an existing active workout instead of silently replacing it. Starting another requires an explicit discard confirmation. Persist every meaningful edit, restore the session after process recreation, and show honest empty states on first launch. Routine Save requires a nonblank name and at least one exercise/set. Back with unsaved routine edits asks whether to discard. History and Settings use persisted data; no sample metrics or fake Connected indicators ship.

## App shell

App shell implementation contract (20 December 2026)
Routes and modal ownership
Use String IDs consistently. The initial native app exposes Workout, Plans and Progress tabs. Logger, exercise bank, exercise detail, routine editor, Finish and Settings are subordinate screens with explicit return destinations. Opening an exercise guide from the active logger must render above or replace the logger, not navigate to a destination hidden behind the full-screen overlay. Back closes a picker/dialog first, then returns to its caller, then minimizes the workout.
State and persistence
The Android ViewModel exposes a single StateFlow-backed UI state from repositories. Room is the source of truth for active and completed sessions. Navigation/sheet visibility is presentation state, not evidence that a workout is active. Persist session edits before acknowledging them; serialize mutation intents to avoid lost edits. Initialize ViewModels through a small explicit factory in milestone 1; Hilt can be introduced when workers/services make it useful.
Required destinations and callbacks
Add planned-workout editing, NumberPicker dialogs (weight/reps and minutes/seconds), finish summary with workout RPE, custom exercise creation, history detail and backup/restore preview. Swipe-left reveals a delete button; commit deletion only on button activation and retain an undo snapshot. Logger exercise RPE and Finish workout RPE dispatch separate actions.
Implementation status and milestones
The code examples below are architectural sketches, not compiled production scaffolding. Build and verify a new Gradle Android project against the consolidated schema. Milestone 1 must run a complete routine → active workout → completed history flow, including process restoration and local backup/replace restore. Background notifications and Health Connect controls remain unavailable until their real implementations and permission handling are tested.

## UI

Approved UI behavior (20 December 2026)
Workout logging
Weight and reps are tappable fields that open Android NumberPicker modals. Rest is configurable for each exercise through a minutes/seconds NumberPicker modal. Use Cancel/Apply and preserve the original value on cancel. No sliders or persistent increment/decrement arrows.
Swiping a set left exposes a red trash-can icon. Only tapping trash deletes the set; show Undo. Keep exercise RPE optional and visually quiet below its sets. Remove the set-level RPE column. Put the separate optional workout RPE control on the Finish page.
Exercise guides and plans
The exercise bank contains 302 bundled Workout Guide exercises plus custom exercises. Add new exercise supports name, tracking kind, muscle group, equipment and optional notes. Guide detail shows the three-pose animation with Play/Pause, secondary muscles and source/license attribution. Animations must work offline in the Android app; the browser prototype's CDN URLs are preview-only.
Each scheduled workout row is clickable and opens its routine's exercises and target sets for editing. Make shared-routine effects visible and preserve active/completed workout snapshots. Provide proper fields for weight/reps, bodyweight, assisted, duration and distance/duration exercises.
First-build screens and truthful states
Ship functional Workout, Plans/routines, Logger, Exercise bank/detail, Finish, Progress/history and basic Settings/backup screens first. Show empty history and unavailable integrations truthfully. Use sample data only in the design prototype. Advanced recovery heatmaps, progression suggestions, warm-up generation and sensor displays remain later milestones.
Accessibility and offline behavior
NumberPickers have labels/units and accessible controls. Swipe deletion has an explicit TalkBack alternative. Support large text, system light/dark themes and reduced-motion animation behavior. Bank browsing, guides and logging work in airplane mode. Process recreation restores the active workout without duplicating it.
