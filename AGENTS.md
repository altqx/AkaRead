# AkaRead Agent Guide

## Role

You are a coding assistant working on AkaRead, an Android manga reader built with Kotlin and Jetpack Compose.
Follow repository architecture decisions, domain vocabulary, and the comment and testing standards below.

## Tools

- **Build and unit tests:** `./gradlew testAllUnitTests -x formatKotlin`
- **Android Package (APK) assembly:** `./gradlew :app:assembleDevDebug -x formatKotlin`
- **Issue tracker:** `gh` CLI targeting `--repo altqx/AkaRead`
- **Version control:** `git`

## Agent skills

### Issue tracker

Issues live as GitHub issues in `altqx/AkaRead`.
Refer to [docs/agents/issue-tracker.md](docs/agents/issue-tracker.md).

### Triage labels

Five canonical labels (`needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`) are used as-is.
Refer to [docs/agents/triage-labels.md](docs/agents/triage-labels.md).

### Domain docs

Single-context setup with [GLOSSARY.md](GLOSSARY.md) at the repo root and `docs/adr/`.
Refer to [docs/agents/domain.md](docs/agents/domain.md).

## Comments

Write as few comments as possible.
Make the code say it instead with a better name, a smaller function, a type, or a test.
Inspired by Comment Sicko ([rubric](https://github.com/cursor/plugins/blob/de2dba6ffa001bc3c97acf1f58bc7ab29d5fdc7a/pstack/agents/comment-sicko.md)), adapted for this Kotlin/Android codebase.

A comment may stay only if it is one of these:

- a licence header;
- non-obvious behaviour forced by an external dependency, platform, vendor, or protocol we cannot change;
  - examples: Android Gradle Plugin (AGP), Gradle, OkHttp, SQLite/StorIO, QuickJS, the image decoder, `PackageManager`/extension APK signing, scoped storage, Shizuku, or the extension source API;
- a KDoc comment defining a public API contract, especially extension-facing source and model APIs;
- a GitHub issue link (`altqx/AkaRead`) for a constraint the code cannot express.

Everything else goes: narration, restating code, section banners, commented-out code, closing-brace labels, legacy file:line citations, card or ledger ids, and long justifications.
If you are unsure whether a comment fits the list, delete it unless the user asks to keep it.

- **Our own surprises:** do not explain them unless an external contract requires it.
  - Use a Mandatory Urgent Cleanup Tag (MUST) comment `// MUST KILL: <what is surprising>` (`# MUST KILL:` in shell/Groovy scripts) on the symbol so a later rename or refactor can make the behaviour obvious.
- **Kept comments are short,** usually one line; reshape the code or flag it rather than writing excuses, unless an upstream constraint requires extra context.
- **Leave tool directives alone:** keep Android lint and ktlint annotations (`@SuppressLint`, `@Suppress`, `@file:Suppress`, `//noinspection`, ktlint-disable, ProGuard/R8 keep rules, `tools:` attributes).
- **Leave non-code markers alone:** keep shebangs, translator markers in `strings.xml`, and vendored or generated third-party files.
- **Flag unsafe suppressions:** a lint suppression hiding a real correctness or safety problem (such as silencing `CheckResult`, `SetJavaScriptEnabled`, `PackageManagerGetSignatures`, or `PrivateApi` unnecessarily) gets a `MUST KILL` flag instead of a paragraph, unless an explicit exception is documented.
- **Apply to new and changed lines:** avoid adding out-of-policy comments in PRs.
- **Avoid drive-by sweeps:** skip unmodified upstream (`j2k`/`upstream`) code to prevent merge churn; apply these rules to changed lines and flag the rest.

## Tests

Write few, high-signal tests.
Each test should earn its compile, link, and CI time by catching a real regression users or downstream code would feel, unless the user explicitly asks for exploratory coverage.

A test earns its place if it covers one of these:

- a data-integrity invariant (backup/restore ProtoBuf roundtrip including private-preference exclusion, ComicInfo roundtrip, database model/migration behaviour, chapter-number parsing and merged ranges, download selection);
- a security, sandbox, confinement, path-traversal, signature, or secret boundary (extension APK loading/install and signature handling, backup private prefs, download/file paths, WebView settings, Shizuku shell interface);
- behaviour of a real platform or native dependency (SQLite/StorIO, OkHttp interceptors, Jsoup source parsing, QuickJS, WorkManager scheduling, scoped-storage file Input/Output (IO), image decoding);
  - prefer a plain Java Virtual Machine (JVM) unit suite; reach for an instrumented suite only when the logic genuinely needs the Android framework;
- non-trivial domain math, timing, or layout geometry, or a genuine end-to-end workflow (chapter gaps/missing chapters, library search, source-update diffing, saved filters/history).

The existing suites under `<module>/src/test/java/app/akaread/` are the model: one suite per subject, several related assertions per case.

Do not add:

- zero-assertion smokes, `assertNotNull`/`assertTrue(...isNotEmpty())`-only assertions, or preview/screenshot `renders_cleanly` smokes;
- Android-harness suites (`ActivityScenario`, Compose harness, Robolectric) that never use the harness, unless Android framework hooks are strictly required; prefer plain JUnit 4 (JUnit 4.13.2 is the current dependency; there is no instrumented harness yet);
- cosmetic UI chrome assertions (labels, tooltips, icon names, hex colors, dp/pixel constants, menu lists, or trivial setter-getter/preference roundtrips);
- mock/fake-world parity suites exercising only synthetic stubs (a fake source is worthwhile only with a realistic captured HTML/JSON fixture asserting the resulting model);
- 1-to-1 micro-variant padding where one table-driven or multi-assertion case covers the contract;
- wall-clock `Thread.sleep`/`delay`/`System.currentTimeMillis` races or timing-sensitive async/cancellation cases (coroutines, WorkManager, Rx); use deterministic fakes, channels/barriers, or a virtual clock instead.

- **Keep suites in the owning module:** place JVM unit files under `<module>/src/test/java/app/akaread/<same package>/`, mirroring `src/main/java/`.
- **Avoid extra Gradle test subprojects:** do not introduce a new source set or subproject unless the user explicitly approves the exception.
- **Justify instrumented harnesses:** `app/src/androidTest/` does not exist yet and carries real cost; justify adding it in the PR rather than enabling it by default.
- **Before opening a PR:** execute `./gradlew testAllUnitTests -x formatKotlin` across all modules.
- **Audit new cases:** compare new assertions against the "Do not add" list above and fold or drop any flagged item.
