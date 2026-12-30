# Releasing Kazuma

Stable packages use `io.github.greenpersonal.kazuma`. Preserve the signing identity used for v1.2.0 so Android can install updates without removing user data.

## One-time signing setup

In [Settings → Secrets and variables → Actions](https://github.com/greenpersonal/kazuma/settings/secrets/actions), add these four **repository secrets**. Use the same keystore and alias as the existing signed app. Keep an offline backup of the key and passwords.

| Repository secret | Value from your local signing setup |
| --- | --- |
| `KAZUMA_KEYSTORE_BASE64` | Base64 of the binary keystore referenced by `storeFile` |
| `KAZUMA_STORE_PASSWORD` | `storePassword` |
| `KAZUMA_KEY_ALIAS` | `keyAlias` |
| `KAZUMA_KEY_PASSWORD` | `keyPassword` |

On Linux with GitHub CLI authenticated as the repository owner, this sends the keystore through standard input. Replace the path with the actual keystore path.

```sh
base64 -w 0 /path/to/kazuma.keystore | gh secret set KAZUMA_KEYSTORE_BASE64 --repo greenpersonal/kazuma
gh secret set KAZUMA_STORE_PASSWORD --repo greenpersonal/kazuma
gh secret set KAZUMA_KEY_ALIAS --repo greenpersonal/kazuma
gh secret set KAZUMA_KEY_PASSWORD --repo greenpersonal/kazuma
```

Never upload `keystore.properties`, print the encoded key in CI or put passwords in command arguments. Review workflow changes before merging. Restrict pushes of release tags to trusted maintainers. The signing script checks the public SHA-256 certificate fingerprint from the existing Kazuma release.

## Validate without publishing

Run [Kazuma release → Run workflow](https://github.com/greenpersonal/kazuma/actions/workflows/release.yml) on `main`. This builds all five APKs, signs them with a disposable key, verifies their metadata and signatures, and skips publishing. It does not test your production credentials.

For local testing, `./gradlew :app:assembleRelease -Pdist=github` uses the ignored root `keystore.properties` when present. Use an absolute keystore path or one relative to `app/`. Without local credentials the release APKs are unsigned. Use `./gradlew :app:assembleDebug` for a separate development install.

## Publish a new stable version

1. Increment `versionCode` and set a higher three-part `versionName` in `app/build.gradle.kts`. Move the release notes in `CHANGELOG.md` under a heading such as `## [v1.3.0] - YYYY-MM-DD`. Use at least one bullet.
2. Merge the tested commit into `main`. Confirm the Kazuma checks passed and all four repository secrets exist.
3. From the exact release commit, create and push its matching tag. For example, for version 1.3.0 only, run `git tag v1.3.0` followed by `git push origin v1.3.0`.
4. The tag workflow checks the version, builds unsigned APKs and signs them in a separate step. Only the publishing job can create the GitHub release. Inspect the run, the release notes and all five APKs on the [latest release](https://github.com/greenpersonal/kazuma/releases/latest).
5. Test upgrading an existing installation using **More → About → Check for updates**. Confirm the correct package is offered and existing library entries and settings remain intact.

The updater uses the stable GitHub release endpoint and matches `kazuma-<abi>-vX.Y.Z.apk` in the device's supported ABI order. The fallback is `kazuma-vX.Y.Z.apk`. Keep those names and the version tag format stable. Automatic checks run at startup and every six hours while the app is active. A manual check requests fresh release data. Installation requires Android confirmation.
