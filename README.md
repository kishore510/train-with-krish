# Fitness app (Android)

A personal, offline-first Android app: meal plans and workout plans built from
structured per-profile rules, plus water, reminders and a journal. Plans come from
Claude when AI is set up (your own key, or a shared proxy), and from built-in plans
made on the phone when it isn't.
The display name lives only in `app/src/main/res/values/strings.xml` (`app_name`).

- **Plan and architecture:** [PLAN.md](PLAN.md)
- **Install on a phone, and set up signing:** [docs/INSTALLING.md](docs/INSTALLING.md)
- **Set up AI for meal and workout plans (own key or proxy):** [docs/AI_SETUP.md](docs/AI_SETUP.md)

## Build

There's no local machine needed: GitHub Actions builds every push (`.github/workflows/build.yml`).
To build locally you need JDK 21 and the Android SDK:

```bash
./gradlew testDebugUnitTest assembleDebug
# Render Today to PNGs in app/build/screenshots, to check design without a phone:
./gradlew testDebugUnitTest --tests '*TodayRenderTest*' -Dscreenshots=true
```

The AI proxy (`worker/`, TypeScript) has its own tests: `cd worker && npm ci && npm test`.

## Rules for this public repo

- Never commit keystores, passwords, API keys, tokens or personal data. Signing
  material lives only in Actions secrets, and `.gitignore` blocks the usual files.
- Every Room schema change needs a real migration. Schemas are exported to
  `app/schemas`.
- Diet exclusions are enforced in code (`domain/diet/ExclusionChecker.kt`), not only
  in prompts.
