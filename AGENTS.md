# Kazuma

Kazuma is an independently maintained Android manga reader based on Mihon.
Use `greenpersonal/kazuma` for issues, builds, downloads and releases. Keep upstream copyright and licence notices.
Existing Mihon and Tachiyomi package names are part of the codebase and extension compatibility.

## Stack

Kotlin coroutines and `Flow` for async work, Compose with Material 3 for UI, Navigation 3 for screens and `ViewModel`
with `StateFlow` for their state. Metro for dependency injection, SQLDelight for the database, OkHttp for the network,
kotlinx.serialization for JSON, kotlinx-datetime for time, Coil for images and moko-resources for strings. Injekt and
RxJava stay only to keep the extension API in `source-api` compatible, so don't use them in new code.

## Code

The domain layer holds models, repository interfaces and interactors, one use case each, such as `GetManga`. The data
layer implements the repositories over SQLDelight. UI reaches data through interactors, never through the database or a
repository directly. Read data from the interactor's `Flow` and derive from it, rather than fetching it again by hand.
Keep blocking work, such as disk and network, off the main thread with coroutines, never `runBlocking` or `GlobalScope`.

Comment only a non-obvious why: a constraint, a workaround or a decision the code can't show, as short as it can be.
Short KDoc is fine on any declaration whose purpose its name doesn't make clear. No comments that restate the code, no
section banners and no TODOs without an issue.

No speculative abstractions, settings or "just in case" error handling. Prefer plain values and direct calls, and add
indirection only when something actually needs it. Add behaviour through the shared interface so every implementation
gets it, rather than casting to one concrete type to special-case it.

Write for the reader, not the line limit. Break complex expressions over lines and name their intermediate values
rather than packing logic onto one line. Don't shadow names: when two values would clash, give each a name that says
what it is, not an arbitrary variant of the other.

Base English strings live in `i18n/src/commonMain/moko-resources/base/`. Translations come from Weblate, so don't
hand-edit the translated locale files.

Every file holding substantial code copied from elsewhere names its source, copyright holders and licence in its header,
wherever the code lands: `// From <repo url>` for a verbatim copy, or `// Adapted from <repo url>` for code that was
modified, split or partly taken, followed by `// Copyright <holders>, <licence>`. A file that already has such a header
keeps it. Licence texts reach users through the app's licences screen, not the repo. Code from a pull request to this
repo needs no header, since its commit credits the authors.

## Working with the repository

- Keep changes focused. Preserve unrelated local work and avoid rewriting shared history.
- Develop on `discover` or a topic branch. Integrate into `main` when requested.
- Keep release signing material, private backups, device logs and credentials out of Git.
- Preserve the application ID, release signing identity and existing backup formats.
- For a new persistent setting, review backup and restore. Map compatible Komikku settings where the behavior matches.
- For UI changes, check small screens, large text, light and dark themes and relevant reader modes.

## Verification

Before committing, run `./gradlew check` and fix what fails. It runs Spotless, ktlint, lint, the unit tests and the
database migration checks. Never skip or disable a check. If you can't run it, stop and tell the user. Formatting
follows `.editorconfig`, and `./gradlew spotlessApply` fixes most of what Spotless reports.

Don't commit code that adds warnings, from the compiler or from lint. Fix their cause instead of suppressing them. Lint
doesn't fail the build, so read its report.

A change to behaviour or UI is done when it works, not when it compiles. Run it on a device or emulator through every
path it touches, edge cases included, and report what you ran, what you saw and what you couldn't check.

## Commits and releases

- Use a short imperative subject. Keep unrelated changes in separate commits.
- Use the configured Git identity. Do not add automatic authorship trailers.
- Document user-visible changes under Unreleased in `CHANGELOG.md`.
- Push, merge, tag or publish only when requested. A version tag starts the release process.
- Follow [RELEASING.md](RELEASING.md). Run manual workflow validation before changing the signing or packaging process.
