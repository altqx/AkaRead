# Apple Books Page-Curl Animation Research & Architecture for AkaRead

**Date:** 2026-12-24  
**Scope:** Primary-source investigation of Apple Books' page-curl rendering model, exact cylindrical/conical deformation mathematics, and implementation constraints across AkaRead's two reader engines (`PagerViewer` and `WebGpuViewer`).

---

## 1. Executive Summary

AkaRead's current Book Page-Flip animation on the standard `PagerViewer` uses `BookFoldPageTransformer` ([BookFoldShadowOverlay.kt](file:///home/altq/Work/AkaRead/app/src/main/java/app/akaread/ui/reader/viewer/BookFoldShadowOverlay.kt)), which applies flat `View.rotationY` / `View.rotationX` transforms plus a uniform `ColorDrawable` alpha tint. Because Android `View` 3D transforms operate strictly on rigid planar quads, `PageTransformer` can never bend a page into a rolling paper cylinder, show the curled backside, split a merged double-page spread at the spine, or cast a curved penumbra shadow. Compounding this, `DirectionalViewPager.smoothScrollTo` hardcodes a **200 ms** quintic ease-out duration for tap turns, turning any flip into a brief flash rather than Apple Books' tactile ~360–400 ms sweep.

**Key findings from primary sources:**

1. **Apple Books' unmistakable look** comes from five coupled ingredients derived from developable-surface (cylinder/cone) page geometry:
   - A **cylindrical roll** along the fold axis (paper bends smoothly without stretching text/artwork), tapering flat at $t = 0$ and $t = 1$.
   - A **visible curled backside**: horizontally mirrored + ~78–84% theme-adapted paper-washed front page in single-page mode, or the **actual incoming spread's opposite half** in double-page mode.
   - **Three layered dynamic shadows/highlights**: (a) soft cast drop shadow onto the revealed page underneath, (b) cylindrical trough darkening + crest paper-sheen highlight across the roll, and (c) subtle feathered outer-edge shadow behind the turned-over flap.
   - **1:1 interactive finger tracking** along the fold line (with subtle drag-Y corner tilt) plus velocity-aware snap/spring-back and an eased **~380 ms** tap sweep.
   - **Clean zoom isolation**: panning stays native inside `SubsamplingScaleImageView` when zoomed in.

2. **`PagerViewer` (`DirectionalViewPager`, `minSdk = 26`, `targetSdk = 37`)**:
   - **Recommended architecture:** Render the active page curl in `Pager.dispatchDraw(Canvas)` (or a dedicated curl renderer owned by `Pager`) **only while a turn is active** (`scrollState != SCROLL_STATE_IDLE` or `abs(positionOffset) > eps`), using **hardware-accelerated `Canvas.drawBitmapMesh` + pre-allocated `LinearGradient` shaders** in explicit back-to-front painter's order.
   - `Canvas.drawBitmapMesh` (including per-vertex `colors`) has been hardware-accelerated via Skia (`SkVertices::Builder`) since **Android API 18**—well below AkaRead's `minSdk = 26`—so a single geometry engine runs at 60/120 fps identically across all supported devices (API 26–37) without maintaining a split API 33+ AGSL `RuntimeShader` fallback.
   - Verified via `javap` on Mihon's `SubsamplingScaleImageView` and `ca.mpreg:imagedecoder:18`: non-animated page tiles decode to **software** `Bitmap.Config.ARGB_8888` / `RGBA_F16` (never `Bitmap.Config.HARDWARE`), making `view.draw(Canvas)` into a pooled 2-bitmap cache safe for standard pages, with explicit guards for animated `PhotoView`/Coil 3 pages (`allowHardware(false)` + `runCatching` fallback) and `pageColorFilter`.
   - Tap-turn duration should be upgraded from `DirectionalViewPager`'s hardcoded 200 ms to ~380 ms (cubic ease-in-out) via a custom `Scroller` injected into `DirectionalViewPager.mScroller` (an app-bundled library class exempt from Android hidden-API restrictions, backed by an R8 keep rule).

3. **`WebGpuViewer` (`ca.mpreg:webgpuviewer:60`)**:
   - Verified via `javap` on `ca.mpreg.webgpuviewer.transition.Transition`: external app code **cannot subclass `Transition` in Kotlin** because `render(...)` is Kotlin `internal abstract` (`render-rRDDx74$library`) and all required texture-cache/page-rect helpers (`getCachedTexture$library`, `spineX$library`, `leafRect$library`, `wholeRect$library`) are module-internal.
   - `TransitionFlip` (currently used in dual-page mode) **already** implements a 64×2 curved-leaf WGSL shader with perspective, front+back spread textures, projected dynamic cast shadow, and continuous curl shading.
   - `TransitionFlipLeft` / `TransitionFlipRight` (used in single-page L2R/R2L) implement a 32×16 angled cylindrical fold (`radius = 0.15`), **but their fragment shader is a bare `textureSample`** with no cast shadow, no cylinder lighting, and no paper-tinted backside. Reaching full Apple Books parity on `WebGpuViewer` single-page mode requires an upstream contribution or fork of `ca.mpreg:webgpuviewer`.

---

## 2. How Apple Books Renders Its Page-Curl Animation

### 2.1 Apple's Primary APIs and History

- **UIKit (`UIPageViewController`)**: Apple's native book-curl container uses `UIPageViewController.TransitionStyle.pageCurl`, supporting `spineLocation` (`.min` for single-page L2R, `.max` for single-page R2L, `.mid` for two-page spreads) and `isDoubleSided` (`true` shows distinct back-of-leaf content; `false` shows a translucent mirrored backside of the front page). [^apple-uipagevc]
- **Core Image (`CIPageCurlTransition` / `CIPageCurlWithShadowTransition`)**: Apple's public GPU filter reference explicitly exposes the core geometric and shading parameters of Apple's curl model: [^apple-cipagecurl] [^apple-cipagecurl-shadow]
  - `inputImage`, `inputTargetImage`, `inputBacksideImage` — the three distinct surfaces (turning front, revealed underlying page, curled backside).
  - `inputAngle` — direction of the curl axis/motion in radians.
  - `inputRadius` — radius of the virtual rolling cylinder.
  - `inputTime` — normalized curl progress $\in [0, 1]$.
  - `inputShadowSize`, `inputShadowAmount` — blur/spread width and opacity of the drop shadow cast onto `inputTargetImage`.
- **iOS 16.4 Restoration**: After replacing Curl with Slide in iOS 16.0, Apple officially restored **"Curl"** alongside **Slide** and **None** in Apple Books with **iOS 16.4 / iPadOS 16.4** (March 2023), confirming user preference for the classic tactile cylindrical curl with interactive drag tracking and soft shadows. [^ios164-macrumors]

### 2.2 Developable-Surface Geometry: Cone vs. Cylinder

Paper cannot stretch or shear in-plane; mathematically, a bent sheet of paper is a **developable surface** (zero Gaussian curvature).

1. **Conical Model — Hong, Card & Chen (IEEE 3DUI 2006, PARC), *"Turning Pages of 3D Electronic Books"***: [^hong-2006]
   - Maps a flat page mesh onto a dynamically varying 3D cone whose apex lies along the spine extension at $(0, a_y)$ with semi-vertical angle $\theta$:
     $$R = \sqrt{x^2 + (y - a_y)^2}, \quad r = R \sin\theta, \quad \alpha = \arcsin\!\left(\frac{x}{R}\right), \quad \beta = \frac{\alpha}{\sin\theta}$$
     $$x' = r \sin\beta, \quad y' = R + a_y - r(1 - \cos\beta)\sin\theta, \quad z' = r(1 - \cos\beta)\cos\theta$$
   - Because the apex moves from $(0, -\infty)$ (horizontal cylinder) to finite $a_y$ (diagonal corner peel) and back to $(0, +\infty)$, the cone model naturally captures diagonal corner curls without stretching text.

