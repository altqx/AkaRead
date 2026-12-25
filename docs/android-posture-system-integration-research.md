# Android 16/17 Posture & System Integration Research (Track 3 / Sec. 3.5)

**Date:** 2026-12-25  
**Codebase Baseline:** AkaRead `HEAD` (`e352d7465`, `v0.3.3`, `compileSdk = 37.2`, `targetSdk = 37`, `minSdk = 26`, Kotlin `2.5.0`, `composeBom = 2026.12.00`)  
**Scope:** Primary-source API audit, codebase seam mapping, concrete implementation designs, shared-file touchpoints, and JVM unit test plan for all seven Track 3 features:
1. Foldable `HALF_OPENED` Book & Tabletop postures in the **Reader**
2. `ListDetailPaneScaffold` / `ListDetailSceneStrategy` adaptive panes (Material 3 Adaptive + Navigation 3)
3. `SharedTransitionLayout` cover morphs & destination-peeking Predictive Back
4. Continue Reading Jetpack Glance AppWidget, Quick Settings `TileService`s & Android 16+ Live Update notification chips
5. Customizable Bluetooth page-turner `ReaderKeymap`
6. Auto-Detect Webtoon Mode
7. Shareable custom theme JSONs & Colored AMOLED mode

> **Terminology:** Follows [GLOSSARY.md](../GLOSSARY.md) (**Series**, **Chapter**, **Library**, **Category**, **Source**, **Reader**, **Viewer**, **Reader Host**, **History**, **Download Queue**, **Backup**).  
> **Primary-Source Verification Method:** Every platform and AndroidX API signature below was verified directly via `javap` against AkaRead's resolved `android-37.2/android.jar` and Gradle-cached AndroidX `.aar` `classes.jar` artifacts (`~/.gradle/caches/modules-2/files-2.1/`), cross-referenced against official Android Developers documentation and upstream GitHub commits (`null2264/yokai`, `Jays2Kings/tachiyomiJ2K`, `KRONOSERA/OrpheusReader`).

---

## 1. Primary-Source Platform & Dependency Baseline

### 1.1 Resolved Toolchain & AndroidX Inventory

