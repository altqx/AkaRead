# AkaRead

AkaRead is an Android reader for serialized comic works from installed online **Extensions** and device-local archives. This glossary defines the canonical domain language used across modules, issues, tests, and documentation.

## Catalog & Library

**Series**:
A serialized comic work—manga, manhwa, manhua, webtoon, or graphic novel—identified by a **Source** and its source-scoped path, containing an ordered list of **Chapters**.
_Avoid_: Manga (outside the **Extension ABI**), title, entry, comic

**Chapter**:
A single readable installment belonging to a **Series**, carrying ordering metadata, scanlator attribution, read state, bookmark state, and last-read page position.
_Avoid_: Issue, episode, volume (when referring to a chapter)

**Library**:
The user's saved collection of **Series**, organized by **Categories** and monitored for new **Chapters**.
_Avoid_: Favorites, collection, shelf, bookshelf

**Category**:
A user-defined label that groups **Series** inside the **Library** and carries per-group display, sorting, and update rules.
_Avoid_: Folder, tag (reserved for **Series** genre and subject metadata), group

**Release Schedule**:
The expected cadence and next-update window for a **Library** **Series**, derived from its historical **Chapter** release intervals.
_Avoid_: Update interval, ETA, prediction

## Sources & Extensions

**Source**:
A content provider that supplies catalog browsing, search, **Series** metadata, **Chapter** lists, and page imagery under a stable numeric identifier.
_Avoid_: Site, provider, repo, plugin

**Extension**:
An installable external package that contributes one or more **Sources** at runtime, discovered from user-configured repositories.
_Avoid_: Plugin, addon, module, store package

**Extension ABI**:
The frozen binary contract that external **Extensions** compile against, preserved solely so existing third-party extension APKs remain loadable.
_Avoid_: Source API, legacy package, compat layer

**Stub Source**:
A placeholder **Source** retained for a **Series** whose real **Source** is not currently installed, preserving the source identifier, name, and language until the **Extension** is restored or the **Series** is migrated.
_Avoid_: Missing source, ghost source, offline source

**Local Source**:
The built-in **Source** that indexes user-supplied **Series** folders and archives on device storage without network access.
_Avoid_: Offline source, filesystem source, SD source

## Reading & Progress

**Reader**:
The full-screen experience for consuming a **Chapter**, combining navigation chrome, page loading, reading preferences, and progress recording.
_Avoid_: Viewer (reserved for the rendering engine), reading screen

**Viewer**:
A pluggable page-rendering and gesture engine inside the **Reader** that presents a **Chapter** in a specific layout such as paged or continuous webtoon scrolling.
_Avoid_: Reader, layout mode, renderer

**Reader Host**:
The narrow interface exposed by the **Reader** to a **Viewer** for requesting **Chapter** transitions, reporting page changes, and toggling chrome without coupling the **Viewer** to the rest of the **Reader**.
_Avoid_: Reader callback, reader activity, reader controller

**Reading Session**:
A bounded stretch of active reading inside the **Reader** for a **Chapter**, recording entry, exit, and duration toward **History**.
_Avoid_: Read event, view session, reading timer

**History**:
The chronological record of the most recent read timestamp and accumulated reading duration per **Chapter**, backing Recents and resume-last-read actions.
_Avoid_: Read log, recent list, reading progress (reserved for page and read state)

**Tracker**:
An external catalog service linked to a **Library** **Series** to synchronize read progress, reading status, score, and start/finish dates.
_Avoid_: Sync service, scrobbler, list site

## Offline & Durability

**Download Queue**:
The ordered, persistent queue of **Chapters** scheduled for offline retrieval, governed by per-source and per-page concurrency limits.
_Avoid_: Download list, download manager (the worker, not the queue)

**Chapter Artifact**:
The stored offline representation of a downloaded **Chapter** on disk—either a directory of image files or a CBZ archive—optionally accompanied by `ComicInfo.xml` metadata.
_Avoid_: Downloaded file, cached chapter (reserved for transient network cache), chapter zip

**Backup**:
A portable, versioned snapshot of the **Library**, **Categories**, **Chapters**, **History**, **Tracker** links, **Stub Sources**, and non-sensitive settings that excludes credentials by default.
_Avoid_: Export, dump, sync file
