# Contributing to Orange Notes

Thanks for helping! Orange Notes aims to feel like Apple Notes on Android while keeping every note on the user's device.

## Ways to help

- **Report a bug** or **suggest a feature** with the [issue templates](https://github.com/Kunj-Company/Orange-Notes/issues/new/choose). Include your device, Android version and app version (Settings › About Orange Notes).
- **Pick up an issue** labelled `good first issue` or `help wanted`, and comment so nobody duplicates work.
- **Improve docs, translations or screenshots.**

## Development setup

1. Install JDK 17+ and the Android SDK, then `sdkmanager "platforms;android-37.2"`.
2. `./gradlew :app:assembleDebug` builds the app; `./gradlew :app:testDebugUnitTest` runs the tests.
3. Read [ARCHITECTURE.md](ARCHITECTURE.md) for how the code is organised.

## Pull requests

1. Fork the repo and create a branch from `main` (`feature/short-name` or `fix/short-name`).
2. Keep each PR focused on one change. Add or update tests; put logic in plain Kotlin where possible so it can be unit-tested.
3. Match the existing style: Kotlin official code style, iOS-like UI built from `core/ui`, colours from `OrangeTheme`.
4. Respect the privacy rule: no analytics, no network calls with user data, no cloud AI.
5. Use [Conventional Commits](https://www.conventionalcommits.org/) for messages, for example `feat(editor): add strikethrough shortcut` or `fix(widget): keep counts in sync`.
6. Update `CHANGELOG.md` under **Unreleased**.
7. Make sure CI is green. A maintainer will review; please be patient and kind.

## Releases (maintainers)

1. Bump `versionCode` / `versionName` in `app/build.gradle.kts`, move the **Unreleased** changelog entries under the new version.
2. Tag `vX.Y.Z` on `main` and push the tag. The *Release* workflow builds a signed APK and publishes the GitHub release.
3. Signing uses repository secrets `ORANGE_KEYSTORE_BASE64`, `ORANGE_KEYSTORE_PASSWORD`, `ORANGE_KEY_ALIAS` and `ORANGE_KEY_PASSWORD`. Without them the workflow still publishes release notes but attaches no APK.

By contributing you agree that your contributions are licensed under the [MIT License](LICENSE).
