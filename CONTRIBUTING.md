# Contributing to Nightstand

Thanks for helping! Bug reports, ideas and pull requests are all welcome.

## Branches

| Branch | What it holds |
|---|---|
| `dev` | Work in progress. **All pull requests go here.** |
| `main` | Released versions only. Each GitHub Release is built from `main`. |

Pull requests opened against `main` are moved to `dev` automatically. `main` is protected: only the maintainer merges `dev` into it when a release is ready.

## Making a change

1. Fork the repository and create a branch from **`dev`**:
   ```sh
   git switch dev
   git switch -c my-change
   ```
2. Make your change. Keep it focused on one thing.
3. Build and try it. A debug build needs no signing key:
   ```powershell
   .\gradlew.bat :app:assembleDebug
   ```
   Debug builds include test hooks for the emulator (a fake song, a fake time of day for the Solar clock, and fake smart-home devices). See `app/src/debug`.
4. Open a pull request **into `dev`**. Say what it changes and how you tested it. Screenshots help for anything visual.

## Guidelines

- Kotlin and Jetpack Compose, following the style of the code around your change.
- No ads, analytics, or tracking, and no new network calls without a clear reason. Mention any new ones in the pull request.
- Never commit signing keys, `keystore.properties`, API keys or other secrets.
- Only add fonts, images or data that you're allowed to share, and include their licence.

## Reporting a bug

Open an issue with:

- the phone model and Android version
- the Nightstand version (shown in the app's settings)
- what you did, what you expected, and what happened instead

## Security issues

Please don't post the details of a security problem publicly. If the repository's **Security** tab has a **Report a vulnerability** button, use that. Otherwise, open an issue that only says you found a security problem, without the details, and the maintainer will get in touch.