| Artifact / Platform | Resolved Version | Declaration Status in AkaRead | Verified Role for Track 3 |
| --- | --- | --- | --- |
| Android SDK (`compileSdk` / `targetSdk`) | **`37.2` / `37`** (`Build.VERSION_CODES.BAKLAVA = 36`, `CINNAMON_BUN = 37`) | [gradle/libs.versions.toml](../gradle/libs.versions.toml#L13-L16) | API 36 Live Updates (`POST_PROMOTED_NOTIFICATIONS`, `Notification.ProgressStyle`), API 36 QS `TILE_CATEGORY`, API 36/37 mandatory large-screen resizability (`sw >= 600dp`) |
| `androidx.core:core-ktx` (`core`) | **`1.20.0`** | Declared (`libs.androidx.core.ktx`) | Ships `NotificationCompat.ProgressStyle`, `Builder.setRequestPromotedOngoing(Boolean)`, `Builder.setShortCriticalText(String?)`, `NotificationCompat.hasPromotableCharacteristics(Notification)`, `NotificationManagerCompat.canPostPromotedNotifications()` — **zero new deps for Live Updates** |
| `androidx.window:window` | **`1.5.1`** | Declared (`libs.androidx.window`) | `WindowInfoTracker`, `FoldingFeature` (`State.FLAT`/`HALF_OPENED`, `Orientation.VERTICAL`/`HORIZONTAL`, `OcclusionType.NONE`/`FULL`, `isSeparating`, `bounds`) |
| `androidx.compose:compose-bom` | **`2026.12.00`** (`material3:1.5.0`, `animation`) | Declared (`libs.compose.bom`) | `SharedTransitionLayout`, `SharedTransitionScope`, `sharedBounds`, `sharedElement`, `MaterialExpressiveTheme` |
| `androidx.navigation3:navigation3-runtime` & `navigation3-ui` | **`1.2.2`** | Declared in `:app` & `:core:navigation` | `NavDisplay(..., sceneStrategies, sharedTransitionScope, predictivePopTransitionSpec)`, `LocalNavAnimatedContentScope` |
| `androidx.navigationevent:navigationevent-compose` | **`1.2.0`** | Declared in `:app` & `:core:navigation` | `NavigationBackHandler`, `NavigationEventHandler`, `NavigationEventState` backing Nav3 predictive back |
| `androidx.compose.material3.adaptive:adaptive` | **`1.3.0`** | Transitive via `material3-adaptive-navigation-suite:1.5.0` | `WindowAdaptiveInfo`, `Posture` (`isTabletop`, `hingeList`), `currentWindowAdaptiveInfo()` |
| `androidx.compose.material3.adaptive:adaptive-layout` | **`1.3.0`** | **Transitive only** (via `play-services-oss-licenses:17.5.3`) | `ListDetailPaneScaffold`, `calculatePaneScaffoldDirective`, `calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth` — **MUST be explicitly declared in `libs.versions.toml` before use** |
| `androidx.compose.material3.adaptive:adaptive-navigation` | **`1.3.0`** | **Transitive only** | `rememberListDetailPaneScaffoldNavigator` (for standalone `ListDetailPaneScaffold` outside Nav3) — **declare explicitly if used** |
| `androidx.compose.material3.adaptive:adaptive-navigation3` | **`1.3.0`** | **Transitive only** | `ListDetailSceneStrategy`, `rememberListDetailSceneStrategy`, `ListDetailSceneStrategy.listPane/detailPane/extraPane` — **declare explicitly in `libs.versions.toml` & `:core:navigation`** |
| `androidx.glance:glance-appwidget` | **`1.2.0`** | Declared (`libs.androidx.glance.appwidget`) | `GlanceAppWidget`, `SizeMode.Responsive`, `PreviewSizeMode`, `providePreview`, `GlanceAppWidgetManager.setWidgetPreviews<T>()` (API 35+) |
| `androidx.palette:palette` | **`1.1.0`** | Declared (`libs.androidx.palette`) | Already used by `MangaCoverMetadata` & `MangaDetailsController` |

### 1.2 Android 16 / Android 17 Platform Constraints Relevant to Track 3

1. **Mandatory Large-Screen Adaptability (`sw >= 600dp`):** Starting in Android 16 (API 36) and removing the `PROPERTY_COMPAT_ALLOW_RESTRICTED_RESIZABILITY` opt-out in Android 17 (API 37) for apps targeting API 37 (which AkaRead already targets!), the system ignores fixed orientation locks (`screenOrientation`, `setRequestedOrientation`), `resizeableActivity="false"`, and aspect-ratio restrictions on displays with `smallestWidth >= 600dp` ([Android 16/17 Adaptive Apps](https://developer.android.com/about/versions/16/behavior-changes-16#adaptive-layouts)). Unfolded book-style foldables and tablets therefore **require** layout-level responsiveness in both `MainActivity` and `ReaderActivity`.
2. **Android 16 Live Updates Eligibility (`API 36+`):** Verified from `android-37.2/android.jar`, `core:1.20.0`, and [Android Live Updates docs](https://developer.android.com/develop/ui/views/notifications/live-update):
   - Manifest permission is **`android.permission.POST_PROMOTED_NOTIFICATIONS`** (`Manifest.permission.POST_PROMOTED_NOTIFICATIONS`, non-runtime, user-toggleable in system settings).
   - Required builder flags: `setOngoing(true)`, `setRequestPromotedOngoing(true)`, non-empty `setContentTitle(...)`, eligible style (`Standard`, `BigTextStyle`, `CallStyle`, `ProgressStyle`, or `MetricStyle`).
   - **Hard disqualifiers:** custom `RemoteViews`, `setGroupSummary(true)`, **`setColorized(true)`**, or channel importance == `NotificationManager.IMPORTANCE_MIN`. (`IMPORTANCE_LOW` *is* eligible — AkaRead's progress channels are `IMPORTANCE_LOW`.)
   - Compact status-bar chip text uses `setShortCriticalText(String?)` (keep concise, `≤ 7` chars recommended, e.g. `"12/48"` or `"64%"`).
   - Runtime checks: `NotificationManagerCompat.canPostPromotedNotifications()`, `NotificationCompat.hasPromotableCharacteristics(notification)`, and deep-link `Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)` when disabled.
3. **Quick Settings `TileService` (API 33–36):** Verified via `javap -constants android.service.quicksettings.TileService`:
   - `startActivityAndCollapse(Intent)` is deprecated and throws on API 34+; must use `startActivityAndCollapse(PendingIntent)` with `FLAG_IMMUTABLE`.
   - `StatusBarManager.requestAddTileService(ComponentName, CharSequence, Icon, Executor, Consumer<Integer>)` (API 33+) enables in-app one-tap tile pinning.
   - `META_DATA_TOGGLEABLE_TILE = "android.service.quicksettings.TOGGLEABLE_TILE"` marks two-state switches for TalkBack/accessibility.
   - `META_DATA_ACTIVE_TILE = "android.service.quicksettings.ACTIVE_TILE"` avoids continuous binding when state only changes via app actions (`TileService.requestListeningState(context, component)` pushes updates).
   - Android 16 introduces `META_DATA_TILE_CATEGORY = "android.service.quicksettings.TILE_CATEGORY"` with verified constants `CATEGORY_PRIVACY`, `CATEGORY_UTILITIES`, `CATEGORY_CONNECTIVITY`, `CATEGORY_DISPLAY`, and `CATEGORY_ACCESSIBILITY`.

---

## 2. Feature-by-Feature Codebase Baseline & Implementation Design

---

### Feature 1: Foldable `HALF_OPENED` Book & Tabletop Postures in the Reader

#### 2.1.1 Current AkaRead Baseline & Seams

- **[ReaderActivity.kt](../app/src/main/java/app/akaread/ui/reader/ReaderActivity.kt#L593-L621):** Collects `WindowInfoTracker.getOrCreate(this).windowLayoutInfo(this)` inside `repeatOnLifecycle(STARTED)`, but **only** matches:
  ```kotlin
  displayFeature is FoldingFeature &&
      displayFeature.occlusionType == FoldingFeature.OcclusionType.FULL &&
      displayFeature.isSeparating &&
      displayFeature.orientation == FoldingFeature.Orientation.VERTICAL
  ```
  **Three defects in the current code:**
  1. Modern continuous-OLED foldables (Samsung Galaxy Z Fold/Flip, Pixel Fold / 9 Pro Fold, OnePlus Open) report `OcclusionType.NONE`, **never** `OcclusionType.FULL` (which was Surface Duo's physical dual-screen bezel). Both Book and Tabletop postures are completely ignored on every current single-screen foldable.
  2. `FoldingFeature.State.HALF_OPENED` and `FoldingFeature.Orientation.HORIZONTAL` are never inspected.
  3. When `hingeGapSize` transitions back to `0` (device folded or rotated), `binding.chaptersSheet.root` width/gravity and `binding.pleaseWait` `marginStart` are **never reset** back to `MATCH_PARENT` / `0`.
- **View Hierarchy & Chrome Seams:**
  - [reader_activity.xml](../app/src/main/res/layout/reader_activity.xml#L1-L108): `CoordinatorLayout` (`reader_layout`) contains `viewer_container` (`FrameLayout`, `match_parent`), `please_wait`, `page_number`, `color_overlay`, `magnifying_loupe_overlay`, `navigation_overlay`, legacy `chapters_sheet`, and dynamically attached `composeChromeView` hosting [ReaderComposeChromeRoot](../app/src/main/java/app/akaread/ui/reader/compose/ReaderComposeChrome.kt#L316-L450).
  - Both `PagerViewer` ([PagerConfig.kt](../app/src/main/java/app/akaread/ui/reader/viewer/pager/PagerConfig.kt#L85)) and `WebGpuViewer` ([WebGpuViewer.kt](../app/src/main/java/app/akaread/ui/reader/viewer/webgpu/WebGpuViewer.kt#L124)) already support `hingeGapSize: Int` and combine it with `BookFoldShadowOverlay` ([BookFoldShadowOverlay.kt](../app/src/main/java/app/akaread/ui/reader/viewer/BookFoldShadowOverlay.kt#L281-L283)).
  - [MainActivity.kt](../app/src/main/java/app/akaread/ui/main/MainActivity.kt#L1021-L1039) has the identical `OcclusionType.FULL`-only check for `HingeSupportedController` (`MangaDetailsController.kt:559`).

#### 2.1.2 Concrete Implementation Design

1. **Pure Posture Model & Classifier (`app.akaread.ui.reader.posture.ReaderPosture`):**
   ```kotlin
   sealed interface ReaderPosture {
       data object Flat : ReaderPosture

       /** Vertical hinge (HALF_OPENED on continuous OLED or FULL occlusion dual-screen). */
       data class Book(
           val hingeLeftPx: Int,
           val hingeRightPx: Int,
           val isHalfOpened: Boolean,
           val isOccluding: Boolean,
       ) : ReaderPosture {
           val hingeWidthPx: Int get() = (hingeRightPx - hingeLeftPx).coerceAtLeast(0)
       }

       /** Horizontal hinge in HALF_OPENED state (device bent like a laptop/stand). */
       data class Tabletop(
           val hingeTopPx: Int,
           val hingeBottomPx: Int,
       ) : ReaderPosture {
           val hingeHeightPx: Int get() = (hingeBottomPx - hingeTopPx).coerceAtLeast(0)
       }
   }
   ```
   - `ReaderPostureClassifier.classify(features: List<FoldingFeatureSnapshot>, windowWidthPx: Int, windowHeightPx: Int): ReaderPosture`:
     - Prefer `FoldingFeature.State.HALF_OPENED` (or `isSeparating == true` when `occlusionType == FULL`).
     - `HORIZONTAL` + `HALF_OPENED` → `Tabletop(bounds.top, bounds.bottom)` only if top viewport height `>= 200dp` (or `>= 30%` of window height) so tiny cover-screen edge cases don't crush the page.
     - `VERTICAL` + (`HALF_OPENED` or `isSeparating`) → `Book(bounds.left, bounds.right, isHalfOpened, isOccluding)`.
     - Otherwise → `Flat`.
2. **Book Posture Behavior (Vertical Hinge, `HALF_OPENED` or Separating):**
   - **Auto Dual-Page Spread:** When `preferences.readerFoldablePostureMode()` is enabled and the active **Viewer** supports double pages (`PagerViewer`, `WebGpuViewer` paged) and the user hasn't forced single-page for this **Series**, temporarily activate double-page spread (`PageLayout.DOUBLE_PAGES`) with `hingeGapSize = maxOf(book.hingeWidthPx, creasePaddingPx)` (e.g., `8.dp` visual gutter when `hingeWidthPx == 0` on crease-only OLEDs so panels don't distort across the physical fold).
   - **Book Fold Spine Shadow:** Auto-align `BookFoldShadowOverlay` centerline to `(book.hingeLeftPx + book.hingeRightPx) / 2` instead of assuming `width / 2` (handles asymmetric foldable frames/system-bar insets).
   - **Chrome & Sheets Placement:** Anchor `chaptersSheet` and `ReaderSettingsSheet` to the right pane (`start = book.hingeRightPx`, width = `windowWidth - book.hingeRightPx`), and center `pleaseWait` in the right pane (`marginStart = book.hingeRightPx + rightPaneWidth / 2`).
3. **Tabletop Posture Behavior (Horizontal Hinge, `HALF_OPENED`):**
   - **Top Half (`0 .. tabletop.hingeTopPx`):** Constrain `binding.viewerContainer`, `color_overlay`, `magnifying_loupe_overlay`, and `navigation_overlay` via bottom margin `windowHeight - tabletop.hingeTopPx` so the active page renders cleanly on the angled upper display with zero content straddling the crease.
   - **Bottom Half (`tabletop.hingeBottomPx .. windowHeight`):** Render a dedicated `ReaderTabletopControlDeck` inside `ReaderComposeChromeRoot` (visible automatically in `Tabletop` even when `topBarVisible == false`, with a compact dim/collapse toggle to prevent OLED burn-in) containing:
     - Large Previous / Next page tap pads (respecting RTL/LTR),
     - Interactive `ReaderSeekBar` with page counter + chapter prev/next buttons,
     - Quick action pills: Auto-Scroll play/pause + speed, Bookmark page, Toggle Menu/Settings, Chapters sheet (which expands inside the bottom pane!).
   - **Webtoon in Tabletop:** Keep continuous scrolling in the top pane and replace the bottom page-turn pads with smooth scroll-up / scroll-down + Auto-Scroll speed scrubber.
4. **Reset Guarantee on `Flat` Transition:** Explicitly restore `viewer_container` bottom margin to `0`, `chaptersSheet.root` width to `MATCH_PARENT` / gravity `BOTTOM`, `pleaseWait` `marginStart` to `0`, and revert transient Book dual-page override back to the user's configured `pageLayout` preference.
5. **Preferences & Edge Cases:**
   - Add `PreferenceKeys.readerFoldablePostures` (`Boolean`, default `true`) in Reader Settings (device-only in `BackupConst.DEVICE_ONLY_PREFERENCE_KEYS`).
   - Do **not** override explicit `PageLayout.SINGLE_PAGE` if the user taps the page-layout toggle mid-session (keep a session-scoped `userOverrodePostureLayout` boolean that resets when posture changes back to `Flat`).

---

### Feature 2: `ListDetailPaneScaffold` Adaptive Panes (Material 3 Adaptive + Navigation 3)

#### 2.2.1 Primary-Source API Verification

Verified from `adaptive-layout:1.3.0`, `adaptive-navigation3:1.3.0`, and `navigation3-ui:1.2.2`:
- **`NavDisplay`** ([NavDisplayKt bytecode]): Accepts `sceneStrategies: List<SceneStrategy<T>>` and `sharedTransitionScope: SharedTransitionScope?`.
- **`rememberListDetailSceneStrategy<T>()`** (`androidx.compose.material3.adaptive.navigation3`, still `@ExperimentalMaterial3AdaptiveApi`):
  - Parameters: `backNavigationBehavior`, `directive: PaneScaffoldDirective = calculatePaneScaffoldDirective(currentWindowAdaptiveInfo())`, `adaptStrategies`, `paneExpansionDragHandle`, `paneExpansionState`.
  - Metadata builders on `ListDetailSceneStrategy.Companion`:
    - `listPane(sceneKey = Unit, detailPlaceholder = { ... })`
    - `detailPane(sceneKey = Unit)`
    - `extraPane(sceneKey = Unit)`
    - `preferredPaneSize(width, height)` & `paneAnimation(enter, exit, boundsTransform)`
- **`calculatePaneScaffoldDirective` vs `calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth`** (`adaptive-layout:1.3.0`):
  - Standard `calculatePaneScaffoldDirective` enables 2 panes at `EXPANDED` (`>= 840dp`) OR whenever a vertical separating hinge is present.
  - `calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth` enables 2 panes starting at `MEDIUM` (`>= 600dp`, matching AkaRead's existing `SettingsLayoutPolicy.TWO_PANE_MIN_WIDTH_DP = 600`!).
- **Dependency Blocker Verified:** `adaptive-layout:1.3.0`, `adaptive-navigation:1.3.0`, and `adaptive-navigation3:1.3.0` are currently **only** present transitively via `play-services-oss-licenses:17.5.3`. They **must** be explicitly added to `gradle/libs.versions.toml` and `core/navigation/build.gradle.kts` / `app/build.gradle.kts` (plus opt-in `-opt-in=androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi`).

#### 2.2.2 Current AkaRead Baseline & Architectural Reality

- **[AkaNavDisplay.kt](../core/navigation/src/main/java/app/akaread/ui/navigation/AkaNavDisplay.kt#L15-L66):** `NavDisplay` is currently a **shadow state tracker** — `entryContent` in [MainShellHost.kt](../app/src/main/java/app/akaread/ui/main/compose/MainShellHost.kt#L290-L300) only runs `SideEffect { state.currentNavKey = key }`, while actual UI screens are still rendered inside `AndroidView(factory = { containerHost })` by the Conductor `Router` ([MainActivity.kt](../app/src/main/java/app/akaread/ui/main/MainActivity.kt#L738)).
- **[SettingsMainController.kt](../app/src/main/java/app/akaread/ui/setting/SettingsMainController.kt#L148-L255):** Already implements a bespoke two-pane layout using [SettingsLayoutPolicy.kt](../app/src/main/java/app/akaread/ui/setting/SettingsLayoutPolicy.kt#L3-L15) (`screenWidthDp >= 600`) and a child Conductor router (`settings_detail_container`). It does **not** account for folding hinges or resizable drag handles.
- **Screen-by-Screen Composition Status:** `LibraryScreen`, `RecentsScreen`, `SourceListScreen`, `GlobalSearchScreen`, `MangaDetailsScreen`, and all `Settings*Screen` composables are **already written in Jetpack Compose**, hosted inside thin Conductor shim controllers (`LibraryController`, `RecentsController`, `MangaDetailsController`, `ComposeSettingsController`).

#### 2.2.3 Screen Suitability Matrix & Two-Phase Adoption Plan

| Screen Pair | Adaptive Benefit | Recommended Layout | Notes / Pitfalls |
| --- | --- | --- | --- |
| **Settings Hub ↔ Settings Sub-screen** (`SettingsMain` → `Settings*` / `About`) | **Highest** (replaces hand-rolled `SettingsLayoutPolicy`) | `ListDetailPaneScaffold` / `ListDetailSceneStrategy` (`>= 600dp`, `WithTwoPanesOnMediumWidth`) | Preserves Settings Search scroll-to-key (`openFromSearch`); adds hinge avoidance and optional pane resize handle. |
| **Library ↔ Series Details** (`Library` / `FilteredLibrary` → `MangaDetails`) | **High** (tablets, unfolded foldables, DeX) | `ListDetailPaneScaffold` (`>= 840dp` Expanded or vertical hinge) | Keep `Library` grid responsive to the narrower list pane width (`LibraryGridColumns` must read pane width via `BoxWithConstraints`, not full window width!). Keep single-pane on `600–839dp` portrait tablets so covers aren't cramped. |
| **Recents / Updates ↔ Series Details** (`Recents` → `MangaDetails`) | **High** (triage new chapters without losing scroll position) | `ListDetailPaneScaffold` (`>= 840dp` Expanded or vertical hinge) | Detail placeholder shows a calm M3 empty prompt ("Select a series to view chapters"). |
| **Browse / Source Browse / Global Search ↔ Series Details** (`Browse` / `SourceBrowse` / `GlobalSearch` → `MangaDetails`) | **High** (rapidly previewing search results) | `ListDetailPaneScaffold` (`>= 840dp` Expanded or vertical hinge) | Keep `SourceBrowse` filter sheet anchored to the list pane; `ExtensionDetails` can open in `detailPane` from `Browse`. |
| **Stats ↔ Stats Details** | **Medium** | Optional `ListDetailSceneStrategy` (`>= 840dp`) | Low effort once on Nav3. |
| **Onboarding, MigrationList, ClearDatabase, ReaderActivity** | **None / Harmful** | Stay **Single-Pane** (omit `ListDetailSceneStrategy` metadata) | Full-focus workflows; `ReaderActivity` uses Posture Book/Tabletop instead. |

**Phased Delivery Strategy:**
- **Phase A (Immediate, works while Conductor still owns `MainActivity`):**
  1. Replace the hand-rolled `Row` in `SettingsMainScreen` / `SettingsMainController` with `ListDetailPaneScaffold` (`adaptive-layout:1.3.0`) + `calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth(currentWindowAdaptiveInfo())` + `rememberPaneExpansionState()`.
  2. For `Library` / `Recents` / `Browse` → `MangaDetails`, expose a reusable `AdaptiveDetailPaneHost` inside `MainShellHost` (or complete migrating those 5 Compose screens out of Conductor directly into `AkaNavDisplay` — see Feature 3 below, which shares the exact same prerequisite!).
- **Phase B (Full Navigation 3 Ownership — recommended unification with Feature 3):**
  1. Move `Library`, `Recents`, `Browse`, `SourceBrowse`, `GlobalSearch`, `MangaDetails`, and `Settings*` rendering into `AkaNavDisplay`'s `entryProvider`.
  2. Wire `val listDetailStrategy = rememberListDetailSceneStrategy<AkaNavKey>(directive = directive)` into `NavDisplay(sceneStrategies = listOf(listDetailStrategy))`.
  3. Annotate `entry<AkaNavKey.Library>(metadata = ListDetailSceneStrategy.listPane(sceneKey = "series", detailPlaceholder = { SeriesDetailPlaceholder() }))` and `entry<AkaNavKey.MangaDetails>(metadata = ListDetailSceneStrategy.detailPane(sceneKey = "series"))` (using distinct `sceneKey = "settings"` for Settings entries so Settings and Library panes never cross-match).
  4. **Chrome coordination:** When a `ListDetailScene` is displaying two panes simultaneously, suppress `MainShellHost`'s full-screen back arrow/title overwrite for the detail pane and let `MangaDetailsHeader` / `SettingsDetail` own its pane-local top bar (using `ScreenChromeState` in `:core:navigation`).

---

### Feature 3: `SharedTransitionLayout` Cover Morphs & Destination-Peeking Predictive Back

#### 2.3.1 Primary-Source API Verification

Verified from `compose.animation`, `navigation3-ui:1.2.2`, and `navigationevent-compose:1.2.0`:
- **`SharedTransitionLayout`** wraps `NavDisplay` and passes `this@SharedTransitionLayout` into `NavDisplay(..., sharedTransitionScope = this)` AND into a `CompositionLocal` (`LocalSharedTransitionScope`).
- **`LocalNavAnimatedContentScope.current`** (`androidx.navigation3.ui.LocalNavAnimatedContentScopeKt`) supplies the `AnimatedContentScope` managed by `NavDisplay` to every destination composable, enabling `Modifier.sharedBounds(sharedContentState = rememberSharedContentState(key), animatedVisibilityScope = animatedScope, ...)` and `Modifier.sharedElement(...)`.
- **`NavDisplay.predictivePopTransitionSpec`**: Verified signature `Function2<AnimatedContentTransitionScope<Scene<T>>, Int /* swipeEdge */, ContentTransform>` — driven by `NavigationEventHandler` (`navigationevent-compose:1.2.0`), it **natively renders both the outgoing and underlying previous `Scene` simultaneously** during the swipe gesture, giving true destination-peeking Predictive Back out of the box.

#### 2.3.2 Current AkaRead Baseline & The Structural Blocker

- **Manifest:** `android:enableOnBackInvokedCallback="true"` is **already enabled** in [AndroidManifest.xml](../app/src/main/AndroidManifest.xml#L42).
- **Predictive Back Today:** [MainActivity.kt](../app/src/main/java/app/akaread/ui/main/MainActivity.kt#L438-L544) wires `OnBackPressedCallback` (`handleOnBackStarted`/`Progressed`/`Cancelled`) into `shellState.predictiveBackProgress/Edge/TouchY`. [MainShellHost.kt](../app/src/main/java/app/akaread/ui/main/compose/MainShellHost.kt#L264-L289) applies `scaleX/Y`, `translationX/Y`, `RoundedCornerShape(28.dp * eased)`, and `alpha` to the **single** `mainContentPane`. Because Conductor's `FadeChangeHandler` detaches the previous controller's view from `containerHost`, **the user sees blank background color behind the shrinking card instead of the previous destination**.
- **NavDisplay Today:** [AkaNavDisplay.kt](../core/navigation/src/main/java/app/akaread/ui/navigation/AkaNavDisplay.kt#L62-L64) explicitly passes `EnterTransition.None togetherWith ExitTransition.None` for `transitionSpec`, `popTransitionSpec`, and `predictivePopTransitionSpec`, and renders no UI.
- **Cover Composables:** Library ([LibraryScreen.kt](../app/src/main/java/app/akaread/presentation/library/LibraryScreen.kt)), Recents ([RecentsScreen.kt](../app/src/main/java/app/akaread/presentation/recents/RecentsScreen.kt)), Browse ([SourceListScreen.kt](../app/src/main/java/app/akaread/presentation/browse/SourceListScreen.kt) / `GlobalSearchScreen.kt`), and Series Details ([MangaDetailsHeader.kt](../app/src/main/java/app/akaread/presentation/manga/MangaDetailsHeader.kt#L87)) all use [MangaCover](../app/src/main/java/app/akaread/presentation/core/components/MangaCover.kt#L17-L32).
- **CRITICAL ARCHITECTURAL BLOCKER:** Compose `SharedTransitionLayout` **cannot** morph elements across two separate `ComposeView` islands owned by separate Conductor `Controller`s (`LibraryController` vs `MangaDetailsController`). Any attempt to fake it while Conductor owns those screens requires duplicating an imperative View-based `MaterialContainerTransform` or a root overlay hack — throwaway work that Phase 6 Conductor retirement will immediately delete.

#### 2.3.3 Concrete Implementation Design

1. **Recommended Path (Unified Nav3 Cutover for Core Screens):**
   - Graduate `Library`, `Recents`, `Browse`, `SourceBrowse`, `GlobalSearch`, and `MangaDetails` from Conductor `ComposeView` wrappers into `AkaNavDisplay` entries (keeping Conductor `AndroidView` fallback only for unmigrated screens until Phase 6 completes).
   - Wrap `AkaNavDisplay` in `SharedTransitionLayout` inside `MainShellHost` and provide `LocalSharedTransitionScope` (nullable `staticCompositionLocalOf<SharedTransitionScope?> { null }` so previews, tests, and dialogs work without boilerplate).
2. **Deterministic Shared Cover Keys & `MangaCover` Wiring:**
   ```kotlin
   enum class CoverTransitionOrigin { Library, Recents, Browse, GlobalSearch, Related }

   data class SeriesCoverSharedKey(
       val seriesId: Long,
       val origin: CoverTransitionOrigin,
   )
   ```
   - Pass `coverOrigin: CoverTransitionOrigin` inside `AkaNavKey.MangaDetails(val mangaId: Long, val fromCatalogue: Boolean = false, val coverOrigin: String? = null)` so the same **Series** appearing simultaneously in an Up Next carousel and a History row never causes duplicate shared-element key collisions!
   - On [MangaCover.kt](../app/src/main/java/app/akaread/presentation/core/components/MangaCover.kt), add an optional `sharedElementKey: Any? = null` + `clipShape: Shape` parameter:
     - Use `Modifier.sharedBounds(...)` with `clipInOverlayDuringTransition = OverlayClip(clipShape)` and `boundsTransform = { _, _ -> MaterialTheme.motionScheme.defaultSpatialSpec() }`.
     - **Coil 3 flash prevention:** Set `placeholderMemoryCacheKey(imageCacheKey)` on the `MangaDetailsHeader` `ImageRequest` so the hero cover renders the exact cached bitmap on frame 0 of the morph instead of flashing a blank placeholder.
     - **E-Ink & Reduced Motion guard:** Disable `sharedBounds` (return `Modifier`) whenever `LocalTrueEinkUiPolicy.current.enabled` is true or `Settings.Global.ANIMATOR_DURATION_SCALE == 0f`.
     - **Two-Pane guard:** Disable `sharedBounds` when `ListDetailScene` shows both list and detail panes simultaneously (a cover shouldn't fly off the list grid while the list remains visible!).
3. **Destination-Peeking Predictive Back:**
   - **In `AkaNavDisplay` (Nav3 screens):** Replace `EnterTransition.None togetherWith ExitTransition.None` with M3 predictive-back transitions in `predictivePopTransitionSpec`:
     - Outgoing (top) screen: scales `1.0f → 0.90f`, translates toward swipe edge (`±8%` width based on `swipeEdge`), clips to `RoundedCornerShape(28.dp)`, fades subtly (`1.0f → 0.88f`).
     - Incoming (underneath) screen: scales `0.96f → 1.0f`, parallax translates `∓4% → 0%`, fades from dim scrim (`alpha 0.72f → 1.0f`) — revealing the real live destination underneath!
   - **Interim Conductor Bridge (for any screens remaining on Conductor):** In `MainActivity.handleOnBackStarted`, if `router.backstackSize > 1`, temporarily ensure `router.backstack[lastIndex - 1].controller.view` is attached (or capture a lightweight snapshot bitmap of the previous view before detachment on push) and draw it behind `mainContentPane` inside `MainShellHost` with matching parallax + scrim until Phase 6 completes.
   - **Eliminate double-handling:** Once Nav3 owns a destination, let `NavDisplay`'s internal `NavigationBackHandler` consume predictive back directly (disable `MainActivity`'s `shellState.predictiveBackProgress` scaling on Nav3-owned keys so the pane isn't scaled twice!).

---

### Feature 4: Continue Reading Glance Widget, Quick Settings `TileService`s & Android 16+ Live Updates

#### 2.4.1 Continue Reading Jetpack Glance AppWidget

**Codebase Baseline:**
- AkaRead already ships `UpdatesGridGlanceWidget` & `UpdatesGridCoverScreenGlanceWidget` on `androidx.glance:glance-appwidget:1.2.0` ([UpdatesGridGlanceWidget.kt](../app/src/main/java/app/akaread/appwidget/UpdatesGridGlanceWidget.kt), [AkaReadWidgetManager.kt](../app/src/main/java/app/akaread/appwidget/AkaReadWidgetManager.kt), [UpdatesGridWidgetWorker.kt](../app/src/main/java/app/akaread/appwidget/UpdatesGridWidgetWorker.kt)).
- [UpNextQueueBuilder.kt](../app/src/main/java/app/akaread/ui/recents/UpNextQueueBuilder.kt#L50-L157) **already implements** the exact Continue Reading ranking (`MID_CHAPTER_RESUME` → `FRESH_DROP` → `ACTIVE_BINGE` → `HIATUS_RETURN`) and **strictly excludes hidden/biometric-locked categories** via `CategoryPrivacyFlags.excludedCategoryIds(categories)`!

**Concrete Design:**
1. **New Components:**
   - `app.akaread.appwidget.ContinueReadingGlanceWidget : GlanceAppWidget()`
   - `app.akaread.appwidget.ContinueReadingGlanceReceiver : GlanceAppWidgetReceiver()`
   - `app/src/main/res/xml/continue_reading_glance_widget_info.xml`: `minWidth="180dp"`, `minHeight="110dp"`, `targetCellWidth="4"`, `targetCellHeight="2"`, `resizeMode="horizontal|vertical"`, `widgetCategory="home_screen"`.
2. **Responsive Breakpoints (`SizeMode.Responsive`):**
   - `COMPACT_SQUARE` (`DpSize(180.dp, 110.dp)` — `2×2`): Single hero card (cover thumbnail, Series title, Chapter name, page progress bar `lastPageRead / totalPages`, full-card tap resumes **Reader**).
   - `WIDE_STRIP` (`DpSize(280.dp, 110.dp)` — `4×1`/`4×2`): Hero card with cover + title + chapter + progress bar + explicit **"Resume"** pill (`ReaderActivity`) and **"Series"** icon (`MangaDetails`).
   - `EXPANDED_LIST` (`DpSize(280.dp, 200.dp)` — `4×3+`): Hero card on top + 2–3 compact "Up Next" rows below.
3. **Privacy, Memory Budget & PendingIntent Safety:**
   - If `preferences.useBiometrics().get()` is `true`, render existing [LockedWidget()](../app/src/main/java/app/akaread/appwidget/components/LockedWidget.kt) (never leak covers/titles).
   - Reuse `UpNextQueueBuilder.loadFromDatabase(db, maxItems = 4)` so hidden/locked categories are automatically excluded.
   - Persist serialized lightweight JSON (`ContinueReadingWidgetSnapshot`: `seriesId`, `chapterId`, `seriesTitle`, `chapterLabel`, `progressFraction`, `thumbnailUrl`, `sourceId`, `favorite`, `reason`) into Glance `Preferences` state via `updateAppWidgetState`, enforcing the same `≤ 4 MiB` decoded cover bitmap cap as `UpdatesGridGlanceWidget`.
   - Tap intent: `ReaderActivity.newIntent(context, seriesId, chapterId)` with `.addCategory("continue_${seriesId}_${chapterId}")` to guarantee unique `PendingIntent` filtering ([b/238793260](https://issuetracker.google.com/issues/238793260)).
   - Implement `providePreview(context, widgetCategory)` + register `manager.setWidgetPreviews<ContinueReadingGlanceReceiver>()` on API 35+ inside [AkaReadWidgetManager.kt](../app/src/main/java/app/akaread/appwidget/AkaReadWidgetManager.kt#L24-L33).
   - **Refresh triggers:** Enqueue `UpdatesGridWidgetWorker` (renamed or broadened to `AkaReadWidgetRefreshWorker`) on `ReaderActivity` exit / progress flush, `LibraryUpdateJob` completion, and `AkaReadWidgetManager.init()`.

#### 2.4.2 Quick Settings `TileService`s

**Codebase Baseline & Gap:**
- **Incognito Mode:** `preferences.incognitoMode()` exists ([PreferencesHelper.kt](../app/src/main/java/app/akaread/data/preference/PreferencesHelper.kt#L870)); [App.kt](../app/src/main/java/app/akaread/App.kt#L167-L196) observes it reactively to post/cancel `ID_INCOGNITO_MODE`.
- **Update Library:** `LibraryUpdateJob.startNow(context)` / `LibraryUpdateJob.stop(context)` exist.
- **Offline Mode (GAP DISCOVERED):** AkaRead currently has **no global `offlineMode` / `downloadedOnly` boolean preference** — only `preferences.filterDownloaded()` (`PreferenceKeys.filterDownloaded`, tri-state `0/1/2` in [LibraryPresenter.kt](../app/src/main/java/app/akaread/ui/library/LibraryPresenter.kt#L578-L585)).

**Concrete Design (3 Tiles under `app.akaread.data.qs`):**

| Tile Service | Manifest Metadata (API 36+) | Tap Behavior | Lockscreen / Biometric Guard |
| --- | --- | --- | --- |
| `IncognitoTileService` | `TOGGLEABLE_TILE=true`, `ACTIVE_TILE=true`, `TILE_CATEGORY=CATEGORY_PRIVACY` | Toggles `preferences.incognitoMode()`. State `ACTIVE`/`INACTIVE`; subtitle `"On"`/`"Off"`. | If `isLocked && preferences.useBiometrics().get()`, wrap toggle in `unlockAndRun { ... }`. |
| `LibraryUpdateTileService` | `ACTIVE_TILE=true`, `TILE_CATEGORY=CATEGORY_UTILITIES` | If `LibraryUpdateJob` is running, calls `LibraryUpdateJob.stop(this)` (cancels); otherwise calls `LibraryUpdateJob.startNow(this)`. State `ACTIVE` while running (subtitle `"Updating..."`), `INACTIVE` when idle. | Safe without unlock (or optional `unlockAndRun` when biometric lock enabled). |
| `OfflineModeTileService` | `TOGGLEABLE_TILE=true`, `ACTIVE_TILE=true`, `TILE_CATEGORY=CATEGORY_CONNECTIVITY` | Toggles new `preferences.offlineMode()` boolean (default `false`). When enabled: Library shows only **Series** with downloaded **Chapters** (or **Local Source**), scheduled/manual library updates & downloads short-circuit with an Offline notice, and `MainShellHost` displays a compact Offline chip. | No sensitive data exposed; allow toggle directly. |

- **Design Tradeoff on Offline Mode:** Introducing a dedicated `PreferenceKeys.offlineMode` boolean (rather than mutating `filterDownloaded`) preserves the user's Library filter choices when toggling Offline Mode off and enables true app-wide offline behavior (blocking accidental network calls in Library Update / Downloader / Browse) matching Mihon's "Downloaded only" mode.
- **State Sync:** Call `TileService.requestListeningState(app, ComponentName(app, ...))` whenever `incognitoMode()`, `offlineMode()`, or `LibraryUpdateJob` running state changes (because `ACTIVE_TILE=true` tiles only call `onStartListening()` when explicitly poked).
- **In-App Discovery:** Add a "Quick Settings tiles" section in Settings → General / Advanced that invokes `StatusBarManager.requestAddTileService(...)` on API 33+ (with a clean fallback hint on API 26–32).

#### 2.4.3 Android 16+ Live Update Notification Chip

**Primary-Source Verification (`null2264/yokai` `v1.10.1` + Android 37.2 SDK):**
- Verified Yokai commits [`a8be1d6872`](https://github.com/null2264/yokai/commit/a8be1d6872), [`e78c4a7785`](https://github.com/null2264/yokai/commit/e78c4a7785), and [`480ed2ee31`](https://github.com/null2264/yokai/commit/480ed2ee31):
  1. Added `<uses-permission android:name="android.permission.POST_PROMOTED_NOTIFICATIONS" />` to `AndroidManifest.xml`.
  2. Added `.setRequestPromotedOngoing(true)` on `LibraryUpdateNotifier`'s `progressNotificationBuilder`.
  3. Added `.setShortCriticalText("${current + 1}/$total")` on each progress update.
- **How AkaRead can improve on Yokai's baseline:** Yokai only wired `LibraryUpdateNotifier` using legacy `setProgress(total, current, false)` without `NotificationCompat.ProgressStyle` or `DownloadNotifier` / `BackupNotifier` support, and without checking `canPostPromotedNotifications()` or offering a user toggle.

**Concrete Design:**
1. **Manifest:** Add `<uses-permission android:name="android.permission.POST_PROMOTED_NOTIFICATIONS" />` to [AndroidManifest.xml](../app/src/main/AndroidManifest.xml).
2. **Helper (`app.akaread.data.notification.LiveUpdateNotificationHelper`):**
   - Pure formatter `formatShortCriticalText(current: Int, total: Int, indeterminate: Boolean): String?`:
     - Determinate & `total > 0`: if `"${current.coerceIn(0, total)}/$total".length <= 7`, emit `"$clamped/$total"`; otherwise emit `"${percent}%"` (guarantees compact chip never truncates on large 1,000+ series libraries!).
     - Indeterminate: emit `null` (omit chip text until total is known, or short `"..."` — `null` lets the system show icon-only chip cleanly).
   - `NotificationCompat.Builder.applyLiveUpdateProgress(enabled: Boolean, current: Int, total: Int, indeterminate: Boolean, accentColor: Int)`:
     - Only applies on `Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA` (API 36+) when `enabled` is true.
     - Calls `setOngoing(true)`, `setRequestPromotedOngoing(true)`, and `setShortCriticalText(...)`.
     - Ensures `setColorized(false)` (never violate the Android 16 promotion disqualifier!).
     - Sets `NotificationCompat.ProgressStyle()`:
       - Determinate (`total > 0`): `.setProgress(current.coerceIn(0, total)).addProgressSegment(NotificationCompat.ProgressStyle.Segment(total).setColor(accentColor)).setStyledByProgress(true)`.
       - Indeterminate: `.setProgressIndeterminate(true)`.
     - On API < 36 or when disabled: falls back seamlessly to existing `setProgress(total, current, indeterminate)`.
3. **Rollout Across Notifiers:**
   - [LibraryUpdateNotifier.kt](../app/src/main/java/app/akaread/data/library/LibraryUpdateNotifier.kt#L63-L135): `CHANNEL_LIBRARY_PROGRESS` (`IMPORTANCE_LOW` — eligible). Chip shows `"14/80"` or `"18%"`.
   - [DownloadNotifier.kt](../app/src/main/java/app/akaread/data/download/DownloadNotifier.kt#L75-L160): `CHANNEL_DOWNLOADER` (`IMPORTANCE_LOW` — eligible). Chip shows page/chapter progress (`"12/24"` or `"50%"`).
   - [BackupNotifier.kt](../app/src/main/java/app/akaread/data/backup/BackupNotifier.kt#L23-L120): `CHANNEL_BACKUP_RESTORE_PROGRESS` (`IMPORTANCE_LOW` — eligible). Chip shows restore progress (`"42%"`).
4. **User Preference & System Settings Link:**
   - `PreferenceKeys.liveUpdateNotifications` (`Boolean`, default `true`) in Settings → General / Notifications.
   - When `Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA` and `!NotificationManagerCompat.from(context).canPostPromotedNotifications()`, show an inline banner/button opening `Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)`.

---

### Feature 5: Custom Bluetooth Page-Turner `ReaderKeymap`

#### 2.5.1 Current AkaRead Baseline & Fragmentation Audit

Hardware key handling is currently split across **four files** with subtle behavioral drift:
1. [ReaderActivity.kt](../app/src/main/java/app/akaread/ui/reader/ReaderActivity.kt#L987-L1089):
   - `dispatchKeyEvent` swallows confirm keys when `!menuVisible`, delegates to `viewer?.handleKeyEvent(event)`, then falls through to `onKeyDown` which hardcodes `N`/`P`/`L`/`R` (chapters), `E`/`Q` (pages — also bound by Samsung S-Pen in [s_pen_actions.xml](../app/src/main/res/xml/s_pen_actions.xml)), `BUTTON_START`/`MENU` (toggle menu), `BUTTON_SELECT`/`C`/`SLASH` (chapter list), `ESCAPE`, `BUTTON_B`.
2. [PagerViewer.kt](../app/src/main/java/app/akaread/ui/reader/viewer/pager/PagerViewer.kt#L666-L775), [WebtoonViewer.kt](../app/src/main/java/app/akaread/ui/reader/viewer/webtoon/WebtoonViewer.kt#L661-L731), and [WebGpuViewer.kt](../app/src/main/java/app/akaread/ui/reader/viewer/webgpu/WebGpuViewer.kt#L1980-L2049):
   - Each independently hardcodes `VOLUME_UP/DOWN`, `DPAD_*`, `PAGE_UP/DOWN`, `SPACE`, `BUTTON_L1/R1`, `BUTTON_X/Y`.
   - **Verified inconsistency:** `WebGpuViewer.kt:1988-1997` triggers `moveToNext()`/`moveToPrevious()` on every repeated `ACTION_DOWN` for volume keys and intercepts `KEYCODE_MENU`, whereas `PagerViewer` & `WebtoonViewer` guard `isInitialDown` (`repeatCount == 0`) and leave `KEYCODE_MENU` to `ReaderActivity`.
   - Common Bluetooth page-turner rings/clickers (HID consumer/keyboard devices sending `KEYCODE_MEDIA_NEXT`, `KEYCODE_MEDIA_PREVIOUS`, `KEYCODE_MEDIA_PLAY_PAUSE`, `KEYCODE_ENTER`, `KEYCODE_CAMERA`, `KEYCODE_DPAD_CENTER`, `KEYCODE_B`/`C`/`D`/`J`/`K` on 8BitDo Micro in Keyboard mode) are currently **unmapped or swallowed** (`isConfirmKeyCode` swallows `KEYCODE_ENTER` and `KEYCODE_DPAD_CENTER`!).

#### 2.5.2 Concrete Implementation Design

1. **Data Model (`app.akaread.ui.reader.input.ReaderKeymap`, Kotlinx Serialization):**
   ```kotlin
   @Serializable
   enum class ReaderKeyAction {
       NEXT_PAGE,
       PREVIOUS_PAGE,
       SCROLL_DOWN,
       SCROLL_UP,
       NEXT_CHAPTER,
       PREVIOUS_CHAPTER,
       TOGGLE_MENU,
       TOGGLE_BOOKMARK_PAGE,
       TOGGLE_BOOKMARK_CHAPTER,
       TOGGLE_AUTO_SCROLL,
       TOGGLE_CHAPTER_LIST,
       ZOOM_IN,
       ZOOM_OUT,
       NO_OP,
   }

   @Serializable
   data class ReaderKeyChord(
       val keyCode: Int,
       val shift: Boolean = false,
       val ctrl: Boolean = false,
       val alt: Boolean = false,
   )

   @Serializable
   data class ReaderKeymap(
       val version: Int = 1,
       val enabled: Boolean = false,
       val bindings: Map<ReaderKeyAction, List<ReaderKeyChord>> = emptyMap(),
   )
   ```
2. **Built-in Presets (`ReaderKeymapPresets`):**
   - **Default (Disabled / Built-in):** Preserves existing AkaRead + S-Pen + gamepad defaults 100%.
   - **Bluetooth Selfie / Ring Clicker:** Maps `VOLUME_DOWN`/`DPAD_DOWN`/`MEDIA_NEXT`/`ENTER` → `NEXT_PAGE`, `VOLUME_UP`/`DPAD_UP`/`MEDIA_PREVIOUS` → `PREVIOUS_PAGE`, `MEDIA_PLAY_PAUSE` → `TOGGLE_AUTO_SCROLL`.
   - **8BitDo Micro (Keyboard Mode):** Maps face/shoulder keys (`C`/`D`/`E`/`F`/`G`/`H`/`I`/`J`/`K`/`M`) cleanly to page turn, chapter jump, menu, bookmark, and zoom.
   - **E-Ink Hardware Keys:** Maps `PAGE_DOWN`/`VOLUME_DOWN` → `NEXT_PAGE`, `PAGE_UP`/`VOLUME_UP` → `PREVIOUS_PAGE`.
3. **Central Dispatch Order (`ReaderKeyDispatcher`):**
   - Invoked from `ReaderActivity.dispatchKeyEvent(event)` **only when `!menuVisible`** (so D-Pad/Enter still navigate buttons/dialogs when menus or sheets are open!).
   - **Step 1 (Reserved Keys Guard):** Never allow remapping `KEYCODE_HOME`, `KEYCODE_POWER`, `KEYCODE_APP_SWITCH`, `KEYCODE_NOTIFICATION`, `KEYCODE_BACK` (unless explicitly opted in; default blocked so users cannot trap themselves in the **Reader**).
   - **Step 2 (Zoomed-In Pan Precedence):** If the user is zoomed in (`viewer.isZoomedIn()`) and presses `DPAD_*` without a custom override explicitly targeting `DPAD_*`, let the **Viewer** pan first.
   - **Step 3 (Custom Keymap Lookup):** Normalize modifier mask (`META_SHIFT_ON`, `META_CTRL_ON`, `META_ALT_ON`), match `ReaderKeyChord` in `ReaderKeymap.bindings`.
     - Discrete actions (`NEXT_PAGE`, `PREVIOUS_PAGE`, `NEXT_CHAPTER`, `PREVIOUS_CHAPTER`, `TOGGLE_*`): fire **only** on `ACTION_DOWN && repeatCount == 0`, consume both `ACTION_DOWN` and `ACTION_UP` so Bluetooth clickers don't leak stray `ACTION_UP` events to Android's volume slider or media session!
     - Continuous actions (`SCROLL_DOWN`, `SCROLL_UP`, `ZOOM_IN`, `ZOOM_OUT`): fire on every `ACTION_DOWN` (respecting repeat) and consume `ACTION_UP`.
   - **Step 4 (Fallback):** If unbound (or `ReaderKeymap.enabled == false`), delegate to `viewer.handleKeyEvent(event)` → `super.dispatchKeyEvent(event)` (also fixing `WebGpuViewer`'s volume-key repeat inconsistency so all 3 **Viewers** match!).
4. **Capture Dialog UI (Settings → Reader → Hardware Keys & Page Turners):**
   - Compose dialog listening via `Modifier.onPreviewKeyEvent` / Activity key interceptor: prompts *"Press a button on your Bluetooth clicker or keyboard..."*, displays human-readable label (`KeyEvent.keyCodeToString(code)` formatted cleanly, e.g. `Volume Down`, `Media Next`, `Page Down`), detects & highlights conflicts with another action (offering *"Reassign"* or *"Cancel"*), and supports adding multiple chords per action + Reset to Preset.
5. **Backup Policy:** Store JSON in `PreferenceKeys.readerKeymapJson`. Exclude from cross-device sync or mark optional, **or** include in **Backup** (`BackupConst` app prefs) — recommended: include in `.akabk` **Backup** (portable keymaps users crafted), while keeping a per-device toggle if SyncYomi per-device exclusions apply.

---

### Feature 6: Auto-Detect Webtoon Mode

#### 2.6.1 Current AkaRead Baseline & Seams

- **Reading Mode Resolution ([ReaderViewModel.kt](../app/src/main/java/app/akaread/ui/reader/ReaderViewModel.kt#L997-L1021)):**
  ```kotlin
  return when {
      manga.readingModeType != 0 -> manga.readingModeType
      sourceReadingMode != null -> sourceReadingMode.toReadingModeFlag()
      else -> default
  }
  ```
  Note: `manga.readingModeType` is stored in the lower 3 bits (`ReadingModeType.MASK = 7`) of `manga.viewer_flags` (`Int`). Higher bits store orientation (`OrientationType`).
- **Image Dimension Decoding Already Present:**
  - `PagerPageHolder.kt:745-748` uses `BitmapFactory.Options().apply { inJustDecodeBounds = true }`.
  - `WebGpuViewer.kt:1517` uses `ca.mpreg.imagedecoder.ImageDecoder.open(input)` which parses headers for JPEG/PNG/WebP/JXL/AVIF/HEIF/JP2/TIFF without decoding full pixels (`dec.width`, `dec.height`).
- **Viewer Reload Seam:** `ReaderViewModel.setMangaReadingMode()` ([ReaderViewModel.kt](../app/src/main/java/app/akaread/ui/reader/ReaderViewModel.kt#L1026-L1052)) already preserves `requestedPage` & `requestedPageScrollFraction` and emits `Event.ReloadMangaAndChapters`, which triggers `ReaderActivity` to swap viewers cleanly.

#### 2.6.2 Concrete Implementation Design

1. **Pure-Kotlin Heuristic Engine (`app.akaread.ui.reader.settings.WebtoonAspectDetector`):**
   - Input: sequence of `PageDimensions(pageIndex: Int, width: Int, height: Int)` sampled from the first `MAX_SAMPLE_PAGES = 5` loaded pages of the active **Chapter**.
   - **Filtering noise:** Ignore invalid dimensions (`width <= 0 || height <= 0`) and tiny credit/banner stubs (`width < 200`). Skip page `0` when checking a 2+ page chapter *only* if page `0` is a square/portrait cover (`h/w < threshold`) while pages `1..4` are tall strips (very common on webtoon platforms that prepend a 3:4 cover card!).
   - **Decision rule (`threshold = 2.0f` default, user-configurable `1.8f..3.0f`):**
     - `isTallStrip(d) = d.height.toFloat() / d.width.toFloat() >= threshold`
     - `isExtremeStrip(d) = d.height.toFloat() / d.width.toFloat() >= (threshold * 1.5f)` (e.g., `>= 3.0f`)
     - Trigger **Webtoon** when:
       - At least **2** valid sampled pages have `isTallStrip == true` AND `tallCount * 2 >= validSampleCount` (majority tall), **OR**
       - A single sampled page has `isExtremeStrip == true` (handles long-strip chapters split into 1–2 giant vertical canvases).
     - Return `DetectionResult`: `Undecided` (need more samples), `WebtoonDetected(medianAspectRatio)`, or `StandardPaged(medianAspectRatio)`.
2. **Preference Modes & Strict Override Hierarchy (Never Fight the User):**
   - Add `AutoWebtoonMode` enum (`PreferenceKeys.autoDetectWebtoonMode`):
     - `OFF` (0) — default off or opt-in? Recommend **`CHAPTER_ONLY` or `OFF`?** Let's make **`OFF` vs `CHAPTER_ONLY` an explicit design decision**: defaulting to **`OFF`** avoids surprising existing readers on day 1, while defaulting to **`CHAPTER_ONLY` with an Undo snackbar** delivers immediate delight. Given AkaRead's power-user audience and `tachiyomix 1.7` `SManga.readingMode` already handling compliant sources, recommend **`CHAPTER_ONLY` opt-in** (default `OFF`, prominently surfaced in Reader Settings → General and Reader quick-settings sheet).
     - `CHAPTER_ONLY` (1) — switches the active **Viewer** for the current **Chapter** session without mutating `manga.readingModeType`.
     - `PERSIST_SERIES` (2) — persists `ReadingModeType.WEBTOON.flagValue` to `manga.readingModeType` (with a 1-tap **Undo** snackbar that reverts and records a per-**Series** opt-out!).
   - **Precedence Rules (Checked BEFORE sampling):**
     1. If the resolved mode is **already** Webtoon (`ReadingModeType.isWebtoonType(effectiveMode)`): skip detection entirely.
     2. If the user explicitly set a per-**Series** reading mode (`manga.readingModeType != 0`) **or** previously dismissed/undid auto-webtoon for this **Series** (stored as a dedicated flag bit in `manga.viewer_flags`, e.g., `AUTO_WEBTOON_DECLINED_MASK = 1 shl 16` — zero Room schema migration needed!): **skip detection**.
     3. If `manga.readingMode != null` (explicit `tachiyomix 1.7` source hint): skip unless user enabled `pref_auto_webtoon_override_source_hint` (default `false`).
3. **Non-Blocking Probing Seam:**
   - Inside `ReaderViewModel`, observe the first 5 `ReaderPage`s of `activeChapter` as their `status` reaches `Page.State.READY`.
   - Extract dimensions off-main-thread (`Dispatchers.IO`) from `page.stream?.invoke()` using `ImageDecoder.open(stream).use { it.width to it.height }` (supports JXL/AVIF/HEIF/WebP/PNG/JPEG in < 1 ms without allocating a `Bitmap`!), falling back to `BitmapFactory.decodeStream` with `inJustDecodeBounds = true`.
   - On `WebtoonDetected`, emit a new `ReaderViewModel.Event.AutoSwitchToWebtoon(persistSeries: Boolean)`:
     - In `CHAPTER_ONLY`: `ReaderActivity` swaps `viewer` to `WebtoonViewer` / `WebGpuViewerContinuous` in place (preserving current page index) and shows a swipeable snackbar: *"Switched to Long Strip"* with action **"Keep Paged"** (reverts viewer immediately and marks `AUTO_WEBTOON_DECLINED_MASK` on `manga.viewer_flags` so it never nags again!).
     - In `PERSIST_SERIES`: calls `viewModel.setMangaReadingMode(ReadingModeType.WEBTOON.flagValue)` and shows the same **"Keep Paged"** undo snackbar.

---

### Feature 7: Shareable Custom Theme JSONs & Colored AMOLED Mode

#### 2.7.1 Primary-Source Findings & Current AkaRead Baseline

- **Colored AMOLED (`Jays2Kings/tachiyomiJ2K#1670`):**
  - Primary source PR [`Jays2Kings/tachiyomiJ2K#1670`](https://github.com/Jays2Kings/tachiyomiJ2K/pull/1670) documented that flat AMOLED overlays hide surface hierarchy because `colorSurface`, `colorSurfaceContainer`, and `background` all collapse to `#000000` with dull gray `#0D0D0D`/`#1A1A1A` cards.
  - Confirmed in AkaRead today: [themes.xml](../app/src/main/res/values/themes.xml#L106-L115) & [colors.xml](../app/src/main/res/values/colors.xml#L61-L65) apply `ThemeOverlay.Tachiyomi.Amoled`, forcing `colorSurface`, `colorSurfaceContainer`, `colorSurfaceContainerLow/Lowest`, and `background` to `#000000` and `surfaceContainerHigh/Highest` to flat neutral `#0D0D0D`/`#1A1A1A` — wiping out the selected theme's hue across navigation bars, cards, sheets, and segmented settings rows.
- **Shareable Custom Theme JSONs (`KRONOSERA/OrpheusReader`, Apache-2.0):**
  - Audited [`ThemeTransfer.kt`](https://github.com/KRONOSERA/OrpheusReader/blob/main/app/src/main/java/eu/kanade/presentation/theme/ThemeTransfer.kt), [`ThemeSpec.kt`](https://github.com/KRONOSERA/OrpheusReader/blob/main/app/src/main/java/eu/kanade/presentation/theme/ThemeSpec.kt), and [`ThemePalette.kt`](https://github.com/KRONOSERA/OrpheusReader/blob/main/app/src/main/java/eu/kanade/presentation/theme/ThemePalette.kt) (Apache-2.0 license):
    - Enforces a **64 KiB** hard input cap (`LIMIT = 65536`), max **50** saved custom themes, slug validation `[A-Za-z0-9_-]{1,80}`, strict 6-hex RGB validation, and automatic **WCAG AA (`>= 4.5:1`) contrast enforcement** (`readableOn` / `readablePairs`) on every paired foreground/background role so broken user-shared JSONs can never render unreadable UI!
    - Also supports compact 6-swatch generation (`background`, `surface`, `text`, `primary`, `secondary`, `error`) and Base16/Base24 YAML palettes.
- **AkaRead Theme Engine Seams:**
  - [ComposeTheme.kt](../app/src/main/java/app/akaread/util/compose/ComposeTheme.kt#L38-L147): `AppComposeTheme` builds `ColorScheme` via `context.toComposeColorScheme()` and **already** demonstrates a reactive Compose-level `ColorScheme` override (`if (einkPolicy.enabled) trueEinkColorScheme() else baseColorScheme` at line 126!).
  - [ThemeUtil.kt](../app/src/main/java/app/akaread/util/system/ThemeUtil.kt#L60-L96): Applies `Themes` XML style + `ThemeOverlay_Tachiyomi_Amoled` to `AppCompatActivity`.
  - [Themes.kt](../app/src/main/java/app/akaread/util/system/Themes.kt): 16 built-in themes.
  - [AppearanceScreen.kt](../app/src/main/java/app/akaread/ui/setting/compose/appearance/AppearanceScreen.kt) & [ThemePicker.kt](../app/src/main/java/app/akaread/ui/setting/compose/appearance/ThemePicker.kt): Renders Light and Dark horizontal theme cards.

#### 2.7.2 Concrete Implementation Design

##### 7A. Colored AMOLED Mode

1. **Preference:** Add `PreferenceKeys.themeColoredAmoled` (`Boolean`, default `false`) visible in [AppearanceScreen.kt](../app/src/main/java/app/akaread/ui/setting/compose/appearance/AppearanceScreen.kt) as a sub-toggle directly beneath `Pure black dark mode` (`themeDarkAmoled`), enabled whenever `themeDarkAmoled == true`.
2. **Color Transform (`app.akaread.presentation.theme.AmoledColorTransform` — pure Kotlin, JVM-testable):**
   - **Important:** When `themeDarkAmoled && themeColoredAmoled` is active, **do not** let `ThemeOverlay_Tachiyomi_Amoled` overwrite the XML attributes with neutral `#0D0D0D`/`#1A1A1A` before `toComposeColorScheme()` reads them — or apply the AMOLED transform directly in `AppComposeTheme` from the theme's un-overlaid dark `ColorScheme` (recommended, since `AppComposeTheme` also needs to apply Colored AMOLED onto **Custom JSON Themes** and **Monet**!).
   - Given a dark `ColorScheme` `base` (with chromatic `primary`, `secondary`, `primaryContainer`, `surfaceContainer`):
     - `background = Color.Black` (`#000000`)
     - `surface = Color.Black` (`#000000`)
     - `surfaceDim = Color.Black` (`#000000`)
     - `surfaceContainerLowest = Color.Black` (`#000000`)
     - `tint = base.primary` (or `base.surfaceContainer` blended with `base.primary` so Monochrome/YinYang stay subtle)
     - `surfaceContainerLow = blend(Color.Black, tint, 0.05f)`
     - `surfaceContainer = blend(Color.Black, tint, 0.09f)`
     - `surfaceContainerHigh = blend(Color.Black, tint, 0.14f)`
     - `surfaceContainerHighest = blend(Color.Black, tint, 0.19f)`
     - `surfaceVariant = blend(Color.Black, base.secondary, 0.12f)`
     - `outlineVariant = blend(Color.Black, base.outline, 0.35f)`
     - Run `ensureWcagAaContrast()` so `onSurface`, `onSurfaceVariant`, `onPrimary`, `onPrimaryContainer`, `onSecondaryContainer` always maintain `>= 4.5:1` contrast (with `onSurfaceVariant >= 3.0:1` large / `4.5:1` body).
   - **Legacy XML parity:** For remaining XML views (`window.decorView` background, `ReaderActivity` black background), `ThemeUtil.getThemeWithExtras` still sets `windowBackground`/`background`/`readerBackground` to `#000000` when `themeDarkAmoled` is active, while Compose bars/cards/sheets render the tinted containers.
   - **Preview parity:** Update [ThemePicker.kt](../app/src/main/java/app/akaread/ui/setting/compose/appearance/ThemePicker.kt#L179-L290) so Dark theme cards preview both Pure Black and Colored AMOLED accurately!

##### 7B. Shareable Custom Theme JSONs

1. **Versioned Schema (`app.akaread.presentation.theme.CustomThemeSchema`, Kotlinx Serialization):**
   ```kotlin
   @Serializable
   data class AkaCustomThemeDocument(
       val schemaVersion: Int = CURRENT_SCHEMA_VERSION, // 1
       val id: String,                                  // slug [a-z0-9_-]{1,64}
       val name: String,                                // 1..48 chars, trimmed
       val author: String? = null,
       val light: AkaThemePalette,
       val dark: AkaThemePalette,
   )

   @Serializable
   data class AkaThemePalette(
       // Required 6 core seed swatches (#RRGGBB) — compatible with compact authoring
       val background: String,
       val surface: String,
       val onSurface: String,
       val primary: String,
       val secondary: String,
       val error: String = "#B3261E",
       // Optional fine-grained M3 overrides (#RRGGBB); derived harmonically when null
       val onPrimary: String? = null,
       val primaryContainer: String? = null,
       val onPrimaryContainer: String? = null,
       val onSecondary: String? = null,
       val secondaryContainer: String? = null,
       val onSecondaryContainer: String? = null,
       val tertiary: String? = null,
       val onTertiary: String? = null,
       val tertiaryContainer: String? = null,
       val onTertiaryContainer: String? = null,
       val surfaceContainerLow: String? = null,
       val surfaceContainer: String? = null,
       val surfaceContainerHigh: String? = null,
       val surfaceContainerHighest: String? = null,
       val surfaceVariant: String? = null,
       val onSurfaceVariant: String? = null,
       val outline: String? = null,
       val outlineVariant: String? = null,
       val readerBackground: String? = null,
   )
   ```
2. **Validation & Security Boundaries (`CustomThemeCodec`):**
   - **Max input size:** `64 KiB` (`65_536` bytes) enforced **before** parsing (`BoundedInputStream` / byte-length check) to prevent OOM/DoS from malicious `.json` files.
   - **Max stored custom themes:** `50` entries, deduplicated by `id`, max total store size `512 KiB`.
   - **Strict hex & schema validation:** Reject unknown `schemaVersion > 1`, blank names, non-hex color strings, transparent (`alpha < 0xFF`) opaque surface roles, and control characters in `name`/`author`.
   - **Automatic WCAG AA Contrast Repair:** Derive any omitted M3 container/on-* tokens deterministically from the 6 required swatches, then run `ensureWcagAaContrast()` (`>= 4.5f` contrast ratio on all text-on-surface pairs) — never fail silently or render invisible black-on-black text.
   - **Zero network import in v1:** Import/export strictly via Android SAF (`OpenDocument` `application/json` + `CreateDocument` `<slug>.akaread-theme.json`), Clipboard paste/copy, and Android Share Sheet (`FileProvider` + `ACTION_SEND`). Avoids SSRF / DNS-rebinding attack surface entirely.
   - **Optional Base16/Base24 YAML import:** Can be added cleanly as a pure-Kotlin parser in `CustomThemeCodec` (no YAML library needed; 25 lines of regex matching `base00`..`base0F` mapped to the 6 core swatches, inspired by `OrpheusReader`).
3. **Runtime Wiring & Persistence:**
   - Preferences:
     - `PreferenceKeys.customThemesJson`: JSON array of saved `AkaCustomThemeDocument`s (included in `.akabk` **Backup** — non-private, portable!).
     - `PreferenceKeys.activeLightCustomThemeId` / `PreferenceKeys.activeDarkCustomThemeId`: `String` (`""` means use built-in `Themes` enum; non-empty selects matching custom theme ID).
   - Inside [ComposeTheme.kt](../app/src/main/java/app/akaread/util/compose/ComposeTheme.kt#L112-L147):
     - Resolve precedence: `True E-Ink` > `Active Custom Theme (light/dark)` > `Built-in XML Theme` → then apply `AmoledColorTransform` (Pure Black or Colored AMOLED) if dark mode + `themeDarkAmoled`.
   - **Appearance UI:** Append a **"Custom Themes"** row (or trailing cards + `+ Import` / `Export` / `Duplicate Built-in` actions) in [ThemePicker.kt](../app/src/main/java/app/akaread/ui/setting/compose/appearance/ThemePicker.kt) / [AppearanceScreen.kt](../app/src/main/java/app/akaread/ui/setting/compose/appearance/AppearanceScreen.kt) so users can preview, select, share (`.json` or clipboard), edit swatches, or delete custom themes.

---

## 3. Shared-File Touchpoints & Dependency Matrix

| Shared File | Track 3 Changes Required | Conflict / Coordination Notes |
| --- | --- | --- |
| [gradle/libs.versions.toml](../gradle/libs.versions.toml) | Add explicit library entries (BOM-aligned to `1.3.0`, **no version bump needed**): `compose-material3-adaptive`, `compose-material3-adaptive-layout`, `compose-material3-adaptive-navigation`, `compose-material3-adaptive-navigation3`. Zero new deps for Live Updates (`core-ktx:1.20.0`), WindowManager (`1.5.1`), Glance (`1.2.0`), or Serialization (`1.13.0`). | Low risk; eliminates fragile transitive reliance on `play-services-oss-licenses`. |
| [app/build.gradle.kts](../app/build.gradle.kts) & [core/navigation/build.gradle.kts](../core/navigation/build.gradle.kts) | Wire explicit adaptive artifacts; add `-opt-in=androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi` to `KotlinCompile` args. | Keep `adaptive-navigation3` in `:core:navigation` (`api` or `implementation`) alongside `navigation3-ui`. |
| [app/src/main/AndroidManifest.xml](../app/src/main/AndroidManifest.xml) | 1. Add `<uses-permission android:name="android.permission.POST_PROMOTED_NOTIFICATIONS" />`.<br>2. Register `ContinueReadingGlanceReceiver` (`APPWIDGET_UPDATE` + `continue_reading_glance_widget_info.xml`).<br>3. Register 3 `<service>` entries (`IncognitoTileService`, `LibraryUpdateTileService`, `OfflineModeTileService`) with `BIND_QUICK_SETTINGS_TILE`, `QS_TILE` intent filter, `ACTIVE_TILE`, `TOGGLEABLE_TILE`, and `TILE_CATEGORY` meta-data. | Check `android:exported="true"` on `TileService`s (required by Android 12+ for system `TileService` binding) and `android:permission="android.permission.BIND_QUICK_SETTINGS_TILE"`. |
| [app/src/main/res/values/strings.xml](../app/src/main/res/values/strings.xml) | Add user-facing strings for: foldable posture toggle, tabletop control descriptions, Continue Reading widget label/description/actions, 3 QS tile labels/subtitles, Live Update toggle & settings prompt, Reader Keymap presets/actions/capture prompts, Auto-Detect Webtoon options/snackbar, Colored AMOLED toggle, Custom Theme import/export/validation errors. | High merge-conflict hotspot across tracks — append in clearly grouped blocks at end of `strings.xml`. |
| [PreferenceKeys.kt](../app/src/main/java/app/akaread/data/preference/PreferenceKeys.kt) & [PreferencesHelper.kt](../app/src/main/java/app/akaread/data/preference/PreferencesHelper.kt) | New keys: `readerFoldablePostures`, `offlineMode`, `liveUpdateNotifications`, `readerKeymapJson`, `autoDetectWebtoonMode`, `autoWebtoonAspectThreshold`, `autoWebtoonOverrideSourceHint`, `themeColoredAmoled`, `customThemesJson`, `activeLightCustomThemeId`, `activeDarkCustomThemeId`. | Keep keys stable and append-only. |
| [BackupConst.kt](../app/src/main/java/app/akaread/data/backup/BackupConst.kt) | Add `readerFoldablePostures` and `offlineMode` (transient session state) to `DEVICE_ONLY_PREFERENCE_KEYS` / `APP_STATE_PREFERENCE_KEYS`. Keep `readerKeymapJson`, `autoDetectWebtoonMode`, `themeColoredAmoled`, `customThemesJson`, and `active*CustomThemeId` **included** in `.akabk` backups. | Verify `BackupCreator` / `BackupRestorer` string-pref roundtrip handles up to 512 KiB `customThemesJson` cleanly. |
| [App.kt](../app/src/main/java/app/akaread/App.kt) & [AkaReadAppGraph.kt](../app/src/main/java/app/akaread/di/AkaReadAppGraph.kt) | 1. Trigger `IncognitoTileService` & `OfflineModeTileService` `requestListeningState` from `App.kt` preference flows.<br>2. Register `ContinueReadingGlanceWidget` in `AkaReadWidgetManager.init()`.<br>3. Provide `CustomThemeStore` (pure Kotlin parser + preference backing) in `AkaReadAppGraph` if shared between `AppComposeTheme` and `AppearanceScreen`. | Keep `isErrorHandlerProcess()` guard intact in `App.kt` so tile/widget calls never run in `:error_handler`. |
| **Settings Screens** (`AppearanceScreen`, `SettingsReaderScreen`, `SettingsGeneralScreen`, `SettingsMainController`, `SettingsSearchHelper`) | Surface new toggles, keymap editor route/sheet, custom theme import/export controls, and QS tile add buttons; register new preference keys in `SettingsSearchHelper` so Settings search finds them immediately. | Coordinate with the Settings M3 Expressive redesign ([settings-about-m3-expressive-research.md](./settings-about-m3-expressive-research.md)). |

---

## 4. Architectural Blockers & Key Design Tradeoffs

1. **Conductor ↔ Navigation 3 Transition Boundary (Shared Blocker for Features 2 & 3):**
   - `SharedTransitionLayout` cover morphs and `NavDisplay`'s native `ListDetailSceneStrategy` / `predictivePopTransitionSpec` **require** the participating screens (`Library`, `Recents`, `Browse`, `SourceBrowse`, `GlobalSearch`, `MangaDetails`, `Settings*`) to be rendered directly inside `AkaNavDisplay` rather than inside Conductor's `AndroidView(containerHost)`.
   - **Recommendation:** Sequence implementation so **Independent Quick Wins** (Features 1, 4, 5, 6, 7 + Settings `ListDetailPaneScaffold`) ship immediately with zero navigation-migration risk, while **Nav3 Screen Cutover** lands as a dedicated prerequisite PR that unlocks `ListDetailSceneStrategy`, `SharedTransitionLayout` cover morphs, and destination-peeking Predictive Back cleanly in one architecture rather than building throwaway Conductor shims.
2. **Offline Mode Tile vs. Library `filterDownloaded`:**
   - Wiring `OfflineModeTileService` to a dedicated `preferences.offlineMode()` boolean (rather than mutating the Library's `filterDownloaded` tri-state) prevents clobbering the user's Library filter state and allows `LibraryUpdateJob` & `DownloadJob` to respect offline mode cleanly.
3. **Auto-Detect Webtoon Mode Default & Override Safety:**
   - Defaulting to `OFF` (with `CHAPTER_ONLY` and `PERSIST_SERIES` options) prevents unexpected layout jumps on tankōbon 4-koma or tall cover pages, while storing `AUTO_WEBTOON_DECLINED_MASK` in an unused upper bit of `manga.viewer_flags` avoids any Room database migration.
4. **Custom Theme JSON Scope:**
   - Supporting compact 6-swatch seeds + optional full M3 role overrides with strict `64 KiB` cap and automatic WCAG AA contrast repair (no remote URL fetch in v1) delivers maximum interoperability with community palettes while keeping the security surface minimal.

---

## 5. High-Signal JVM Unit Test Plan (`AGENTS.md`-Compliant)

All tests below are **plain JUnit 4 JVM suites** under `app/src/test/java/app/akaread/...` (zero Robolectric, zero `ActivityScenario`, zero UI chrome/smoke assertions), targeting real invariants, boundaries, and domain math per [AGENTS.md](../AGENTS.md):

| Test Suite | Owning Package | High-Signal Cases & Invariants Covered |
| --- | --- | --- |
| `ReaderPostureClassifierTest` | `app.akaread.ui.reader.posture` | Classifies `FLAT` / `Book(HALF_OPENED, OcclusionType.NONE)` / `Book(FULL, isSeparating)` / `Tabletop(HALF_OPENED, HORIZONTAL)`; rejects `Tabletop` when upper pane falls below minimum readable height threshold; resets to `Flat` when features empty; computes asymmetric hinge center & right-pane bounds accurately. |
| `LiveUpdateNotificationFormatterTest` | `app.akaread.data.notification` | `formatShortCriticalText`: verifies `≤ 7`-char guarantee across `1/9`, `12/48`, `999/1000` (switches to `"99%"`), `0/0` (returns `null`), `current > total` clamping, and indeterminate `null` behavior; asserts `ProgressStyle` segment length is strictly positive (`>= 1`). |
| `ContinueReadingWidgetSnapshotTest` | `app.akaread.appwidget` | Roundtrip encode/decode of `ContinueReadingWidgetSnapshot` (including tabs/newlines/CJK in titles); verifies hidden/locked **Category** exclusion via `UpNextQueueBuilder` integration; verifies bitmap memory-budget cap scales down on high-density displays. |
| `ReaderKeymapTest` | `app.akaread.ui.reader.input` | JSON roundtrip & schema validation; modifier-chord precedence (`Shift+Space` vs `Space`); reserved system key rejection (`HOME`/`POWER`/`BACK`); conflict reassignment invariant (one chord maps to at most one action); discrete-vs-continuous repeat filtering (`repeatCount == 0` vs held repeat); menu-open bypass rule. |
| `WebtoonAspectDetectorTest` | `app.akaread.ui.reader.settings` | Table-driven aspect-ratio matrix: tankōbon single pages (`1.45`), double spreads (`0.72`), webtoon strips (`2.4`, `5.0`), mixed cover-page + tall strips (skips non-tall page 0 when pages 1..4 are tall), single extreme strip (`3.8`), tiny credit banner (`100×600`) ignored, threshold customization; override precedence (manual `manga.readingModeType`, `SManga.readingMode`, `AUTO_WEBTOON_DECLINED_MASK` bit roundtrip without clobbering `ReadingModeType.MASK` or `OrientationType`). |
| `CustomThemeCodecTest` | `app.akaread.presentation.theme` | **Security & data-integrity suite:** rejects payloads `> 64 KiB`, `> 50` saved themes, invalid `schemaVersion`, malformed hex strings, control chars, and invalid slugs; verifies full JSON export→import roundtrip; verifies WCAG AA (`>= 4.5f`) contrast repair on deliberately hostile low-contrast palettes (e.g., `#111111` text on `#000000` background); verifies Base16/Base24 parser if included. |
| `AmoledColorTransformTest` | `app.akaread.presentation.theme` | Verifies Pure Black vs Colored AMOLED invariants across dark schemes (including Monochrome and vibrant themes): `background`/`surface`/`surfaceContainerLowest` remain exact `#000000`; Colored AMOLED containers retain strictly ascending luminance (`Low < Default < High < Highest`) and non-zero chromatic tint when `primary` is chromatic; `onSurface` and `onSurfaceVariant` maintain WCAG AA contrast on every container tier. |
| `BackupPreferenceExclusionTest` *(extend existing)* | `app.akaread.data.backup` | Verifies `readerFoldablePostures` and `offlineMode` are excluded from `.akabk` preference backup, while `customThemesJson`, `themeColoredAmoled`, `readerKeymapJson`, and `autoDetectWebtoonMode` are preserved across backup/restore roundtrips. |

---

## 6. Primary Sources Cited

- **Android 37.2 SDK (`android.jar`) & Jetpack AAR Bytecode Verification:**
  - `android.app.Notification$ProgressStyle`, `Notification$Builder.setRequestPromotedOngoing`, `setShortCriticalText`, `NotificationManager.canPostPromotedNotifications`, `Manifest.permission.POST_PROMOTED_NOTIFICATIONS`, `Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS`
  - `android.service.quicksettings.TileService` (`META_DATA_ACTIVE_TILE`, `META_DATA_TOGGLEABLE_TILE`, `META_DATA_TILE_CATEGORY`, `CATEGORY_*`, `startActivityAndCollapse(PendingIntent)`), `android.app.StatusBarManager.requestAddTileService`
  - `androidx.core:core:1.20.0` (`NotificationCompat$ProgressStyle`, `NotificationCompat$Builder`, `NotificationManagerCompat`)
  - `androidx.window:window:1.5.1` (`FoldingFeature`), `androidx.glance:glance-appwidget:1.2.0` (`GlanceAppWidget`)
  - `androidx.navigation3:navigation3-ui:1.2.2` (`NavDisplayKt`, `LocalNavAnimatedContentScopeKt`), `androidx.navigationevent:navigationevent-compose:1.2.0` (`NavigationEventHandlerKt`)
  - `androidx.compose.material3.adaptive:adaptive:1.3.0`, `adaptive-layout:1.3.0`, `adaptive-navigation3:1.3.0` (`ListDetailSceneStrategyKt`, `PaneScaffoldDirectiveKt`)
- **Official Android Developers Documentation:**
  - [Progress-centric & Live Update Notifications (Android 16)](https://developer.android.com/develop/ui/views/notifications/live-update)
  - [Android 16/17 Adaptive Apps & Large-Screen Resizability](https://developer.android.com/about/versions/16/behavior-changes-16#adaptive-layouts)
  - [Make your app fold aware (Jetpack WindowManager)](https://developer.android.com/develop/ui/compose/layouts/adaptive/foldables/make-your-app-fold-aware)
  - [Navigation 3 & Adaptive Scenes (`ListDetailSceneStrategy`)](https://developer.android.com/guide/navigation/navigation-3/custom-layouts)
  - [Navigation 3 Animations & `SharedTransitionLayout`](https://developer.android.com/guide/navigation/navigation-3/animate-destinations)
  - [Create Custom Quick Settings Tiles (`TileService`)](https://developer.android.com/develop/ui/views/quicksettings-tiles)
- **Upstream Reader References:**
  - `null2264/yokai` `v1.10.1` Live Updates commits: [`a8be1d6872`](https://github.com/null2264/yokai/commit/a8be1d6872), [`e78c4a7785`](https://github.com/null2264/yokai/commit/e78c4a7785), [`480ed2ee31`](https://github.com/null2264/yokai/commit/480ed2ee31)
  - `Jays2Kings/tachiyomiJ2K` Colored AMOLED PR: [`#1670`](https://github.com/Jays2Kings/tachiyomiJ2K/pull/1670)
  - `KRONOSERA/OrpheusReader` (Apache-2.0) custom theme transfer & WCAG AA contrast repair: [`ThemeTransfer.kt`](https://github.com/KRONOSERA/OrpheusReader/blob/main/app/src/main/java/eu/kanade/presentation/theme/ThemeTransfer.kt), [`ThemeSpec.kt`](https://github.com/KRONOSERA/OrpheusReader/blob/main/app/src/main/java/eu/kanade/presentation/theme/ThemeSpec.kt), [`ThemePalette.kt`](https://github.com/KRONOSERA/OrpheusReader/blob/main/app/src/main/java/eu/kanade/presentation/theme/ThemePalette.kt)
