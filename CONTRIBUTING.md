# Contributing to Kazuma

Use [Kazuma Issues](https://github.com/greenpersonal/kazuma/issues/new/choose) to report bugs and suggest features. Include the app version from **More → About**, Android version and steps to reproduce a bug. Remove private information before sharing logs. Report extension-specific problems to the extension author.

## Local development

1. Install the JDK specified by [.github/.java-version](.github/.java-version), Android SDK platform 37.2 and Android build tools 36.0.0. Point `ANDROID_HOME` or `local.properties` at the SDK.
2. Create a branch from the current Kazuma source. Use `./gradlew :app:assembleDebug` to build a development APK. Debug builds install beside the stable app with a separate library.
3. Use `./gradlew check` for formatting, tests, lint and database migration checks. Use `./gradlew spotlessApply` to apply the project formatter.
4. Test relevant flows on Android. For reader or library changes, check existing reading progress, filters and backups. Use disposable data for destructive tests.

## Reader enhancement

The native engine uses Android NDK 28.2.13676358 and CMake 3.22.1. The first build downloads the pinned ncnn archive and verifies its checksum. Use an arm64-v8a or x86_64 build for device tests.

Run `./gradlew :app:testDebugUnitTest --tests '*enhancement*' :core:image-enhancement:testDebugUnitTest` for focused checks. Test [image enhancement](docs/image-enhancement.md) with classic and WebGPU rendering in paged and scrolling modes. Check a split spread, an unusually tall page, a damaged image and a page skipped at its initial size. Compare before and after zooming and check that the status follows the displayed image.

## Pull requests

Target [Kazuma](https://github.com/greenpersonal/kazuma). Describe the change, test results and any compatibility considerations. Add a changelog entry for user-facing changes. Keep upstream copyright and licence notices, and include attribution for reused work.

Do not commit private keys, passwords, library backups or unredacted logs. See [release setup](RELEASING.md) for stable builds.
