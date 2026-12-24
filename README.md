# MasKun – AI Multi-Account Workspace

MasKun is an Android Kotlin + Jetpack Compose workspace for managing isolated AI browser profiles, organizing multi-account projects, and executing supported API tasks.

## Build APK

The APK workflow is intentionally manual so intermediate source commits do not trigger repeated builds.

1. Open **GitHub → Actions → Build MasKun APK**.
2. Select **Run workflow** on the main branch.
3. When the run succeeds, download the **MasKun-debug-apk** artifact.

The workflow uses JDK 17, Gradle 8.13, Android SDK 36, and builds `assembleDebug`.

## Implemented

- [x] MasKun dark UI with four navigation destinations: Beranda, Akun, Grup, Atur
- [x] Local/VPS mode selection with locally persisted VPS configuration
- [x] Account management for Muse and Claude
- [x] Encrypted API keys and proxy credentials using Android Keystore AES/GCM
- [x] Per-account HTTP, HTTPS, and SOCKS5 proxy configuration (SOCKS5 authentication is not enabled)
- [x] Per-account browser session reset on next open
- [x] Explicit Claude API connectivity test
- [x] Separate WebView browser profiles for up to eight accounts
- [x] Local group/project storage with member selection and custom roles
- [x] Manual or automatic Manager selection
- [x] Manual or automatic task assignment
- [x] Group chat-style conversation history
- [x] Optional Manager replies in group discussions
- [x] User approval prompt before running a group task
- [x] Claude Developer API task execution and Manager result consolidation
- [x] Reusable Skills: create, edit, enable/disable, delete, and apply to tasks
- [x] Consolidated Atur screen for theme accents, VPS, proxy/network, browser security, and app information
- [x] Skill management moved under Atur rather than a bottom navigation destination

## Important integration boundaries

- Claude task execution uses the official Anthropic Messages API and requires a Claude Developer API key from Claude Console. A claude.ai browser login is not an API credential.
- Muse accounts currently use the isolated muse.ai browser. MasKun does not automate consumer sessions or send Muse credentials to an unverified generative API.
- VPS settings are saved locally with the access token encrypted, but a live VPS backend is not included. The app therefore labels the VPS configuration as not yet connected until a backend endpoint/service is supplied.
- Browser profiles are separate WebView data directories and run in isolated Android processes. The current implementation supports up to eight profiles.

## Security

Do not commit API tokens, proxy credentials, or server secrets. API keys and proxy credentials are encrypted at rest with Android Keystore. Use official provider APIs and supported authentication methods; do not scrape or automate consumer-account sessions contrary to provider terms.


## Persistent Android signing key

Signed release APKs use a persistent private keystore supplied through GitHub Actions repository secrets. Never commit the `.jks` file or passwords.

Required repository secrets:
- `MASKUN_KEYSTORE_BASE64`: base64 contents of the private keystore file
- `MASKUN_STORE_PASSWORD`: keystore password
- `MASKUN_KEY_ALIAS`: `maskun-release`
- `MASKUN_KEY_PASSWORD`: private-key password

The workflow increments `versionCode` using the GitHub Actions run number and verifies the APK signature before uploading `MasKun-release-apk`.

**Important:** the first APK signed with this permanent key cannot update an already-installed APK signed with a different temporary/debug key. Uninstall the old app once when switching to the first permanent-key APK. Subsequent APKs signed with this same keystore and the same application ID can be installed as updates without uninstalling. Back up the keystore and passwords securely; losing them prevents future in-place updates signed as this app.
