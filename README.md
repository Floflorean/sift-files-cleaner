<p align="center">
  <a href="https://github.com/Floflorean/sift-files-cleaner/releases/download/latest/SiftFiles.apk">
    <picture>
      <source media="(prefers-color-scheme: dark)" srcset="screenshots/header-dark.svg" />
      <source media="(prefers-color-scheme: light)" srcset="screenshots/header-light.svg" />
      <img src="screenshots/header-light.svg" alt="Sift Files — Offline swipe cleaner for your Android documents, audio &amp; downloads. Download APK" width="100%" />
    </picture>
  </a>
</p>

<div align="center">

[![Android](https://img.shields.io/badge/Android-10%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://github.com/Floflorean/sift-files-cleaner/releases/latest)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://developer.android.com/compose)
[![Offline](https://img.shields.io/badge/Network-No%20Internet%20Permission-0F1215?style=flat-square)](#privacy--permissions)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-2563EB?style=flat-square)](LICENSE)

<br />

<p align="center">
  <img src="screenshots/home-dark.png" alt="Sift Files AMOLED Dark Home" width="250" />
  &nbsp;&nbsp;
  <img src="screenshots/deck-dark.png" alt="Sift Files Built-in PDF Preview Deck" width="250" />
  &nbsp;&nbsp;
  <img src="screenshots/home-light.png" alt="Sift Files Light Theme" width="250" />
</p>

</div>

---

## Why Sift Files?

Your `Downloads` and `Documents` folders pile up fast with old PDFs, random spreadsheets, lecture slides, voice notes, and `.docx` files. Sift Files lets you preview them right on a swipe card—without launching external apps for every file—and clean them up in batches, completely offline.

## Features

- **Built-in offline previews** right on each swipe card (plus fullscreen inspect):
  - **PDF**: Native `PdfRenderer` pages with a page switcher.
  - **Spreadsheets** (`.xlsx`, `.csv`, `.tsv`): Pure-Kotlin OOXML parser with multi-sheet tabs and scrollable table view.
  - **Word Docs** (`.docx`): Pure-Kotlin OOXML parser rendered with headings and tables.
  - **Audio** (`.mp3`, `.wav`, `.m4a`, `.ogg`, `.flac`, `.aac`, `.opus`): Inline Media3 ExoPlayer playback with auto-pause.
  - **Text, Code & Images**: Monospace text viewer and Coil image preview.
- **Organize how you want**:
  - Group **By Month**, **By Folder**, or **Random** shuffle from the floating bottom bar.
  - Filter by **All**, **PDF**, **Spreadsheets**, **Word Docs**, **Audio**, **Text & Code**, or **Images**.
  - Sort by **Newest First**, **Oldest First**, **Largest First**, or **Name A-Z**.
- **Safe batch deletion**: Swiping left stages files in the Trash review sheet; nothing is deleted until you confirm.
- **Progress tracking & Hide reviewed**: Remembers kept files locally so you can pick up where you left off, with a **Hide reviewed** switch in Settings to hide completed groups.
- **Flexible storage scope**: Scan all device storage or pick a single folder (like `Downloads` or `Documents`) via Android's folder picker.
- **AMOLED & Light themes**: Borderless pure-black AMOLED mode (`#000000`) and clean Light mode with a radial theme toggle.

## Install

1. Download the latest [**SiftFiles.apk**](https://github.com/Floflorean/sift-files-cleaner/releases/download/latest/SiftFiles.apk).
2. Open the downloaded `.apk` on your Android device (Android 10 / API 29 or newer).
3. Allow installing from your browser/file manager if prompted, then either grant storage access or pick a single folder to clean.

## Privacy & Permissions

- **Zero network access**: `android.permission.INTERNET` is not declared anywhere in `AndroidManifest.xml`. Every parser and preview runs 100% locally on your device.
- **Storage access** (`MANAGE_EXTERNAL_STORAGE` on Android 11+ or optional single-folder SAF picker): used strictly to scan, preview, and delete files you explicitly confirm in Trash Review.

## Build from Source

Requires **JDK 17** and Android SDK 35 (Gradle 8.9):

```bash
git clone https://github.com/Floflorean/sift-files-cleaner.git
cd sift-files-cleaner
gradle assembleRelease
```

The optimized R8 APK will be written to `app/build/outputs/apk/release/app-release.apk`.

## Sister App

- [**Sift**](https://github.com/Floflorean/sift-gallery-cleaner) — The companion swipe cleaner built for your Android photo & video gallery.

## License

Licensed under the [GNU General Public License v3.0](LICENSE).
