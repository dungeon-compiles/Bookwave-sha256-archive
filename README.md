# Bookwave

**Find free audiobooks on Android and save them straight to the folder your audiobook player uses.** Bookwave handles search and downloads. Voice handles playback, bookmarks and listening progress. You can also use any player that reads local audio files.

Search by **title or author** across LibriVox, Internet Archive and Project Gutenberg, or paste a supported AudioAZ page, direct audio link or RSS feed. Bookwave can download a single recording or collect chapters into one book folder. You don’t need a Bookwave account or a torrent client for direct downloads.

**[Download Bookwave 1.3 for Android · APK, 13.3 MB](https://github.com/dungeon-compiles/Bookwave/releases/download/v1.3/Bookwave-1.3.apk)** · [Release notes and checksum](https://github.com/dungeon-compiles/Bookwave/releases/tag/v1.3)

## Download your first book

1. In **Settings → Voice folder**, choose the same folder you added to [Voice](https://github.com/PaulWoitaschek/Voice). In Voice, select **Every folder is a book**.
2. In **Discover**, start typing a title or author. For example, type `medit` and select *Meditations* by Marcus Aurelius. To use a specific AudioAZ recording, tap **+ Add link**, paste the page URL and tap **Next**.
3. Review the recording and tap **Download**. To compare available sizes for LibriVox and Internet Archive books, set **Downloads → Audiobook size → Ask me** before choosing a book.
4. Once the download finishes, open Voice and let it scan the shared folder. You can listen offline without moving the files yourself.

Some sources only offer a web page. **Download** means Bookwave can try to save the audio. **Open** takes you to the source website. Only download recordings you have permission to save.

## New in 1.3

- Type two characters in Discover. Tap a suggestion to select that recording by title and author. Press Search for more editions. Suggestions cover the enabled LibriVox and Gutenberg indexes. AudioAZ-only search offers online suggestions after three characters. Full catalog searches can return titles absent from the local index.
- Choose Add link and paste an HTTPS AudioAZ audiobook page. Leave the optional title blank. Choose Next, review the suggested name and track count, then Download. For search results, enable AudioAZ under Settings and use Download on an AudioAZ result.
- The importer checks for a complete ordered set of supported public HTTPS audio links. Pages with unsupported hosts, missing tracks, or protected streams can still be opened in the browser. Availability depends on the publisher. Bookwave does not handle subscription credentials.
- The LibriVox index contains title, author and recording identifiers for 21,835 records derived from Internet Archive's librivoxaudio metadata. The app bundles metadata only. Typed text stays local during suggestions unless you select AudioAZ as the sole source.

## Using Bookwave

Settings → Appearance offers Light, Grey Dark and AMOLED Black. The last choice uses black backgrounds with outlined cards. The choice is saved on the device. System folder pickers and external sites follow their own themes.

Discover → All sources lets you search a single catalog or all enabled sources. Use Settings → Search sources to turn individual sources on or off. AudioAZ and AudioBookBay are opt-in. Enter a title or author to search, or select a Gutenberg catalog without a query for a sample. Local Gutenberg search returns up to 24 matches per catalog.

The Download button saves supported audio to the selected Voice folder. Open takes you to a website. Web directory includes 22 external links from FMHY, including its index. Websites are independent and may contain advertisements, request an account, charge fees, restrict access or go offline. Bookwave does not subscribe to services, remove DRM or extract protected streams. Audiobook CSE receives the current search text only when you choose its shortcut.

Gutenberg AI uses the Project Gutenberg, Microsoft and MIT Open Audiobook Collection. The local title index contains 4,840 unique Archive identifiers derived from the public feed. Audio is fetched when requested. The human-read index contains 576 unique book pages that open on Gutenberg. Some records may be unavailable. Neither index includes recordings. AudioAZ results also offer a browser link. Add link → Browse RSS supports compatible HTTPS audio enclosures including public Audiobookshelf feeds.

Catalog references

- https://marhamilresearch4.blob.core.windows.net/gutenberg-public/Website/index.html
- https://marhamilresearch4.blob.core.windows.net/gutenberg-public/rss.xml
- https://www.gutenberg.org/browse/categories/1
- https://fmhy.net/reading#audiobooks

## Upgrade from Bookwave 1.2 or Voxlo Downloader 1.0–1.1

Bookwave is an independent project, unaffiliated with Voxlo or Voice. Its Android application ID is `app.voxlo.voicebridge`. It can run alongside both apps and does not migrate their private data.

Install this APK over the existing build. Use a build with the same signing certificate and application ID. Keep the previous app installed during the update. Let active transfers finish or pause them first.

In Downloads → Audiobook size, select Smallest (default), Ask me or Largest. The option applies to new Archive and LibriVox selections. Ask me shows the available file sets and their total sizes before confirmation. Size does not guarantee recording quality or completeness. For single-format sources, the available size appears once known. The completed library shows actual audio size for new downloads.

Direct transfers use up to three simultaneous chapter requests. A single large file can use three ranges if its server advertises byte ranges and a strong ETag. The app checks the ranges and version, and retries with one connection if needed. Segmented files restart when interrupted. Chapter transfers can resume individually. No speed increase is guaranteed.

Free Classic AudioBooks supplies MP3 chapters from three catalog pages. Storynory adds recent audio episodes. LearnOutLoud is a link to its free catalog in Settings. This build does not depend on FMHY at runtime. Some publishers may remove files or restrict downloads.

If a magnet stalls, the download card offers a direct search and external magnet handoff. Pause the original transfer first to free the queue. If an external client is used, choose the Voice folder there too. That client controls its own files. The test environment blocked native peer sockets, so live P2P transfers are unverified. Local tests verified magnet normalization, catalog parsing, parallel range reassembly and rejection of changed version tags. No Android device speed test has been performed.

## First download

1. Install the signed APK on an ARM phone running Android 8 or later. Keep your existing Voice installation. Allow download notifications if you want background status.
2. In Voice, go to Settings → Library → Audiobook folders. Choose a local folder using “Every folder is a book”. If your existing library uses author subfolders, choose a separate empty folder for this app and add that folder to Voice instead of changing your existing structure.
3. In Bookwave, choose the same local folder and grant read and write access. Avoid protected system and cloud folders.
4. Start with one short recording. Wait for “Saved for Voice”, then open Voice. The library will update on its next scan. Open Voice launches the player, it does not start a specific chapter.
5. If a title is already present, the app will not overwrite it. If a download is interrupted, open Downloads and press Resume. Remove clears its temporary files. Clearing completed history keeps your audio.

## Sources and limitations

- Book results come from Internet Archive's LibriVox and audio books/poetry indexes. Recent means recently indexed. Filters apply to archive metadata. Availability and rights vary by region. Download only audio you are entitled to use.
- Escape Pod and PodCastle include recent feed entries. Add link supports HTTPS files, public RSS enclosures, ZIP archives, .torrent files and v1 and hybrid magnets with hex or Base32 BTIH identifiers. Lit2Go and Project Gutenberg open as external catalogs. No accounts, purchases or access bypasses are built in.
- Public AudioBookBay search is optional and off by default. Results depend on site availability and readable public magnet links. P2P exposes your IP to peers and may upload data. Transfers can use mobile data. No speed is guaranteed. A stalled torrent stops after two minutes without progress.
- The app searches in parallel, caches results in memory for three minutes and queues transfers one at a time. It retries temporary errors and can resume files if the host supports byte ranges. On some server errors it tries alternate encodings on the same archive item. It does not automatically switch to a torrent.
- Allow storage for the private working copy and the finished book plus the compressed archive if applicable. Completed books are published via a folder rename. Local storage must support rename. Covers are best effort. Use trusted files and feeds only. An interrupted export can leave a hidden temporary directory.
- Android can limit background work. After a restart, resume manually. The download manager uses local preferences to remember links and titles. There is no remote analytics or sign-in.
- Built against API 35 for ARM64 and ARMv7. APK signing, alignment, archive queries, sample feed parsing and sorting were checked. Phone installation, Android 17, Voice integration, background operation and torrent transfers still need device testing.

## Rebuild on Linux

Use JDK 21, Android SDK platform 35, Android SDK build-tools 35.0.0, bash, curl, unzip, zip, sha256sum and openssl. Set ANDROID_HOME and run bash build.sh from a clean copy of this folder. The script downloads dependencies from Maven Central and checks them against dependencies.sha256. It recreates the out directory. The signed APK is written to out/Bookwave-1.3.apk. Keep the generated private.p12 and private.pass private and backed up. A fresh build signs with your own key and cannot update a differently signed installation in place. No signing credentials are included here.

## Local tests

Run bash test.sh after the build. These checks use synthetic AudioAZ pages and the bundled catalog indexes. They test URL validation, chapter ordering, title and author matching and source filtering. No Android phone or account is required for these tests.
