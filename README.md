<div align="center">

<img src="./.github/assets/logo.svg" alt="Kazuma logo" title="Kazuma logo" width="80"/>

# Kazuma

### Discover, organize and read manga on Android
An independently maintained manga reader based on [Mihon](https://github.com/mihonapp/mihon). It keeps Mihon's reader, library and extensions, and adds recommendations, a catalogue to browse and more about each manga.

[![Latest release](https://img.shields.io/github/v/release/greenpersonal/kazuma?label=Download&labelColor=2E6265&color=DBB869)](https://github.com/greenpersonal/kazuma/releases/latest)
[![License: Apache-2.0](https://img.shields.io/badge/license-Apache--2.0-DBB869?labelColor=2E6265)](/LICENSE)

*Requires Android 8.0 or higher.*

</div>

## What Kazuma adds

### Discover
- **For you** picks manga from your library, history and tracker scores, sorted into rows such as best matches and hidden gems. Each pick says why it's there, and you can mark it as not for you or already read.
- **Browse by mood** helps you find a story that fits how you feel. Sort and filter moods or their results, see why each title fits and hide relationship tags you want to avoid.
- **Catalogue** browses all of [MangaBaka](https://mangabaka.org) by genre, tag, author, year, status, length and rating, with saved searches. The full catalogue can be downloaded to browse without internet.
- **Charts** shows what's trending, popular, top rated and new on MangaBaka, AniList, MyAnimeList and MangaUpdates.
- Opening a manga finds it on the sources you have installed. If the match is wrong, you can pick another one yourself.
- You choose which content ratings show up.

### Enhance images

Open a chapter and go to **Reader settings → Custom filter → Enhance images**. Try **Light** for small pages, **Balanced** for compression marks or **Strong** for line art. Tap the status label to switch versions, or hold it to see the original.

Enhancement is off by default. It runs on your device in both the classic and WebGPU readers and requires a 64-bit build. [Read the image enhancement guide](./docs/image-enhancement.md) for examples, battery trade-offs and skipped pages.

### On each manga's page
- Sequels, side stories, more from the same authors and similar manga.
- Scores, details and reviews from other sites. With an AniList account you can also write a review there.

### Look and feel
- Kazuma, Megumin, Aqua and Darkness themes, next to all of Mihon's.
- Updates and History together in one Recent tab.
- Adjustable cover corners and twelve cover color styles with light and dark previews.
- A customizable reader toolbar with chapter downloads, cross-chapter page previews and auto-scroll.

See the [changelog](./CHANGELOG.md) for the full list of changes.

## Install

Download the APK from the [latest release](https://github.com/greenpersonal/kazuma/releases/latest). Most phones need the `arm64-v8a` one. If you're not sure, take the one without a processor name, which works on every device.

Stable builds check the [Kazuma releases](https://github.com/greenpersonal/kazuma/releases) on GitHub while the app is open. Use **More → About → Check for updates** for a manual check. Android asks before installing an update. For older builds without the checker, install the latest signed APK over Kazuma to keep your data.

Kazuma installs next to Mihon and doesn't touch its data. To bring your library over, create a backup in Mihon and restore it in Kazuma (More → Data and storage). Like Mihon, it comes without any extensions.

## Privacy

Recommendations are worked out on your device. To look up manga, Kazuma asks MangaBaka, AniList, MyAnimeList and MangaUpdates about individual titles, and [Tenrai](https://tenrai.org) for MyAnimeList reviews. Your tracker lists are only read from accounts you sign in to. Official builds have analytics and crash reporting disabled. Update checks contact the GitHub API for the latest public Kazuma release. GitHub receives the connection information, including your IP address. Your library and reading history are not sent to GitHub by the updater.

## Build it yourself

Follow the [build and contribution guide](CONTRIBUTING.md). See [release setup](RELEASING.md) for signing, testing and publishing.

## Support

[Report a Kazuma bug or suggest a feature](https://github.com/greenpersonal/kazuma/issues/new/choose). Remove private details from screenshots and logs. For problems specific to one extension, contact its maintainer.

## Credits

Kazuma is built on [Mihon](https://github.com/mihonapp/mihon) and the work of [everyone who contributed to it](https://github.com/mihonapp/mihon/graphs/contributors). It's a separate project, so please don't ask Mihon's developers for help with Kazuma.

Catalogue data comes from [MangaBaka](https://mangabaka.org), shared under [CC BY-NC-SA 4.0](https://mangabaka.org/about/data-license).

The name is a nod to Kazuma Satou from *KonoSuba*. Kazuma isn't affiliated with its creators, with Mihon, or with any of the sites and content providers above, and it hosts no content.

## License

<pre>
Copyright © 2015 Javier Tomás
Copyright © 2024 Mihon Open Source Project
Copyright © 2026 Kazuma contributors

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
</pre>

