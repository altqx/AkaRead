# Quarantine the Extension ABI and tracker OAuth URIs

Third-party Tachiyomi, Mihon, and Keiyoushi extension APKs dynamically load against fixed class names, package names, and signatures under `eu.kanade.tachiyomi.source.*` (including `Source`, `CatalogueSource`, `ConfigurableSource`, `HttpSource`, `SManga`, `SChapter`, `Page`, and `FilterList`), RxJava 1 `rx.Observable`, and `Injekt.get<Application>()` inside `ConfigurableSource`. Separately, existing tracker apps have already registered legacy OAuth redirect URIs (`tachiyomis97://myanimelist-auth`, `tachiyomij2k://anilist-auth`, `tachiyomi://shikimori-auth`, `tachiyomij2k://bangumi-auth`, `tachiyomij2k://hikka-auth`, `tachiyomij2k://mangabaka-auth`, `app.mihon://comick-auth`).

We quarantine all binary-compatible extension contracts into a dedicated `:extension-abi` module and convert at the seam via adapters into AkaRead's own coroutine-based `app.akaread.*` domain models. Zero AkaRead modules outside `:extension-abi` may depend on `eu.kanade.tachiyomi.*`, `rx.Observable`, or `uy.kohesive.injekt`. Likewise, legacy tracker OAuth redirect URIs remain isolated inside `:domain:track` (and its manifest declarations) rather than leaking into app-wide routing or core naming.

This gives maximum depth to both sides of the seam: external extensions continue to load unchanged, while 100% of AkaRead's own implementation stays free of RxJava 1, service locators, and legacy naming.

## Considered Options

- **Break extension APK compatibility and define a new `app.akaread` extension SDK**: rejected because the existing Keiyoushi/Mihon extension ecosystem is essential to users.
- **Let `eu.kanade.tachiyomi.source.*` and `rx.Observable` flow through domain and UI modules**: rejected because it permanently infects every module with unmaintained RxJava 1 types and blocks internal evolution.
- **Replace legacy tracker OAuth redirect schemes with `akaread://`**: rejected where third-party OAuth clients only whitelist the previously registered redirect URIs.

## Consequences

- `:extension-abi` is the sole module allowed to expose `eu.kanade.tachiyomi.*`, depend on RxJava 1, or keep minimal `Injekt` registration (see ADR-0004).
- An adapter layer translates Extension ABI models and `rx.Observable` calls into `suspend`/`Flow` interfaces before anything crosses into `:domain:*` or `:feature:*`.
- `:extension-abi` binary signatures must stay compatible with existing compiled extensions; internal refactors never touch them without verifying APK loading.
