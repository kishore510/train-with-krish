# Setting up the AI (meal and workout plans)

AI is optional. Without it the app makes built-in meal and workout plans on the phone.
With it, Claude writes plans around each person and can change them on request.

There are two ways to connect, chosen in **Settings → AI** (or in the welcome tour):

| | My own key | Invite / proxy |
|---|---|---|
| Who pays | Each person, on their own Anthropic account | Whoever runs the proxy |
| Setup | Paste a key into the app | A friend pastes the invite link you send them (the proxy itself is set up once, below) |
| Key on the phone | Yes, encrypted with the phone's Keystore, never in backups | No, only a random token |
| Best for | Friends you share the APK with | A household sharing one key |

## Own key (two minutes)

1. Sign in at **platform.claude.com → API keys → Create key**, and copy it.
2. Under **Limits**, set a monthly spend limit. On the default model (Haiku), a week of plans costs about a cent.
3. In the app: **Settings → AI → My own key**, paste it, and tap **Save and check key**.
   "Connected" means you're done.

The app sends the same requests the proxy would (same model, limits and JSON Schemas)
and keeps to 30 requests an hour and 150 a day. Haiku 5.5 is the default and costs about
a cent for a week's plans; Sonnet 5.5 (about 20¢) and Opus 5.5 (about 40¢) give more varied
plans. Every plan is checked in the app whichever model writes it.

## Proxy

Plans are written by Claude through a small proxy on Cloudflare Workers (`worker/`).
The phone never holds the Anthropic key: it holds only its own random token, and the
proxy knows only that token's SHA-256 hash. Everything below works from a phone browser.

### 1. Cloudflare (free plan is enough)

1. Sign up at **dash.cloudflare.com**.
2. **My Profile → API Tokens → Create Token →** template **Edit Cloudflare Workers**.
   Keep the default account and zone settings, then **Create** and **copy** the token.

### 2. Anthropic

Create an API key at **platform.claude.com → API keys** and copy it. Set a monthly
spend limit there too, as a backstop to the proxy's own rate limit.

### 3. Repository secrets

On GitHub: **Settings → Secrets and variables → Actions → New repository secret**.

| Secret | Value |
|---|---|
| `CLOUDFLARE_API_TOKEN` | the token from step 1 |
| `ANTHROPIC_API_KEY` | the key from step 2 |
| `USER_TOKEN_HASHES` | filled in at step 5; put `none` for now |
| `CLOUDFLARE_ACCOUNT_ID` | only if the deploy says the token can see several accounts |

### 4. Deploy

**Actions → AI proxy → Run workflow** on `main`. The first run creates the rate-limit
store, deploys and sets the two Worker secrets. The run's **Summary** shows the
proxy URL, e.g. `https://fitness-ai-proxy.<you>.workers.dev`.

Optional: save that URL as a repository **variable** (not secret) `AI_PROXY_URL`, so
new APK builds have it filled in already.

### 5. Each phone

1. In the app: tap your avatar at the top of any tab to open **Settings**, then go to **AI → A proxy**. Paste the proxy URL and tap **Save URL**.
2. Tap **Create token**. The app shows the token's hash. Tap **Copy hash**.
3. Put the hash in the `USER_TOKEN_HASHES` secret. Two phones: both hashes,
   comma-separated (`abc…,def…`).
4. Re-run **Actions → AI proxy**, so the Worker gets the new list.
5. Back in the app, tap **Test**. "Connected" means you're done.

The token is stored encrypted with a key in the phone's Keystore and is never shown
or uploaded. To revoke a phone, remove its hash from the secret and re-run the workflow.

## Invite friends (no GitHub steps per friend)

Once, on your own phone:
1. Set up the proxy for your phone (steps 1–5 above).
2. Settings → AI → Invite / proxy → **Set up a proxy by hand** → **Copy hash**.
3. On GitHub, add a repository secret `ADMIN_TOKEN_HASHES` with that hash (several phones:
   comma-separated), then **Actions → AI proxy → Run workflow**.
4. Back in the app, tap **Test connection**. An **Invite friends** section appears.

For each friend:
1. Type their name and tap **Create invite link**, then **Share** (WhatsApp, SMS, …)
   along with the APK.
2. They install the app and, in the welcome tour (or Settings → AI → Invite / proxy),
   copy the link and tap **Paste invite**. That's it.

An invite works once, on one phone, and runs out after 7 days. Opening the link in a
browser shows the same steps. "Joined" lists who's in; **Remove** stops a phone at once.
Each friend has their own hourly and daily limits, like every phone on the proxy.

## Limits and costs

- Each phone gets 30 requests an hour and 150 a day (`worker/wrangler.toml`). A week
  plan uses 1–3 requests, because rejected days are retried; a swap uses 1–3.
- A week plan is roughly 15–25k output tokens. The proxy uses `claude-haiku-5-5` (about a
  cent a week). To change it, add a repository **variable** (not secret) `AI_MODEL` set to
  `claude-sonnet-5-5` or `claude-opus-5-5`, and re-run **Actions → AI proxy**. A model that
  gets a plan wrong only costs a retry: every plan is checked in the app before it's saved.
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
| "Anthropic didn't accept this API key" | Own key: check it was copied whole, and hasn't been deleted in the Console. |
| "out of credit" | Own key: add credit in the Claude Console (Billing). |
| "Your API key's rate limit was reached" | Own key: wait a few minutes; new accounts have low limits at first. |
| "didn't accept this phone's token" | The hash isn't in `USER_TOKEN_HASHES`, or the workflow hasn't run since you added it. For a friend: they were removed; send a new invite. |
| "This invite has been used or has expired" | Make a new invite. Each works once, for 7 days. |
| No "Invite friends" section | Your phone's hash isn't in `ADMIN_TOKEN_HASHES`, or the workflow hasn't run since. |
| "Plan limit reached" | Wait for the time it shows. |
| "No connection to the AI proxy" | Check the URL and that the phone is online. |
| A day shows "isn't planned yet" | Its meals failed the diet checks three times. Tap **Generate this day**. |
| "sessions didn't pass the checks" | Those days became rest days. Tap **Start a fresh week from today** to retry. |
| Workouts don't appear after an app update | The Worker must be redeployed so it knows the workout endpoints; merging to `main` does this. |
| "Ask Claude to explain" on a check-in says HTTP 404 | The same: the Worker needs redeploying to know `/v1/checkin`. The built-in write-up and Apply work without it. |
