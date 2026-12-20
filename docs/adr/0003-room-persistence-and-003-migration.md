# Room persistence and zero-loss migration from 0.0.3

AkaRead 0.0.3 (`versionCode = 2`) persists library state via StorIO and raw SQLite queries in `tachiyomi.db` at `DATABASE_VERSION = 24` (`mangas`, `chapters`, `manga_sync`, `categories`, `mangas_categories`, `history`, and `stub_sources`). StorIO is git-pinned and unmaintained, raw SQL strings lack compile-time verification, and query logic leaks across callers.

We are replacing StorIO and raw SQL with Room (compiled via KSP) hidden behind deep domain repositories in the persistence/domain boundary, using `akaread.db` as the database file. On first launch after upgrading from 0.0.3, a one-time migration detects an existing `tachiyomi.db` (`DATABASE_VERSION = 24`) and migrates all user data—series, chapters, categories, category assignments, reading history, tracker links, and stub sources—into `akaread.db` with zero data loss and without silently dropping or resetting rows on schema mismatch.

Room gives compile-time SQL checking, first-class Kotlin `Flow` reactivity, and testable migration paths while keeping database entities and DAOs encapsulated behind repository interfaces so feature modules never depend on SQL schemas.

## Considered Options

- **Keep StorIO and wrap it in repositories**: rejected because StorIO is stagnant, depends on legacy RxJava 1 pipelines, and lacks compile-time query verification.
- **SQLDelight**: considered as a strong SQL-first alternative, but Room integrates directly with AndroidX SQLite/WorkManager tooling, KSP, and the team's planned coroutine/Flow stack with less custom schema plumbing for upgrading from `SupportSQLiteOpenHelper`.
- **In-place rename/upgrade of `tachiyomi.db` without a separate target file**: rejected because copying/migrating into `akaread.db` preserves the untouched `tachiyomi.db` as a rollback safety net if an upgrade fails mid-flight.

## Consequences

- Existing 0.0.3 installs must be covered by deterministic migration tests asserting row-for-row preservation of `mangas`, `chapters`, `manga_sync`, `categories`, `mangas_categories`, `history`, and `stub_sources` (including defensive handling of pre-existing optional columns such as `manga_sync.private` from earlier upgrades).
- No destructive fallback migrations are allowed on user data tables.
- Only the data module depends on Room entities and DAOs; callers consume repository interfaces returning domain models and `Flow`s.
