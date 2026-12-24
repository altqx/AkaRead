# Material 3 Expressive Research for AkaRead Settings & About Redesign

**Date:** 2026-12-24
**Scope:** Primary-source technical and design-system reference for redesigning AkaRead's Settings and About screens in Jetpack Compose using Material 3 Expressive.
**Build Baseline Verified:** `composeBom = "2026.12.00"`, `compileSdk = 37.2`, `minSdk = 26`, `targetSdk = 37`, Kotlin `2.5.0` ([gradle/libs.versions.toml](../gradle/libs.versions.toml)).

---

## 1. Exact M3 Expressive API Inventory (`composeBom = "2026.12.00"`)

All symbols, signatures, default token values, deprecations, and `@Experimental*` opt-in markers below were verified directly via `javap` / `jar` inspection of the resolved `.aar` `classes.jar` artifacts in `~/.gradle/caches/modules-2/files-2.1/` and `./gradlew :app:dependencies --configuration devDebugCompileClasspath`, cross-referenced with the official [Jetpack Compose Material3 release notes](https://developer.android.com/jetpack/androidx/releases/compose-material3#1.5.0).

### 1.1 Resolved Dependency Versions & Transitive Caveats

| Artifact | Resolved Version | Declaration Status in AkaRead |
| --- | --- | --- |
| `androidx.compose:compose-bom` | `2026.12.00` | Declared in `app/build.gradle.kts` and `AndroidComposeConventionPlugin` |
| `androidx.compose.material3:material3` (`material3-android`) | **`1.5.0`** | Declared (`libs.compose.material3`) |
| `androidx.compose.material3:material3-ripple` | **`1.5.0`** | Transitive via `material3:1.5.0` (new artifact adding inset focus rings via `LocalRippleThemeConfiguration`) |
| `androidx.compose.material3:material3-adaptive-navigation-suite` | **`1.5.0`** | Declared in `:app` (`libs.compose.material3.adaptive.navigation`) |
| `androidx.compose.material3.adaptive:adaptive` | **`1.3.0`** | Transitive via `material3-adaptive-navigation-suite:1.5.0` (BOM-constrained to `1.3.0`) |
| `androidx.compose.material3.adaptive:adaptive-layout` | **`1.3.0`** | **Caveat:** Currently on `:app` classpath *only* transitively via `com.google.android.gms:play-services-oss-licenses:17.5.3` (BOM-constrained to `1.3.0`). **Must be declared explicitly** in `gradle/libs.versions.toml` before importing `ListDetailPaneScaffold`. |
| `androidx.compose.material3.adaptive:adaptive-navigation` | **`1.3.0`** | Same transitive caveat as `adaptive-layout` |
| `androidx.compose.material3.adaptive:adaptive-navigation3` | **`1.3.0`** | Same transitive caveat as `adaptive-layout` (provides `ListDetailSceneStrategy` for Navigation 3) |
| `androidx.graphics:graphics-shapes` (`graphics-shapes-android`) | **`1.0.1`** | Transitive via `material3-android:1.5.0` (provides `RoundedPolygon`, `Morph`, `CornerRounding`) |
| `androidx.window:window` / `window-core` | **`1.5.1`** | Declared (`libs.androidx.window`) |

**Project Opt-In Configuration:** Both `app/build.gradle.kts` and `build-logic/convention/src/main/kotlin/AndroidComposeConventionPlugin.kt` already pass `-opt-in=androidx.compose.material3.ExperimentalMaterial3Api` and `-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi` globally across Compose modules.

### 1.2 Stabilization Matrix in `material3:1.5.0` (Verified Bytecode Annotations)

In Compose Material3 `1.5.0`, the vast majority of Material 3 Expressive APIs graduated to **stable** (no `ExperimentalMaterial3ExpressiveApi` or `ExperimentalMaterial3Api` annotation in bytecode, checked across both `RuntimeVisibleAnnotations` and `RuntimeInvisibleAnnotations` since `@ExperimentalMaterial3ExpressiveApi` has `AnnotationRetention.BINARY` / `RetentionPolicy.CLASS`):

| Stability Tier in `material3:1.5.0` | Verified Symbols (`androidx.compose.material3.*`) |
| --- | --- |
| **Stable (No Opt-In Required)** | `MaterialExpressiveTheme`, `MaterialTheme(motionScheme = ...)`, `MotionScheme`, `MotionScheme.expressive()`, `MotionScheme.standard()`, all 15 `Typography.*Emphasized` styles, `Shapes` (`largeIncreased`, `extraLargeIncreased`, `extraExtraLarge`), `SegmentedListItem` (4 overloads), expressive `ListItem` (4 overloads), `ListItemDefaults.segmentedShapes` / `segmentedColors` / `SegmentedGap`, `ListItemShapes`, `LargeFlexibleTopAppBar`, `MediumFlexibleTopAppBar`, `TwoRowsTopAppBar`, `TopAppBar(title, subtitle, ...)`, `TopAppBarDefaults.exitUntilCollapsedScrollBehavior`, `SearchBar(state, inputField)`, `ExpandedFullScreenSearchBar`, `ExpandedFullScreenContainedSearchBar`, `ExpandedDockedSearchBar`, `ExpandedDockedSearchBarWithGap`, `SearchBarDefaults.InputField(textFieldState, searchBarState, ...)`, `rememberSearchBarState`, `Switch`, `Checkbox`, `RadioButton`, stateful `Slider` / `VerticalSlider` / `RangeSlider`, `rememberSliderState`, `ButtonGroup`, `ButtonGroupDefaults`, `ToggleButton` / `FilledTonalToggleButton` / `OutlinedToggleButton` / `ElevatedToggleButton`, `SplitButtonLayout`, `SplitButtonDefaults`, `Button` / `FilledTonalButton` / `OutlinedButton` expressive `shapes` overloads, `IconButton` / `IconToggleButton` expressive `shapes` overloads & `IconButtonDefaults.shapes`, `LinearWavyProgressIndicator`, `CircularWavyProgressIndicator`, `BasicAlertDialog`, `AlertDialog` |
| **Still `@ExperimentalMaterial3ExpressiveApi`** | `MaterialShapes`, `RoundedPolygon.toShape(startAngle)`, `RoundedPolygon.toPath(startAngle)`, `Morph.toPath(progress, path, startAngle)`, `LoadingIndicator`, `ContainedLoadingIndicator`, `LoadingIndicatorDefaults` |
| **Still `@ExperimentalMaterial3Api`** | `AppBarWithSearch`, `AppBarWithSearchColors`, `ModalBottomSheet`, `rememberSheetState` |
| **Still `@ExperimentalMaterial3AdaptiveApi`** | `ListDetailPaneScaffold` (`adaptive-layout:1.3.0`), `rememberListDetailSceneStrategy` (`adaptive-navigation3:1.3.0`) |
| **Deprecated in `1.5.0` (Avoid in Redesign)** | Baseline `ListItem(headlineContent = ...)` (use trailing `content` lambda overloads or `SegmentedListItem`); stateless `Slider(value, onValueChange, ...)` & `RangeSlider(value, ...)` (use `SliderState` / `RangeSliderState` overloads); `TopSearchBar` (renamed to `AppBarWithSearch`); boolean-`expanded` `SearchBar` / `DockedSearchBar` and `SearchBarDefaults.InputField(query, ...)` (use `SearchBarState` + `TextFieldState`); `TopAppBar` / `CenterAlignedTopAppBar` overloads without `contentPadding`; `rememberModalBottomSheetState` (use `rememberSheetState`); `LocalMotionScheme` (use `MaterialTheme.motionScheme`) |

> **Release-Note vs. Resolved-JAR Discrepancies Verified in `material3:1.5.0`:**
> 1. The `1.5.0` release notes mention `SplitButton` replacing `SplitButtonLayout`, but `SplitButtonKt` in the resolved `material3-android:1.5.0` JAR ships **`SplitButtonLayout(leadingButton, trailingButton, modifier, spacing)`** (no `SplitButton` composable exists in `1.5.0`).
> 2. The release notes refer to `WavyLinearProgressIndicator` / `WavyCircularProgressIndicator`, whereas `WavyProgressIndicatorKt` in the `1.5.0` JAR exposes **`LinearWavyProgressIndicator`** and **`CircularWavyProgressIndicator`**.

---

### 1.3 Theme, Motion, Typography, and Shape APIs

#### Theme & Motion (`MaterialThemeKt`, `MotionScheme`, `ExpressiveMotionTokens`, `StandardMotionTokens`)
* **`MaterialExpressiveTheme(colorScheme, motionScheme, shapes, typography, content)`** — Stable. Already wired in AkaRead's `AppComposeTheme` ([ComposeTheme.kt](../app/src/main/java/app/akaread/util/compose/ComposeTheme.kt#L101-L113)). Sets `LocalUsingExpressiveTheme` to `true` and defaults `motionScheme` to `MotionScheme.expressive()`.
* **`MotionScheme`** exposes six `FiniteAnimationSpec<T>` factories: `fastSpatialSpec()`, `defaultSpatialSpec()`, `slowSpatialSpec()`, `fastEffectsSpec()`, `defaultEffectsSpec()`, `slowEffectsSpec()`. Access inside composables via `MaterialTheme.motionScheme` (`LocalMotionScheme` is deprecated in `1.5.0`).
* **Verified Spring Physics Tokens** (`androidx.compose.material3.tokens.ExpressiveMotionTokens` vs. `StandardMotionTokens`; [M3 Motion Specs](https://m3.material.io/styles/motion/overview/specs)):

| Motion Slot | `MotionScheme.expressive()` (Damping / Stiffness) | `MotionScheme.standard()` (Damping / Stiffness) | Usage |
| --- | --- | --- | --- |
| `fastSpatialSpec` | `0.6f` / `800f` (noticeable overshoot) | `0.9f` / `1400f` | Small controls: switches, buttons, shape morphs |
| `defaultSpatialSpec` | `0.8f` / `380f` (subtle bounce) | `0.9f` / `700f` | Cards, collapsible preference sections, sheets |
| `slowSpatialSpec` | `0.8f` / `200f` | `0.9f` / `300f` | Full-screen layout / pane transitions |
| `fastEffectsSpec` | `1.0f` / `3800f` (critically damped, no bounce) | `1.0f` / `3800f` | Color/opacity ripples & press states |
| `defaultEffectsSpec` | `1.0f` / `1600f` | `1.0f` / `1600f` | Container color transitions, text color fades |
| `slowEffectsSpec` | `1.0f` / `800f` | `1.0f` / `800f` | Large scrim/theme transitions |

#### Typography (`Typography`, `TypeScaleTokens`)
* `Typography` provides 15 baseline styles (`displayLarge`..`labelSmall`) and **15 emphasized counterparts** (`displayLargeEmphasized`, `displayMediumEmphasized`, `displaySmallEmphasized`, `headlineLargeEmphasized`, `headlineMediumEmphasized`, `headlineSmallEmphasized`, `titleLargeEmphasized`, `titleMediumEmphasized`, `titleSmallEmphasized`, `bodyLargeEmphasized`, `bodyMediumEmphasized`, `bodySmallEmphasized`, `labelLargeEmphasized`, `labelMediumEmphasized`, `labelSmallEmphasized`) — all **stable**.
* `Typography(defaultFontFamily = ...)` constructor overload added in `1.5.0` propagates a font family across all unset styles.
* **Verified Weight & Tracking Shifts in `TypeScaleTokens`:**
  * `DisplayLarge` (`57sp / 64sp`): `Normal` → `DisplayLargeEmphasized`: `Medium`
  * `HeadlineLarge` (`32sp / 40sp`): `Normal` → `HeadlineLargeEmphasized`: `Medium`
  * `HeadlineMedium` (`28sp / 36sp`): `Normal` → `HeadlineMediumEmphasized`: `Medium`
  * `TitleLarge` (`22sp / 28sp`): `Normal` → `TitleLargeEmphasized`: `Medium`
  * `TitleMedium` (`16sp / 24sp`, tracking `0.2`): `Medium` → `TitleMediumEmphasized`: `Bold` (tracking `0.15`)
  * `BodyLarge` (`16sp / 24sp`, tracking `0.5`): `Normal` → `BodyLargeEmphasized`: `Medium` (tracking `0.15`)
  * `BodyMedium` (`14sp / 20sp`, tracking `0.2`): `Normal` → `BodyMediumEmphasized`: `Medium` (tracking `0.25`)
  * `LabelLarge` (`14sp / 20sp`): `Medium` → `LabelLargeEmphasized`: `Bold`

#### Shapes & `MaterialShapes` (`Shapes`, `ShapeTokens`, `MaterialShapes`, `MaterialShapesKt`)
* **`Shapes` Corner Scale (`ShapeTokens` verified values):**
  * `extraSmall` = `4.dp`, `small` = `8.dp`, `medium` = `12.dp`, `large` = `16.dp`, **`largeIncreased` = `20.dp`**, `extraLarge` = `28.dp`, **`extraLargeIncreased` = `32.dp`**, **`extraExtraLarge` = `48.dp`** (plus `CornerFull` = `CircleShape`, `CornerNone` = `RectangleShape`).
* **`MaterialShapes` (`@ExperimentalMaterial3ExpressiveApi`)** exposes **35 verified `RoundedPolygon` presets** on `MaterialShapes.Companion`:
  `Circle`, `Square`, `Slanted`, `Arch`, `Fan`, `Arrow`, `SemiCircle`, `Oval`, `Pill`, `Triangle`, `Diamond`, `ClamShell`, `Pentagon`, `Gem`, `Sunny`, `VerySunny`, `Cookie4Sided`, `Cookie6Sided`, `Cookie7Sided`, `Cookie9Sided`, `Cookie12Sided`, `Ghostish`, `Clover4Leaf`, `Clover8Leaf`, `Burst`, `SoftBurst`, `Boom`, `SoftBoom`, `Flower`, `Puffy`, `PuffyDiamond`, `PixelCircle`, `PixelTriangle`, `Bun`, `Heart`.
* **Compose Conversion Extensions (`MaterialShapesKt`, `@ExperimentalMaterial3ExpressiveApi`):**
  * `@Composable fun RoundedPolygon.toShape(startAngle: Int = 0): Shape`
  * `@Composable fun RoundedPolygon.toPath(startAngle: Int = 0): Path`
  * `fun Morph.toPath(progress: Float, path: Path = Path(), startAngle: Int = 0): Path` (pairs with `androidx.graphics.shapes.Morph(start, end)` from `graphics-shapes:1.0.1` for smooth hero badge morphing on the About screen).

---

### 1.4 Segmented Lists & Expressive Settings Rows (`ListItemKt`, `ListItemDefaults`)

* **`SegmentedListItem` (4 Stable Overloads):**
  1. Static: `SegmentedListItem(shapes, modifier, enabled, leadingContent, trailingContent, overlineContent, supportingContent, verticalAlignment, colors, elevation, contentPadding, content)`
  2. Clickable: `SegmentedListItem(onClick, shapes, modifier, enabled, ..., onLongClick, onLongClickLabel, colors, elevation, contentPadding, interactionSource, content)`
  3. Single-select: `SegmentedListItem(selected, onClick, shapes, ...)`
  4. Toggleable / checkable: `SegmentedListItem(checked, onCheckedChange, shapes, ...)`
* **Expressive `ListItem` (4 Stable Overloads):** Same 4 interactive signatures as `SegmentedListItem`, using `ListItemDefaults.shapes()` and `ListItemDefaults.colors()` instead of segmented defaults. Classic `ListItem(headlineContent = ...)` is `@Deprecated` in `1.5.0`.
* **`ListItemDefaults` Verified Geometry & Tokens:**
  * `ListItemDefaults.SegmentedGap`: **`2.dp`** (vertical spacing between items inside a segmented group).
  * `ListItemDefaults.contentPadding`: `start = 16.dp`, `end = 16.dp`, `top = 10.dp`, `bottom = 10.dp` (internal horizontal spacing between slots = `12.dp`; vertical alignment switches to top-aligned above `72.dp` / `88.dp` 3-line breakpoint).
  * `ListItemDefaults.segmentedShapes(index: Int, count: Int, defaultShapes: ListItemShapes = shapes()): ListItemShapes`:
    * `defaultShapes` (`getDefaultListItemShapes`) resolves to: resting `shape = CornerExtraSmall` (`4.dp`), `selectedShape = CornerLarge` (`16.dp`), `pressedShape = CornerLarge` (`16.dp`), `focusedShape = CornerLarge` (`16.dp`), `hoveredShape = CornerMedium` (`12.dp`), `draggedShape = CornerLarge` (`16.dp`).
    * `segmentedShapes(index, count)` replaces the outer edge corners with `CornerLarge` (`16.dp`):
      * `count == 1`: all 4 corners = `16.dp`
      * `index == 0`: top corners = `16.dp`, bottom corners = `4.dp`
      * `index == count - 1`: top corners = `4.dp`, bottom corners = `16.dp`
      * middle items: all 4 corners = `4.dp`
    * **Shape morphing:** On press/selection, the item automatically animates its corners to `pressedShape` / `selectedShape` (`16.dp`) using `MaterialTheme.motionScheme`.
  * `ListItemDefaults.segmentedColors(...)` & `ListItemDefaults.colors(...)`:
    * **Verified Bytecode Fact:** In `material3:1.5.0`, `getDefaultSegmentedListItemColors` resolves `containerColor = ColorSchemeKeyTokens.Surface`, `contentColor = OnSurface`, `leading/trailing/overline/supporting = OnSurfaceVariant`, `selectedContainerColor = SecondaryContainer`, `selectedContent* = OnSecondaryContainer`, `disabledContainerColor = Surface`, `disabledContent* = OnSurface @ 0.38f`, `draggedContainerColor = TertiaryContainer`.
    * **Important:** Because the default `containerColor` is `Surface` (not `SurfaceContainerLowest` or `SurfaceBright`), callers rendering segmented cards on a `surfaceContainer` canvas must verify tonal contrast in dark and AMOLED themes and pass explicit `ListItemDefaults.segmentedColors(containerColor = ...)` where needed (see Section 2.1).
  * `ComposeMaterial3Flags.isExpressiveListItemHeightBasedOnTextLinesFixEnabled` exists in `1.5.0` for multi-line height calculation edge cases.

---

### 1.5 App Bars & Search (`AppBarKt`, `TopAppBarDefaults`, `SearchBarKt`, `SearchBarDefaults`)

* **Expressive Top App Bars (All Stable in `1.5.0`):**
  * `LargeFlexibleTopAppBar(title, modifier, subtitle, navigationIcon, actions, titleHorizontalAlignment, collapsedHeight, expandedHeight, windowInsets, colors, scrollBehavior)`
    * Verified heights (`TopAppBarDefaults`): `collapsedHeight = 64.dp`, `expandedHeight = 120.dp` without subtitle (`LargeFlexibleAppBarWithoutSubtitleExpandedHeight`) or `152.dp` with subtitle (`LargeFlexibleAppBarWithSubtitleExpandedHeight`).
  * `MediumFlexibleTopAppBar(title, modifier, subtitle, navigationIcon, actions, titleHorizontalAlignment, collapsedHeight, expandedHeight, windowInsets, colors, scrollBehavior)`
    * Verified heights: `collapsedHeight = 64.dp`, `expandedHeight = 112.dp` without subtitle (`MediumFlexibleAppBarWithoutSubtitleExpandedHeight`) or `136.dp` with subtitle (`MediumFlexibleAppBarWithSubtitleExpandedHeight`).
  * `TwoRowsTopAppBar(title: @Composable (expanded: Boolean) -> Unit, modifier, subtitle: @Composable (expanded: Boolean) -> Unit, navigationIcon, actions, titleHorizontalAlignment, collapsedHeight, expandedHeight, windowInsets, colors, scrollBehavior)` — lower-level primitive when expanded and collapsed title/subtitle composables need distinct styling or content.
  * `TopAppBar(title, subtitle, modifier, navigationIcon, actions, titleHorizontalAlignment, expandedHeight = 64.dp, windowInsets, colors, scrollBehavior, contentPadding)` — single-row top bar with optional subtitle.
  * Default colors (`TopAppBarDefaults.topAppBarColors()`): `containerColor = Surface`, `scrolledContainerColor = SurfaceContainer`, `navigationIconContentColor = OnSurface`, `titleContentColor = OnSurface`, `actionIconContentColor = OnSurfaceVariant`, `subtitleContentColor = OnSurfaceVariant`.
  * Scroll behaviors: `TopAppBarDefaults.exitUntilCollapsedScrollBehavior(state, canScroll, snapAnimationSpec, flingAnimationSpec)` (standard for Settings and About collapsing headers). In `1.5.0`, `pinnedScrollBehavior` and `enterAlwaysScrollBehavior` also accept `ScrollableState` directly.
* **Search Bar APIs (`SearchBarKt`, `SearchBarDefaults`):**
  * **`AppBarWithSearch(state, inputField, modifier, navigationIcon, actions, shape, colors, tonalElevation, shadowElevation, contentPadding, windowInsets, scrollBehavior)`** — **`@ExperimentalMaterial3Api`**. Replaces deprecated `TopSearchBar`. Designed for Settings hub top-level search with optional leading back/menu icon and trailing actions.
  * **`SearchBar(state, inputField, modifier, shape, colors, tonalElevation, shadowElevation)`** — **Stable**. Collapsed pill bar (`SearchBarTokens`: height `56.dp`, `CornerFull`, `containerColor = SurfaceContainerHigh`).
  * **`ExpandedFullScreenSearchBar(state, inputField, modifier, collapsedShape, colors, ..., content)`** and **`ExpandedFullScreenContainedSearchBar(...)`** — **Stable**. Full-screen search overlay with predictive back animation built into `SearchBarState` (`rememberSearchBarState()`).
  * **`ExpandedDockedSearchBar(...)`** and **`ExpandedDockedSearchBarWithGap(...)`** — **Stable**. Preferred on medium/expanded (tablet/two-pane) layouts so search results dock below the bar rather than taking over the entire screen.
  * **`SearchBarDefaults.InputField(textFieldState: TextFieldState, searchBarState: SearchBarState, onSearch, ...)`** — **Stable** (uses Foundation `TextFieldState`; older `String`-based `InputField(query, onQueryChange, ...)` is `@Deprecated`).

---

### 1.6 Controls, Interactive Components, Dialogs, and Sheets

* **Selection Controls:**
  * **`Switch`** (Stable; `SwitchTokens`): track `52.dp × 32.dp` (`CornerFull`), selected handle `24.dp`, unselected handle `16.dp` (or `24.dp` when `thumbContent` is provided), pressed handle `28.dp`, `SwitchDefaults.IconSize = 16.dp`. Active track = `primary`, active handle = `onPrimary`, active icon = `onPrimaryContainer`; inactive track = `surfaceContainerHighest` with `2.dp` `outline` border.
  * **`Checkbox`** (Stable): recalibrated in `1.5.0` to strictly match M3 dimensions (`ComposeMaterial3Flags.isCheckboxStylingFixEnabled`).
  * **`RadioButton`** (Stable): standard M3 radio indicator for single-select dialogs/sheets/rows.
  * **`Slider` / `VerticalSlider` / `RangeSlider`** (Stable; `SliderTokens`):
    * **Migration required in AkaRead:** `PreferenceComponents.kt` currently calls `@Deprecated Slider(value, onValueChange, valueRange)`. Migrate to **`val state = rememberSliderState(value, steps, valueRange)`** + **`Slider(state = state, onValueChange = { ... }, thumb = { ... }, track = { ... })`**.
    * Expressive dimensions (`SliderTokens`): track height `16.dp` (`CornerFull`), vertical bar handle `4.dp × 44.dp` (`2.dp` width when pressed/focused) with `6.dp` leading/trailing track gap, active track = `primary`, inactive track = `secondaryContainer`, stop indicators = `CornerFull`, value indicator = `inverseSurface`.
* **Expressive Button Groups, Toggle Buttons, Split Buttons, and Icon Buttons (All Stable):**
  * **`ButtonGroup(overflowIndicator, modifier, expandedRatio = 0.15f, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment, content: ButtonGroupScope.() -> Unit)`**:
    * **Standard Button Group:** Uses `ButtonGroup` DSL (`clickableItem`, `toggleableItem`, `customItem`) or `Modifier.animateWidth(interactionSource)` so pressing a button widens it by `expandedRatio` (`15%`) while compressing neighbors, with automatic overflow into `ButtonGroupDefaults.OverflowIndicator`.
    * **Connected Button Group:** There is **no** separate `ConnectedButtonGroup` composable in `material3:1.5.0`. Per `ButtonGroupDefaults` and [M3 Button Groups guidelines](https://m3.material.io/components/button-groups/guidelines), build connected groups with `Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween))` (`2.dp`) — or `ButtonGroup` with `expandedRatio = 0f` and `ConnectedSpaceBetween` — containing `ToggleButton` / `FilledTonalToggleButton` / `OutlinedToggleButton` / `ElevatedToggleButton` items styled with:
      * Leading: `ButtonGroupDefaults.connectedLeadingButtonShapes()` (outer `CornerFull`, inner `8.dp` `CornerValueSmall`, pressed inner `4.dp`, checked `CornerFull`)
      * Middle: `ButtonGroupDefaults.connectedMiddleButtonShapes()` (resting `8.dp` `ShapeDefaults.Small`, pressed `4.dp`, checked `CornerFull`)
      * Trailing: `ButtonGroupDefaults.connectedTrailingButtonShapes()` (inner `8.dp`, outer `CornerFull`, pressed inner `4.dp`, checked `CornerFull`)
    * **`ToggleButtonSize`** provides 5 height tiers (`ExtraSmall`, `Small = 40.dp`, `Medium`, `Large`, `ExtraLarge`) plus a dedicated `icon` slot.
  * **`SplitButtonLayout(leadingButton, trailingButton, modifier, spacing = SplitButtonDefaults.Spacing)`** (`2.dp` spacing): Combines `SplitButtonDefaults.LeadingButton` / `FilledLeadingButton` / `TonalLeadingButton` / `OutlinedLeadingButton` / `ElevatedLeadingButton` with matching `*TrailingButton` (5 container heights: `32.dp`, `40.dp`, `56.dp`, `96.dp`, `136.dp`; trailing icon rotates and morphs to `CornerFull` when checked/open).
  * **Expressive `Button` / `FilledTonalButton` / `OutlinedButton` / `ElevatedButton` / `TextButton`**: New stable overloads accept `shapes: ButtonShapes = ButtonDefaults.shapes()` (morphs from pill to rounded rectangle on press) and 5 container heights (`ExtraSmall`, default `Small`, `Medium`, `Large`, `ExtraLarge`).
  * **Expressive `IconButton` / `FilledIconButton` / `FilledTonalIconButton` / `OutlinedIconButton` & `*IconToggleButton`**: Accept `shapes = IconButtonDefaults.shapes()` / `toggleableShapes()`, with 5 size tiers (`ExtraSmall` `32.dp`, `Small` `40.dp`, `Medium` `56.dp`, `Large` `96.dp`, `ExtraLarge` `136.dp`) and `IconButtonWidthOption` (`Narrow`, `Uniform`, `Wide`).
* **Loading & Progress Indicators:**
  * **`LoadingIndicator` / `ContainedLoadingIndicator`** (`@ExperimentalMaterial3ExpressiveApi`; `LoadingIndicatorDefaults`): `48.dp × 48.dp` container, `38.dp` morphing indicator; default indeterminate polygon sequence is `[SoftBurst, Cookie9Sided, Pentagon, Pill, Sunny, Cookie4Sided, Oval]` and determinate is `[Circle, SoftBurst]`. Ideal for "Checking for updates" or Backup/restore activity.
  * **`LinearWavyProgressIndicator` / `CircularWavyProgressIndicator`** (Stable): Expressive wavy track for active determinate/indeterminate progress (e.g., **Backup** export/restore or cache clearing).
* **Dialogs & Sheets:**
  * **`AlertDialog` / `BasicAlertDialog`** (Stable; `DialogTokens`): `containerColor = SurfaceContainerHigh`, `shape = CornerExtraLarge` (`28.dp`), `iconColor = Secondary` (`24.dp`).
  * **`ModalBottomSheet`** (`@ExperimentalMaterial3Api`; `SheetBottomTokens`): `containerColor = SurfaceContainerLow`, `shape = CornerExtraLargeTop` (`28.dp` top corners), drag handle `32.dp × 4.dp` in `OnSurfaceVariant`. In `1.5.0`, `ModalBottomSheet` respects `MaterialTheme.motionScheme`, uses deterministic `PartiallyExpanded` anchor behavior, and deprecates `rememberModalBottomSheetState` in favor of `rememberSheetState(enabledValues, confirmValueChange, initialValue, ...)`.

### 1.7 Adaptive & Multi-Pane Layout APIs (`adaptive:1.3.0`)

* **`currentWindowAdaptiveInfo(supportLargeAndXLargeWidth: Boolean = false)`** (`androidx.compose.material3.adaptive.WindowAdaptiveInfoKt`, **Stable**, already available via `material3-adaptive-navigation-suite`): returns `WindowAdaptiveInfo(windowSizeClass, windowPosture)` backed by `androidx.window.core.layout.WindowSizeClass` (breakpoints: Compact `<600.dp`, Medium `600.dp..839.dp`, Expanded `840.dp..1199.dp`, Large `1200.dp..1599.dp`, ExtraLarge `≥1600.dp`).
* **`ListDetailPaneScaffold`** (`androidx.compose.material3.adaptive.layout`, `@ExperimentalMaterial3AdaptiveApi`) and **`rememberListDetailSceneStrategy`** (`androidx.compose.material3.adaptive.navigation3`, `@ExperimentalMaterial3AdaptiveApi`):
  * Directly integrates with AkaRead's `androidx.navigation3:navigation3-ui:1.2.2` stack to replace manual two-pane branching in `SettingsMainScreen` / `SettingsLayoutPolicy` (`TWO_PANE_MIN_WIDTH_DP = 600`) with posture-aware hinge avoidance, pane expansion drag handles, and predictive back.
  * **Action required before use:** Add explicit `androidx.compose.material3.adaptive:adaptive-layout`, `adaptive-navigation`, and `adaptive-navigation3` entries (managed by `compose-bom`) to `gradle/libs.versions.toml` and `app/build.gradle.kts`.

---

## 2. Material 3 Expressive Design Guidelines for Settings & About Screens

Guidelines below synthesize official [Material 3 specifications](https://m3.material.io/), [Compose Material3 1.5.0](https://developer.android.com/jetpack/androidx/releases/compose-material3), and AOSP Android 16–17 Expressive Settings source code in [`packages/SettingsLib/Spa`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/).

### 2.1 Surface Hierarchy & Color Roles (Light, Dark, AMOLED, and Monet)

Material 3 replaces shadow/overlay elevation with **tone-based surface container hierarchy** ([M3 Color Roles](https://m3.material.io/styles/color/roles)). Across AOSP Android 16+ Expressive Settings (`MaterialColors.kt`, `SettingsScaffold.kt`, `BaseLayout.kt`):

* **Screen Canvas:** `MaterialTheme.colorScheme.surfaceContainer` (`ColorScheme.settingsBackground` in AOSP `SettingsLib/Spa`). Keeps the scrolling backdrop slightly recessed so grouped setting cards pop clearly without drop shadows.
* **Top App Bar:** Matches canvas when unscrolled (`surfaceContainer`) and transitions smoothly on scroll (`scrolledContainerColor = surfaceContainer` or `surfaceContainerHigh` when using blur/haze or tonal separation) so the large header merges seamlessly into the canvas at rest.
* **Segmented Preference Card Containers:**
  * **AOSP Expressive Settings (`BaseLayout.kt`):** Uses `MaterialTheme.colorScheme.surfaceBright` for preference rows inside `Category` blocks. In standard M3 light and dark palettes (including Android 12+ Monet dynamic color), `surfaceBright` is intentionally brighter than `surfaceContainer` in *both* light mode (tone 98 vs. 94) and dark mode (tone 24 vs. 12), yielding consistent card-above-canvas contrast across modes.
  * **Alternative Light/Dark Pairing:** `surfaceContainerLowest` in light mode (pure `#FFFFFF` on `#E5ECF4` canvas) and `surfaceContainerHigh` / `surfaceBright` in dark mode.
  * **Critical AkaRead AMOLED (`ThemeOverlay.Tachiyomi.Amoled`) Edge Case:**
    In [`app/src/main/res/values/themes.xml`](../app/src/main/res/values/themes.xml#L106-L115) and [`colors.xml`](../app/src/main/res/values/colors.xml#L62-L65), AkaRead's AMOLED overlay sets:
    * `colorSurface = #000000`
    * `colorSurfaceContainer = #000000`
    * `colorSurfaceContainerLow = #000000`
    * `colorSurfaceContainerLowest = #000000`
    * `colorSurfaceContainerHigh = #0D0D0D`
    * `colorSurfaceContainerHighest = #1A1A1A`
    * `colorSurfaceBright` is **not overridden** by the AMOLED overlay (inheriting the base dark theme's `#353B35` / `#463536`, which breaks pure-black expectations).
    * **Consequence:** Using bare `ListItemDefaults.segmentedColors()` (which defaults to `containerColor = surface`) or `surfaceContainerLowest` on a `surfaceContainer` canvas renders **`#000000` on `#000000`**, erasing all segmented card boundaries in AMOLED mode.
    * **Recommended AkaRead Surface Token Policy:**
      1. Define a dedicated Settings surface role helper (or override `colorSurfaceBright` in `ThemeOverlay.Tachiyomi.Amoled` and every XML theme).
      2. **Light themes & Monet Light:** Canvas = `surfaceContainer`, Card = `surfaceContainerLowest` (or `surfaceBright`).
      3. **Dark themes & Monet Dark:** Canvas = `surfaceContainer` (or `surface`), Card = `surfaceBright` (or `surfaceContainerHigh` if `surfaceBright` is uncalibrated in a custom theme).
      4. **AMOLED Dark:** Canvas = `#000000` (`surface` / `surfaceContainer`), Card = `surfaceContainerHigh` (`#0D0D0D`) — optionally paired with a hairline `outlineVariant.copy(alpha = 0.25f)` border or `surfaceContainerHighest` (`#1A1A1A`) on pressed/focused states — preserving true-black background pixels while keeping segmented card geometry clearly visible.
* **Selected / Active States:** `secondaryContainer` fill + `onSecondaryContainer` text/icon (used automatically by `ListItemDefaults.segmentedColors()`, connected toggle buttons, and active pane selection in two-pane Settings).
* **Destructive Actions:** Always use `errorContainer` + `onErrorContainer` for destructive preference rows or tonal warning buttons (e.g., Clear **Chapter** Cache, Reset **Library** / Database, Clear **History**, Remove **Extension** Repo), and `error` + `onError` for the high-emphasis confirmation button inside the confirmation `AlertDialog`. Per [M3 Color Roles](https://m3.material.io/styles/color/roles), error roles remain static (red-hue) even under Monet dynamic color so danger semantics are never lost.

### 2.2 Expressive Typography Hierarchy

Per M3 Expressive typography principles and `TypeScaleTokens`:

| UI Element | Recommended Style | Color Role | Notes |
| --- | --- | --- | --- |
| Collapsing Screen Title (Expanded) | `headlineLargeEmphasized` (`32sp`, `Medium`) or `displaySmallEmphasized` | `onSurface` | Used in `LargeFlexibleTopAppBar` expanded state for Settings hub and About |
| Collapsing Screen Title (Collapsed) | `titleLargeEmphasized` (`22sp`, `Medium`) | `onSurface` | Smoothly interpolated by `LargeFlexibleTopAppBar` / `MediumFlexibleTopAppBar` |
| App Bar Subtitle (Optional) | `bodyMedium` (`14sp`, `Normal`) | `onSurfaceVariant` | E.g., version tag on About or summary count on sub-screens |
| Section / Category Label | `titleSmallEmphasized` (`14sp`, `Medium`/`Bold`) or `labelLargeEmphasized` | `primary` | Placed outside/above each segmented card group; `start = 16.dp` (aligned with card text) or `8.dp` inset per AOSP `Category.kt` (`top = 20.dp`, `bottom = 8.dp`) |
| Preference Row Title | `titleMedium` (`16sp`, `Medium`) or `bodyLargeEmphasized` | `onSurface` | Stronger scannability than baseline `bodyLarge` `Normal` |
| Preference Supporting Text / Value | `bodyMedium` (`14sp`, `Normal`) | `onSurfaceVariant` | Avoid truncating critical active preference values; allow multi-line wrap unless explicitly single-line |
| Overline / Badge / Version Pill | `labelMediumEmphasized` (`12sp`) | `onPrimaryContainer` / `onSecondaryContainer` | Used for release channel badges (`Stable`, `Beta`, `Dev`) |

### 2.3 Segmented List Geometry & Divider Elimination

Per [M3 Lists Guidelines & Specs](https://m3.material.io/components/lists/guidelines) and AOSP [`SettingsLib/Spa` `Category.kt` & `SettingsShape.kt`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/widget/ui/Category.kt):

* **Eliminate Horizontal Dividers Inside Groups:** M3 Expressive explicitly instructs: *"Use gaps for contained lists. Gaps leverage expressive shape and containment tactics. Limit dividers to uncontained or complex lists, only when a stronger visual separation is necessary."* Replace `HorizontalDivider` between preferences with **`2.dp` vertical gaps** (`ListItemDefaults.SegmentedGap` / AOSP `SettingsDimension.paddingTiny`).
* **Corner Geometry:**
  * **Single-item group (`count == 1`):** All 4 corners rounded with outer radius (`16.dp` via `ListItemDefaults.segmentedShapes(0, 1)`, or `20.dp` `MaterialTheme.shapes.largeIncreased` matching AOSP `SettingsShape.CornerMedium2` if passing custom outer shapes).
  * **Multi-item group (`count > 1`):**
    * First item (`index == 0`): top corners `16.dp` (or `20.dp`), bottom corners `4.dp` (`CornerExtraSmall`).
    * Middle items (`0 < index < count - 1`): all corners `4.dp`.
    * Last item (`index == count - 1`): top corners `4.dp`, bottom corners `16.dp` (or `20.dp`).
  * **Interactive Morphing:** On press/selection, `SegmentedListItem` springs the active row's corners to `16.dp` (`CornerLarge`), giving immediate tactile confirmation of which item in the stack was tapped.
* **Spacing & Padding:**
  * Group horizontal screen margin: `16.dp` (`SettingsDimension.paddingLarge`).
  * Gap between separate groups/sections: `16.dp`–`24.dp` (with category label sitting `8.dp` above its card group).
  * Internal row padding: `16.dp` horizontal, `10.dp`–`12.dp` vertical; minimum interactive height `56.dp` (single-line) or `72.dp` (AOSP `SettingsDimension.preferenceMinHeight` for expressive two-line settings rows).
  * **Alignment rule ([M3 Lists Guidelines](https://m3.material.io/components/lists/guidelines)):** Center-align leading/trailing controls for 1–2 line rows (`< 88.dp`), and switch to top-alignment for rows `≥ 88.dp` or `≥ 3` lines of text (handled automatically by `SegmentedListItem`'s default `verticalAlignment = ListItemDefaults.verticalAlignment()`).

### 2.4 Top-Level Settings Hub Patterns (Android 16+ Expressive Settings)

* **Collapsing Expressive Header + Integrated Search:**
  * Pair `LargeFlexibleTopAppBar` (title `"Settings"`, `exitUntilCollapsedScrollBehavior`) with a prominent full-pill `SearchBar` / `AppBarWithSearch` (`56.dp` height, `CircleShape`, `surfaceContainerHigh` fill) pinned or scrolling cleanly at the top of the Settings hub.
  * Tapping opens `ExpandedFullScreenSearchBar` (compact screens) or `ExpandedDockedSearchBar` (medium/expanded screens), searching AkaRead's existing `SettingsSearchHelper` index and deep-linking with the existing scroll-and-highlight effect (`rememberScrollToKeyEffect`).
* **Leading Icon Containers (Tonal Badges):**
  * On the top-level Settings hub (where each row opens a major section), place each `24.dp` icon inside a **`40.dp` circular (`CircleShape`) or `MaterialShapes` soft-square/squircle container** (`SettingsDimension.itemIconContainerSizeSmall = 40.dp`) tinted with a cohesive role (e.g., `primaryContainer`/`onPrimaryContainer`, `secondaryContainer`/`onSecondaryContainer`, or semantic per-group tonal containers inspired by Android 16 Expressive Settings).
  * Inside sub-settings screens, omit redundant icon containers on every preference row so controls (switches, sliders, current values) carry visual priority; reserve leading icons for top-level actions or warning rows.
* **Semantic Category Grouping for AkaRead Settings Hub:**
  Group related sub-screens into scannable segmented cards instead of one flat ungrouped list (matching `GLOSSARY.md` domain boundaries):
  1. *Personalization & Reading:* **General**, **Appearance**, **Reader** (and **Viewer** defaults)
  2. *Collection & Discovery:* **Library** (and **Categories** / **Release Schedule**), **Browse** (**Sources** & **Extensions**), **Tracking** (**Trackers**)
  3. *Storage & Protection:* **Downloads** (**Download Queue** & **Chapter Artifacts**), **Backup & Restore** (**Backup**), **Security**
  4. *System & Info:* **Advanced**, **About** (with version subtitle)
* **Adaptive Two-Pane Hub (`≥ 600.dp` / `≥ 840.dp`):**
  * Replace manual `SettingsLayoutPolicy` width math with `currentWindowAdaptiveInfo()` + `ListDetailPaneScaffold` (or `rememberListDetailSceneStrategy` with Navigation 3).
  * On expanded widths, keep the hub list pane on `surfaceContainer`, highlight the active destination row with `SegmentedListItem(selected = isSelected, ...)` (`secondaryContainer` + morphed `16.dp` corners), and render the detail pane inside a rounded (`24.dp`–`28.dp`) container without duplicating full-width long text lines (keep line lengths within M3's `40–60` ideal / `≤ 120` max characters guidance).

### 2.5 Preference Control Patterns

* **Switches with Dual-State Thumb Icons (AOSP Expressive Pattern):**
  * Follow AOSP [`SettingsLib/Spa` `Switch.kt`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/widget/ui/Switch.kt): supply `thumbContent` with `Icons.Rounded.Check` (`SwitchDefaults.IconSize = 16.dp`) when `checked == true` and optionally `Icons.Rounded.Close` when `checked == false`. This satisfies WCAG non-color state differentiation and ensures immediate glanceability in dark/AMOLED themes.
  * Make the entire `SegmentedListItem(checked = ..., onCheckedChange = ...)` toggleable (passing `onCheckedChange = null` or matching callback on the `Switch` with `clearAndSetSemantics` on the inner switch to avoid double TalkBack announcements).
  * For master screen-level toggles (e.g., enable Automatic **Backup**, enable App Lock in Security, enable **Download Queue** Wi-Fi-only gating), use a standalone full-pill/expressive prominent toggle card (`primaryContainer` when on, `surfaceContainerHighest` when off) matching AOSP `MainSwitchPreference`.
* **Connected Toggle Button Groups for 2–4 Option Enums:**
  * Replace modal single-choice dialogs for small, high-frequency enums (2–4 concise choices) with inline **Connected Button Groups** (`Row(Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween))` + `ToggleButton` / `FilledTonalToggleButton` + `connectedLeading/Middle/TrailingButtonShapes()`).
  * High-value AkaRead candidates:
    * **Theme Mode:** `System` / `Light` / `Dark`
    * **Reader** Default **Viewer** Mode: `Paged` / `Webtoon` / `Continuous` (or reading direction `LTR` / `RTL` / `Vertical`)
    * **Library** Display Mode: `Compact Grid` / `Comfortable` / `List`
    * **Download Queue** Format: `Directory` / `CBZ`
  * Keep labels short (1–2 words) or icon+short label; if options exceed 4 or have long descriptions, fall back to a `ModalBottomSheet` or `AlertDialog` with `SegmentedListItem(selected = ...)`.
* **Stateful Sliders with Live Value Readouts:**
  * Migrate `SliderPreferenceRow` to Compose `1.5.0` stateful `Slider(state = rememberSliderState(...), onValueChange = ...)` inside a segmented card item.
  * Pair the title row with a right-aligned tabular numeric pill (`labelLargeEmphasized` in `secondaryContainer` / `onSecondaryContainer`) and/or M3's `Label` tooltip above the vertical `4.dp × 44.dp` thumb during drag, with `steps` stop indicators for discrete settings (e.g., **Download Queue** concurrency, **Reader** tap-zone/margin sliders, **Library** grid columns).
* **Progressive Disclosure / Collapsible Sections:**
  * Gate dependent settings (e.g., AMOLED toggle visible only when Dark/System is active; **Backup** schedule frequency visible only when auto-backup is enabled) using `AnimatedVisibility` driven by `MaterialTheme.motionScheme.defaultSpatialSpec()` (expand/shrink) + `defaultEffectsSpec()` (fade).
  * When a conditional item appears or disappears inside a segmented card group, recompute `count` and `index` dynamically for `ListItemDefaults.segmentedShapes(index, count)` so bottom corners morph cleanly without clipped or square edges.
* **Dialogs vs. Bottom Sheets:**
  * **Use `AlertDialog`** (`28.dp` `CornerExtraLarge`, `surfaceContainerHigh`) for short confirmations, destructive actions (`error` confirm button), numeric/text input (`EditTextResetPreference` replacements), and brief 3–5 option single-choice lists.
  * **Use `ModalBottomSheet`** (`28.dp` top corners, `surfaceContainerLow`, `rememberSheetState`) for rich/scrollable pickers (multi-select **Category** rules, **Tracker** login/sync options, **Reader** **Viewer** configuration presets, release notes / "What's New" markdown changelog).

### 2.6 About Screen M3 Expressive Patterns

AkaRead's current [`AboutScreen.kt`](../app/src/main/java/app/akaread/ui/setting/compose/AboutScreen.kt) renders a flat list of plain text rows plus a bottom `FlowRow` of 7 icon buttons (several still pointing to upstream Mihon links). An M3 Expressive About screen structures these into four scannable zones:

1. **Expressive Hero Brand Header:**
   * Centered hero card or open header on `surfaceContainer` featuring AkaRead's app icon/glyph clipped inside an expressive **`MaterialShapes` polygon container** (e.g., `MaterialShapes.Cookie9Sided.toShape()` or `MaterialShapes.SoftBurst.toShape()` in `primaryContainer`, with optional gentle tap-triggered `Morph` between two presets like `Cookie9Sided` ↔ `Sunny` respecting reduced motion).
   * App name in `headlineLargeEmphasized` (`onSurface`), concise tagline in `bodyMedium` (`onSurfaceVariant`), and a **version + channel status pill** (`Surface(shape = CircleShape, color = secondaryContainer)` showing e.g. `v0.2.3 • Dev` or `v0.2.3 • Beta`). Tapping the version pill copies full debug/build diagnostics to clipboard with haptic + snackbar feedback.
2. **Expressive Primary Action Group:**
   * Directly below the hero header, place a compact **`ButtonGroup`** (or **`SplitButtonLayout`** where primary action = *Check for Updates* / *What's New* and trailing dropdown = *Copy Debug Info* / *View Release Notes* / *GitHub Releases*).
   * When `showCheckForUpdates` is active and checking, swap the button icon or show a `24.dp`–`38.dp` **`LoadingIndicator`** / **`ContainedLoadingIndicator`** (`@ExperimentalMaterial3ExpressiveApi`) rather than a generic spinner.
3. **Segmented Metadata & Legal Groups (`SegmentedListItem`):**
   * *Build & Release group:* What's New, Check for Updates (when `BuildConfig.INCLUDE_UPDATER`), Version (tap to copy), Build Time, Commit SHA (`BuildConfig.COMMIT_SHA`).
   * *Contribute & Legal group:* Help Translate, Translation Links, Open-Source Licenses (launches `OssLicensesMenuActivity` or Compose viewer).
4. **Community & Links Row:**
   * Render social/repository links inside a dedicated segmented card or centered expressive `ButtonGroup` of `FilledTonalIconButton`s (`IconButtonDefaults.shapes()`, `Medium` or `Small` `40.dp`–`48.dp` container with `TooltipBox` preserved) instead of uncontained plain icons, ensuring every link URL accurately reflects AkaRead's own repository and community channels.

---

### 2.7 Accessibility, Reduced Motion, Font Scaling, and Contrast Edge Cases

* **Reduced Motion (`ANIMATOR_DURATION_SCALE` / `MotionDurationScale`):**
  * Compose's Android `WindowRecomposer` automatically reads `Settings.Global.ANIMATOR_DURATION_SCALE` and exposes `MotionDurationScale` on the recomposer coroutine context (`0f` when *Settings → Accessibility → Remove animations* is enabled), which causes standard Compose animations to snap to end states.
  * **Important M3 Expressive Caveat:** Spring-based animations with overshoot (`MotionScheme.expressive()` `fastSpatialSpec` damping `0.6f`) and continuous polygon-morphing animations (`LoadingIndicator`, custom `Morph` hero badge) still merit explicit reduced-motion awareness:
    * Check `Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f` (or provide an in-app "Reduce animations" toggle).
    * When reduced motion is active, disable decorative hero `Morph` loops, fall back to `MotionScheme.standard()` (damping `0.9f`, near-zero overshoot) or instant snaps for non-essential shape morphs, and keep loading feedback communicated via live-region text / static progress state.
* **Touch Targets (`≥ 48.dp × 48.dp`):**
  * Required by [M3 Lists Accessibility](https://m3.material.io/components/lists/specs) and Android Accessibility Scanner. Note that `ButtonDefaults.ExtraSmallContainerHeight` (`32.dp`) and `IconButtonDefaults.smallContainerSize` (`40.dp`) rely on Compose's `LocalMinimumInteractiveComponentSize` (`48.dp`) padding expansion—ensure tight `ButtonGroup` / `FlowRow` layouts leave enough spacing or use `Small` (`40.dp` + `4.dp` touch padding) / `Medium` (`56.dp`) sizes so hit boxes never collide.
* **Semantic Grouping & TalkBack:**
  * Merge each preference row's title, summary, and trailing state (`Modifier.semantics(mergeDescendants = true) {}`, as in AOSP `BaseLayout.kt` and built into `SegmentedListItem(onClick/checked/selected)`).
  * Expose section headers with `Modifier.semantics { heading() }` so TalkBack users can jump between Settings groups with heading navigation.
  * Update host Activity/Window title when navigating between Settings screens (AOSP `SettingsScaffold.kt` `ActivityTitle`) so TalkBack announces screen changes accurately.
* **Dynamic Font Scaling (`≥ 200%` / Android 14+ Non-Linear Font Scaling):**
  * Never hardcode fixed `height(...)` on preference rows or `ButtonGroup` items—always use `heightIn(min = ...)` / `defaultMinSize(minHeight = ...)`.
  * Allow connected toggle button groups to wrap or fall back to a vertical `SegmentedListItem` single-select group when `LocalDensity.current.fontScale >= 1.5f` so labels never clip or ellipsize unreadably.
* **High Contrast & AMOLED Edge Cases:**
  * M3 dynamic color supports Android's user-controlled contrast levels (Standard, Medium, High; [M3 Color Roles](https://m3.material.io/styles/color/roles)). Never hardcode `Color.White`, `Color.Black`, or custom low-alpha tints on text/icons—always pair `surface*` with `onSurface` / `onSurfaceVariant`, `*Container` with `on*Container`, and `errorContainer` with `onErrorContainer` (minimum 4.5:1 text / 3:1 UI component contrast).
  * Verify `ThemeOverlay.Tachiyomi.Amoled` and all custom AkaRead themes (`FlatLime`, `MidnightDusk`, `Strawberry`, `Tako`, `TealSapphire`, `YinYang`, `Catppuccin`, `Nord`, `TokyoNight`, `Monochrome`, Monet) so `surfaceContainer` (canvas) and segmented card `containerColor` never collapse to identical hex values.

---

## 3. Summary of Verified Primary Sources

* **Resolved Gradle Cache & Bytecode Inspection (`composeBom = "2026.12.00"`):**
  * `androidx.compose.material3:material3-android:1.5.0` (`MaterialThemeKt`, `MotionScheme`, `Typography`, `Shapes`, `MaterialShapes`, `MaterialShapesKt`, `ListItemKt`, `ListItemDefaults`, `ListItemShapes`, `AppBarKt`, `TopAppBarDefaults`, `SearchBarKt`, `SearchBarDefaults`, `SwitchKt`, `SliderKt`, `ButtonGroupKt`, `ButtonGroupDefaults`, `ToggleButtonKt`, `ToggleButtonSize`, `SplitButtonKt`, `SplitButtonDefaults`, `ButtonKt`, `ButtonDefaults`, `IconButtonKt`, `IconButtonDefaults`, `LoadingIndicatorKt`, `LoadingIndicatorDefaults`, `WavyProgressIndicatorKt`, `AlertDialogKt`, `ModalBottomSheetKt`, `SheetDefaultsKt`, `ComposeMaterial3Flags`, and `androidx.compose.material3.tokens.*`)
  * `androidx.compose.material3.adaptive:adaptive:1.3.0`, `adaptive-layout:1.3.0`, `adaptive-navigation3:1.3.0`
  * `androidx.graphics:graphics-shapes-android:1.0.1`
* **Jetpack Compose Official Release Notes:**
  * [Compose Material3 1.5.0 Release Notes](https://developer.android.com/jetpack/androidx/releases/compose-material3#1.5.0)
* **Material Design 3 Official Specifications (`m3.material.io`):**
  * [Lists — Guidelines](https://m3.material.io/components/lists/guidelines) and [Lists — Specs](https://m3.material.io/components/lists/specs)
  * [Button Groups — Guidelines](https://m3.material.io/components/button-groups/guidelines)
  * [Color Roles](https://m3.material.io/styles/color/roles)
  * [Motion Physics System — Specs](https://m3.material.io/styles/motion/overview/specs)
  * [Shape — Overview & Principles](https://m3.material.io/styles/shape/overview-principles)
* **AOSP Android 16–17 Expressive Settings Source (`frameworks/base/packages/SettingsLib/Spa`):**
  * [`MaterialColors.kt`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/framework/theme/MaterialColors.kt) (`settingsBackground = surfaceContainer`)
  * [`SettingsDimension.kt`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/framework/theme/SettingsDimension.kt) (`paddingTiny = 2.dp`, `preferenceMinHeight = 72.dp`, `itemIconContainerSizeSmall = 40.dp`)
  * [`SettingsShape.kt`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/framework/theme/SettingsShape.kt) (`CornerExtraSmall = 4.dp`, `CornerMedium2 = 20.dp`)
  * [`Category.kt`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/widget/ui/Category.kt) (expressive grouped card clipping & `2.dp` spacing)
  * [`BaseLayout.kt`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/widget/preference/BaseLayout.kt) (`surfaceBright` row fill, `CornerExtraSmall`, `semantics(mergeDescendants = true)`)
  * [`Switch.kt`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/widget/ui/Switch.kt) (expressive `Check` / `Close` thumb icons at `SwitchDefaults.IconSize`)
  * [`SettingsScaffold.kt`](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/packages/SettingsLib/Spa/spa/src/com/android/settingslib/spa/widget/scaffold/SettingsScaffold.kt) (`exitUntilCollapsedScrollBehavior`, `ActivityTitle` TalkBack sync)
* **AkaRead Repository Files Inspected:**
  * [`gradle/libs.versions.toml`](../gradle/libs.versions.toml), [`app/build.gradle.kts`](../app/build.gradle.kts), [`build-logic/convention/src/main/kotlin/AndroidComposeConventionPlugin.kt`](../build-logic/convention/src/main/kotlin/AndroidComposeConventionPlugin.kt)
  * [`app/src/main/java/app/akaread/util/compose/ComposeTheme.kt`](../app/src/main/java/app/akaread/util/compose/ComposeTheme.kt), [`app/src/main/res/values/themes.xml`](../app/src/main/res/values/themes.xml), [`app/src/main/res/values/colors.xml`](../app/src/main/res/values/colors.xml)
  * [`app/src/main/java/app/akaread/ui/setting/compose/SettingsMainScreen.kt`](../app/src/main/java/app/akaread/ui/setting/compose/SettingsMainScreen.kt), [`PreferenceComponents.kt`](../app/src/main/java/app/akaread/ui/setting/compose/PreferenceComponents.kt), [`AboutScreen.kt`](../app/src/main/java/app/akaread/ui/setting/compose/AboutScreen.kt), [`SettingsLayoutPolicy.kt`](../app/src/main/java/app/akaread/ui/setting/SettingsLayoutPolicy.kt)
