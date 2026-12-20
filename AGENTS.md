## Agent skills

### Issue tracker

Issues live as GitHub issues in altqx/AkaRead. See `docs/agents/issue-tracker.md`.

### Triage labels

Five canonical labels (`needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`) used as-is. See `docs/agents/triage-labels.md`.

### Domain docs

Single-context (`GLOSSARY.md` at repo root + `docs/adr/`). See `docs/agents/domain.md`.

## Comments

Write as few comments as possible. Make the code say it instead: a better name, a smaller function, a type, a test. Inspired by Comment Sicko ([rubric](https://github.com/cursor/plugins/blob/de2dba6ffa001bc3c97acf1f58bc7ab29d5fdc7a/pstack/agents/comment-sicko.md)), adapted for this Kotlin/Android codebase.

A comment may stay only if it is one of these:

- a licence header;
- non-obvious behaviour forced by an external dependency, platform, vendor or protocol we can't change (Android/AGP/Gradle quirks, OkHttp, SQLite/StorIO, QuickJS, the image decoder, `PackageManager`/extension-APK signing, scoped storage, Shizuku, or the extension source API that installed extensions depend on);
- a KDoc comment that defines a public API contract, especially the extension-facing source/model APIs;
- a GitHub issue link (`altqx/AkaRead`) for a constraint the code can't express.

Everything else goes: narration, comments that restate the code, section banners, commented-out code, closing-brace labels, legacy file:line citations, card or ledger ids, and long justifications. If you aren't sure a comment fits the list, delete it.

- **Our own surprises:** don't explain them. Put one line, `// MUST KILL: <what is surprising>` (`# MUST KILL:` in shell/Groovy scripts) on the exact symbol, so a later rename or refactor can make the behaviour obvious.
- **Kept comments are short,** usually one line. Never shorten a justification into a smaller excuse; reshape the code or flag it.
- **Leave these alone:** tool directives Android lint/ktlint understands (`@SuppressLint`, `@Suppress`, `@file:Suppress`, `//noinspection`, ktlint-disable comments, ProGuard/R8 keep rules, `tools:` attributes in layouts/manifests), shebangs, translator markers in `strings.xml`, and vendored or generated third-party files. A lint suppression that hides a real correctness or safety problem (e.g. silencing `CheckResult`, `SetJavaScriptEnabled`, `PackageManagerGetSignatures` or `PrivateApi` without need) gets a `MUST KILL` flag instead of a paragraph.
- **Same rules for new code,** and for lines you change: a PR doesn't add comments outside the list above. Don't do drive-by comment sweeps through unmodified upstream (`j2k`/`upstream`) code — that just buys merge churn; apply the rules to new/changed lines and flag the rest.

## Tests

Write few, high-signal tests. Every test must earn its compile, link, and CI time by catching a real regression that users or downstream code would feel.

A test earns its place if it verifies one of these:

- a data-integrity invariant (backup/restore ProtoBuf roundtrip including private-preference exclusion, ComicInfo roundtrip, database model/migration behaviour, chapter-number parsing and merged ranges, download selection);
- a security, sandbox, confinement, path-traversal, signature, or secret boundary (extension APK loading/install and signature checks, backup private prefs, download/file paths, WebView settings, the Shizuku shell interface);
- behaviour of a platform or native dependency the app really depends on (SQLite/StorIO, OkHttp interceptors, Jsoup source parsing, QuickJS, WorkManager scheduling, scoped-storage/file IO, image decoding) — prefer a plain JVM test that exercises the logic; reach for an instrumented test only when the logic genuinely needs the Android framework;
- non-trivial domain math, timing, or layout geometry, or a genuine end-to-end workflow (chapter gaps/missing chapters, library search, source-update diffing, saved filters/history).

The existing suites under `<module>/src/test/java/app/akaread/` are the model: one test class per subject, several related assertions per test.

Do not add:

- zero-assertion smoke tests, `assertNotNull`/`assertTrue(...isNotEmpty())`-only checks, or preview/screenshot `renders_cleanly` smokes;
- Android-harness tests (`ActivityScenario`, Compose test rule, Robolectric) that never use the harness — write a plain JUnit 4 unit test instead (JUnit 4.13.2 is the current test dependency; there is no instrumented harness yet);
- cosmetic UI chrome assertions (labels, tooltips, icon names, hex colors, dp/pixel constants, menu lists, or trivial setter-getter/preference roundtrips);
- mock/fake-world parity tests that only exercise synthetic sources, controllers or stubs (a fake source is only worth it when it parses a realistic captured HTML/JSON fixture and asserts the resulting model);
- 1-to-1 micro-variant padding where one table-driven or multi-assertion test covers the contract;
- wall-clock `Thread.sleep`/`delay`/`System.currentTimeMillis` races or timing-sensitive async/cancellation tests (coroutines, WorkManager, Rx) — use deterministic fakes, channels/barriers, or a virtual/test clock where one is available.

- **Don't fragment the suite:** put JVM unit tests in the owning module's `src/test/java/app/akaread/<same package as the code under test>/`, mirroring `src/main/java/`. Don't create a new source set or Gradle test subproject for a test. Instrumented tests would live in `app/src/androidTest/`, which doesn't exist yet — adding that harness is a real cost, so justify it in the PR rather than adding one by default.
- **Check before opening a PR:** run `./gradlew testAllUnitTests -x formatKotlin` (across all modules) and re-read your new tests against the "Do not add" list above; if a test is flagged, fold it into an existing multi-assertion test or drop it.
