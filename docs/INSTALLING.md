# Installing on your phone

Every push to `main` builds a signed APK and publishes it as a GitHub Release named
`build-<number>`. Only the 2 newest builds are kept. No computer or cable needed.

## Install or update

1. On your phone, open **github.com/kishore510/train-with-krish/releases**.
2. Open the newest **Build N** and tap **`fitness-N.apk`** under *Assets*.
3. Open the downloaded file. The first time, Android asks to allow installs from
   your browser: **Settings → Install unknown apps → Chrome → Allow from this
   source**. You only do this once.
4. Tap **Install**. Later builds say **Update**, and your profiles, water and
   journal are kept.

Updates install in place because every build is signed with the same key. Your
wife's phone works exactly the same way: same link, same APK.

### Pull request builds

PR builds are not Releases. Open the PR → **Checks** → **Build APK** → **Summary** →
*Artifacts*, and download the zip with the APK inside. These expire after 3 days.
Before the signing key exists, `main` builds also land here, as debug APKs.

## One-time setup: the signing key (about 5 minutes, all on the phone)

The key lives only in the repository's encrypted **Actions secrets**. It is never
committed, and CI never prints it.

### Step 1: make a short-lived token that may write secrets

1. Open **github.com/settings/personal-access-tokens/new** (in Chrome, tap ⋮ and
   tick *Desktop site* if the page is cramped).
2. **Token name:** `signing-setup`. **Expiration:** 1 day.
3. **Repository access:** *Only select repositories* → `train-with-krish`.
4. **Permissions → Repository permissions → Secrets:** *Read and write*.
5. Tap **Generate token** and **copy** it.

### Step 2: give the token to the repo

1. Open **github.com/kishore510/train-with-krish/settings/secrets/actions**.
2. Tap **New repository secret**. **Name:** `SECRETS_ADMIN_TOKEN`. **Secret:**
   paste the token. Then tap **Add secret**.

### Step 3: run the key workflow

1. Open **github.com/kishore510/train-with-krish/actions/workflows/create-signing-key.yml**.
2. Tap **Run workflow**, leave *replace* unticked, and tap **Run workflow** again.
3. Wait for the green tick (about 1 minute). The secrets page now lists
   `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.

### Step 4: clean up

1. Delete the `SECRETS_ADMIN_TOKEN` secret (same secrets page → 🗑).
2. Delete the token at **github.com/settings/personal-access-tokens**.

### Step 5: get the first signed build

Open **Actions → Build APK → Run workflow** on `main`, or just merge the next PR.
A **Build N** release appears with the APK.

> **If you installed a debug APK earlier:** debug builds are a separate app
> (`… .debug`), so the signed app installs next to it. Uninstall the debug one when
> you're happy.

### Good to know

- **Don't re-run the key workflow with *replace* ticked** unless you mean it. A new
  key means each phone has to uninstall once (local data is lost) before the next
  update installs.
- **Prefer making the key yourself?** On any machine with Java, run
  `keytool -genkeypair -keystore release.keystore -storetype PKCS12 -alias release
  -keyalg RSA -keysize 4096 -validity 10000`, then `base64 -w 0 release.keystore`.
  Add the four secrets by hand: `KEY_ALIAS` = `release`, and `KEY_PASSWORD` =
  `KEYSTORE_PASSWORD`, because PKCS12 uses one password for both.

## Reminders on a sideloaded app (from phase 4)

Android may delay reminders for apps it thinks you rarely use. The app will walk
you through **Battery → Unrestricted** for itself. Samsung, Xiaomi and OnePlus have
extra switches, and the app will show you the right one.
