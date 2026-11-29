# Setting up the AI (meal and workout plans)

Plans are written by Claude through a small proxy on Cloudflare Workers (`worker/`).
The phone never holds the Anthropic key: it holds only its own random token, and the
proxy knows only that token's SHA-256 hash. Everything below works from a phone browser.

## 1. Cloudflare (free plan is enough)

1. Sign up at **dash.cloudflare.com**.
2. **My Profile → API Tokens → Create Token →** template **Edit Cloudflare Workers**.
   Keep the default account and zone settings, then **Create** and **copy** the token.

## 2. Anthropic

Create an API key at **platform.claude.com → API keys** and copy it. Set a monthly
spend limit there too, as a backstop to the proxy's own rate limit.

## 3. Repository secrets

On GitHub: **Settings → Secrets and variables → Actions → New repository secret**.

| Secret | Value |
|---|---|
| `CLOUDFLARE_API_TOKEN` | the token from step 1 |
| `ANTHROPIC_API_KEY` | the key from step 2 |
| `USER_TOKEN_HASHES` | filled in at step 5; put `none` for now |
| `CLOUDFLARE_ACCOUNT_ID` | only if the deploy says the token can see several accounts |

## 4. Deploy

**Actions → AI proxy → Run workflow** on `main`. The first run creates the rate-limit
store, deploys and sets the two Worker secrets. The run's **Summary** shows the
proxy URL, e.g. `https://fitness-ai-proxy.<you>.workers.dev`.

Optional: save that URL as a repository **variable** (not secret) `AI_PROXY_URL`, so
new APK builds have it filled in already.

## 5. Each phone

1. In the app: tap your avatar at the top of any tab to open **Settings**, then go to **AI**. Paste the proxy URL and tap **Save URL**.
2. Tap **Create token**. The app shows the token's hash. Tap **Copy hash**.
3. Put the hash in the `USER_TOKEN_HASHES` secret. Two phones: both hashes,
   comma-separated (`abc…,def…`).
4. Re-run **Actions → AI proxy**, so the Worker gets the new list.
5. Back in the app, tap **Test**. "Connected" means you're done.

The token is stored encrypted with a key in the phone's Keystore and is never shown
or uploaded. To revoke a phone, remove its hash from the secret and re-run the workflow.

## Limits and costs

- Each phone gets 30 requests an hour and 150 a day (`worker/wrangler.toml`). A week
  plan uses 1–3 requests, because rejected days are retried; a swap uses 1–3.
- A week plan is roughly 15–25k output tokens on `claude-opus-5-5`.
- What's sent for meals: calorie and macro targets, diet type, exclusions (with
  synonyms), allergies, cook-time limit, cuisines and the profile's health notes.
- What's sent for workouts: goal, training days and minutes, equipment, areas to
  protect, health notes, the list of allowed exercise ids, and a one-line summary
  per move of the sets logged in the last 28 days (e.g. "db_goblet_squat on
  2026-11-24: 3 sets, best 10 reps at 14 kg"), so the plan can progress.
- Never names or ages. The proxy stores nothing apart from request counters.

## Troubleshooting

| The app says | Fix |
|---|---|
| "didn't accept this phone's token" | The hash isn't in `USER_TOKEN_HASHES`, or the workflow hasn't run since you added it. |
| "Plan limit reached" | Wait for the time it shows. |
| "No connection to the AI proxy" | Check the URL and that the phone is online. |
| A day shows "isn't planned yet" | Its meals failed the diet checks three times. Tap **Generate this day**. |
| "sessions didn't pass the checks" | Those days became rest days. Tap **Start a fresh week from today** to retry. |
| Workouts don't appear after an app update | The Worker must be redeployed so it knows the workout endpoints; merging to `main` does this. |
| "Ask Claude to explain" on a check-in says HTTP 404 | The same: the Worker needs redeploying to know `/v1/checkin`. The built-in write-up and Apply work without it. |
