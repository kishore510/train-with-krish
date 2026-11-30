# Plan

A personal, offline-first Android fitness app for two people. It builds meal plans
and workout plans from structured per-profile rules, and keeps you on track with
reminders and a journal. It is sideloaded as an APK built by GitHub Actions.

The display name lives in exactly one place: the `app_name` string resource. Code,
packages and identifiers never contain it, so a rename is a one-line change.

---

## 1. Decisions

| Topic | Decision |
|---|---|
| Package / applicationId | `dev.krishnabuilds.fitness` (debug builds add `.debug`, so both can be installed side by side) |
| minSdk / targetSdk / compileSdk | 31 (Android 12) / 36 / 37 |
| UI | Kotlin, Jetpack Compose, Material 3, single activity, Navigation Compose with type-safe `@Serializable` routes |
| DI | Hilt (`hilt-android`, `hilt-navigation-compose`, `hilt-work`) |
| Local data | Room (exported schemas, real `Migration`s, **never** `fallbackToDestructiveMigration`) and DataStore Preferences for settings |
| Background | WorkManager for periodic and deferred work; `AlarmManager.setExactAndAllowWhileIdle` for reminders that must fire on time |
| JSON | kotlinx.serialization |
| LLM | Claude Haiku 5.5 by default (`claude-haiku-5-5`, about a cent a week's plans); Sonnet 5.5 and Opus 5.5 can be chosen (own key: in the app; proxy: the `AI_MODEL` repository variable). Optional: built-in plans work without it. Two ways in: the person's own API key, straight to the API, or a Cloudflare Worker proxy, where the APK holds only a per-user token. |
| Patterns reused from Plotwise | Theme *structure* (`Color.kt` is the only file with colour values, plus an app colour holder and a swappable accent), the type-scale structure, a pill-shaped bottom nav with a hairline, Room exported schemas with migration tests, and the CI release-and-prune flow. Plotwise's colours and serif are **not** reused (see §6). |
| Git flow | Feature branch, then a PR to `main` that you merge. Every push to `main` produces a downloadable Release. |

## 2. Architecture

```
app/src/main/java/dev/krishnabuilds/fitness/
  App.kt                 @HiltAndroidApp, notification channels
  MainActivity.kt        splash screen, edge-to-edge, theme, AppNavHost
  di/                    Hilt modules (database, DataStore, dispatchers, network)
  data/
    db/                  AppDatabase, Converters, Migrations, DAOs, entities
    prefs/               SettingsStore (DataStore): active profile, theme, reminder settings
    repo/                ProfileRepository, WaterRepository, JournalRepository, …
  domain/
    diet/                DietRules, ExclusionCatalog (synonyms), ExclusionChecker
    plan/                MealPlan / Workout models, PlanValidator (schema and rule checks)
    exercise/            Bundled exercise library (assets/exercises.json) and its loader
    nutrition/           BMR/TDEE and macro targets (Mifflin–St Jeor)
  ai/                    PlanClient (Worker API), prompt builders, generate→validate→retry loop
  notify/                Channels, AlarmScheduler, ReminderReceiver, action receiver, BootReceiver
  ui/
    theme/               Colours, typography, shapes (Plotwise pattern)
    nav/                 Routes, AppNavHost, bottom bar
    components/          ProgressRing, BigButton, ProfileSwitcher, Sheet, …
    today/ meals/ workout/ journal/ profiles/ settings/
worker/                  Cloudflare Worker (TypeScript): LLM proxy, auth, rate limits
```

Layers: UI (Compose and a ViewModel exposing `StateFlow<UiState>`), then repositories,
then Room, DataStore or PlanClient. The domain code is pure Kotlin with no Android
imports, so the exclusion checker, validators and nutrition maths run as plain JVM
unit tests.

**Offline-first:** everything reads from Room. Only *generating* a plan (or one item)
needs the network. A generated plan is validated, then written to Room, then shown.
Without a network the app still works on the current plan, and offers "Regenerate"
once you are online again.

## 3. Data model (Room)

Phase 1 creates the `v1` schema. Later phases add tables with real migrations.

**profiles** (v1)
| column | type | notes |
|---|---|---|
| id | Long PK | |
| name, avatarEmoji, colorIndex | String / String / Int | for the switcher |
| birthYear | Int | age is derived, so it never goes stale |
| sex | enum MALE/FEMALE | for BMR |
| heightCm, weightKg | Double | weightKg is the latest; history lives in the journal |
| goal | enum LOSE_FAT / BUILD_MUSCLE / MAINTAIN | |
| activityLevel | enum SEDENTARY…VERY_ACTIVE | |
| equipment | Set<Equipment> (JSON) | NONE, DUMBBELLS, BANDS, KETTLEBELL, BARBELL, PULLUP_BAR, BENCH, GYM |
| workoutDaysPerWeek, workoutMinutes | Int | |
| limitations | Set<BodyArea> (JSON) | areas to protect: KNEE, LOWER_BACK, SHOULDER, … Exercises loading them are rejected in code |
| healthNotes | String | conditions in the person's own words. Any limitation or note makes plans conservative and shows a "check with a professional" note |
| diet | DietRules (JSON, embedded) | see below |
| waterTargetMlOverride | Int | 0 = default of 35 ml/kg, in whole 250 ml glasses |
| createdAt | Instant | |

**DietRules** (structured, never free text):
```kotlin
DietRules(
  dietType: DietType,            // VEGETARIAN, EGGETARIAN, VEGAN, JAIN, PESCATARIAN, NON_VEGETARIAN
  exclusions: Set<ExclusionKey>, // EGG, MUSHROOM, ONION_GARLIC, … (catalogue with synonyms)
  customExclusions: List<String>,// free words, matched as whole words
  allergies: Set<Allergen>,      // PEANUT, TREE_NUT, DAIRY, GLUTEN, SOY, SESAME, MUSTARD, SHELLFISH, FISH
  cuisines: Set<Cuisine>,        // INDIAN_NORTH, INDIAN_SOUTH, INDIAN_GUJARATI, …, CONTINENTAL
  maxCookMinutes: Int,
  proteinTargetG: Int?,          // null means derived from weight and goal
  mealsPerDay: Int,              // 3–6 (breakfast, lunch, dinner, plus snacks)
)
```
The diet type expands into implied exclusions. For example, VEGETARIAN implies
MEAT, FISH, SEAFOOD and GELATIN, and VEGAN adds DAIRY, EGG and HONEY. The profile's
effective exclusion list is `implied ∪ exclusions ∪ allergies ∪ custom`.

**water_logs** (v1): id, profileId (FK, cascade), amountMl, loggedAt (Instant), day (LocalDate, indexed).

**journal_entries** (v1): id, profileId, day, loggedAt, mood (1–5)?, energy (1–5)?,
sleepHours?, weightKg?, note. Several entries per day are allowed. Trends aggregate them.

Later phases:
- **meal_plans** (v2): id, profileId, startDate, endDate, createdAt, dailyKcal, dailyProteinG
- **meals** (v2): id, planId, profileId, day, position, slot, name, cuisine, kcal, P/C/F, fibre, cookMinutes, servings, ingredients/steps/tags (JSON), eatenAt?, note
- **grocery_checks** (v2): profileId, itemKey, checkedAt. The list itself is derived from the plan's ingredients; only ticks are stored
- **diet_templates** (v2): one per profile: name, active, the nutritionist's goals (kcal, protein, carbs, fat; null = profile targets)
- **template_items** (v2): templateId, section (early morning … bedtime), position, name, quantity + unit, kcal and P/C/F for that amount, aisle, options ("any one of")
- **custom_foods** (v2): foods added by hand, per 100 g / ml
- **workout_plans**, **workout_sessions** (day, warmup/main/cooldown blocks as JSON referencing exercise ids), **set_logs** (sessionId, exerciseId, setIndex, reps, weightKg, rpe?, doneAt)
- **reminders** (v5): profileId, type WATER/MEAL/WORKOUT/JOURNAL (unique together), enabled, atMinute, untilMinute, everyMinutes, leadMinutes, days (bit set, Monday = bit 0). Quiet hours live in DataStore
- **checkins** (weekStart, weightDelta, adherence, adjustmentJson)
- **cycle_logs** (v9): id, profileId, day (unique with profileId), flow, symptoms (JSON set), loggedAt. `profiles.cycleTracking` (v9), default off.
- **body_measurements** (v8): id, profileId, day (unique with profileId), loggedAt, and optional waistCm, hipCm, chestCm, neckCm, armLeftCm, armRightCm, thighLeftCm, thighRightCm, calfCm, bodyFatPct. `profiles.ethnicity` (v8) is an optional enum name.
- **progress_photos** (v6): id, profileId, day, pose FRONT/SIDE/BACK, fileName (in app-private `files/progress`), takenAt, weightKg?. Never uploaded, and excluded from backup.

The exercise library is bundled as `assets/exercises.json`, read-only and loaded at
startup. It is not a Room table, so it can be updated without a migration. Plans
reference exercises by stable string id.

## 4. AI design

### Proxy (Cloudflare Worker, phase 2)
- `POST /v1/plan/meals`, `/v1/plan/meal-item`, `/v1/plan/nutritionist-sections`, `/v1/plan/nutritionist-dishes`, `/v1/plan/nutritionist-import`, `/v1/plan/workout`, `/v1/plan/workout-item`, `/v1/checkin`.
- Auth: `Authorization: Bearer <user token>`. Tokens are random 32-byte values. Only
  their SHA-256 hashes are stored, as the Worker secret `USER_TOKEN_HASHES`, one per
  person. You type your token into the app once (Settings → AI). It is stored
  encrypted on the device and is never in the repo or the APK.
- Rate limits: a per-token fixed window in Workers KV (for example 30 requests/hour
  and 150/day), returning 429 with `Retry-After`.
- The Anthropic key is the Worker secret `ANTHROPIC_API_KEY`. The Worker calls the
  Messages API with structured outputs (`output_config.format` with a JSON schema),
  so responses are schema-shaped. The app still validates everything itself.
- The Worker is stateless apart from its rate-limit counters. No user data is stored.
- It deploys from GitHub Actions with `wrangler` and a `CLOUDFLARE_API_TOKEN` secret.

### Generate → validate → retry (in the app)
1. Build the prompt: profile targets (kcal, protein), **hard constraints** (the
   effective exclusion list including synonyms, allergies, max cook time,
   equipment, injuries), and the schema.
2. Call the proxy, then parse with strict kotlinx.serialization.
3. `PlanValidator` checks the schema (required fields, enums, ranges, counts) and the
   rules (no excluded ingredient via `ExclusionChecker`, macros roughly add up to
   kcal, cook time within the limit, exercise ids in the library, equipment
   available).
4. If it fails, retry up to 2 more times. The retry sends back the exact list of
   violations ("lunch Tue contains 'mayonnaise' (EGG)"). Valid days are kept, and
   only invalid items are regenerated where possible.
5. Single-item actions ("swap this lunch", "higher protein", "no equipment today")
   call the `-item` endpoints with the surrounding context and replace one row.

### Exclusion checker
- A catalogue maps each `ExclusionKey` and `Allergen` to terms: English, Hindi/Indian
  names and dish names. For example, EGG covers egg, eggs, omelette, omelet,
  frittata, mayonnaise, mayo, meringue, aioli, hollandaise, anda, bhurji (egg), egg
  curry, quiche, custard and albumen. DAIRY covers milk, paneer, curd, dahi, ghee,
  butter, cream, khoya, malai, lassi, raita, chaas, cheese, yogurt and so on.
- Matching works on normalised text (lowercase, diacritics stripped), on whole words
  with optional plurals, across the dish name, every ingredient and the recipe
  steps.
- Safe phrases are removed first so they don't cause false positives: "eggless",
  "egg-free", "eggplant", "vegan mayo", "eggless mayonnaise", "dairy-free",
  "coconut milk", "almond milk" (still caught by TREE_NUT), "peanut-free" and so on.
- Ambiguous terms such as "custard" (custard powder is usually egg-free in India,
  homemade custard isn't) are flagged conservatively. A false reject costs one
  retry. A false accept would break your rule.

### Schemas (v1; the JSON Schema files live in `app/src/main/assets/schemas/` and the Worker)

**Meal plan**
```json
{
  "schemaVersion": 1,
  "weekStart": "2026-11-30",
  "dailyTargets": { "kcal": 2100, "proteinG": 120 },
  "days": [{
    "date": "2026-11-30",
    "meals": [{
      "slot": "BREAKFAST",
      "name": "Moong dal chilla with paneer stuffing",
      "cuisine": "INDIAN_NORTH",
      "kcal": 420, "proteinG": 28, "carbsG": 45, "fatG": 12, "fiberG": 7,
      "cookMinutes": 20,
      "servings": 1,
      "ingredients": [{ "name": "moong dal (split, soaked)", "quantity": 60, "unit": "g", "aisle": "PULSES" }],
      "steps": ["Blend soaked dal with ginger and chilli…"],
      "tags": ["high-protein"]
    }]
  }]
}
```
Rules: `slot` ∈ BREAKFAST/LUNCH/DINNER/SNACK. The number of meals per day equals
`mealsPerDay`. Each slot is at most once per day, except SNACK. kcal is 50–1500.
`|4p + 4c + 9f − kcal| ≤ 15 %`. `cookMinutes` ≤ the profile limit. Each meal has
1–25 ingredients, `unit` ∈ g/ml/piece/tbsp/tsp/cup, and `aisle` is an enum so the
grocery list can group items.

**Workout plan**
```json
{
  "schemaVersion": 1,
  "weekStart": "2026-11-30",
  "sessions": [{
    "date": "2026-11-30",
    "title": "Lower body + core",
    "estimatedMinutes": 40,
    "warmup":   [{ "exerciseId": "wu_leg_swings", "sets": 1, "reps": "10/side", "restSec": 0 }],
    "main":     [{ "exerciseId": "goblet_squat", "sets": 3, "reps": "10-12", "restSec": 75, "targetRpe": 7, "notes": "" }],
    "cooldown": [{ "exerciseId": "cd_hamstring_stretch", "sets": 1, "durationSec": 40 }]
  }]
}
```
Rules: every `exerciseId` exists in the library and its equipment is available to
the profile. The warm-up has ≥ 2 items and the cool-down ≥ 2. Each item has either
`reps` (pattern `^\d+(-\d+)?(/side)?$`) or `durationSec`. Sets are 1–6 and restSec
0–300. The number of sessions equals `workoutDaysPerWeek`, and
`estimatedMinutes` ≤ `workoutMinutes + 10`. With injuries listed, exercises tagged
with a conflicting joint stress are rejected and `targetRpe` is capped at 7.

### Exercise library (123 moves, phase 3)
Fields: `id, name, kind (WARMUP|MAIN|COOLDOWN), muscleGroups, equipment, difficulty
(1–3), cue (≤ 120 chars), stresses (KNEE, LOWER_BACK, SHOULDER, WRIST…)`. Roughly
20 warm-up, 60 main and 20 cool-down/stretch moves.

### Weekly check-in (phase 6)
Inputs: the smoothed weight trend over the two weeks to last Sunday, last week's meal
and workout adherence, and mood, energy and sleep averages and notes. The rules in
code (`domain/checkin/CheckInRules.kt`) decide first; the target never changes
unless the person taps Apply.
- **Fat loss:** losing faster than 0.75 % of body weight a week → +150 kcal (at once,
  whatever the adherence). Otherwise, below 80 % adherence → hold. Flat for two weeks
  (> −0.1 %/week) → −100 kcal; gaining (> +0.1 %/week) → −150 kcal.
- **Muscle gain:** above +0.5 %/week → −100 kcal. Flat (< +0.1 %) → +100; losing
  (< −0.1 %) → +150; both need two weeks and 80 % adherence.
- **Maintain:** drift beyond ±0.25 %/week for two weeks → ±100 kcal.
- "Two weeks" means readings spanning at least 13 days; under a week of readings is
  "not enough data". Adherence is the mean of calories-on-target days and workouts done.
- **Bounds:** never below BMR × 1.1 or the target a 0.75 %/week loss would need
  (TDEE − weight × 0.75 % × 7,700 kcal ÷ 7), never more than TDEE + 500. A cut that
  would cross the floor stops at it, or becomes "at the safe minimum".
- **Nutritionist plans:** the change is shown but never applied ("share this with
  your nutritionist").
- An applied change goes into `profiles.kcalAdjustment`, which `NutritionTargets`
  adds before its own floor, so it follows weight changes. A new goal clears it, and
  Profiles shows it with Reset.
- Claude only writes the words, on request (`/v1/checkin`, `checkin.v1.json`):
  a headline, 2–4 sentences and 1–4 suggestions. `AdviceValidator` checks lengths and
  rejects any calorie figure the rules didn't produce, with up to three tries. A
  built-in write-up (`FallbackAdvice`) works offline and always passes the same checks.

## 4b. Nutritionist plans (phase 2)

A profile can follow a plan written by a nutritionist instead of an AI plan.
- The plan is entered in the app (never committed: this repo is public), section by
  section, item by item: amount, kcal and P/C/F as the nutritionist wrote them.
  A built-in list of everyday foods (per 100 g, `domain/nutritionist/FoodLibrary.kt`)
  prefills values and scales them with the amount; the nutritionist's numbers win.
- "Any one of" items (rice / wheat / oats / ragi…) keep one set of numbers, as an
  exchange list does; the option is picked per day, and the grocery list follows it.
- The plan is copied into `meals` for a rolling week (one row per section), so
  Today, eaten totals, notes ("Notes & feedback"), next-up and groceries work the
  same as for AI plans. Editing the plan rewrites today onwards and keeps eaten
  ticks, notes and the day's picks. Past days stay as history.
- The nutritionist's goals replace the computed targets while the plan is on. AI
  never changes it on its own; see phase 2b for what it does on request.

## 5. Reminders (phase 4)
- Exact alarms via `setExactAndAllowWhileIdle` (`SCHEDULE_EXACT_ALARM` on Android
  12–13, `USE_EXACT_ALARM` is not appropriate here). If exact alarms are not
  allowed, the app falls back to inexact alarms and shows a banner.
- Notification actions go to a `BroadcastReceiver` that writes to Room directly:
  Done, Snooze 15 min and +250 ml. They work without opening the app.
- Smart skipping: a water nudge is skipped if water was logged within 45 min or the
  daily target is met. A meal reminder is skipped if the meal is already marked
  eaten. Quiet hours apply.
- `BOOT_COMPLETED`, `TIME_SET`/`TIMEZONE_CHANGED` and `MY_PACKAGE_REPLACED`
  receivers reschedule everything. A daily WorkManager job also re-arms alarms as a
  safety net.
- Battery guidance screen: detects `isIgnoringBatteryOptimizations` and deep-links
  to the system setting, with short tips for Samsung, Xiaomi and OnePlus.

## 6. UX principles
- Today answers "what now?": a hero card shows the next thing to do (meal or
  workout) with one primary action. Under it are the water ring (tap +250 ml, long
  press for a custom amount), a streak chip and quick journal chips (mood and energy
  in one tap).
- Thumb zone: primary actions sit in the bottom half. Tap targets are ≥ 56 dp, and
  the bottom nav has 4 tabs (Today, Meals, Workout, Journal). Settings (profiles,
  reminders, AI, backup, appearance) is a screen opened from the avatar on each tab,
  not a tab of its own. On Today, avatar + name + ⌄ switches profile in one tap when
  there is more than one; with a single profile it opens Settings.
- Profile switch: each profile has its own accent and gradient, so it is obvious
  whose day you are looking at.
- Haptics on log actions, animated rings, dark mode (System/Light/Dark), no
  spinners where cached data exists.
- Innovative touches (spread across phases): "I have 20 minutes" compresses
  today's workout, "what's in my fridge" swaps a meal, rest timer as an ongoing
  notification with +15 s, grocery list grouped by Indian kirana/aisle, and
  "shared kitchen" mode that merges both profiles' dinners into one recipe with
  per-person portions.

### Visual language: "Energy"
- Bright, healthy and sporty, deliberately unlike Plotwise's earthy palette. Crisp
  cool-white (light) or deep green-black "carbon" (dark) neutrals make the accents
  pop.
- Five profile accents, each with a signature gradient for hero cards: **Volt**
  (lime), **Coral**, **Aqua**, **Violet** and **Sunrise**.
- Fixed semantic colours: water = blue, protein = coral red, carbs = green, fat =
  amber, streak = orange.
- Inter only: heavy, tightly tracked display weights for numbers and headings
  (scoreboard feel), regular for body.
- Launcher icon: a volt progress ring with a lightning bolt on dark green.

### Screen ideas taken from references (FITTR screenshots, Gemini mock-ups)
- **Today:** a calorie ring (multi-colour sweep) beside protein, carbs and fat mini
  rings; a "Next meal" card with Eaten and Swap; a water card with +250 ml; a
  "Today's workout" card with Start; daily journal chips for mood, sleep and energy.
- **Meals:** a day-chip strip, then a kcal bar with P/C/F bars, then meal cards
  (dish, kcal and P/C/F, Mark eaten, Swap), and a floating **Grocery list** button.
  Tapping a meal shows a *food view* (each item with grams, kcal and P/C/F) and a
  *nutri view* (macros as % of calories, fibre, and the micronutrients that matter
  on an Indian vegetarian diet: iron, calcium, B12, zinc, with "% of RDA" bars,
  LLM-estimated and labelled as estimates). Each meal also has a notes field.
- **Meal visuals:** no stock food photos. Each dish shows a generated illustration
  or icon by type (dal, roti, rice, paneer, salad…), so nothing is bundled under
  someone else's licence.
- **Workout:** a day-pill selector, a "Workouts included: warm-up, chest,
  shoulders…" summary, then exercise cards with a muscle tag and "3 sets", then the
  session player.
- **Journal & progress:** a weight-trend chart (EMA line, "−1.8 kg this month") with
  *Log weight*; stat tiles for water, sleep and calorie adherence; a weekly
  adherence grid (workout ✓, meals ✓, mood emoji per day); recent notes.
- **Progress photos:** front, side and back on a schedule (every 2 weeks), with a
  ghost overlay of the last photo to line up the pose, and a side-by-side or slider
  comparison between any two dates. Stored only in app-private storage.

## 7. Build and delivery
- `.github/workflows/build.yml`: runs on push to `main`, on PRs (test and build only)
  and on manual dispatch. Sets up JDK 21, the Android SDK and Gradle (cached; the
  cache is written only from `main`), then runs `testDebugUnitTest`.
  - **Signing secrets present:** `assembleRelease` signed with the fixed keystore
    from secrets. On `main` and dispatch it publishes Release `build-<run>` with the
    APK, then deletes every `build-*` release and tag except the newest 2. It also
    uploads the APK as an artifact (3 days).
  - **Secrets missing:** `assembleDebug` is uploaded as an artifact only (3 days),
    with a warning. No Release is made.
- `versionCode` = `GITHUB_RUN_NUMBER`, and `versionName` = `0.<phase>.<run>`.
- `.github/workflows/create-signing-key.yml` (run once, by hand): generates the
  keystore and a random password on the runner, then writes the four secrets with
  a short-lived token. It refuses to overwrite an existing key. Steps are in
  `docs/INSTALLING.md`.
- The keystore exists only as the base64 secret. `*.jks`, `*.keystore`,
  `keystore.properties` and `local.properties` are git-ignored.

## 8. Phases
1. **Foundation** *(done)*: Gradle and Hilt setup, "Energy" theme, 5-tab nav,
   CI with signing and retention, Room v1 (profiles, water, journal), structured
   profile editor and switcher, exclusion catalogue and checker, plan schemas and
   strict validator (with unit tests), Today shell: calorie and macro rings
   (targets), next-up hero, working water ring, workout card, quick journal.
2. **Meal plans** *(done; setup in docs/AI_SETUP.md)*: Worker proxy, PlanClient, weekly plan generation, swap, mark
   eaten, recipe view, grocery list.
2b. **AI on nutritionist plans** *(done)*: AI changes a nutritionist's plan only on
   request, and every change is shown before it's saved:
   turn a day's items (or one section) into dishes with recipes, using the same items
   and amounts; swap a section ("something different", "higher protein", "what's in
   my fridge") for that day or, if chosen, for every day; one-off changes to a day
   ("higher protein today", "eating out tonight"), with "Back to plan" to undo; and
   reading a pasted plan into the editor, with each line reviewed (lines with a
   forbidden food start unticked, estimates are marked). `NutriRules` checks every
   answer in code: exclusions and allergies, item macros that add up, the section's
   (or day's) kcal and protein within ±5 % (a small floor for tiny sections; protein
   may rise when asked), and dishes that add no calorie-bearing food the items don't
   have. Room v3 adds `meals.dishName` and `meals.aiChange`: a day's one-off change
   survives a plan re-copy; a dish stays only while its items are unchanged.
3. **Workouts** *(done)*: a bundled library of 123 moves (`assets/exercises.json`:
   22 warm-up, 80 main, 21 cool-down; each with equipment, difficulty, a form cue and
   the body areas it loads, plus one of 44 motions). Every move has an animated
   stick figure drawn in code (`domain/exercise/Motion.kt`, `ui/workout/ExerciseFigure.kt`):
   two key poses with fixed bone lengths, planted feet, and the moving limbs in the
   profile's accent; no images under anyone else's licence. A week is planned on fixed, spread-out days
   (`TrainingDays`), by Claude, from the moves this profile's equipment and protected
   areas allow; the proxy also limits `exerciseId` to the library's ids. Each
   session is validated in code and retried alone if it fails. The last 28 days of
   logged sets go into the prompt so plans progress. Per day: "short on time?"
   fits it into 15/20/30 min on the phone (no network), or Claude rewrites it
   ("something different", "no equipment today", "easier today"), with "Back to
   plan". The session player walks warm-up → main → cool-down set by set: reps,
   weight (prefilled from last time) and optional RPE for main sets, countdowns for
   holds, a rest timer with +15 s and a lock-screen countdown notification, and a
   summary (sets, kg lifted, minutes, a note). Room v4 adds `workout_plans`,
   `workout_sessions` and `set_logs`; logged sets belong to the profile, so they
   survive a re-planned week.
4. **Reminders** *(done)*: per profile, in Settings → Reminders, all off until switched
   on. Water every 1–3 h within a window; meals a set time before each meal time from
   the plan (a nutritionist's sections keep their own times); workout at a set time on
   training days only; journal each evening. Each picks its days of the week, and quiet
   hours (default 22:00–07:00, for the phone) silence them all except a snooze. Each
   reminder is a chain of single alarms (`notify/ReminderScheduler.kt`): exact when
   Android allows it, otherwise inexact with a banner asking for "Alarms & reminders".
   When one fires, `ReminderPlanner` re-checks the skip rules (`domain/reminders/`):
   water logged in the last 45 min or target met, meal already eaten, rest day or
   workout done, journal already written. Buttons work without opening the app:
   +250 ml, Eaten, Snooze 15 min, and three moods for the journal. Tapping a reminder
   switches to its profile and opens the meal or session. Alarms are re-armed on
   reboot, clock or time zone change, app update, exact-alarm permission change, app
   start, and by a daily WorkManager job. A battery guide checks battery optimisation,
   asks to lift it, and has steps for Samsung, Xiaomi, OnePlus/OPPO/realme and Vivo.
   Room v5 adds `reminders` (one row per profile and type).
5. **Journal & progress** *(done)*: a full entry (any recent day: weight, mood,
   energy, sleep, note), editable and deletable; the profile's weight follows the latest
   logged weight, so targets keep up. Weight trend as a per-day EMA (α 0.1, gaps count
   as that many days; `domain/progress/WeightTrend.kt`) with raw readings behind it and
   "−x kg in 30 days" once a week of readings exists; small charts for mood, energy and
   sleep over 30/90/365 days, drawn in code with tap-and-drag readout
   (`ui/journal/TrendChart.kt`). A weekly grid (workout ✓/✕/rest, meals eaten, water
   target, mood) with tiles for workouts done, water days, calorie days within ±10 %
   and average sleep (`domain/progress/Adherence.kt`), browsable week by week; current
   and best streaks. Progress photos: front, side and back every 14 days, taken in the
   app (CameraX) with the last photo of the pose overlaid at 40 %, a 5 s self-timer and
   keep/retake, or imported from the gallery (dated from the file). Every image is
   re-encoded upright, at most 1600 px, without metadata, into app-private
   `files/progress` (no backup, deleted with the profile). Compare two dates of a pose
   side by side or with a draggable divider, with days apart and weight change.
   Room v6 adds `progress_photos`.
6. **Check-in and polish** *(done)*: a weekly check-in in Journal for last
   Monday–Sunday (see §4, "Weekly check-in"): the trend, adherence, sleep and mood tiles,
   the rules' decision with old → new target, the built-in or Claude's write-up, and
   Apply or Keep; earlier check-ins listed below. Room v7 adds `check_ins` (one per
   profile and week; facts and write-up stored as JSON so they read the same later)
   and `profiles.kcalAdjustment`.
   **Backup and restore** (Settings → Backup, `data/backup/BackupManager.kt`): one zip
   with a `VACUUM INTO` copy of the database, the progress photos and the portable
   settings, never the AI token (it's encrypted with this phone's keystore). Restore
   unpacks to a private folder and checks entry names, sizes, the manifest, the
   database version (older ones migrate on open; newer ones are refused) and
   `PRAGMA integrity_check` before it replaces anything, then restarts the app. Cloud
   backup and device transfer stay off.
   **Design pass:** a calmer type scale (bold, not black; little negative tracking;
   every role defined in Inter; tabular digits for numbers), the Today hero at
   headline size with two lines at most, the week grid with icon row labels and
   rings/icons in the cells (no wrapping at large font sizes), haptics on every
   confirming action, cards that resize smoothly, and list items that animate.
   **R8** with resource shrinking: the release APK went from about 50 MB to 6.5 MB.
   Keep rules in `app/proguard-rules.pro` (serializers, and enum names, which are
   stored in the database and JSON); `mapping.txt` decodes crash traces.
7. **After phase 6**: a new app icon (adaptive, with a monochrome layer). Every move in
   the library has a one-line `benefit` ("why it's worth doing"), shown in the
   session list and the player. The player shows a session clock (elapsed, and about
   how long is left from `SessionTiming.remainingSeconds`) and each move's
   estimated minutes. An optional voice coach (speaker button in the player, off by
   default, a phone-wide setting) reads each move's name, dose and cue, which set it
   is, rests and what's next, and countdowns (halfway, 10 seconds, 3-2-1), using the
   phone's own text-to-speech; music is ducked while it speaks. The words come from
   `domain/workout/Announcer.kt`.
8. **Health picture** *(proposed; nothing built yet)*. Four parts, in this order, because
   each one uses the one before it.
   **8a. Body measurements, ethnicity and health insights** *(done; Room v8)*.
   - `profiles.ethnicity` (optional, nullable; null shows as "Prefer not to say"), picked in
     the profile editor from plain labels: Asian – Indian / Pakistani / Bangladeshi /
     Sri Lankan / Chinese / other, Black – African / Caribbean, Middle Eastern, White,
     Hispanic / Latino, Mixed, Other. Nothing is prefixed with a nationality. Each group
     carries four flags (`domain/profile/ProfileEnums.kt`): lower BMI bands, the Asian
     men's waist cut-off, earlier type 2 diabetes risk, and darker skin (vitamin D).
   - `body_measurements`: one row per profile and day (unique index; saving again that day
     replaces it, and an emptied entry deletes it): waist, hips, chest, neck, upper arm
     L/R, thigh L/R, calf (cm) and body fat % from a scale. Each value is optional and
     range-checked so inches or typos are caught. The editor shows the last value as a
     placeholder and has "How to measure" notes for every spot (waist halfway between
     the lowest rib and the top of the hip bone, as WHO does it).
   - **Body screen** (Journal → Body & health → Open): tiles for BMI, waist ÷ height,
     waist ÷ hips and body fat (logged, or the US Navy estimate from neck, waist and, for
     women, hips), coloured by level and always labelled in words; the healthy weight range
     for the person's height under the bands that apply, and "keep your waist under
     half your height"; insight cards, ordered GP check → suggestion → good to know, each
     with its source; a trend chart per measure with change since the first reading; and
     the logged days, tap to edit. Due every 14 days, like photos. Tape readings older than
     90 days don't feed the ratios.
   - `domain/health/BodyMetrics.kt` and `HealthInsights.kt`, pure Kotlin:
     - BMI: for the flagged groups, overweight from 23 and obesity from 27.5 instead of 25
       and 30 (NICE 2022, WHO Asian bands). So the same BMI of 24 is "healthy" for White and
       "overweight" for Asian Indian. Bands use the value as shown (one decimal). With no
       ethnicity, the standard bands are used and the note explains the lower ones.
     - Waist-to-height (NICE): under 0.5 healthy, 0.5–0.59 increased, 0.6+ high.
       Waist alone (IDF): men 90 cm (Asian) or 94 cm (others, high from 102), women 80 cm
       (high from 88). Waist-to-hip (WHO): 0.90 men, 0.85 women.
     - Notes: type 2 diabetes check (from 25 for South Asian and Black backgrounds, 40
       otherwise, only with a raised BMI or waist); vitamin D all year for darker skin,
       winter otherwise; B12 for vegans and vegetarians; iron for women up to 50 on
       plant-based diets; strength training twice a week; muscle from 40, bones for women
       from 50, balance from 65; underweight (stronger with a fat-loss goal) and obesity
       point to a GP.
     - Never worded as a diagnosis, and nothing changes plan targets.
   **8b. Sunday review and the updates bell** *(done)*.
   - **Which week:** on a Sunday the check-in reviews the week ending that day; Monday to
     Saturday it reviews last Monday–Sunday. So Sunday evening and the Monday after show the
     same week (`CheckInRepository.reviewedWeek`).
   - **Notification:** a new reminder type, `WEEKLY_REVIEW`, the only one on by default:
     Sundays at 19:00, with time and days changeable in Settings → Reminders. It skips a
     profile created after that week and a week already reviewed. The text is the week in
     one line ("3/4 workouts · protein 3/7 days · +0.02 kg a week · waist −1.4 cm · 2
     personal bests"), behind `WeeklyReviewSource`. Tapping it opens the review. The
     notification ids moved to 8 per profile, so five types never collide.
   - **More analysis** in `CheckInFacts` (new fields with defaults, so older stored
     check-ins still read): protein days (eaten protein ≥ 90 % of target, on days with a
     plan up to today); main-block sets and kg lifted, against the week before; personal
     bests (heavier than any earlier set of that move within a year; a first try doesn't
     count); waist change (newest reading within 10 days of the week's end, against one 10–35
     days before it). The Claude prompt gets the same facts.
   - **Recomposition:** on fat loss, a cut for flat or rising weight is held when the waist
     is down by 1 cm or more over that span. It reads "Working: your waist is shrinking".
     It never blocks a raise for losing too fast, and other goals are unchanged.
   - **Next week's focus** (`WeekFocus`): at most three, weakest first, picked by rules.
     Missed workouts → "Short on time?" (Open workouts); protein under target on more than
     30 % of days (Open meals); calories off on more than 30 % of days; fewer than 3
     weigh-ins (Log weight); sleep under 7 h; water on target on under half the days
     (Reminders, if water reminders are off); measurements due (Measure). A good week gets
     one "Keep it going" that names what went well. Claude's suggestions show separately as
     "Coach's notes", only when asked for.
   - **Updates bell** on Today (`domain/updates/Updates.kt`): a badge with the count, and a
     sheet listing what's waiting. Items: the weekly review, notifications blocked while a
     reminder is on, health notes worth a GP check, measurements due (or never taken),
     progress photos due. Each has a button and "Not now". Nothing is stored: each item exists
     only while its condition holds, so doing the thing clears it. "Not now" stores that
     occurrence's key (e.g. `review:2026-11-23`) in DataStore, per profile, pruned to keys
     still live. So next week's review shows again. Future features add an item here
     rather than a new table.
   **8c. Cycle tracking** *(done; Room v9)*.
   - **Opt-in:** a "Track my cycle" switch in the profile editor (Injuries & health), shown
     only for female profiles (`profiles.cycleTracking`; `Profile.tracksCycle` also requires
     FEMALE, so changing sex hides it without deleting logs).
   - **Data:** `cycle_logs`, one row per profile and day: flow (none, spotting, light,
     medium, heavy) and symptoms (cramps, bloating, headache, cravings, low mood, tender
     breasts, poor sleep, low energy, back pain). A day with nothing logged is deleted.
   - **Maths** (`domain/cycle/Cycle.kt`):
     - A period is a run of light-or-heavier days; a gap of one day still joins them, and
       spotting never starts one.
     - The cycle length is the average of the last 6 start-to-start gaps between 15 and
       60 days (longer usually means a missed log). It is 28 until two cycles exist.
     - Phases are estimates: period; after your period; mid-cycle (counted 14 days back
       from the next start); second half; and "before your period", the last 5 days.
       No fertile window is shown.
     - Late counts days past the predicted start.
   - **Cycle screen** (Journal → Cycle): the cycle day and phase with a one-line note, the
     next period and its average, "Period started today", "Log today" and "Add a past
     period", and a month calendar. "Add a past period" takes a start date (any past day,
     from a date picker) and a length of 1–10 days, defaulting to the average. It fills
     those days with medium flow, stops at today, and keeps symptoms and heavier flow
     already logged. So the last couple of periods can go in on day one and predictions
     work straight away. On the calendar, period days are filled, predicted days are rings and
     symptom days have a dot; tap a day to edit it. Below are notes and recent cycles
     (lengths outside 21–35 days in red).
   - **Notes:**
     - GP checks: recent cycles under 21 or over 35 days, and periods over 7 days or with
       3+ heavy days.
     - Good to know: 7+ days late (stress, illness, travel or training; see a GP or
       pharmacist if unusual); iron foods during a period; "go easier" on a rough day
       (heavy flow with cramps, or 3+ symptoms); "the scales may jump" before a period.
   - **Weekly review:** a week ending in the 5 days before a period or its first 2 days sets
     `waterRetentionLikely`. A cut for fat loss or maintenance is then held for a week
     ("Holding steady: likely water, not fat"). A raise for losing too fast, and muscle-gain
     cuts, are never held.
   - **Today:** on a rough day, the workout card suggests going easier and links to the
     Workout tab's "Easier today".
   - **Bell:** "Period expected around …" from 2 days before the predicted start, and cycle
     notes worth a GP check.
   - **Privacy:** cycle data is never sent to Claude. When the review holds a cut for
     water, Claude's prompt only says the weight "may be temporarily high from water", and
     a test checks the prompt mentions no period or cycle. Logs are in the database, so
     they're in the backup, and they're deleted with the profile.
   **8d. Health guides** *(done)*.
   - **Content:** 20 short articles in `assets/guides/*.md`, each 1–2 minutes with its sources
     (NHS, NICE, WHO, IDF, Diabetes UK, BDA, the UK CMO activity guidelines, ACSM, the Royal
     Osteoporosis Society and a few named studies):
     - Nutrition: protein on a vegetarian diet, iron, B12, vitamin D, food labels.
     - Training: progressive overload, RPE, warm-ups, soreness, deloads.
     - Recovery: sleep, stress.
     - Body: measuring yourself, BMI and ethnicity, waist, why the scales jump, type 2
       diabetes risk.
     - Women's health: cycle and training, menopause and strength.
     - Habits.
     They're written and reviewed with the code, never generated in the app, so they work
     offline. Every article ends with "not medical advice".
   - **Format:** a front-matter block (id, title, category, summary, sources separated by
     " | ") and a small Markdown subset (`## ` headings, paragraphs, `- ` bullets and
     `**bold**`), read by `domain/guides/GuideParser`. Reading time is words ÷ 200.
     `GuidesTest` parses every file. It checks that each id matches its file name, each
     guide has sources and headings, no Markdown is left over, and every guide the app
     links to exists.
   - **Library:** Journal → Health guides, grouped by category, with read ones ticked.
   - **Guide for you:** a card at the bottom of Today. `GuideRecommender` ranks guides from
     the person's own data: body insights (a diabetes check → diabetes risk; waist → waist;
     iron, vitamin D, B12, BMI, bones), sleep averaging under 6.5 h over the last two weeks,
     protein short in the last review, never measured, cycle tracking, new to training
     (first 3 weeks), a plant-based diet. Some general guides come after those. Today shows
     the first unread one. Opening it or "Not now" marks it read for that profile
     (DataStore), so the next one shows.
   - **Links:**
     - Body insights and cycle notes have "Read the guide".
     - In the weekly review, each "Next week's focus" item links to its guide with "Read why".

9. **Likes & dislikes, and repeating a week** *(done; no schema change)*.
   - **Likes:** `DietRules.likings` (JSON inside the profile row, so no migration; older
     rows load with none) marks foods Love or Avoid; unmarked is Fine. About 60 foods in
     four groups (`domain/diet/FoodPreferences.kt`): meat, fish and eggs; paneer, tofu and
     pulses; vegetables; fruit. Foods the diet already rules out are hidden and ignored.
     Each has synonyms and safe phrases ("patta gobi" isn't cauliflower, "chicken
     drumstick" isn't moringa).
   - **Avoid** goes into the same `ExclusionChecker` as exclusions, so every dish, swap
     and repeated day is checked in code; it's listed apart from allergies. With any meat
     marked Avoid, a dish must name its meat ("chicken keema", not "keema")
     (`MealPreferenceRules.unnamedMeat`).
   - **Love** is in the prompt for every food. For meat and fish it's also checked across
     the week: at least 60 % of meat and fish meals use a loved one. If not, the generator
     asks for the fewest days to be redone and keeps the first version if the redo fails.
     Skipped when the person gave their own instructions.
   - **Profile editor:** a "Likes & dislikes" card; a tap cycles Fine → Love → Avoid.
     "Only my loved meats" avoids every other meat and fish, then single ones can be set
     back to Fine. A warning shows when fewer than 10 vegetables are left.
   - **Repeat these 7 days** (Meals and Workout, next to "Plan the next 7 days"; offline):
     - Meals (`MealRepeat`): the last 7 days move on a week; portions (amounts, kcal and
       macros) scale to today's target within ±15 % and round to kitchen sizes; each day
       goes through `MealPlanValidator`. Days that fail, or would need more scaling, are
       planned by the AI (`MealPlanScheduler.fillDays`), or left to "Generate this day".
     - Workouts (`WorkoutRepeat`): the same sessions on the same weekdays, each checked
       against today's equipment, protected areas and minutes. Main moves progress from the
       logs: every set at the top of the range and RPE ≤ 8 → +2.5 kg (barbell, gym),
       +2 kg (+1 kg under 10 kg), or 2 more reps for bodyweight; holds +5 s; a set under
       the range → "stay at" this weight. A changed day count or a move that no longer
       fits means a fresh AI week instead.

10. **Sharing with friends: own key, built-in plans, welcome tour** *(done; no schema change)*.
   - **Why:** sharing the APK meant each friend made a token, sent the hash, and the
     owner edited a secret and re-ran the Worker workflow. Now a friend installs, follows
     the tour, and either adds their own key or uses built-in plans.
   - **Own key (Settings → AI → My own key):** the person's Claude API key, encrypted with
     the Keystore like the token, never in backups. The phone sends the same Messages API
     request the Worker would: same model, output caps, effort, JSON Schemas (built from the
     bundled schema files by `ai/DirectApi.kt`'s `ApiSchemas`, as `worker/src/schemas.ts`
     does) and the server-side refusal fallback. The answer is the same event stream, so
     `SseParser` and every validator are shared. Model: Opus 5.5 (default) or Sonnet 5.5.
     A local limit of 30 requests an hour and 150 a day guards against runaway retries.
     "Test" reads `GET /v1/models/{model}`, which checks the key without spending tokens.
     `DirectApiTest` keeps caps and schemas in step with the Worker.
   - **Proxy** mode is unchanged, for a household that would rather keep the key off phones.
   - **Built-in plans** when no AI is set up, made on the phone at once and checked by the
     same validators:
     - Workouts (`StarterWorkouts`): a classic split by days per week (full body A/B/C;
       upper/lower; push/pull/legs, plus conditioning on day 7), filled from the moves the
       equipment and protected areas allow, easier moves first, dose by goal, fitted to the
       minutes. "Repeat these 7 days" then progresses it from the logs.
     - Meals (`StarterMeals`, 47 dishes in `assets/dishes.json`, at least 5 per diet type in
       every slot, Jain-friendly and vegan ones included): rotated through the week, scaled
       to each meal's share of the day's calories (½ to 2½ portions). When protein comes
       up short, calories shift to the more protein-dense dishes, then the weakest dish is
       swapped. A dish's calories come from its macros, so they always agree. Swap without
       AI picks another built-in dish for the same slot and calories.
     - `WeekPlanner` is the one place that picks AI or built-in, for the tabs and the tour.
   - **Welcome tour** (`ui/onboarding`): shown on a first run (no profile, tour not done):
     welcome → profile → AI (own key / proxy / not now) → plan the first week → where
     things are, with an offer to set up reminders. "Skip tour" is always there. Phones that
     already had a profile never see it; Settings has "Replay the welcome tour".

11. **Invite codes for the proxy, and a visible way into Settings** *(done; no schema change)*.
   - **Why:** for friends whose AI the owner pays for, adding a phone meant a hash, a
     GitHub secret and a workflow run. Now the owner makes a link in the app and sends it.
   - **Worker** (`worker/src/invites.ts`): `invite:<sha256(code)>` (7-day TTL) and
     `member:<sha256(token)>` in the rate-limit KV, details in metadata; codes are never
     stored. Codes are 12 characters with no 0/O/1/I (60 bits), shown as `ABCD-EFGH-JKLM`.
     `POST /v1/redeem` (the phone's token as Bearer, `{code}`) uses the invite up and adds
     the phone; 10 tries an hour per address. A token is accepted if its hash is in
     `USER_TOKEN_HASHES` or is a member. Phones in the optional `ADMIN_TOKEN_HASHES`
     secret get `admin: true` from `/v1/ping` and `/v1/admin/invites` (list, create),
     `DELETE /v1/admin/invites/{id}` and `DELETE /v1/admin/members/{id}`.
     `GET /join/{code}` is a small page with the steps and a copy button; it never says
     whether a code is live.
   - **App:** Settings → AI → "Invite / proxy" leads with **Paste invite** (reads the
     clipboard; a whole chat message is fine), which makes a token if needed, saves the
     proxy URL and redeems. Manual URL/token setup is folded under "Set up a proxy by
     hand". On an admin phone, **Invite friends**: name → link → Share/Copy; lists who
     hasn't joined yet (Cancel) and who has (Remove). The tour's AI step offers "Use an
     invite".
   - **Settings, easier to find:** a gear button beside the bell on Today, and a small gear
     badge on the avatar on Meals, Workout and Journal.

12. **Yoga & breathe, and clearer figures** *(done; no schema change)*.
   - **Clearer figures for every move** (`Figure`, `ExerciseFigure`): an eye shows which way
     the face points, so face-down and face-up moves can't be confused; floor work sits on
     a mat; the far arm and leg are drawn a little behind and to the side so a pair never
     merges into one line; a figure that wouldn't fit (a long lying body, arms overhead) is
     shrunk to fit, bones and stroke together. Moves that borrowed the wrong figure now
     have their own: Superman and Cobra (face down), Butterfly, Knees to chest, Lying
     twist, and a standing pose for neck stretches. Bridge, Child's pose, Forward fold and
     the lying stretch were redrawn.
   - **New figures:** mountain sweep, chair, warrior I and II, tree, cat–cow, downward dog,
     child's pose from hands and knees, sphinx to cobra, easy seat, seated fold and twist,
     butterfly, knees to chest, figure four, lying twist, happy baby, bridge, resting pose.
     Every key pose was drawn and checked by eye, with the angles fitted so the parts that
     rest on the floor (hips, knees, hands, feet, head) touch it. `MotionTest` checks the
     contacts that matter (down dog's hands and feet, bridge's head and feet, warrior's feet).
   - **Breathing timer** (`domain/breath`, `ui/breathe`): box (4-4-4-4), slow (5.5 in, 5.5 out),
     4-7-8 (with a caution about the long hold) and the physiological sigh; 1, 3, 5 or 10
     minutes in whole breaths. A circle grows and shrinks with eased timing, a count runs
     down, a light vibration marks each change, voice cues if the voice coach is on. The
     screen stays on.
   - **Yoga sessions** (`domain/yoga`, `ui/yoga`): 23 beginner poses, each with a cue, a
     benefit, a hold time, the areas it loads and a gentler fallback. Five sessions of about
     5–10 minutes: morning wake-up, desk break, hips and lower back, evening wind-down, gentle
     strength. Poses that load a protected area are swapped down their fallback chain or left
     out (the card says how many). The player shows a large moving figure, a "get ready"
     pause naming the next pose, the hold countdown, the cue and what's next; one-sided poses
     run right then left; voice names poses and says "switch sides".
   - **Where:** a "Yoga & breathe" card on Today and Workout ("Take a breath" / "Yoga").
     Separate from the training plan: nothing is logged.

13. **Haiku by default** *(done)*. Opus cost about 40¢ a week's plans, and more while
   testing. Every plan is checked in code (exclusions, allergies, calories and protein,
   equipment, protected areas) and wrong days are retried, so a cheaper model costs an
   occasional retry rather than a bad plan. Haiku 5.5 is the default for both ways in:
   about 1¢ a week's plans. Own key: Settings → AI lists Haiku, Sonnet and Opus with a
   rough cost each. Proxy: `AI_MODEL` in `worker/wrangler.toml`, overridden by the
   `AI_MODEL` repository variable; unknown names fall back to Haiku. Haiku has no
   server-side refusal fallback, so its requests don't ask for one.

## 9. Backlog

> **Feature freeze (from 30 Nov 2026).** The app does what it set out to do, and more.
> The owners are now using it day to day before adding anything. Until they lift this:
> fix bugs and polish what's there, and push back on new features. Test for any request:
> does it change what the plan tells you to do, or help the check-in judge progress? If
> not, it waits. Prefer removing what goes unused over adding.

- **More built-in dishes.** Grow `dishes.json` (and cuisines beyond Indian and
  Continental) so built-in weeks repeat less.

- **Repeat: drop disliked meals.** When repeating a week, leave out (and re-plan) dishes
  that were swapped away or given a bad note, instead of copying them.
- **Repeat: suggest a fresh plan.** Count weeks repeated in a row per profile; after about
  4, suggest a fresh AI plan (meals for variety, workouts for a new stimulus or a lighter
  week).
- **Learn Avoids from use.** If a dish is swapped away or noted badly twice, offer to mark
  its main ingredient Avoid.
