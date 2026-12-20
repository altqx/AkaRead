# Metro compile-time dependency injection

The legacy `:app` codebase uses `uy.kohesive.injekt` as a global service locator (over 300 references and ~190 `injectLazy` delegates). Service locators hide dependency graphs behind implicit runtime lookups, turn missing or circular bindings into runtime crashes, weaken module interfaces, and make plain JVM unit testing require global state setup.

We are replacing `uy.kohesive.injekt` with Metro, a compile-time Kotlin compiler-plugin dependency injection framework, using explicit constructor injection across all AkaRead modules. Metro validates the dependency graph during compilation with minimal runtime overhead and no reflection or KAPT penalty. The single exception is a minimal `Application` registration kept inside `:extension-abi` solely to satisfy third-party extensions whose `ConfigurableSource` calls `Injekt.get<Application>()` at runtime (see ADR-0002).

Explicit constructor injection exposes every module's true dependencies at its interface boundary, eliminating hidden global coupling and keeping unit tests self-contained without spinning up a locator container.

## Considered Options

- **Keep `uy.kohesive.injekt`**: rejected because it prevents compile-time graph verification and obscures module dependencies across an acyclic multi-module build.
- **Hilt / Dagger**: rejected due to heavier Android-specific codegen, KSP/annotation-processing overhead across many pure-Kotlin modules, and tighter coupling to Android component lifecycles.
- **Koin**: rejected because it remains a runtime service locator and fails to catch missing bindings at compile time.

## Consequences

- All AkaRead-owned classes accept dependencies via constructors and are wired in the app graph through Metro.
- New code outside `:extension-abi` may never import `uy.kohesive.injekt`.
- `:extension-abi` initializes only the minimal `Application` binding required by legacy extension APKs during app startup, quarantined behind an explicit bootstrap adapter.
