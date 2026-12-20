# Modular architecture and `app.akaread` naming

AkaRead started as a fork of TachiyomiS97 merged with TachiyomiJ2K, keeping everything inside a single monolithic `:app` module under `eu.kanade.tachiyomi` with Conductor navigation, legacy XML views, and build constraints pinned to match J2K upstream (such as frozen `kotlinter` and git-pinned library revisions). We are retiring ongoing J2K upstream merges and restructuring AkaRead into an acyclic multi-module Gradle build under `app.akaread.*`, configured via a Gradle version catalog and convention plugins, with Jetpack Compose and Navigation 3 for the UI shell.

Moving to small, acyclic modules with narrow interfaces improves locality and leverage: core domain rules, persistence, networking, downloads, and feature screens compile independently, keep internal implementation details hidden behind module boundaries, and evolve without breaking unrelated layers. Standardizing AkaRead's own code on `app.akaread.*` and Compose + Navigation 3 removes the cognitive overhead of maintaining two UI stacks and legacy upstream naming everywhere outside the [Extension ABI boundary](0002-extension-abi-quarantine.md).

## Considered Options

- **Continue tracking J2K upstream in monolithic `:app`**: rejected because merge compatibility forces pinned formatting rules, legacy libraries, Conductor navigation, and monolithic compile times that block deeper architectural refactors.
- **Keep `eu.kanade.tachiyomi` packages across new modules**: rejected because legacy package identity obscures the seam between AkaRead's own code and the frozen external extension contract.

## Consequences

- Upstream J2K fixes are cherry-picked selectively rather than merged wholesale.
- Every Gradle module shares build defaults through convention plugins and the version catalog, eliminating duplicated build logic in module scripts.
- All AkaRead-owned source sets live under `app.akaread.*`; `eu.kanade.tachiyomi.*` is permitted only inside `:extension-abi` (see ADR-0002).
