# MasKun – AI Multi-Account Workspace

Android starter project for MasKun. The first milestone contains the dark UI shell, navigation, local/VPS mode selection, and a VPS configuration form.

## Build on GitHub
1. Create a new GitHub repository.
2. Upload the contents of this folder to the repository root (not the containing folder).
3. Open **Actions** and run **Build MasKun APK**, or push to `main`/`master`.
4. When the workflow succeeds, open the workflow run and download the `MasKun-debug-apk` artifact.

## Build locally
Requires JDK 17, Android SDK platform 36, and Gradle 8.13:

```bash
gradle assembleDebug
```

## Current milestone
- [x] MasKun branding and dark purple UI
- [x] Six navigation destinations
- [x] Local and VPS mode selector (UI state only in this milestone)
- [x] VPS connection form (UI state only; not yet connected or persisted)
- [ ] Persistent local database and encrypted settings
- [ ] Account management and per-account proxy profiles
- [ ] Group/task orchestration
- [ ] Official Muse and Claude API adapters
- [ ] VPS backend and health-check integration

## Security notes
Do not commit API tokens, passwords, SSH keys, or account credentials. The VPS form in this milestone is a UI prototype and does not yet store or transmit its values. Use official service APIs and supported authentication methods; do not automate consumer-account sessions contrary to provider terms.