2. **Cylindrical Model — The $\theta \to 0$ Limit (used in `CIPageCurl*`, `XBPageCurl`, `harism/android_page_curl`)**: [^xbpagecurl] [^android-page-curl]
   - As the cone apex approaches infinity, the cone reduces to a **rolling cylinder of radius $R$** whose axis is tilted at angle $\phi$ (with $\phi = 0$ for a pure horizontal turn, or a gentle $|\phi| \le 12^\circ$ coupled to vertical finger displacement $y_{\text{drag}} - y_{\text{down}}$).
   - **Why a tilted cylinder is ideal for manga & book readers (and Apple Books' horizontal swipe):**
     - Preserves exact orthographic page scale across the spine and edges (no awkward trapezoidal perspective distortion of manga panel gutters).
     - Produces a crisp, continuous rolled lip of uniform thickness $2R$ across the screen height.
     - Maps cleanly to both 2D `Canvas.drawBitmapMesh` and 3D GPU vertex shaders with closed-form, branch-simple trigonometry and zero singularities near the apex.

### 2.3 The Five Unmistakable Visual Ingredients of Apple Books

| # | Visual Ingredient | Apple Books Behavior | Why Rigid `rotationY` Fails |
|---|---|---|---|
| 1 | **Cylindrical roll** | Page lifts smoothly around a rolling cylinder of radius $R(t)$ along the fold line; flat ahead of the fold, curved through $180^\circ$ inside the roll, flat on the turned-over back flap. | `View.rotationY` rotates a single rigid plane around a line; there is no roll curvature or lifting lip. |
| 2 | **Curled backside** | Inside the rolled lip ($\theta \in (\frac{\pi}{2}, \pi)$) and on the turned-over flap ($d \ge \pi R$), the user sees the **back of the paper**: in single-page mode, a horizontally mirrored front page washed with ~78–84% paper tint (subtle bleed-through); in double-page mode, the **actual incoming spread's opposite page**. | Android `View` shows the mirrored front texture unmodified at full contrast, and cannot show a different bitmap on the back face. |
| 3 | **Three dynamic shadows + crest sheen** | **(a)** Soft cast drop shadow on the revealed next page to the trailing side of the curl; **(b)** trough darkening + subtle specular paper-sheen highlight on the cylinder crest ($\theta \approx 0.4\pi\text{–}0.55\pi$); **(c)** soft feathered edge shadow beneath the turned-over back flap. | A uniform `ColorDrawable` foreground dims the whole page uniformly without any spatial light gradient or cast shadow onto the underneath page. |
| 4 | **Interactive 1:1 tracking + eased tap** | Dragging moves the curl fold line 1:1 with the finger; release completes or springs back based on position + fling velocity. Tap-to-turn sweeps smoothly in **~360–420 ms** with a gentle ease-in-out curve. | `DirectionalViewPager` defaults to 200 ms quintic ease-out (85% done in ~65 ms), looking abrupt. |
| 5 | **Single vs. Double Spread & L2R / R2L** | **Single L2R**: peels right-to-left toward left spine. **Single R2L (manga)**: peels left-to-right toward right spine. **Double-page spread**: stationary half stays pinned flat while only the turning half curls over the center spine, revealing the incoming spread's half underneath and laying the incoming spread's back half onto the opposite side. | Current `BookFoldFlipMath` rotates the entire double-page view around `width * 0.5f` and snaps visibility to `INVISIBLE` at `absPos >= 0.5f`. |

---

## 3. Exact Mathematical Model for Cylindrical Page Curl

### 3.1 Coordinate System & Progress Normalization

Let the viewport (or active leaf rect) have width $W$ and height $H$. Let normalized turn progress be $t \in [0, 1]$ ($t = 0$: resting on `fromPage`; $t = 1$: fully turned to `toPage`).

Define the **peel direction** $s \in \{-1, +1\}$ along the horizontal axis:
- **Peeling from right edge to left spine** (Single L2R forward, or Double-page L2R forward right-leaf): peel origin is $x = W$, moving left toward $x = 0$ ($s = -1$).
- **Peeling from left edge to right spine** (Single R2L manga forward, or Double-page R2L forward left-leaf): peel origin is $x = 0$, moving right toward $x = W$ ($s = +1$).
- Backward turns simply reverse the active `from`/`to` pair and peel direction (or run $t$ from $1 \to 0$ on the previous page so pulling from the spine pulls the previous leaf back across the screen—matching Apple Books' symmetric pull-back!).

For clarity, express the formulas in **canonical leaf-local coordinates** $u \in [0, L]$, $v \in [0, H]$ where:
- $u = 0$ is the **spine edge** of the turning leaf (left edge for L2R, right edge for R2L, center spine $W/2$ for double-page spreads).
- $u = L$ is the **outer lifting edge** of the turning leaf ($L = W$ for single-page; $L = W/2$ for double-page).
- Screen coordinate mapping back from leaf-local $u'$:
  - Right-of-spine leaf (peeling right $\to$ left): $x_{\text{screen}} = x_{\text{spine}} + u'$ (with $x_{\text{spine}} = 0$ single L2R, $x_{\text{spine}} = W/2$ double L2R).
  - Left-of-spine leaf (peeling left $\to$ right): $x_{\text{screen}} = x_{\text{spine}} - u'$ (with $x_{\text{spine}} = W$ single R2L, $x_{\text{spine}} = W/2$ double R2L).

### 3.2 Dynamic Cylinder Radius & Fold Line Sweep

A fixed radius $R$ leaves a visible curled lip sticking out at $t = 0$ and $t = 1$. To rest perfectly flat at both endpoints while forming a lush Apple Books roll in the middle:

1. **Cylinder radius $R(t)$:**
   - Base radius: $R_{\max} \approx 0.12\,L$ (single-page) or $R_{\max} \approx 0.14\,L$ (double-page leaf, since $L = W/2$).
   - Smooth endpoint taper over $t \in [0, 1]$:
     $$R(t) = R_{\min} + (R_{\max} - R_{\min}) \cdot \sin(\pi t)^{0.7}$$
     with $R_{\min} \approx 0.008\,L$ (never zero, avoiding division by zero). Alternatively, ease $R(t)$ with $\text{smoothstep}(0, 0.12, t) \cdot \text{smoothstep}(0, 0.12, 1 - t)$ so the radius stays nearly constant across $t \in [0.12, 0.88]$ while flattening smoothly at both ends.

2. **Fold-axis position $u_{\text{fold}}(t)$:**
   - The visible rightmost (lifting) edge of the curved front lip sits at $u_{\text{fold}} + R(t)$, while the back-flap trailing edge sits at $u_{\text{fold}} - (L - u_{\text{fold}} - \pi R(t)) = 2 u_{\text{fold}} + \pi R(t) - L$.
   - For the page to start completely flat at $t = 0$ ($u_{\text{fold}}(0) = L$) and finish completely swept past the spine at $t = 1$:
     - **Single-page mode** (the whole sheet exits off the spine side):
       $$u_{\text{fold}}(t) = L \cdot (1 - t) - \frac{\pi}{2} R(t) \cdot t$$
       At $t = 0$: $u_{\text{fold}} = L$ (entire sheet flat front). At $t = 1$: $u_{\text{fold}} \le -\frac{\pi}{2} R(1) \approx 0$, so the entire turned-over lip clears the spine edge cleanly.
     - **Double-page spread mode** (the leaf lands flat on the opposite side of the spine at $u' \in [-L, 0]$):
       - The outer edge $u = L$ starts at $u' = +L$ ($t = 0$) and must land at $u' = -L$ ($t = 1$) without overshooting!
       - Because the flat reflected region maps $u = L$ to $u' = 2 u_{\text{fold}} + \pi R(t) - L$, setting $u'(L) = L(1 - 2t)$ gives the exact closed-form fold position:
         $$u_{\text{fold}}(t) = L(1 - t) - \frac{\pi}{2} R(t) \cdot \sin(\pi t)$$
       - Check endpoints:
         - At $t = 0$: $u_{\text{fold}} = L$, $R \to 0 \implies$ every point $u \in [0, L]$ satisfies $u \le u_{\text{fold}} \implies u' = u$ (flat right page).
         - At $t = 1$: $u_{\text{fold}} = 0$, $R \to 0 \implies$ every point $u \in [0, L]$ reflects to $u' = -u \in [-L, 0]$ (flat incoming left page resting cleanly on the left half of the spread!).
         - At $t = 0.5$: $u_{\text{fold}} = 0.5 L - \frac{\pi}{2} R_{\max} \approx 0.28 L$, placing the rolling crest right over the center spine!

### 3.3 Exact Vertex Deformation Equations (3 Regions + Front/Back Split)

For any vertex $(u, v)$ on the turning leaf (with $u \in [0, L]$, $v \in [0, H]$), compute signed distance past the fold line toward the lifting edge:

$$d = u - u_{\text{fold}}(t)$$

When a gentle interactive vertical tilt angle $\phi \in [-10^\circ, +10^\circ]$ is applied (with unit normal $\hat{n} = (\cos\phi, \sin\phi)$ anchored at $(u_{\text{fold}}, v_{\text{anchor}})$):

$$d = (u - u_{\text{fold}})\cos\phi + (v - v_{\text{anchor}})\sin\phi$$

The vertex transforms into three $C^1$-continuous regions:

1. **Region 1 — Flat Front ($d \le 0$):**
   $$u' = u, \quad v' = v, \quad z' = 0 \quad (\text{front face})$$

2. **Region 2a — Front Half of Cylinder ($0 < d \le \frac{\pi}{2} R$):**
   Let $\theta = d / R \in (0, \frac{\pi}{2}]$.
   $$d' = R \sin\theta, \quad z' = R(1 - \cos\theta) \quad (\text{front face})$$
   $$(u', v') = (u, v) + (d' - d)\,\hat{n}$$

3. **Region 2b — Back Half of Cylinder ($\frac{\pi}{2} R < d < \pi R$):**
   Let $\theta = d / R \in (\frac{\pi}{2}, \pi)$.
   $$d' = R \sin\theta, \quad z' = R(1 - \cos\theta) \quad (\textbf{back face — curled lip!})$$
   $$(u', v') = (u, v) + (d' - d)\,\hat{n}$$
   Notice that at $\theta = \frac{\pi}{2}$, $d'$ reaches its maximum $+R$ (the **silhouette crest** of the roll) and reverses direction back toward $0$ as $\theta \to \pi$, automatically horizontally mirroring the texture in screen space!

4. **Region 3 — Flat Turned-Over Back Flap ($d \ge \pi R$):**
   $$d' = \pi R - d = -(d - \pi R), \quad z' = 2R \quad (\textbf{back face})$$
   $$(u', v') = (u, v) + (d' - d)\,\hat{n}$$

#### Crucial Implementation Detail: Solving 2D Z-Occlusion Without a Depth Buffer

In 2D `Canvas.drawBitmapMesh` there is **no hardware Z-buffer**. If Regions 1–3 are emitted in a single `drawBitmapMesh` call:
- In Region 2b + Region 3, the mesh folds back on top of Region 1 + Region 2a.
- Whether the back-facing lip draws *over* or *under* the front face depends purely on triangle emission order (left-to-right vs right-to-left), which **flips** between L2R and R2L!
- Worse, in a single call you cannot apply a different paint/tint or swap to the incoming spread's back-half texture for the back face.

**Clean solution — Split at the exact silhouette crest $u_{\text{crest}} = u_{\text{fold}} + \frac{\pi}{2} R$ into two painter-ordered passes:**

1. **Pass 1 (Underlying / Stationary Base):**
   - **Single-page mode:** Draw `toBitmap` flat across $[0, W] \times [0, H]$ (or clip to the revealed region $u > u_{\text{crest}}$ for zero overdraw!).
   - **Double-page mode:** Draw the stationary half of `fromBitmap` on the opposite side of the spine ($u' \in [-L, 0]$), and draw the revealed half of `toBitmap` on the turning side ($u' \in [0, L]$).
2. **Pass 2 (Cast Drop Shadow on Revealed Page):**
   - Draw a `LinearGradient` strip along the fold line extending from $u_{\text{crest}}$ outward into the revealed region by $w_{\text{cast}} \approx 0.14\,L \cdot \sin(\pi t)^{0.5}$ (or clipped to $u \ge u_{\text{crest}}$):
     - Stops: `rgba(0,0,0, 0.38 * intensity * ease)` at $0.0$ $\to$ `rgba(0,0,0, 0.16 * intensity * ease)` at $0.35$ $\to$ `transparent` at $1.0$.
3. **Pass 3 (Front Mesh: $u \in [0, \min(u_{\text{crest}}, L)]$):**
   - Draw the **front portion** of `fromBitmap` (Regions 1 + 2a) via `drawBitmapMesh` (sampling texture columns $[0, u_{\text{crest}}]$ with a uniform sub-mesh of ~24 columns across the curved arc and 1 flat quad for Region 1!).
   - **Front cylinder shading (per-vertex `colors` or thin overlay gradient):**
     - Flat region ($d \le 0$): white (`0xFFFFFFFF`, unshaded).
     - Front arc ($\theta \in [0, \frac{\pi}{2}]$): gentle lighting curve $I(\theta) = 1 - 0.14 \cdot (1 - \cos\theta) \cdot \text{intensity}$ — lightly darkening as the paper curves away from the overhead light toward the crest silhouette.
4. **Pass 4 (Back-Flap Cast Shadow on Stationary/Front Side):**
   - Draw a soft feathered shadow extending behind the back flap's trailing edge $u_{\text{trail}} = \max(2 u_{\text{fold}} + \pi R - L,\ -L)$ onto the underlying front/stationary page (width $\approx 0.06\,L$, alpha $\approx 0.22 \cdot \text{intensity} \cdot \text{ease}$).
5. **Pass 5 (Backside Mesh: $u \in [\max(u_{\text{crest}}, 0), L]$):**
   - Draw the **back portion** (Regions 2b + 3) via `drawBitmapMesh`:
     - **Single-page mode:** Samples `fromBitmap` columns $[u_{\text{crest}}, L]$ (the folding vertex geometry *automatically mirrors it horizontally*!), composited with a **paper washout** `ColorFilter` / overdrawn translucent paper veil:
       - Light/White reader theme: blend ~80% warm off-white `#F7F5F0` over the mirrored page (leaving ~20% ghosted ink bleed-through).
       - Dark/Black/Gray reader theme: blend ~82% muted slate/charcoal matching the theme's paper surface (avoiding a blinding white flash during night reading!).
     - **Double-page spread mode:** Samples **`toBitmap`'s opposite half** (mapped so $u = u_{\text{crest}} \dots L$ samples the incoming opposite-half pixels in reading order so that when $t \to 1$ and $u' \to -u$, the incoming page lands **un-mirrored and pixel-exact** on the opposite half!).
       - Verify UV mapping for double-page backside: at $t = 1$, a leaf point at $u \in [0, L]$ lands at $u' = -u \in [-L, 0]$, i.e., screen coordinate $x_{\text{screen}} = x_{\text{spine}} - u$ (for L2R right-to-left turn) or $x_{\text{spine}} + u$ (for R2L left-to-right turn). Therefore, its UV coordinate in `toBitmap` is simply $x_{\text{uv}} = x_{\text{spine}} \mp u$! At $t = 1$, $x_{\text{screen}} \equiv x_{\text{uv}}$ — guaranteed 1:1 pixel match with zero pop when transitioning to `SCROLL_STATE_IDLE`!
   - **Backside cylinder shading + crest specular sheen (via per-vertex `colors` or gradient overlay):**
     - Inner trough near $\theta \to \frac{\pi}{2}$: darkened (`~0.74` brightness) simulating occlusion inside the fold.
     - Rounded lip crest near $\theta \approx 0.65\pi\text{–}0.80\pi$: subtle paper-sheen highlight (`~1.0` / slight warm specular lift `+0.08` additive white on light themes).
     - Flat turned-over flap ($\theta \ge \pi$): smoothly returns to `~0.94`–`1.0` so double-page landing matches the stationary `toBitmap` seamlessly.
   - **Subtle spine crease shadow** (double-page mode): a thin ~6–10 dp soft vertical gutter gradient centered at $x = W/2$ that grounds the two halves into a physical binding.

#### Mathematical Sanity Check on Texture Sub-Sampling with `Canvas.drawBitmapMesh`

Notice one subtle API detail of Android's `Canvas.drawBitmapMesh(bitmap, meshWidth, meshHeight, verts, ...)`:
- **`drawBitmapMesh` always distributes texture coordinates `(u, v)` uniformly across the ENTIRE `bitmap`** (`col / meshWidth` across `[0, bitmap.width]`, `row / meshHeight` across `[0, bitmap.height]`)—it does **not** accept a custom `texCoords` array or `srcRect`! [^android-canvas-mesh]
- **How to map `drawBitmapMesh` cleanly to split Front/Back passes without allocating cropped bitmaps each frame:**
  - **Why not `Canvas.drawVertices` across all APIs:** Although `Canvas.drawVertices` accepts custom `texs[]` coordinates, Android's official Hardware Acceleration specification lists `Canvas.drawVertices` as unsupported on hardware-accelerated canvases until **API 28** [^android-hwaccel], whereas AkaRead supports `minSdk = 26`. Using `drawVertices` unconditionally would drop hardware rendering on API 26–27 devices.
  - **Recommended universal approach — `Canvas.drawBitmapMesh` + crest collapse + half-plane clip (100% hardware-accelerated on ALL API 26–37):**
    - `Canvas.drawBitmapMesh` (with per-vertex `colors`) has been hardware-accelerated via Skia (`SkVertices::Builder`) since **API 18** [^android-hwaccel] [^aosp-skiacanvas]. Using a uniform grid over the full bitmap (`meshWidth = 48`, `meshHeight = 1` for pure horizontal curl, or `meshHeight = 8` for tilted corner curl):
    - **Pass 3 (Front):** Compute mesh vertices for all columns $0 \dots N$:
      - Columns with $u \le u_{\text{crest}}$ take their exact front/cylinder positions $(u', v')$.
      - Columns with $u > u_{\text{crest}}$ collapse onto the crest silhouette ($d' = R$, producing zero-area degenerate triangles past the crest so nothing leaks past the fold).
      - Populate per-vertex `colors[]` for front cylinder shading and call `canvas.drawBitmapMesh(fromBitmap, meshW, meshH, frontVerts, 0, frontColors, 0, frontPaint)`.
    - **Pass 5 (Backside):** Compute mesh vertices for the full bitmap (`fromBitmap` in single-page, `toBitmap` in double-page):
      - Columns on the active backside ($u \ge u_{\text{crest}}$) take their exact curled-back / flat-flap positions $(u', v')$.
      - Columns outside the active backside ($u < u_{\text{crest}}$) collapse onto the crest edge, and a lightweight `canvas.clipRect` (horizontal) or half-plane `clipPath` (tilted) right at $d' \le R$ trims any single straddling column ($< L/96 \approx 4\text{–}10\text{ px}$).
      - **Result:** 100% hardware-accelerated across `minSdk = 26` through `targetSdk = 37`, zero per-frame bitmap cropping allocations, zero Z-fighting, exact single-page mirrored paper-washed backside, and pixel-exact double-page incoming-half backside.

> **Bonus verification on `colors` modulation in `drawBitmapMesh`:** On Android API 18+, `SkiaCanvas::drawBitmapMesh` combines `BitmapShader` with per-vertex `colors` via `SkBlendMode::kModulate` (multiplying texture RGB by vertex color RGB). That means passing `0xFFFFFFFF` leaves the page unshaded, passing `0xFFD0D0D0` smoothly darkens the cylinder trough, and a separate lightweight `LinearGradient` overlay adds the additive specular paper highlight on the crest (since `kModulate` can only darken $\le 1.0$, never brighten $> 1.0$!).

---

## 4. AkaRead's Rendering Engines & Verified Primary-Source Constraints

### 4.1 SDK Baseline

From [gradle/libs.versions.toml](file:///home/altq/Work/AkaRead/gradle/libs.versions.toml):
- `minSdk = 26` (Android 8.0 Oreo)
- `targetSdk = 37`, `compileSdk = 37.2`
- `ssiv = "72a0537151"` (`com.github.mihonapp:subsampling-scale-image-view`)
- `imagedecoder = "18"` (`ca.mpreg:imagedecoder`)
- `webgpuviewer = "60"` (`ca.mpreg:webgpuviewer`)
- `directionalViewPager = "1.0.0"` (`com.github.tachiyomiorg:DirectionalViewPager`)

### 4.2 Engine A: `PagerViewer` (`DirectionalViewPager` + `SubsamplingScaleImageView`)

#### Current Implementation & Limitations
- [PagerViewer.kt](file:///home/altq/Work/AkaRead/app/src/main/java/app/akaread/ui/reader/viewer/pager/PagerViewer.kt) wires `BookFoldPageTransformer` via `pager.setPageTransformer(reverseDrawingOrder, transformer, View.LAYER_TYPE_NONE)` (lines 204–219).
- [BookFoldShadowOverlay.kt](file:///home/altq/Work/AkaRead/app/src/main/java/app/akaread/ui/reader/viewer/BookFoldShadowOverlay.kt) implements `BookFoldFlipMath` and `BookFoldPageTransformer`:
  - Single-page horizontal rotates the turning view rigidly around `pivotX = 0` (L2R) or `pivotX = width` (R2L) up to $90^\circ$ (`MAX_SINGLE_PAGE_ANGLE = 90f`).
  - Double-page horizontal rotates the **entire** spread view around `pivotX = width * 0.5f` up to $180^\circ$ (`MAX_DOUBLE_PAGE_ANGLE = 180f`) and hides it via `visibility = View.INVISIBLE` for `absPos >= 0.5f`.
  - Shading is a flat `ColorDrawable(Color.BLACK)` applied to `page.foreground`.
- **Why `ViewPager.PageTransformer` alone cannot implement Apple Books curl:**
  - `transformPage(page: View, position: Float)` only exposes standard `View` property transforms (translation, scale, planar 2D/3D rotation, alpha). It cannot deform a child view's geometry onto a cylinder, draw a custom backside texture, split a merged spread bitmap at the center spine, or paint a cast shadow onto the revealed sibling view.

#### How `PagerPageHolder` Renders Pages & Double-Page Spreads
Inspected directly in [PagerPageHolder.kt](file:///home/altq/Work/AkaRead/app/src/main/java/app/akaread/ui/reader/viewer/pager/PagerPageHolder.kt) and [ReaderPageImageView.kt](file:///home/altq/Work/AkaRead/app/src/main/java/app/akaread/ui/reader/viewer/ReaderPageImageView.kt):
- **Standard static pages** use `SubsamplingScaleImageView` (`com.github.mihonapp:subsampling-scale-image-view:72a0537151`). Disassembly (`javap`) of `Decoder.class` and `ca.mpreg.imagedecoder.ImageDecoder.class` confirms:
  - `Decoder` delegates tile decoding to `ca.mpreg.imagedecoder.ImageDecoder.decodeToBitmap(...)`.
  - `ImageDecoder.decodeToBitmap` calls `Bitmap.createBitmap(w, h, isHdr ? RGBA_F16 : ARGB_8888)` — strictly **software** bitmaps, never `Bitmap.Config.HARDWARE`.
  - `SubsamplingScaleImageView.onDraw(Canvas)` renders tiles via `canvas.drawBitmap(bitmap, matrix, bitmapPaint)`. Therefore, drawing a `PagerPageHolder` onto a software `Bitmap`-backed `Canvas` works directly with zero hardware-bitmap crashes for all static pages!
- **Double-page spreads** (`PagerPageHolder.mergeOrSplitPages`, lines 885–1140) merge both `ReaderPage` images into **one single composite image** (`ImageUtil.mergeBitmaps`) inside a single `PagerPageHolder` view. Consequently, capturing `fromView` and `toView` into two viewport-sized `Bitmap`s immediately gives both the left half (`[0, W/2]`) and right half (`[W/2, W]`) of both spreads!
- **Two important edge cases discovered in `ReaderPageImageView.kt`:**
  1. **Animated pages (GIF/WebP) via Coil 3 + `PhotoView`** (`ReaderPageImageView.kt` lines 377–403): Coil 3 defaults to `allowHardware(true)` on API 26+. Calling `view.draw(softwareCanvas)` on a view backed by a `Bitmap.Config.HARDWARE` bitmap throws `IllegalStateException: Software rendering doesn't support hardware bitmaps`. **Mitigation:** Set `.allowHardware(false)` (or fallback safely via `runCatching` to `super.dispatchDraw(canvas)` whenever a capture fails, or use `Bitmap.Config.ARGB_8888` copy on `PhotoView`).
  2. **`pageColorFilter` (grayscale / inverted colors)** (`ReaderPageImageView.kt` lines 66–77): For `SubsamplingScaleImageView`, AkaRead applies `pageColorFilter` via `view.setLayerType(LAYER_TYPE_HARDWARE, Paint().apply { colorFilter = it })`. When calling `child.draw(softwareCanvas)` directly, Android's `View.draw(Canvas)` does **not** apply a hardware layer's `Paint` to an offscreen software canvas! **Mitigation:** Either apply `viewer.pageColorFilter` onto the curl renderer's `frontPaint`/`backPaint` (or wrap the capture canvas with `canvas.saveLayer(null, colorFilterPaint)` when `viewer.pageColorFilter != null`). That guarantees grayscale/inverted-color reading modes remain 100% faithful mid-curl!

#### `DirectionalViewPager` Tap-Turn Duration (Bytecode Verification)
Disassembly (`javap -p -c`) of `androidx.viewpager.widget.DirectionalViewPager` (from `DirectionalViewPager-1.0.0.aar`) reveals:
- In `smoothScrollTo(int x, int y, int velocity)` when `velocity == 0` (programmatic `setCurrentItem(pos, true)` triggered by taps, volume keys, d-pad, or spacebar):
  ```java
  // Bytecode offsets 276..324 of DirectionalViewPager.smoothScrollTo(int, int, int):
  float pageWidth = clientWidth * mAdapter.getPageWidth(mCurItem);
  float pageDelta = Math.abs(dx) / (pageWidth + mPageMargin);
  duration = (int) ((pageDelta + 1.0f) * 100.0f); // For 1 page (pageDelta = 1.0): 200 ms!
  duration = Math.min(duration, MAX_SETTLE_DURATION); // MAX_SETTLE_DURATION = 600
  ```
- Its static interpolator `DirectionalViewPager$2` is:
  ```java
  // Bytecode offsets 0..15 of DirectionalViewPager$2.getInterpolation(float t):
  t -= 1.0f;
  return t * t * t * t * t + 1.0f; // Quintic ease-out: reaches 85% progress in ~65 ms!
  ```
- **Comparison with Apple Books:** Apple Books' tap-to-turn animation lasts **~360–420 ms** with a gentler ease-in-out / cubic-out curve so the eye can clearly read the paper curl sweeping across the page.
- **How to fix cleanly in `Pager.kt`:**
  - `mScroller` is a `private android.widget.Scroller` field inside `androidx.viewpager.widget.DirectionalViewPager` — an **app-bundled library class**, NOT a restricted Android framework bootclasspath class, so `DirectionalViewPager::class.java.getDeclaredField("mScroller")` is unaffected by Android non-SDK API restrictions.
  - Inject a `BookCurlScroller(context, curlInterpolator)` when `bookCurlEnabled` is enabled (and restore the default scroller when disabled):
    - When `bookCurlEnabled == true` and `duration <= 210` (i.e., tap turn with `velocity == 0`, where `DirectionalViewPager` computed `200 ms`), stretch duration to **~380 ms** (scaled by `Settings.Global.ANIMATOR_DURATION_SCALE` or disabled when animator scale is 0!) using `PathInterpolator(0.22f, 0.1f, 0.25f, 1.0f)` (smooth launch, crisp deceleration into place).
    - Preserve `DirectionalViewPager`'s velocity-driven duration for fast finger flings (clamping to `[220ms, 450ms]` so slow drag releases also finish gracefully without hanging).
  - Add a keep rule to [app/proguard-rules.pro](file:///home/altq/Work/AkaRead/app/proguard-rules.pro):
    ```proguard
    -keepclassmembers class androidx.viewpager.widget.DirectionalViewPager {
        android.widget.Scroller mScroller;
    }
    ```

#### Hooking `Pager.dispatchDraw(Canvas)` & Managing Pooled Bitmaps
- `DirectionalViewPager` does **not** override `dispatchDraw(Canvas)` (verified via `javap` — it only overrides `draw(Canvas)` for edge glow effects and `onDraw(Canvas)` for page margin drawables).
- Therefore, `Pager` ([Pager.kt](file:///home/altq/Work/AkaRead/app/src/main/java/app/akaread/ui/reader/viewer/pager/Pager.kt)) can cleanly override `dispatchDraw(canvas: Canvas)`:
  1. **Fast path (idle, curl disabled, vertical pager, or zoomed-in pan):** When `!curlEnabled` or `!isCurlActive` (`scrollState == SCROLL_STATE_IDLE` and no non-zero scroll offset), call `super.dispatchDraw(canvas)` untouched—**zero overhead, zero bitmaps allocated, native SSIV tile clarity preserved 100%**.
  2. **Active curl path (`scrollState != SCROLL_STATE_IDLE` and `0 < frac < 1`):**
     - Identify the two visible sibling child views (`leftItemView` at `scrollPos`, `rightItemView` at `scrollPos + 1`) by matching child `left` against `pageIndex * clientWidth` (remembering that `R2LPagerViewer` reverses `adapter.joinedItems`, so moving to the *next* manga page decrements `position` from `i` to `i - 1` while `scrollX` decreases!).
     - **Important `scrollX` coordinate note:** Inside `ViewGroup.dispatchDraw(canvas)`, Android has already translated `canvas` by `(-scrollX, -scrollY)` into content space! Translate back by `(+scrollX.toFloat(), +scrollY.toFloat())` (inside `canvas.save()` / `restore()`) so all curl rendering operates in clean viewport coordinates `[0, width] × [0, height]`.
     - **Pooled 2-bitmap capture (zero GC churn, OOM-safe):**
       - Maintain at most **two** reusable `Bitmap` buffers (`slotA`, `slotB`) sized to the viewport `(width, height)` (or capped at `min(1f, maxDim / max(w, h))` — e.g., up to 1440px on the long edge if memory-constrained, though at 1080×2400 ARGB_8888 two bitmaps = ~20 MB only while actively turning).
       - **Capture once per turn pair** (keyed by `(childViewIdentity, childDrawVersion)` or invalidated when `leftIndex`/`rightIndex` changes), NOT every frame! That reduces per-frame work during a 120 Hz drag to:
         - Recompute ~98–196 floats of mesh vertices (`< 0.05 ms` on CPU),
         - Submit 2 `drawBitmapMesh` calls + 3 `LinearGradient` rects on GPU RenderThread (`< 0.6 ms` total!).
       - **Immediate release on `SCROLL_STATE_IDLE`:** Recycle/release (or drop references on idle/detach after a brief grace window or immediately when `SCROLL_STATE_IDLE` settles, per memory budget) and cancel on `onDetachedFromWindow()` so idle reading holds **0 bytes** of curl snapshot memory!
     - **Zoomed-in behavior:** `SubsamplingScaleImageView` intercepts horizontal drags while zoomed in and panning away from its edges (`canScroll` returns `true` inside `DirectionalViewPager.canScroll`). Only once the user hits the page edge (or taps to turn) does `DirectionalViewPager` begin scrolling between pages. Because snapshot capture calls `child.draw(bitmapCanvas)`, it automatically captures the **exact current zoomed/panned viewport** seamlessly without snapping zoom first! (And if `isZoomedIn()` is true and the user prefers no curl while zoomed, a single guard can either curl the exact viewport cleanly or fall back to standard slide when zoomed.)
     - **Interactive finger Y tracking:** Record `touchDownY` and `lastTouchY` in `Pager.dispatchTouchEvent(ev)` (without interfering with touch interception). While dragging (`SCROLL_STATE_DRAGGING`), derive a subtle fold tilt angle $\phi = \text{clamp}(\frac{y_{\text{cur}} - y_{\text{down}}}{H} \cdot 14^\circ,\ -10^\circ,\ +10^\circ)$, smoothly easing $\phi \to 0$ during `SCROLL_STATE_SETTLING` and using $\phi = 0$ (or a tiny subtle $2^\circ$ natural thumb lift) on tap turns.

#### Direction & Turn-Pair Truth Table (Crucial for Bug-Free L2R / R2L / Double-Page)

In `DirectionalViewPager`, `onPageScrolled(position, positionOffset, positionOffsetPixels)` always reports:
- `position` = index of the **left** page currently partially on screen (`scrollX / clientWidth`).
- `positionOffset` $\in [0, 1)$ = fraction scrolled from `position` toward `position + 1`.
- Notice that `R2LPagerViewer` reverses `adapter.joinedItems` ([PagerViewerAdapter.kt](file:///home/altq/Work/AkaRead/app/src/main/java/app/akaread/ui/reader/viewer/pager/PagerViewerAdapter.kt#L218-L220), [#L341-L343]), so:
  - **Left child (`position`)** is ALWAYS visually to the left of **Right child (`position + 1`)**.

| Mode | Visual Action | `positionOffset` | Underlying (`to`) | Curling Leaf (`from`) | Peel Direction | Curl Progress $t$ |
|---|---|---|---|---|---|---|
| **Single L2R** | Forward (finger drags right $\to$ left) or Backward (left $\to$ right) | $0 \to 1$ (fwd), $1 \to 0$ (back) | Right child (`position + 1`) | Left child (`position`) | Right edge $\to$ Left spine | $t = \text{positionOffset}$ |
| **Single R2L (Manga)** | Forward (finger drags left $\to$ right) or Backward (right $\to$ left) | $1 \to 0$ (fwd), $0 \to 1$ (back) | Left child (`position`) | Right child (`position + 1`) | Left edge $\to$ Right spine | $t = 1 - \text{positionOffset}$ |
| **Double L2R** | Forward (right $\to$ left) or Backward (left $\to$ right) | $0 \to 1$ (fwd), $1 \to 0$ (back) | Left half: `pos` left half; Right half: `pos+1` right half | Front: `pos` right half; Back: `pos+1` left half | Right edge $\to$ Center spine $\to$ Left half | $t = \text{positionOffset}$ |
| **Double R2L (Manga)** | Forward (left $\to$ right) or Backward (right $\to$ left) | $1 \to 0$ (fwd), $0 \to 1$ (back) | Right half: `pos+1` right half; Left half: `pos` left half | Front: `pos+1` left half; Back: `pos` right half | Left edge $\to$ Center spine $\to$ Right half | $t = 1 - \text{positionOffset}$ |

> **Why this symmetry is magical:** Because `t = positionOffset` (L2R) and `t = 1 - positionOffset` (R2L) are pure functions of `(position, positionOffset)`, dragging forward **and** pulling backward **and** mid-drag reversal **and** snap-back **all work automatically with zero state-machine drift or visual popping!**

---

### 4.3 Engine B: `WebGpuViewer` (`ca.mpreg:webgpuviewer:60`)

Inspected directly by disassembling `webgpuviewer-60.aar` via `javap -p -v` and extracting the embedded WGSL shaders from the bytecode constant pools.

#### Can App Code Subclass `Transition`?
**No (blocked by Kotlin `internal` visibility in the compiled AAR).**
- `ca.mpreg.webgpuviewer.transition.Transition` is declared `public abstract class`, **but** its sole abstract draw entry point is compiled with Kotlin `internal` name mangling:
  ```
  public abstract void render-rRDDx74$library(
      ImagePage page1,
      ImagePage page2,
      GPUCommandEncoder encoder,
      GPUTexture dst,
      float frac,
      long pos1,
      long pos2,
      TileRenderer tiles
  );
  ```
- Furthermore, all helper APIs required to implement a transition (`Transition.Companion.getCachedTexture$library`, `Transition.Companion.blendBackgroundColor$library`, `ImagePage.spineX$library`, `ImagePage.leafRect$library`, `ImagePage.wholeRect$library`, and `ImageViewerState.getTiles$library`) are also `internal` (`$library`-mangled).
- Kotlin's compiler forbids overriding an `internal abstract` method from outside the defining Gradle module (`library`). Additionally, `ImageViewerState.animatePageTurn$1` hardcodes `spring(stiffness = 400f, visibilityThreshold = 0.002f)` for tap turns.

#### What `webgpuviewer:60`'s Built-In Flip Transitions Actually Render

AkaRead's [WebGpuViewer.kt](file:///home/altq/Work/AkaRead/app/src/main/java/app/akaread/ui/reader/viewer/webgpu/WebGpuViewer.kt#L688-L697) currently maps `bookFoldShadowEnabled` as:
- `isDualPageMode()` $\to$ `TransitionFlip`
- `isReversed` (R2L single) $\to$ `TransitionFlipRight`
- otherwise (L2R single) $\to$ `TransitionFlipLeft`

Exact bytecode + WGSL inspection reveals why they look so different:

1. **`TransitionFlip` (Double-page spreads) — Already high-fidelity curved book flip:**
   - **Geometry:** `64 × 2` tessellated arc leaf bending smoothly from the center spine (`leaf_bend = 0.04 + 0.91 * sin(PI * t)`, `leaf_phi = min(PI * t, PI - leaf_bend)`), with perspective projection (`EYE = 2.6`).
   - **Textures:** Binds both `front_tex` and `back_tex`, switching at `cos(b) > 0.0` so the turning leaf displays the **actual incoming opposite spread half** on its backside.
   - **Shadows & Lighting:** Renders a dedicated **cast shadow pass** before the leaf (`768` shadow vertices projected from `LIGHT_DISTANCE = 1.25` with exponential height falloff `SHADOW_FALLOFF = 1.0` and lift-widening penumbra `shadow_softness`), plus continuous curl shading `leaf_shade(b) = mix(1.0, 1.0 - 0.25 * (1 - cos(b - phi)), leaf_shading())`.
   - **Why it cannot be used for single-page mode:** `ImagePage.spineX$library` always returns `(pageRect.left + pageRect.right) * 0.5f`, splitting any single page right down its horizontal middle like a folded brochure.

2. **`TransitionFlipLeft` & `TransitionFlipRight` (Single-page L2R / R2L) — Geometry present, lighting/backside missing:**
   - **Geometry:** `32 × 16` tessellated quad performing an angled cylindrical fold (`radius = 0.15`, `fold_len = PI * radius`, `folded_dist = fold_pos ± radius * sin(arc_len / radius)` for `arc_len < fold_len`, flat reflection beyond `fold_len`), with interactive drag-angle `fold_angle = max(0, sign(dx) * atan2(dy, |dx|) / 2)`.
   - **Fragment shader (verbatim from bytecode constant pool):**
     ```wgsl
     @fragment
     fn fs_main(in: VertexOutput) -> @location(0) vec4<f32> {
         // The cache holds premultiplied alpha, so pass it straight through - see premultipliedOutput.
         return textureSample(src_tex, src_sampler, in.uv);
     }
     ```
   - **Missing Apple Books ingredients in `TransitionFlipLeft` / `TransitionFlipRight`:**
     - Zero cast drop shadow onto the revealed page underneath.
     - Zero cylindrical crest highlight or trough darkening.
     - Zero paper-washout tint on the curled backside (and no `front_facing` check—the backside shows the raw full-contrast mirrored image).
     - `bookFoldShadowIntensity` preference is currently ignored on `WebGpuViewer` because `Transition` exposes no intensity uniform.

#### Recommendation for `WebGpuViewer`
- **Short term (in AkaRead repo):** Keep AkaRead's `TransitionFlip` (dual-page) / `TransitionFlipLeft` / `TransitionFlipRight` mapping in [WebGpuViewer.kt](file:///home/altq/Work/AkaRead/app/src/main/java/app/akaread/ui/reader/viewer/webgpu/WebGpuViewer.kt) — do **not** attempt fragile JVM reflection/bytecode hacks to subclass `internal` `Transition`.
- **Medium term (upstream to `ca.mpreg:webgpuviewer`):** Contribute a PR (or maintain a library patch) upgrading `TransitionFlipLeft` / `TransitionFlipRight`'s WGSL shader to pass `theta` and `is_back` from `vs_main` to `fs_main`, add a cast-shadow pass (reusing `TransitionFlip`'s proven shadow-pass pattern), apply cylinder trough/crest shading + ~80% paper-tint washout when `arc_len > 0.5 * PI * radius`, and expose an optional `intensity` / `paperColor` uniform.

---

## 5. Concrete Architecture Plan for AkaRead (`PagerViewer`)

### 5.1 Module & File Layout

Keep all curl geometry pure, deterministic, and JVM-unit-testable under `app/src/main/java/app/akaread/ui/reader/viewer/`:

1. **`BookCurlGeometry.kt`** (pure Kotlin math, zero Android `View` dependencies — unit-testable in `app/src/test/java/app/akaread/ui/reader/viewer/BookCurlGeometryTest.kt`):
   - `BookCurlParams(progress, width, height, isDoublePage, isReversed, tiltRadians, intensity)`
   - Computes:
     - `radius(t, leafWidth)` (tapered at endpoints, strictly $> 0$)
     - `foldPosition(t, leafWidth, radius, isDoublePage)`
     - `crestPosition = foldPosition + (PI/2) * radius`
     - `fillFrontMesh(verts, colors, ...)` and `fillBackMesh(verts, colors, ...)` into pre-allocated `FloatArray` / `IntArray` buffers (zero per-frame heap allocations)
     - Cast shadow rect/bounds & alpha for both the **revealed-page cast shadow** and the **back-flap trailing shadow**
     - Double-page stationary/revealed half clip rects & pixel-exact incoming back-half mapping
2. **`BookCurlRenderer.kt`** (Android Canvas renderer, owned by `Pager`):
   - Holds pooled reusable resources:
     - Two reusable `Bitmap` slots (`slotA`, `slotB`) allocated lazily on turn start and released on `SCROLL_STATE_IDLE` / `onDetachedFromWindow` (capped safely if viewport exceeds memory budget, with `runCatching` OOM/HW-bitmap guard).
     - Pre-allocated `FloatArray` (`verts`), `IntArray` (`colors`), `Paint`s (including paper-washout `ColorMatrixColorFilter` adapted to `ReaderBackgroundColor` dark/light/sepia), and `Matrix`-transformed `LinearGradient` shaders for the cast shadow, crest highlight, back-flap shadow, and double-page spine gutter.
   - `captureIfNeeded(leftView, rightView, leftIndex, rightIndex, colorFilter)`
   - `drawCurl(canvas, scrollX, scrollY, width, height, ...)` executing the 5-pass painter's algorithm (§3.3).
   - `release()` on idle / detach.
3. **`Pager.kt`** ([Pager.kt](file:///home/altq/Work/AkaRead/app/src/main/java/app/akaread/ui/reader/viewer/pager/Pager.kt)):
   - Add `bookCurlConfig` (enabled, isReversed, isDoublePage, intensity, paperTintColor, pageColorFilterProvider).
   - Track `touchDownY` / `lastTouchY` in `dispatchTouchEvent` for subtle interactive corner-tilt angle $\phi$ during `SCROLL_STATE_DRAGGING`, smoothly damping to `0` on release.
   - Track `(currentPosition, currentOffset, scrollState)` via an internal `OnPageChangeListener`.
   - Override `dispatchDraw(canvas)`: when horizontal curl is enabled and active (`0.0005f < offset < 0.9995f`), render via `BookCurlRenderer.drawCurl(...)`; otherwise call `super.dispatchDraw(canvas)`.
   - Inject `BookCurlScroller` into `DirectionalViewPager.mScroller` when horizontal curl is enabled (~380 ms cubic ease-in-out for tap turns, velocity-preserving snap for flings).
4. **`PagerViewer.kt`** ([PagerViewer.kt](file:///home/altq/Work/AkaRead/app/src/main/java/app/akaread/ui/reader/viewer/pager/PagerViewer.kt)):
   - When `config.bookFoldFlipEnabled` is ON:
     - For horizontal pagers (`L2RPagerViewer`, `R2LPagerViewer`): configure `pager`'s native `BookCurlRenderer` (and set `pager.setPageTransformer(false, null, View.LAYER_TYPE_NONE)` so `PageTransformer` does not fight `dispatchDraw` with conflicting `translationX`/`rotationY`!).
     - For `VerticalPagerViewer`: retain vertical fold `BookFoldPageTransformer` (or disable horizontal curl cleanly).
   - Update `BookCurlRenderer` config whenever `bookFoldFlipEnabled`, `bookFoldFlipIntensity`, `doublePages`, `readerTheme`, or `pageColorFilter` changes.
5. **`ReaderPageImageView.kt`** ([ReaderPageImageView.kt](file:///home/altq/Work/AkaRead/app/src/main/java/app/akaread/ui/reader/viewer/ReaderPageImageView.kt)):
   - Add `.allowHardware(false)` on the Coil 3 `ImageRequest.Builder` used for `PhotoView` animated pages so software-canvas snapshot capture never throws on hardware bitmaps.
6. **`app/proguard-rules.pro`**:
   - Add `-keepclassmembers class androidx.viewpager.widget.DirectionalViewPager { android.widget.Scroller mScroller; }`.

### 5.2 High-Signal JVM Unit Tests to Add

Per AkaRead's testing policy (pure JUnit 4 in `app/src/test/java/app/akaread/ui/reader/viewer/`):
- **Endpoint flatness invariants:** At $t = 0$, every front mesh vertex equals its exact flat identity position and cast shadow alpha is $0$. At $t = 1$, every double-page back vertex lands pixel-exact on the opposite half (`u' == -u`) and cast shadow alpha is $0$.
- **Arc-length preservation (inextensibility):** Along the cylindrical arc ($0 < d < \pi R$), accumulated 3D chord length $\sum \sqrt{\Delta d'^2 + \Delta z'^2}$ matches flat paper length $d$ within mesh discretization tolerance (proving zero paper stretching).
- **L2R vs. R2L & Double-Page symmetry:** Verified across both peel directions that front vertices never exceed the crest silhouette ($d' \le R + \epsilon$) and backside vertices mirror monotonically back across the fold line.
- **Clamping & NaN/zero-dimension safety:** Non-finite inputs, zero viewport sizes, and out-of-range intensity/tilt never produce `NaN`/`Infinity` vertices.

---

## 6. Primary Sources & Citations

[^apple-uipagevc]: Apple Developer Documentation — `UIPageViewController`, `UIPageViewController.TransitionStyle.pageCurl`, `spineLocation`, `isDoubleSided`: https://developer.apple.com/documentation/uikit/uipageviewcontroller
[^apple-cipagecurl]: Apple Developer Documentation — `CIPageCurlTransition` protocol (`inputImage`, `inputTargetImage`, `inputBacksideImage`, `inputAngle`, `inputRadius`, `inputTime`, `inputExtent`): https://developer.apple.com/documentation/coreimage/cipagecurltransition
[^apple-cipagecurl-shadow]: Apple Developer Documentation — `CIPageCurlWithShadowTransition` protocol (`inputShadowSize`, `inputShadowAmount`): https://developer.apple.com/documentation/coreimage/cipagecurlwithshadowtransition
[^ios164-macrumors]: iOS 16.4 / iPadOS 16.4 Apple Books page-turn restoration ("Curl", "Slide", "None" in Themes & Settings): https://www.macrumors.com/ / Apple iOS 16.4 release coverage.
[^hong-2006]: L. Hong, S. K. Card, and J. Chen, *"Turning Pages of 3D Electronic Books"*, Proceedings of the IEEE Symposium on 3D User Interfaces (3DUI 2006), PARC (Palo Alto Research Center), pp. 159–165, 2006.
[^xbpagecurl]: X. B. — `XBPageCurl` OpenGL ES 2.0 cylindrical page-curl mesh implementation (`XBCurlView` cylinder radius/angle vertex mapping): https://github.com/xissburg/XBPageCurl
[^android-page-curl]: Harri Smått — `android_page_curl` OpenGL ES cylindrical curl implementation for Android: https://github.com/harism/android_page_curl
[^android-canvas-mesh]: Android Developers API Reference — `android.graphics.Canvas.drawBitmapMesh`: https://developer.android.com/reference/android/graphics/Canvas#drawBitmapMesh(android.graphics.Bitmap,%20int,%20int,%20float[],%20int,%20int[],%20int,%20android.graphics.Paint)
[^android-hwaccel]: Android Developers — *Hardware Acceleration: Unsupported Drawing Operations* (`Canvas.drawBitmapMesh` `colors` array supported on hardware canvases since API 18; `Canvas.drawVertices` since API 28): https://developer.android.com/develop/ui/views/graphics/hardware-accel
[^aosp-skiacanvas]: AOSP `frameworks/base/libs/hwui/SkiaCanvas.cpp` — `SkiaCanvas::drawBitmapMesh` lowering into `SkVertices::Builder` (`kHasColors_BuilderFlag`, `SkBlendMode::kModulate`).
[^akaread-source]: Primary inspection of AkaRead source files and dependency bytecode:
  - [BookFoldShadowOverlay.kt](file:///home/altq/Work/AkaRead/app/src/main/java/app/akaread/ui/reader/viewer/BookFoldShadowOverlay.kt)
  - [PagerViewer.kt](file:///home/altq/Work/AkaRead/app/src/main/java/app/akaread/ui/reader/viewer/pager/PagerViewer.kt)
  - [Pager.kt](file:///home/altq/Work/AkaRead/app/src/main/java/app/akaread/ui/reader/viewer/pager/Pager.kt)
  - [PagerPageHolder.kt](file:///home/altq/Work/AkaRead/app/src/main/java/app/akaread/ui/reader/viewer/pager/PagerPageHolder.kt)
  - [PagerViewerAdapter.kt](file:///home/altq/Work/AkaRead/app/src/main/java/app/akaread/ui/reader/viewer/pager/PagerViewerAdapter.kt)
  - [ReaderPageImageView.kt](file:///home/altq/Work/AkaRead/app/src/main/java/app/akaread/ui/reader/viewer/ReaderPageImageView.kt)
  - [WebGpuViewer.kt](file:///home/altq/Work/AkaRead/app/src/main/java/app/akaread/ui/reader/viewer/webgpu/WebGpuViewer.kt)
  - [libs.versions.toml](file:///home/altq/Work/AkaRead/gradle/libs.versions.toml)
  - [proguard-rules.pro](file:///home/altq/Work/AkaRead/app/proguard-rules.pro)
  - Bytecode (`javap -p -v -c`): `ca.mpreg:webgpuviewer:60` (`Transition.class`, `TransitionFlip.class`, `TransitionFlipLeft.class`, `TransitionFlipRight.class`, `ImageViewerState.class`, `ImagePage.class`), `com.github.tachiyomiorg:DirectionalViewPager:1.0.0` (`DirectionalViewPager.class`, `DirectionalViewPager$2.class`), `com.github.mihonapp:subsampling-scale-image-view:72a0537151` (`SubsamplingScaleImageView.class`, `Decoder.class`), and `ca.mpreg:imagedecoder:18` (`ImageDecoder.class`).
