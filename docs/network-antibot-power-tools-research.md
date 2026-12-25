# Track 1 Research: Network & Anti-Bot Power Tools (Roadmap §3.4)

> **Research snapshot:** 2026-12-25 against AkaRead `v0.3.3` (`compileSdk = 37` minor `2` [Android 17 QPR2], `minSdk = 26`, `targetSdk = 37`, `okhttp = 5.5.1`, `androidx.webkit = 1.18.0`, `room = 2.8.5`, `metro = 1.6.1`).  
> **Scope:** Primary-source protocol/API verification, exact AkaRead codebase seam mapping, concrete implementation designs, shared-file touchpoints, and high-signal JVM unit test plan for all six features in [feature-roadmap-research.md §3.4](./feature-roadmap-research.md).  
> **Terminology:** Follows [GLOSSARY.md](../GLOSSARY.md) (**Source**, **Extension**, **Extension ABI**, **Series**, **Chapter**, **Library**, **Reader**, **Backup**).  
> **License & Security Guardrails:** Clean-room design only (zero code copied from GPL/AGPL projects or `AmanoTeam/Kahon`; `mihonapp/mihon` and `square/okhttp` are Apache-2.0). Never weaken Extension trust verification or rate limits; exclude all credentials, custom hosts, and cookies from **Backup** and cross-device sync.

---

## Executive Summary & Dependency Readiness

AkaRead is unusually well-positioned for Track 1: **zero new Gradle dependencies and zero Room schema migrations are required** across all six features.

| # | Feature | New Gradle Deps? | SDK / Platform Notes | Primary Codebase Seams |
| --- | --- | --- | --- | --- |
| 1 | **Global & Per-Source HTTP/SOCKS5 Proxy + Loopback Relay** | None (`okhttp 5.5.1`, `webkit 1.18.0`, Android Keystore) | OkHttp 5.4+ `Interceptor.Chain.withProxy` / `withProxyAuthenticator`; WebKit `ProxyController` (`PROXY_OVERRIDE`); `AndroidKeyStore` AES-256-GCM (do **not** add deprecated `EncryptedSharedPreferences`). | `:core:network` (`AppNetworkFactory.kt`, new `LocalProxyRelay` + `ProxyRoutingInterceptor`), `:core:preferences` (`NetworkPreferences.kt`), `:app` (`WebViewActivity.kt`, `ExtensionDetailsController.kt`, `SettingsAdvancedController.kt`, `BackupConst.kt`). |
| 2 | **Android 17 Encrypted Client Hello (ECH)** | None (`okhttp 5.5.1` + `okhttp-dnsoverhttps 5.5.1` + `compileSdk 37.2` already present!) | Native ECH TLS sockets on API 37+ (`Android17SocketAdapter`, `SSLSockets.setEchConfigList`); `AndroidDns` requires API 29+ (`@RequiresApi(29)`). | `:core:network` (`DohProviders.kt`, `AppNetworkFactory.kt`), `:app` (`res/xml-v37/network_security_config.xml`, `SettingsAdvancedController.kt`). |
| 3 | **Custom DoH URL, Custom DNS-to-IP Hosts & Source `baseUrl` Override** | None | `PREF_DOH_CUSTOM = 13` (retires ID `9` permanently); custom `Dns` **must** implement `Dns.newCall(Dns.Request)` to preserve OkHttp 5.5 ECH; `baseUrl` override stays outside frozen `:extension-abi` via interceptor + `effectiveHomeUrl`. | `:core:network` (`DohProviders.kt`, new `CustomHostsDns` + `BaseUrlRewriteInterceptor`), `:core:preferences` (`NetworkPreferences.kt`), `:app` (`SourceManager.kt`, `WebViewActivity.kt` callers, `ExtensionDetailsController.kt`, `BrowseSourceController.kt`). |
| 4 | **Interactive Cloudflare Challenge Dialog** | None | `WebViewChallengeResolver.kt` already emits `Outcome.INTERACTIVE` + uses isolated JS world (`JS_INJECTION_IN_FRAME_AND_WORLD`). Needs `CloudflareChallengeQueue`, `WIDGET_SCRIPT` (isolated-world only), and Compose dialog in `MainActivity` + `ReaderActivity`. | `:core:network` (`WebViewChallengeResolver.kt`, `CloudflareInterceptor.kt`, new `CloudflareChallengeQueue.kt`), `:app` (`MainActivity.kt`, `ReaderActivity.kt`, `AkaReadAppGraph.kt`, `SettingsAdvancedController.kt`). |
| 5 | **Clean-Room Built-In WebView Ad-Blocking** | None | O(labels) reversed-host set + compact token matcher in `WebViewActivity.shouldInterceptRequest` + popup guard; **strictly bypassed** in `WebViewChallengeResolver` and for same-site / CAPTCHA / OAuth hosts. Runtime-downloadable filter lists avoid bundling GPLv3 lists. | `:core:network` (new `WebViewAdBlockEngine`), `:core:preferences` (`NetworkPreferences.kt`), `:app` (`WebViewActivity.kt`, `BaseWebViewActivity.kt`, `WebViewScreen.kt`, `SettingsAdvancedController.kt`). |
| 6 | **Per-Source Cookie Inspector & Netscape/JSON Import-Export** | None (`webkit 1.18.0` `CookieManagerCompat.getCookieInfo` + `kotlinx.serialization.json`) | Primary reads via public `CookieManagerCompat.getCookieInfo` (`GET_COOKIE_INFO`); writes strictly via `CookieManager.setCookie` + `flush()`. Strict eTLD+1 (`HttpUrl.topPrivateDomain()`) & RFC 6265bis prefix validation. | `:core:network` (new `CookieCodec`, `CookieDomainValidator`, `CookieStoreInspector`), `:app` (`WebViewScreen.kt`, `WebViewActivity.kt`, `ExtensionDetailsController.kt`, `SettingsAdvancedController.kt`). |

---

## 0. Current AkaRead Codebase Baseline & Verified Seams

Inspected directly from the AkaRead tree:

### 0.1 Build & Dependency Baseline (`gradle/libs.versions.toml`, `app/build.gradle.kts`, `core/network/build.gradle.kts`)
- **Android SDK:** `compileSdk = "37"`, `compileSdkMinor = "2"`, `minSdk = "26"`, `targetSdk = "37"` ([libs.versions.toml:14-18](../gradle/libs.versions.toml#L14-L18), [app/build.gradle.kts:63-74](../app/build.gradle.kts#L63-L74)).
- **Network stack:** `okhttp = "5.5.1"` (`okhttp-core`, `okhttp-logging`, `okhttp-dnsoverhttps`, `okhttp-brotli`, `okhttp-zstd`), `okio = "3.18.2"`, `androidx-webkit = "1.18.0"`, `conscrypt = "2.10.0"` (inserted in [App.kt:80-82](../app/src/main/java/app/akaread/App.kt#L80-L82) **only** on `Build.VERSION.SDK_INT < Build.VERSION_CODES.Q`, so API 29–37+ uses the platform TLS stack cleanly).
- **DI & Serialization:** `metro = "1.6.1"` (`AkaReadAppGraph` with `@DependencyGraph(AppScope::class)`), `kotlinx.serialization.json = "1.13.0"`, `junit = "4.13.2"`.
- **Network Security & Backup XML:**
  - [network_security_config.xml](../app/src/main/res/xml/network_security_config.xml): `<base-config cleartextTrafficPermitted="true">` trusting `system` and `user` CAs; no `<domainEncryption>` element yet.
  - [backup_rules.xml](../app/src/main/res/xml/backup_rules.xml): Android Auto Backup only includes `akaread.db` and `tachiyomi.db` (already excludes `SharedPreferences` and `app_webview/Default/Cookies`).
  - [AndroidManifest.xml](../app/src/main/AndroidManifest.xml): already declares `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `ACCESS_LOCAL_NETWORK`, and `android:networkSecurityConfig="@xml/network_security_config"`.

### 0.2 `:core:network`, `:extension-abi`, and `:core:preferences` Baseline
- **[AppNetworkFactory.kt](../core/network/src/main/java/app/akaread/network/AppNetworkFactory.kt):**
  - `NetworkClientFactory` builds a single lazy `OkHttpClient` with `AndroidCookieJar`, `Dispatcher(maxRequests=64, maxRequestsPerHost=12)`, `ConnectionPool(16, 5 min)`, `Cache(25 MiB)`, and interceptor order:
    1. `UncaughtExceptionInterceptor`
    2. `UserAgentInterceptor`
    3. `SourceRateLimitBackoffInterceptor` (uses `X-AkaRead-Source-Key` header or `request.url.host`)
    4. `CompressionInterceptor(Gzip, Brotli, Zstd)`
    5. Optional network `HttpLoggingInterceptor` (redacts `Authorization`, `Auth`, `Cookie`, `Set-Cookie` — notably does **not** yet redact `Proxy-Authorization` or `Proxy-Authenticate`)
    6. `.withDoh(config.dohProvider())`
    7. `CloudflareInterceptor` (per-host `ReentrantReadWriteLock`, tries `FlareSolverrResolver`, then `WebViewChallengeResolver`)
  - Exposed to extensions via `ExtensionAbiRuntime` → `NetworkDelegate` → `eu.kanade.tachiyomi.network.NetworkHelper` ([ExtensionAbiRuntime.kt](../extension-abi/src/main/java/app/akaread/extension/abi/ExtensionAbiRuntime.kt), [NetworkHelper.kt](../extension-abi/src/main/java/eu/kanade/tachiyomi/network/NetworkHelper.kt)).
  - **Crucial `:extension-abi` invariant:** Third-party extensions subclass `eu.kanade.tachiyomi.source.online.HttpSource` ([HttpSource.kt](../extension-abi/src/main/java/eu/kanade/tachiyomi/source/online/HttpSource.kt)) and frequently do `override val client = network.client.newBuilder().rateLimit(...).build()`. Any interceptor registered on `NetworkClientFactory.client` is automatically inherited by every extension's derived client; modifying `HttpSource.client`'s default getter alone would miss those extensions and risk ABI drift.
- **[DohProviders.kt](../core/network/src/main/java/app/akaread/network/DohProviders.kt):** 11 built-in providers (`PREF_DOH_CLOUDFLARE = 1` through `PREF_DOH_SHECAN = 12`; ID `9` Mullvad retired). `withDoh(providerId)` builds a clean bootstrap `OkHttpClient` copying timeouts and passes `bootstrapDnsHosts` to `DnsOverHttps.Builder`. When `providerId == -1`, leaves `Dns.SYSTEM` untouched (so ECH is currently inactive without DoH). Also called by [FlareSolverr.kt:36](../core/network/src/main/java/app/akaread/network/FlareSolverr.kt#L36).
- **[WebViewChallengeResolver.kt](../core/network/src/main/java/app/akaread/network/interceptor/WebViewChallengeResolver.kt) & [CloudflareInterceptor.kt](../core/network/src/main/java/app/akaread/network/interceptor/CloudflareInterceptor.kt):**
  - Already injects `LISTENER_SCRIPT` into an isolated JS world (`WebViewFeature.JS_INJECTION_IN_FRAME_AND_WORLD`, world name `"akaReadChallenge"`) and returns `ChallengeResolution.Interactive` on `"interactiveBegin"`.
  - [CloudflareInterceptor.kt:148-150](../core/network/src/main/java/app/akaread/network/interceptor/CloudflareInterceptor.kt#L148-L150) currently throws `CloudflareBypassException(failureMessage)` on `ChallengeResolution.Interactive`.
- **[AndroidCookieJar.kt](../extension-abi/src/main/java/eu/kanade/tachiyomi/network/AndroidCookieJar.kt):** Already wraps `android.webkit.CookieManager` and uses `CookieManagerCompat.getCookieInfo` (guarded by `WebViewFeature.GET_COOKIE_INFO`) in `remove()`.
- **[NetworkPreferences.kt](../core/preferences/src/main/java/app/akaread/core/preferences/NetworkPreferences.kt):** Already uses `Preference.privateKey(...)` (`__PRIVATE_` prefix) and exports `DEVICE_ONLY_KEYS` into [PreferenceBackupMetadata.kt](../core/preferences/src/main/java/app/akaread/core/preferences/PreferenceBackupMetadata.kt) → [BackupConst.kt:69](../app/src/main/java/app/akaread/data/backup/BackupConst.kt#L69) → [SyncDeviceSkipList.kt](../app/src/main/java/app/akaread/data/sync/SyncDeviceSkipList.kt). Note: `NetworkPreferences.resolveDefaultUserAgent(installedMajor)` with `MINIMUM_USER_AGENT_CHROME_MAJOR = 149` is already implemented ([NetworkPreferences.kt:27-33](../core/preferences/src/main/java/app/akaread/core/preferences/NetworkPreferences.kt#L27-L33), wired in [WebViewUtil.kt:25](../app/src/main/java/app/akaread/util/system/WebViewUtil.kt#L25)).
- **UI & Activity seams:**
  - [SettingsAdvancedController.kt](../app/src/main/java/app/akaread/ui/setting/SettingsAdvancedController.kt) + [AdvancedSettingsScreen.kt:340-411](../app/src/main/java/app/akaread/ui/setting/compose/advancedsettings/AdvancedSettingsScreen.kt#L340-L411) (note: `SettingsAdvancedController.setupPreferenceScreen` must stay in sync for Settings search indexing!).
  - [BaseWebViewActivity.kt](../app/src/main/java/app/akaread/ui/webview/BaseWebViewActivity.kt), [WebViewActivity.kt](../app/src/main/java/app/akaread/ui/webview/WebViewActivity.kt), [WebViewScreen.kt](../app/src/main/java/app/akaread/ui/webview/compose/WebViewScreen.kt).
  - [MainActivity.kt:584](../app/src/main/java/app/akaread/ui/main/MainActivity.kt#L584) (`MainShellHost` Compose root) and [ReaderActivity.kt:1345](../app/src/main/java/app/akaread/ui/reader/ReaderActivity.kt#L1345) (`ReaderComposeChromeRoot` Compose root).
  - [ExtensionDetailsController.kt:570-680](../app/src/main/java/app/akaread/ui/extension/details/ExtensionDetailsController.kt#L570-L680) (per-Source configuration screen) and [BrowseSourceController.kt:611-625](../app/src/main/java/app/akaread/ui/source/browse/BrowseSourceController.kt#L611-L625).

---

## 1. Global & Per-Source HTTP / SOCKS5 Proxy + Loopback Relay

### 1.1 Primary-Source Protocol & API Findings

1. **OkHttp 5.4+ / 5.5.1 Per-Call Interceptor Overrides (verified from `okhttp-android-5.5.1.aar` bytecode & [OkHttp CHANGELOG 5.4.0](https://github.com/square/okhttp/blob/parent-5.5.1/CHANGELOG.md)):**
   - `okhttp3.Interceptor.Chain` exposes `withProxy(Proxy)`, `withProxySelector(ProxySelector)`, `withProxyAuthenticator(Authenticator)`, `withDns(Dns)`, `withSocketFactory(SocketFactory)`, and `withConnectionPool(ConnectionPool)`.
   - OkHttp keys pooled connections in `ConnectionPool` by `Route` (which embeds `route.proxy` and `route.address.proxyAuthenticator`), so different **Sources** routing through different proxies safely share the same `ConnectionPool` without cross-contaminating connections.
2. **Critical OkHttp 5.5.1 SOCKS5 Authentication Gotcha (verified in [`ConnectPlan.kt:272-276`](https://github.com/square/okhttp/blob/parent-5.5.1/okhttp/src/commonJvmAndroid/kotlin/okhttp3/internal/connection/ConnectPlan.kt) & [`RouteSelector.kt:164-172`](https://github.com/square/okhttp/blob/parent-5.5.1/okhttp/src/commonJvmAndroid/kotlin/okhttp3/internal/connection/RouteSelector.kt)):**
   - For `Proxy.Type.HTTP`, OkHttp executes an HTTP `CONNECT` tunnel and invokes `route.address.proxyAuthenticator.authenticate(route, response)` on `407 Proxy Authentication Required` (`ConnectPlan.kt:467-474`).
   - For `Proxy.Type.SOCKS`, OkHttp constructs `JavaNetSocket(route.proxy)` (`java.net.SocksSocketImpl`) using `InetSocketAddress.createUnresolved(socketHost, socketPort)` (so DNS resolves remotely via SOCKS5 `ATYP=0x03`), and **never invokes `proxyAuthenticator`**. Instead, `SocksSocketImpl` calls the process-global singleton `java.net.Authenticator.requestPasswordAuthentication(...)`, which cannot safely isolate credentials across concurrent per-Source SOCKS5 proxies.
3. **AndroidX WebKit `ProxyController` Limitations (verified from `webkit-1.18.0.aar` bytecode & [AndroidX WebKit docs](https://developer.android.com/reference/androidx/webkit/ProxyController)):**
   - `ProxyController.setProxyOverride(ProxyConfig, Executor, Runnable)` (guarded by `WebViewFeature.PROXY_OVERRIDE`) is **process-global** across all WebViews — `androidx.webkit.Profile` (verified in `webkit-1.18.0.aar`) exposes `CookieManager`, `WebStorage`, `HttpCache`, and `CustomHeader`, but **no** per-profile proxy override.
   - `ProxyConfig.Builder.addProxyRule(rule)` accepts `http://host:port`, `https://host:port`, `socks4://host:port`, `socks5://host:port`, or bare `host:port`, **without** embedded `user:pass@`. Chromium's WebView SOCKS5 client supports **unauthenticated SOCKS5 only**; HTTP proxies trigger `WebViewClient.onReceivedHttpAuthRequest(view, handler, host, realm)` on HTTP `407`.
4. **Protocol Specs for In-Process Loopback Relay:**
   - **HTTP/1.1 `CONNECT` tunneling:** RFC 9110 §9.3.6 (`CONNECT host:port HTTP/1.1` → `200 Connection Established` + bidirectional raw byte tunnel; plain HTTP absolute-form requests forwarded with `Proxy-Connection`/`Proxy-Authorization` stripped).
   - **SOCKS5 client handshake:** RFC 1928 (`VER=0x05`, `NMETHODS`, `METHOD=0x00` no-auth or `0x02` username/password; `CMD=0x01 CONNECT`, `ATYP=0x03 DOMAINNAME` to prevent local DNS leaks, or `0x01`/`0x04` for IP literals) + RFC 1929 (`VER=0x01`, `ULEN`, `UNAME`, `PLEN`, `PASSWD`, both ≤ 255 UTF-8 bytes).
5. **Credential Storage (`AndroidKeyStore` vs Deprecated `EncryptedSharedPreferences`):**
   - Jetpack `androidx.security:security-crypto` (`EncryptedSharedPreferences`) was officially deprecated in `1.1.0-alpha07` due to main-thread I/O bottlenecks and OEM keyset corruption. Do **not** add `security-crypto` to `libs.versions.toml`.
   - Use standard platform `java.security.KeyStore` (`"AndroidKeyStore"`, available on all API 26+ devices) with an AES-256-GCM `SecretKey` (`KeyGenParameterSpec` with `PURPOSE_ENCRYPT or PURPOSE_DECRYPT`, `BLOCK_MODE_GCM`, `ENCRYPTION_PADDING_NONE`, 96-bit random IV per write, 128-bit auth tag, AAD bound to preference key name).

### 1.2 Concrete Implementation Design

#### Unified Routing Architecture (`:core:network`)
Route **all** authenticated SOCKS5 traffic (both OkHttp and WebView) AND **all** WebView proxy traffic (global or per-Source) through a single lazy, in-process loopback HTTP/1.1 proxy relay (`LocalProxyRelay`) bound strictly to `127.0.0.1:0` (OS-assigned ephemeral port):

```
OkHttp Request ──► BaseUrlRewriteInterceptor
               ──► ProxyRoutingInterceptor (OkHttp 5.4+ chain.withProxy / withProxyAuthenticator)
                     ├─ Bypass host (localhost, 127.0.0.1, ::1, LAN / custom bypass) ──► Proxy.NO_PROXY
                     ├─ Unauth HTTP / Auth HTTP ──► Direct Proxy.Type.HTTP + chain.withProxyAuthenticator
                     ├─ Unauth SOCKS5 ──► Direct Proxy.Type.SOCKS (remote DNS via createUnresolved)
                     └─ Auth SOCKS5 ──► LocalProxyRelay (127.0.0.1:<port>) ──► RFC 1928/1929 SOCKS5 upstream

WebView Request ──► ProxyController (127.0.0.1:<port> when any proxy active; cleared when all off)
                ──► LocalProxyRelay (authenticates via 407 + per-process token in onReceivedHttpAuthRequest)
                      └─ Inspects target host (CONNECT / Host header) ──► Per-Source / Global / Direct dispatch
```

- **Data Model (`ProxyConfigSpec`, `:core:network`):**
  ```kotlin
  @Serializable
  enum class ProxyType { DIRECT, HTTP, SOCKS5 }

  @Serializable
  data class ProxyEndpoint(
      val type: ProxyType,
      val host: String,
      val port: Int,
      val credentialId: String? = null, // References AndroidKeyStore-wrapped secret in private prefs
  )

  data class ProxyCredentials(val username: String, val password: String)
  ```
- **Rule Precedence (`ProxyRuleResolver`):**
  1. **Implicit safety bypass (always on unless explicitly disabled):** `localhost`, `127.0.0.1`, `::1`, and optional RFC 1918 LAN bypass (default `true` so self-hosted FlareSolverr, Komga, Kavita, and Suwayomi continue working seamlessly). User-configurable comma-separated bypass host/suffix list (e.g. `.local, 192.168.*`).
  2. **Per-Source override:** Resolved via `SourceHostRegistry` (populated from `SourceManager.onlineSources` mapping `source.id ↔ canonical/override host & eTLD+1`, plus optional `X-AkaRead-Source-Id` tag/header). A Source can explicitly select `INHERIT_GLOBAL`, `DIRECT` (bypass global proxy for one Source), or a custom `ProxyEndpoint`.
  3. **Global proxy:** Applies to all remaining hosts.
- **Loopback Relay Security Hardening (`LocalProxyRelay`):**
  - Bind `ServerSocket(0, 50, InetAddress.getLoopbackAddress())` — never `0.0.0.0`.
  - Generate a per-process CSPRNG 128-bit `relayPassword` (`SecureRandom`, Base64URL) and fixed `relayUser = "akaread"` at relay startup.
  - Require `Proxy-Authorization: Basic ...` on **every** incoming `CONNECT` or HTTP request; if missing/wrong, reply `HTTP/1.1 407 Proxy Authentication Required\r\nProxy-Authenticate: Basic realm="AkaReadLocalRelay"\r\nConnection: close\r\n\r\n` and close. This prevents any other app on the device from riding AkaRead's authenticated SOCKS5 proxy via `127.0.0.1`.
  - Both `WebViewActivity.createWebViewClient()` and `WebViewChallengeResolver`'s `WebViewClient` implement `onReceivedHttpAuthRequest(view, handler, host, realm)`: ONLY when `host == "127.0.0.1"` and `realm == "AkaReadLocalRelay"` (with a per-load retry cap of 2 to prevent infinite 407 loops!), call `handler.proceed(relayUser, relayPassword)`; otherwise delegate to `super`.
  - **DNS-leak prevention:** When forwarding via SOCKS5, ALWAYS send `ATYP = 0x03 (DOMAINNAME)` for non-IP hostnames so DNS resolves on the proxy server, never on the local ISP.
  - **Lifecycle:** Lazy-started only when an active rule requires it; stopped cleanly (`ServerSocket.close()`, active tunnel sockets closed, `ProxyController.clearProxyOverride`) when all proxies are disabled. Limit concurrent relay tunnels (e.g. `Semaphore(64)`) and enforce connect/idle socket timeouts (30s / 5m) to prevent FD leaks.
  - **Log redaction:** Extend `SENSITIVE_HEADERS` in [AppNetworkFactory.kt:99](../core/network/src/main/java/app/akaread/network/AppNetworkFactory.kt#L99) with `"Proxy-Authorization"` and `"Proxy-Authenticate"`.
- **Encrypted Credential Store (`ProxyCredentialStore`):**
  - `AndroidKeyStore` AES-256-GCM key alias `"akaread_network_proxy_v1"` (no biometric lock requirement so background `LibraryUpdateJob` & `DownloadManager` can authenticate without UI).
  - Stores encrypted blobs in `PreferenceStore` under `Preference.privateKey("proxy_credentials_enc")` AND registers all proxy keys in `NetworkPreferences.DEVICE_ONLY_KEYS` so credentials are **never** exported in **Backup** (even with `BACKUP_PRIVATE_PREFS` enabled) and **never** synced across devices.
  - Fallback if hardware Keystore throws on broken OEM ROMs: refuse plaintext fallback silently — surface a clear error or store in-memory session-only unless user confirms, never leaking plaintext passwords into backups.

---

## 2. Android 17 Encrypted Client Hello (ECH)

### 2.1 Primary-Source Platform & OkHttp 5.5.1 Verification

Verified directly against local `android-37.2/android.jar`, `okhttp-android-5.5.1.aar`, `okhttp-dnsoverhttps-5.5.1.jar`, and OkHttp `parent-5.5.1` source:

1. **Android 17 (API 37) & QPR2 (API 37.2) Platform APIs (`android-37.2/android.jar`):**
   - `android.net.ssl.SSLSockets.setEchConfigList(SSLSocket, EchConfigList)` and `android.net.ssl.EchConfigList.fromBytes(ByteArray)` exist in AkaRead's current `compileSdk = 37` (minor `2`).
   - `android.security.NetworkSecurityPolicy.getDomainEncryptionMode(String)` exposes five constants: `DOMAIN_ENCRYPTION_MODE_DISABLED`, `DOMAIN_ENCRYPTION_MODE_OPPORTUNISTIC`, `DOMAIN_ENCRYPTION_MODE_ENABLED`, `DOMAIN_ENCRYPTION_MODE_REQUIRED` (QPR2 / 37.2), and `DOMAIN_ENCRYPTION_MODE_UNKNOWN`.
   - **`network_security_config.xml` `<domainEncryption>` element** ([Android 17 developer docs](https://developer.android.com/privacy-and-security/security-config)):
     - For apps with `targetSdk >= 37`, platform default is opportunistic/enabled (with ECH GREASE active globally).
     - Explicit `<domainEncryption mode="enabled" />` inside `<base-config>` (or per-domain `<domain-config>`) declares ECH enabled; `mode="required"` (API 37.2+) hard-fails connections if ECH cannot be negotiated — **never** use `required` globally in AkaRead because most manga **Sources** do not publish RFC 9460 `HTTPS` DNS records.
   - **WebView ECH:** Supported automatically on Android 17+ starting with WebView M161, governed by `network_security_config.xml`.
2. **OkHttp 5.5.1 ECH Implementation (verified in `Android17SocketAdapter.kt`, `AndroidDns.kt`, `DnsOverHttps.kt`, `RouteSelector.kt`, `EchRetryPlan.kt`):**
   - `Android17SocketAdapter.isSupported()` checks `isAndroid && Build.VERSION.SDK_INT >= 37` and calls `SSLSockets.setEchConfigList(...)` using `ServiceMetadata.echConfigList` from DNS.
   - `RouteSelector.kt:226-244` inspects `when (val dnsCall = address.dns.newCall(dnsRequest))`:
     - If `address.dns` only implements legacy `Dns.lookup(hostname)` (including `Dns.SYSTEM`!), `newCall` returns `LookupDnsCall` and **skips RFC 9460 `HTTPS` (type 65) queries completely — ECH never activates!**
     - If `address.dns` is **`DnsOverHttps`** (whose `Builder` defaults to `includeServiceMetadata = true`!) or **`okhttp3.android.AndroidDns`** (`@RequiresApi(29)`, default `includeServiceMetadata = true`), `newCall` streams `Dns.Record.ServiceMetadata(echConfigList)` alongside `Dns.Record.IpAddress`.
   - `AndroidDns.includeServiceMetadataForRequest()` (`AndroidDns.kt:129-135`) automatically gates `TYPE_HTTPS` queries behind `Build.VERSION.SDK_INT >= 37` AND `NetworkSecurityPolicy.getDomainEncryptionMode(host) in {ENABLED, OPPORTUNISTIC}` — zero wasted DNS round trips on API 29–36!
   - **Privacy caveat (per [OkHttp 5.5.0 CHANGELOG](https://github.com/square/okhttp/blob/parent-5.5.1/CHANGELOG.md)):** Using `AndroidDns()` over plaintext ISP DNS leaks the hostname in the DNS query itself unless Android Private DNS (DoT/DoH) is active; pairing ECH with OkHttp `DnsOverHttps` encrypts both DNS and TLS SNI.
   - **RFC 9849 §6.1.6 Retry Handling:** OkHttp 5.5.1 natively handles ECH rejection & `retry_configs` via `EchRetryPlan`, and refuses silent downgrade to cleartext SNI once DNS advertised ECH (`RouteSelector.kt:187-188`).

### 2.2 Concrete Implementation Design

1. **Version-Qualified `network_security_config.xml`:**
   - Keep existing `app/src/main/res/xml/network_security_config.xml` untouched for API 26–36 (avoiding any risk of OEM XML parser rejections on older Android versions).
   - Add `app/src/main/res/xml-v37/network_security_config.xml`:
     ```xml
     <?xml version="1.0" encoding="utf-8"?>
     <network-security-config xmlns:tools="http://schemas.android.com/tools">
         <base-config
             cleartextTrafficPermitted="true"
             tools:ignore="InsecureBaseConfiguration">
             <domainEncryption mode="enabled" />
             <trust-anchors>
                 <certificates src="system" />
                 <certificates
                     src="user"
                     tools:ignore="AcceptsUserCertificates" />
             </trust-anchors>
         </base-config>
     </network-security-config>
     ```
2. **OkHttp DNS Stack Wiring (`:core:network`):**
   - Add `NetworkPreferences.enableEch(): Preference<Boolean>` (`KEY_ENABLE_ECH = "pref_enable_ech"`, default `true`).
   - Share a single `DnsCache()` instance per active resolver to benefit from OkHttp 5.5's built-in TTL + stale-while-revalidate caching.
   - Resolver selection in `NetworkDnsFactory`:
     - **DoH enabled (built-in or custom):** `DnsOverHttps.Builder().client(bootstrapClient).url(url).cache(dnsCache).includeServiceMetadata(echEnabled).build()`.
     - **DoH disabled + `Build.VERSION.SDK_INT >= 29`:** `AndroidDns(dnsCache = dnsCache, includeServiceMetadata = echEnabled)`.
     - **DoH disabled + API 26–28:** `Dns.SYSTEM`.
   - **Critical wrapper invariant:** Any `Dns` decorator (such as `CustomHostsDns` in §3) **MUST** override `newCall(request: Dns.Request): Dns.Call` and delegate non-overridden hostnames directly to `delegate.newCall(request)` — otherwise `Dns.newCall`'s default implementation wraps `lookup()` in `LookupDnsCall` and silently disables ECH!
3. **Settings UX:**
   - In `AdvancedSettingsScreen` → Network, add **"Encrypted Client Hello (ECH)"** switch (shown enabled/interactive on API 37+, or disabled with summary *"Requires Android 17 or higher"* on API 26–36).
   - Show a brief contextual note when DoH is disabled on API 37+: *"For full SNI privacy, pair ECH with DNS over HTTPS or Android Private DNS."*
   - Note: With `DynamicDns` (or `DnsRoutingInterceptor` via OkHttp 5.4+ `chain.withDns`), toggling ECH or DoH can apply live without an app restart (evicting `DnsCache` and `ConnectionPool.evictAll()` on change).

---

## 3. Custom DoH URL (`mihon#4217`), Custom DNS-to-IP Hosts Override & Source `baseUrl` Override (`mihon#123`)

### 3.1 Primary-Source Findings

1. **Custom DoH URL ([`mihonapp/mihon#4217`](https://github.com/mihonapp/mihon/pull/4217), Apache-2.0):**
   - Adds `PREF_DOH_CUSTOM` entry to the DoH provider dialog; selecting it reveals an inline `OutlinedTextField` for an `https://` DoH endpoint URL.
   - **Fail-closed security invariant:** When `PREF_DOH_CUSTOM` is active and the saved URL fails strict validation (`https://` scheme, non-blank host, no whitespace/userinfo), **every lookup fails with `UnknownHostException`** rather than silently leaking DNS queries to the ISP's plaintext resolver.
   - No bootstrap IPs are mandatory (the DoH server's own hostname resolves via `Dns.SYSTEM`), though optional user-supplied numeric bootstrap IPs are valuable in DNS-censored networks where even the custom DoH hostname is poisoned.
2. **Custom DNS-to-IP Hosts Override:**
   - Solves ISP DNS poisoning / SNI-proxied mirrors / private LAN hostnames without root or system VPN.
   - Must parse strictly offline (numeric IPv4/IPv6 literals only — **never** call `InetAddress.getByName` on non-IP strings during parsing, which performs blocking network DNS!).
   - Must live in a private, device-only preference so private LAN topologies and custom circumvention IPs never leak into **Backups**.
3. **Source `baseUrl` Override ([`mihonapp/mihon#123`](https://github.com/mihonapp/mihon/issues/123)):**
   - Mihon closed `#123` as `NOT_PLANNED`, leaving users stranded whenever a **Source** switches domains/mirrors before an **Extension** update ships (or when self-hosted servers switch between LAN and WAN URLs).
   - Because `:extension-abi`'s `HttpSource.baseUrl` is compiled into external APK bytecode (often concatenated directly as `GET("$baseUrl/...")` and placed into `Referer`/`Origin` headers), the override cannot alter `HttpSource`'s ABI. An OkHttp application interceptor on `NetworkClientFactory.client` plus a WebView URL resolver (`effectiveHomeUrl`) handles virtually all `HttpSource` extensions cleanly without touching `:extension-abi`.

### 3.2 Concrete Implementation Design

#### A. Custom DoH URL (`:core:network` + `:core:preferences`)
- In [DohProviders.kt](../core/network/src/main/java/app/akaread/network/DohProviders.kt):
  - Add `const val PREF_DOH_CUSTOM = 13` (ID `9` remains permanently retired for Mullvad migration compatibility).
  - Add `DohConfig(providerId: Int, customUrl: String = "", customBootstrapIps: String = "", includeServiceMetadata: Boolean = true)`.
  - Add `parseCustomDohUrl(input: String): HttpUrl?`: trims input, rejects whitespace/backslashes/userinfo (`username`/`password`), requires `url.isHttps` (`https://`), and requires a valid non-empty host.
  - Add `parseNumericIpLiterals(input: String): List<InetAddress>`: splits on commas/whitespace, validates strict IPv4/IPv6 literal syntax before converting to `InetAddress` (zero DNS calls), returning `null` on invalid tokens.
  - When `providerId == PREF_DOH_CUSTOM`:
    - If `parseCustomDohUrl(customUrl) == null`, return `FailingDns("Custom DoH URL is invalid")` (throws `UnknownHostException` on both `lookup()` and `newCall()`).
    - Otherwise build `DnsOverHttps` with the clean bootstrap `OkHttpClient`, optional `bootstrapDnsHosts` (when non-empty), `includeServiceMetadata`, and shared `DnsCache`.
  - Pass `DohConfig` to both `NetworkClientFactory` and `FlareSolverr` ([FlareSolverr.kt:25](../core/network/src/main/java/app/akaread/network/FlareSolverr.kt#L25)).
- Preferences in `NetworkPreferences.kt`:
  - `KEY_DOH_CUSTOM_URL = "doh_custom_url"` (non-private or private? Keep `KEY_DOH_CUSTOM_URL` as a private/device-only key or regular pref? Note: private DoH endpoints like NextDNS `https://dns.nextdns.io/<profile-id>` or Control D personal tokens embed an **account identifier** in the path! Therefore store `KEY_DOH_CUSTOM_URL` under `Preference.privateKey("doh_custom_url")` so personal NextDNS/ControlD profile IDs are excluded from **Backup** by default!).
  - `KEY_DOH_CUSTOM_BOOTSTRAP_IPS = Preference.privateKey("doh_custom_bootstrap_ips")`.

#### B. Private-Pref Custom DNS-to-IP Hosts Override (`:core:network` + `:core:preferences`)
- Preference: `KEY_CUSTOM_DNS_HOSTS = Preference.privateKey("custom_dns_hosts")` + added to `NetworkPreferences.DEVICE_ONLY_KEYS` (excluded from **Backup** and sync).
- Parser (`CustomHostsParser`):
  - Accepts standard `/etc/hosts` lines (`1.2.3.4 example.com www.example.com`) and `host=ip1,ip2` lines; ignores blank lines and `#` comments; normalizes hosts to lowercase ASCII (IDNA punycode via `HttpUrl` canonicalization); supports exact hostnames and single-level/suffix wildcards (`*.example.com`).
  - Validates numeric IPv4/IPv6 literals strictly (using OkHttp/okio or regex + `InetAddress.getByAddress(bytes)`) so malformed lines report exact line numbers in the editor dialog and never block on DNS.
- `CustomHostsDns(delegate: Dns, entriesProvider: () -> CustomHostsTable) : Dns`:
  - `lookup(hostname)`: if `entriesProvider().resolve(hostname)` is non-empty, return those `InetAddress`es; else `delegate.lookup(hostname)`.
  - `newCall(request: Dns.Request)`:
    - If `entriesProvider().resolve(request.hostname)` is non-empty, return an immediate `Dns.Call` delivering `Dns.Record.IpAddress` records (deliberately omitting upstream `ServiceMetadata`/ECH records for overridden IPs so a user pointing a domain at a custom reverse proxy doesn't fail ECH handshake against the origin's public key).
    - Otherwise return `delegate.newCall(request)` verbatim — preserving full OkHttp 5.5 ECH!
- **WebView Parity Note:** Chromium WebView has no public custom host-resolver API. When `LocalProxyRelay` (§1) is active, direct-mode tunnels opened by the relay can resolve hosts through `CustomHostsDns`, giving opt-in WebView parity; document that without the relay, Custom Hosts applies to OkHttp traffic only.

#### C. Source `baseUrl` Override (`:core:network` + `:app`)
- **Storage & Backup Policy:**
  - Store `Map<Long, String>` (JSON `sourceId -> overrideBaseUrl`) in `NetworkPreferences.sourceBaseUrlOverrides()` under `Preference.privateKey("source_base_url_overrides")` (excluded from default **Backup** since LAN/mirror URLs can reveal private infrastructure, while remaining restorable if the user explicitly opts into `BACKUP_PRIVATE_PREFS`).
- **Validation (`SourceUrlOverrideValidator`):**
  - Requires `http://` or `https://` scheme, valid host, no embedded credentials, no query or fragment; normalizes by stripping trailing `/`.
- **Registry (`SourceUrlOverrideRegistry`):**
  - Updated reactively from `SourceManager.onlineSources` combined with `sourceBaseUrlOverrides().changes()`.
  - Builds a fast lookup table keyed by canonical `originalOrigin` (`scheme://host[:port]` + optional `basePath` prefix if the source's `baseUrl` has a path prefix like `/manga`).
  - Detects and flags origin collisions (two installed **Sources** sharing the same `baseUrl` host).
- **Interceptor (`BaseUrlRewriteInterceptor` — position #1 after `UncaughtExceptionInterceptor` in `NetworkClientFactory.client`):**
  - Checks if `request.url` matches an active override's `originalOrigin` (+ `originalBasePath` prefix).
  - Rewrites scheme, host, port, and base path prefix to `overrideUrl`, preserving remaining path segments, query parameters, and fragment.
  - Rewrites `Referer` and `Origin` headers **only** if their origin matches `originalOrigin` (prevents hotlink `403`s on image requests).
  - Strips any stale `Host` header if manually set by an extension so OkHttp derives `Host` from the rewritten URL.
- **WebView & UI Seams:**
  - Extension helper `HttpSource.effectiveHomeUrl(registry)`: rewrites `getHomeUrl().ifBlank { baseUrl }` through `SourceUrlOverrideRegistry`. Wire into all 6 `WebViewActivity.newIntent(...)` call sites (`BrowseSourceController.kt:616`, `ExtensionDetailsController.kt:387`, `ExtensionBottomSheet.kt:515`, `MangaDetailsController.kt:1680/1752`, `ReaderActivity.kt:3508`).
  - Expose **"Base URL override"** in `ExtensionDetailsController` (for every `HttpSource`, including non-`ConfigurableSource` extensions) and in `BrowseSourceController` overflow menu, with a 1-tap **"Reset to default"** button and a notice if the extension already provides its own mirror setting.

---

## 4. Interactive Cloudflare Challenge Dialog (`mihon#4351`)

### 4.1 Primary-Source Findings

1. **AkaRead Baseline ([WebViewChallengeResolver.kt](../core/network/src/main/java/app/akaread/network/interceptor/WebViewChallengeResolver.kt)):**
   - Already implements isolated JS world injection (`WebViewFeature.JS_INJECTION_IN_FRAME_AND_WORLD`, world `"akaReadChallenge"`), `LISTENER_SCRIPT` listening for `window.postMessage` `{source: "cloudflare-challenge", event: "interactiveBegin" | "fail"}`, and `Outcome.INTERACTIVE`.
   - Currently drops `Outcome.INTERACTIVE` straight to `CloudflareBypassException` in [CloudflareInterceptor.kt:148-150](../core/network/src/main/java/app/akaread/network/interceptor/CloudflareInterceptor.kt#L148-L150), forcing the user to manually tap "Open in WebView" and retry.
2. **Upstream Design ([`mihonapp/mihon#4351`](https://github.com/mihonapp/mihon/pull/4351), Apache-2.0):**
   - **Foreground-only gating via `StateFlow.subscriptionCount`:** `CloudflareChallengeQueue.add()` checks `showCloudflareChallenges` preference AND `_challenges.subscriptionCount.value > 0`. The Compose dialog collects with `collectAsStateWithLifecycle(minActiveState = Lifecycle.State.RESUMED)`. Consequently, background WorkManager jobs (`LibraryUpdateJob`, background `DownloadManager`) see `subscriptionCount == 0` and fail fast instead of blocking indefinitely!
   - **Turnstile DOM Isolation Constraint:** Querying `input[name=cf-turnstile-response]` from the page's main JS execution world causes Cloudflare's anti-tamper script to invalidate the challenge. The widget-rect polling script (`WIDGET_SCRIPT`) **must ONLY be injected in an isolated execution world** (`WebViewFeature.JS_INJECTION_IN_FRAME_AND_WORLD`).
   - **Theme Context:** A `WebView` created with `Application` context always reports light mode to `prefers-color-scheme`; wrapping `context` in `ContextThemeWrapper` matching `AppCompatDelegate.getDefaultNightMode()` / system night mode makes Turnstile render cleanly in dark mode.
   - **Per-Host Cancel Debounce:** Tracking a `hostCancels` generation counter in `CloudflareInterceptor` ensures that if 8 concurrent chapter/image requests queue behind `hostLocks[host]` and the user cancels the dialog, the other 7 waiting calls immediately abort instead of re-opening the dialog 7 times.

### 4.2 Concrete Implementation Design

1. **`CloudflareChallengeQueue` (`:core:network`, provided as `@SingleIn(AppScope::class)` in `AkaReadAppGraph`):**
   ```kotlin
   data class InteractiveCloudflareChallenge(
       val id: Long,
       val host: String,
       val url: String,
       val webView: WebView,
       val widgetRect: StateFlow<Rect?>,
       val onCancel: () -> Unit,
       val onOpenInWebView: (() -> Unit)? = null,
   )
   ```
   - `enqueue(challenge): Boolean`: returns `false` if `!enabledProvider()` or `_challenges.subscriptionCount.value == 0`; appends to `_challenges` list and returns `true`.
   - `remove(challenge)` removes it cleanly on completion, timeout, cancellation, or render-process crash.
2. **`WebViewChallengeResolver` Enhancements (`:core:network`):**
   - Create challenge `WebView` with a night-mode-aware `ContextThemeWrapper(context, themeRes)`.
   - When `WebViewFeature.JS_INJECTION_IN_FRAME_AND_WORLD` is supported, inject `LISTENER_SCRIPT + WIDGET_SCRIPT` into the isolated world `"akaReadChallenge"`:
     - On `data?.source === "cloudflare-challenge" && data.event === "interactiveBegin"`, poll `document.querySelector("input[name=cf-turnstile-response]")?.parentElement` every 200 ms, call `scrollIntoView({block: "center"})`, compute CSS-to-physical pixel rect `[left, top, left + min(width, 300), top + height] * devicePixelRatio`, and post `"widget:l,t,r,b"` (stop polling once page navigates/unloads).
   - **State machine & timeouts inside `CloudflareChallenge.run(view)`:**
     - Phase 1 (headless auto-solve): `withTimeoutOrNull(30.seconds)` waiting for `CLEARED`, `INTERACTIVE`, or `FAILED`.
     - On `"interactiveBegin"`: attempt `challengeQueue.enqueue(interactive)`.
       - If rejected (disabled or backgrounded): immediately complete `Outcome.INTERACTIVE` (fail fast).
       - If accepted: transition to Phase 2 with a **3-minute** interactive timeout (`withTimeoutOrNull(3.minutes)`), concurrently monitoring `isCanceled()` (checking every 250 ms or via OkHttp call cancellation listener) so navigating away/canceling the request immediately dismisses the dialog and destroys the WebView!
     - On `onPageFinished` with fresh `cf_clearance` cookie (`hasClearance(url) == true`): complete `Outcome.CLEARED` → automatically dismisses the dialog and retries the original OkHttp request seamlessly!
     - In `finally` (on Main dispatcher): `challengeQueue.remove(interactive)`, `(view.parent as? ViewGroup)?.removeView(view)`, remove JS listeners/scripts, `view.stopLoading()`, `view.destroy()`.
3. **`CloudflareInterceptor` Cancel Tracking (`:core:network`):**
   - Capture `val cancelsBefore = hostCancels[host] ?: 0` before entering `lock.write`.
   - If the user cancels an interactive challenge, increment `hostCancels.merge(host, 1, Int::plus)`.
   - Any queued call entering `lock.write` that observes `(hostCancels[host] ?: 0) != cancelsBefore` and `!isCleared(...)` closes the response and throws `CloudflareBypassException(failureMessage)` without re-prompting.
4. **Compose Dialog (`CloudflareChallengeDialog.kt`, `:app`):**
   - Mounted inside `AppComposeTheme` in BOTH [MainActivity.kt:584](../app/src/main/java/app/akaread/ui/main/MainActivity.kt#L584) (`MainShellHost`) and [ReaderActivity.kt:1345](../app/src/main/java/app/akaread/ui/reader/ReaderActivity.kt#L1345) (`ReaderComposeChromeRoot`).
   - Collects `queue.challenges.collectAsStateWithLifecycle(minActiveState = Lifecycle.State.RESUMED)`.
   - Renders an M3 `AlertDialog` (`dismissOnClickOutside = false`):
     - Title: *"Verify you are human"* / subtitle with `challenge.host` (plus queued count badge if `challenges.size > 1`).
     - Body: `CroppedWebView(challenge.webView, windowSize, widgetRect)` — measures the WebView at full window size so Turnstile's anti-bot viewport checks pass, clips to `widgetRect` when known (or centered `260.dp` window fallback on older WebViews lacking isolated world), and detaches `(webView.parent as? ViewGroup)?.removeView(webView)` before re-attaching if the user switched between `MainActivity` and `ReaderActivity`.
     - Actions: **Cancel** (`challenge.onCancel`) and **Open in WebView** (cancels inline dialog and opens full `WebViewActivity` as an escape hatch for non-Turnstile challenges).
   - Preference: `NetworkPreferences.showCloudflareChallenges()` (`KEY_SHOW_CLOUDFLARE_CHALLENGES = "pref_show_cloudflare_challenges"`, default `true`), surfaced in `AdvancedSettingsScreen` → Network.

---

## 5. Clean-Room Built-In WebView Ad-Blocking (`Kahon@b5855d8cc`, `keiyoushi#8905`)

### 5.1 Primary-Source & License Findings

1. **Problem statement ([`keiyoushi/extensions-source#8905`](https://github.com/keiyoushi/extensions-source/issues/8905)):** Many manga **Sources** inject aggressive pop-under / redirect-loop ad scripts in WebView that hijack taps while users are trying to log in or clear bot checks.
2. **Clean-room architecture reference ([`AmanoTeam/Kahon@b5855d8cc`](https://github.com/AmanoTeam/Kahon/commit/b5855d8ccd2b0241a50b38ceed8bebc392dc1749) — commit metadata only, zero source read or copied):** Intercepts requests inside WebView via `WebViewClient.shouldInterceptRequest` using a toggleable ad-block engine wired into Settings and WebView chrome.
3. **Filter List Licensing Audit (Critical for Apache-2.0 AkaRead):**
   - `StevenBlack/hosts`: **MIT License** (permissive; safe to bundle or fetch).
   - `AdguardTeam/AdguardFilters` and `sjhgvr/oisd`: **GPL-3.0**; `EasyList`: **GPL-3.0 / CC BY-SA 3.0**. **NEVER vendor or check GPL/CC-BY-SA filter lists into AkaRead's Apache-2.0 repository!**
   - **Clean solution:** Ship a tiny (<50 KB) clean-room / MIT-licensed baseline host list (e.g., curated ad/pop-under domains or optional MIT `StevenBlack/hosts` subset) AND support **user-initiated runtime download/refresh** of standard hosts / ABP filter-list URLs cached privately in `context.filesDir/adblock/` with `ETag` / `If-Modified-Since` conditional GETs!

### 5.2 Concrete Clean-Room Implementation Design

1. **Performance Target:** `shouldInterceptRequest` runs synchronously on Chromium's WebView IO thread for every subresource. Matching MUST be lock-free, allocation-minimal, and **< 50 µs p99** with **< 6 MB heap**.
2. **`WebViewAdBlockEngine` (`:core:network`):**
   - Immutable snapshot swapped atomically via `AtomicReference<AdBlockIndex>` when lists reload off the main thread.
   - **Data structures in `AdBlockIndex`:**
     - `blockedDomains: Set<String>` (exact & suffix-matched domains parsed from `0.0.0.0 host`, `127.0.0.1 host`, and ABP `||host^` rules).
     - `thirdPartyBlockedDomains: Set<String>` (rules with `$third-party` option — only block when `requestHost.topPrivateDomain() != pageHost.topPrivateDomain()`).
     - `exceptionDomains: Set<String>` (ABP `@@||host^` allow rules).
     - `blockedSubstrings: List<String>` (compact high-signal third-party ad-path tokens such as `/popunder.js`, `/pagead/`, capped at ≤ 256 tokens to guarantee bounded worst-case scan time).
   - **Lookup algorithm (`evaluate(requestUrl, pageUrl, isMainFrame): BlockDecision`):**
     1. If disabled or `pageUrl` host is in the user's **paused/allowlisted sites** set → `ALLOW`.
     2. **Main-frame protection:** If `isMainFrame == true`, return `ALLOW` (never blank a user-intended page load; ad popups are handled separately in `onCreateWindow` / `shouldOverrideUrlLoading`!).
     3. **Non-overridable Auth & Anti-Bot Safety Allowlist (runs BEFORE any blocklist check!):**
        - Same-site protection: if `requestUrl.topPrivateDomain() == pageUrl.topPrivateDomain()` and `requestUrl.host` is not an explicit third-party ad subdomain in `blockedDomains` (or even safer: never block same-origin scripts/XHRs by default unless explicitly matched as a known ad-only host; allow same-origin stylesheets/images/XHRs).
        - Hardcoded protected hosts (exact or suffix match):
          - Cloudflare: `challenges.cloudflare.com`, `turnstile.cloudflare.com`, `cf-assets.com`
          - Captcha: `hcaptcha.com`, `recaptcha.net`, `gstatic.com` (for `/recaptcha`), `ddos-guard.net`, `arkoselabs.com`, `funcaptcha.com`
          - OAuth / Trackers / Login: `accounts.google.com`, `appleid.apple.com`, `discord.com`, `github.com`, `anilist.co`, `myanimelist.net`, `mangadex.org`, `auth.mangadex.org`
     4. Walk DNS suffixes of `requestUrl.host` from full host up to eTLD+1 (`a.b.c.com` → `b.c.com` → `c.com`, max ~5 lookups):
        - Check `exceptionDomains` first → if matched, `ALLOW`.
        - Check `blockedDomains` → if matched, `BLOCK`.
        - If third-party (`requestTopDomain != pageTopDomain`), check `thirdPartyBlockedDomains` → if matched, `BLOCK`.
     5. If third-party, check compact `blockedSubstrings` against `requestUrl.encodedPath`.
3. **WebView Integration Seams (`:app`):**
   - **CRITICAL:** Wire `WebViewAdBlockEngine` ONLY into `WebViewActivity` (`BaseWebViewActivity` / `WebViewActivity.kt`) — **NEVER** into `WebViewChallengeResolver` (keeps automated & interactive Cloudflare verification 100% pristine!).
   - In `WebViewActivity.createWebViewClient()`:
     - Track `currentPageUrl: AtomicReference<HttpUrl?>` updated on `onPageStarted` / `doUpdateVisitedHistory` (because `shouldInterceptRequest` executes off the main thread where calling `view.url` throws `RuntimeException`!).
     - Override `shouldInterceptRequest(view, request)`: if `engine.evaluate(...) == BLOCK`, increment an `AtomicInteger` blocked counter for the active page and return an empty `WebResourceResponse("text/plain", "utf-8", 200, "OK", emptyMap(), ByteArrayInputStream(ByteArray(0)))`; else return `null`.
     - In `BaseWebViewActivity.onCreateWindow` ([BaseWebViewActivity.kt:275](../app/src/main/java/app/akaread/ui/webview/BaseWebViewActivity.kt#L275)) and `WebViewActivity.shouldOverrideUrlLoading`: block cross-origin popup navigations targeting a host in `blockedDomains` (directly solving `keiyoushi#8905`'s "new tab ad" loop!).
   - In [WebViewScreen.kt](../app/src/main/java/app/akaread/ui/webview/compose/WebViewScreen.kt) overflow menu:
     - Show **"Ad blocker (N blocked)"** / **"Pause ad blocker for this site"** toggle so a user can immediately un-break any site with one tap.
   - In `AdvancedSettingsScreen` → Network:
     - **"Block ads in WebView"** switch (default `true` once shipped, or opt-in during beta), **"Update ad-block filter lists"** action + last-updated timestamp, and **"Manage filter list URLs"** (validating `https://` only, bounded max list size e.g. 10 MiB / 250k rules to prevent OOM).

---

## 6. Per-Source Cookie Inspector & Netscape `cookies.txt` / JSON Import-Export (`mihon#1722`, `mihon#3639`, `keiyoushi#1400`)

### 6.1 Primary-Source Findings

1. **Android WebView Cookie Storage & Public APIs (verified from `webkit-1.18.0.aar`, [AndroidCookieJar.kt:55](../extension-abi/src/main/java/eu/kanade/tachiyomi/network/AndroidCookieJar.kt#L55), and Chromium Android WebView docs):**
   - `androidx.webkit.CookieManagerCompat.getCookieInfo(CookieManager.getInstance(), url)` (guarded by `WebViewFeature.GET_COOKIE_INFO`) returns full RFC 6265 `Set-Cookie`-style strings with `Domain`, `Path`, `Expires`, `Secure`, `HttpOnly`, and `SameSite` attributes using a **stable public AndroidX API**.
   - `CookieManager.setCookie(url, setCookieHeader)` + `CookieManager.flush()` is the **only** safe write path (Chromium holds an in-memory cookie monster + SQLite write lock; writing directly to `app_webview/Default/Cookies` corrupts or gets overwritten by Chromium).
   - **Evaluating [`mihonapp/mihon#3639`](https://github.com/mihonapp/mihon/pull/3639) (Apache-2.0):** Mihon `#3639` opens `app_webview/Default/Cookies` read-only via SQLite (`SQLITE_OPEN_READONLY`) to enumerate *all* hosts globally (converting Chrome's microsecond epoch since `1601-01-01T00:00:00Z` via `(expires_utc / 1_000_000L) - 11_644_473_600L`), while performing all writes through `CookieManager`. On Android WebView, Chromium intentionally stores `Cookies` SQLite values in plaintext inside the app sandbox (per Chromium's "Won't Fix" bug policy).
   - **Recommended Hybrid Architecture for AkaRead:**
     - **Per-Source Cookie Inspector (Primary):** Use **only public `CookieManagerCompat.getCookieInfo`** queried against the Source's `baseUrl`, `getHomeUrl()`, effective `baseUrl` override, and `https://<topPrivateDomain>/` (falling back to `CookieManager.getCookie` if `GET_COOKIE_INFO` is unavailable). Zero dependency on private Chromium SQLite schemas!
     - **Global Cookie Manager (Secondary, Settings → Advanced):** Lists all installed **Sources'** domains via `CookieManagerCompat.getCookieInfo` first, PLUS an optional defensive `runCatching` read-only SQLite host-discovery helper (`SELECT DISTINCT ltrim(host_key, '.') FROM cookies` with `SQLITE_OPEN_READONLY` after `cookieManager.flush()`) solely to discover non-Source hosts (like Tracker/CDN domains), then reads those hosts' cookies via `CookieManagerCompat.getCookieInfo`! If Chromium ever changes its internal SQLite schema, AkaRead degrades gracefully to installed-Source hosts instead of crashing.
2. **Import/Export Format Specs:**
   - **Netscape `cookies.txt` (curl / "Get cookies.txt LOCALLY"):** 7 TAB-separated columns: `domain`, `includeSubdomains` (`TRUE`/`FALSE`), `path`, `secure` (`TRUE`/`FALSE`), `expiration` (Unix seconds; `0` = session cookie), `name`, `value`. Lines starting with `#HttpOnly_` set `httpOnly = true` and strip the prefix before parsing; other `#` lines and blank lines are comments. Clamp expiry to `253_402_300_799L` (`9999-12-31T23:59:59Z`, max 4-digit RFC 1123 year).
   - **Browser Extension JSON (Cookie-Editor / EditThisCookie):** JSON array of objects `{ domain, name, value, path, expirationDate?, hostOnly?, httpOnly?, secure?, sameSite? }` (`sameSite` maps `"no_restriction"` → `None`, `"lax"` → `Lax`, `"strict"` → `Strict`, `"unspecified"`/`null` → `Unspecified`).
3. **Security & RFC 6265bis Invariants:**
   - **No Supercookies:** Reject any cookie whose `domain` is a public suffix (`HttpUrl.topPrivateDomain() == null`, e.g., `.com`, `.co.uk`, `.github.io`) or an IP address with `hostOnly == false`.
   - **Strict Per-Source Domain-Suffix Confinement:** When importing in **Per-Source** mode for `sourceUrl`, **reject** any cookie whose registrable domain (`cookieHost.topPrivateDomain()`) does not match `sourceUrl.topPrivateDomain()` (for IP-based self-hosted sources, require exact host equality). Surface a clear summary: *"Imported N cookies, skipped M (X wrong domain, Y expired, Z invalid)"* so users know why third-party cookies in a browser export were filtered out!
   - **Header-Injection & Prefix Guards:** Reject cookie `name` containing control chars, whitespace, or RFC 6265 separators (`()<>@,;:\"/[]?={}`); reject `value` containing `\r`, `\n`, `\u0000`, or `;`; enforce `__Secure-` ⇒ `secure == true` and `__Host-` ⇒ `secure == true && hostOnly && path == "/"`; reject `SameSite=None` when `!secure`.
   - **Backup & Logging Exclusion:** Cookies live exclusively in WebView's `CookieManager` (already excluded from `.akabk` **Backups** and `backup_rules.xml`), are **never** written to `SharedPreferences` or Room, and are **never** logged. Export UI displays a clear warning (*"Exported cookies contain active login and Cloudflare session tokens. Store securely and do not share."*) and uses SAF `ACTION_CREATE_DOCUMENT` (defaulting to `.txt` or `.json`, never writing to world-readable shared directories automatically).

### 6.2 Concrete Implementation Design

- **Pure-Kotlin Domain/Codec Layer (`:core:network` — 100% JVM-testable!):**
  - `ManagedCookie` (`domain`, `name`, `value`, `path`, `hostOnly`, `expiresAtEpochSeconds: Long?`, `secure`, `httpOnly`, `sameSite: CookieSameSite`).
  - `NetscapeCookieCodec`: `parse(text, nowEpochSeconds)` and `format(cookies)`.
  - `JsonCookieCodec`: `parse(jsonText, nowEpochSeconds)` and `format(cookies)` using `kotlinx.serialization.json`.
  - `CookieImportAutoDetector`: detects JSON array (`trimmed.startsWith("[")`) vs Netscape format.
  - `CookieDomainValidator`: validates RFC 6265 token syntax, control-char/CRLF rejection, `__Secure-`/`__Host-` invariants, `SameSite=None` + `Secure`, non-public-suffix via OkHttp `HttpUrl.topPrivateDomain()`, and per-Source eTLD+1 confinement.
  - `ManagedCookie.toSetCookieHeader()` and `toDeleteCookieHeader()`: formats compliant `Set-Cookie` headers with RFC 1123 `Expires` (UTC), `Path`, conditional `Domain` (omitted when `hostOnly`), `Secure`, `HttpOnly`, and `SameSite`.
- **Android Bridge (`CookieStoreManager`, `:core:network`):**
  - `getCookiesForUrl(url: HttpUrl): List<ManagedCookie>` (uses `CookieManagerCompat.getCookieInfo` → `Cookie.parse` + raw `SameSite`/`HttpOnly` extraction, fallback to `CookieManager.getCookie`).
  - `setCookies(cookies: List<ManagedCookie>)`: writes each via `CookieManager.setCookie(targetUrl, cookie.toSetCookieHeader())` (using `https://` when `secure` or default) and calls `CookieManager.flush()` once at the end.
  - `deleteCookie(cookie)` / `clearHost(url)`: delegates to `AndroidCookieJar.remove(...)` / `toDeleteCookieHeader()`.
- **UI Seams (`:app`):**
  - **Per-Source Cookie Inspector screen/sheet** (Compose, accessible from `WebViewScreen` overflow menu *"Inspect cookies"*, `ExtensionDetailsController` per-Source menu, and `SettingsAdvancedController` → Network → *"Cookie manager"*):
    - Displays cookie name, masked value (tap to reveal / copy), domain, path, expiry, and `HttpOnly`/`Secure`/`SameSite` chips (highlighting `cf_clearance`!).
    - Actions: **Add / Edit cookie**, **Delete single**, **Clear all for source**, **Import** (paste text or SAF `ACTION_OPEN_DOCUMENT` for Netscape `.txt` / JSON), and **Export** (copy or SAF `ACTION_CREATE_DOCUMENT` with sensitivity warning dialog).

---

## 7. Shared-File Touchpoints & Coordination Map

No Room schema changes and no `gradle/libs.versions.toml` dependency additions are needed. The exact shared files touched during implementation are:

| File | Track 1 Changes |
| --- | --- |
| `gradle/libs.versions.toml` | **No changes required** (`okhttp 5.5.1`, `okhttp-dnsoverhttps 5.5.1`, `androidx.webkit 1.18.0`, `compileSdk 37.2` already present). |
| `app/src/main/res/xml-v37/network_security_config.xml` | **New resource qualifier file:** adds `<domainEncryption mode="enabled" />` inside `<base-config>` for API 37+ without altering API 26–36 XML. |
| `app/src/main/AndroidManifest.xml` | **No changes required** (`INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_LOCAL_NETWORK`, and `networkSecurityConfig` already declared). |
| `core/preferences/.../NetworkPreferences.kt` | Add keys: `KEY_DOH_CUSTOM_URL` (private), `KEY_DOH_CUSTOM_BOOTSTRAP_IPS` (private), `KEY_ENABLE_ECH`, `KEY_CUSTOM_DNS_HOSTS` (private + device-only), `KEY_SOURCE_BASE_URL_OVERRIDES` (private), `KEY_PROXY_GLOBAL_CONFIG` (private + device-only), `KEY_PROXY_SOURCE_OVERRIDES` (private + device-only), `KEY_PROXY_BYPASS_HOSTS` (private + device-only), `KEY_PROXY_CREDENTIALS_ENC` (private + device-only), `KEY_SHOW_CLOUDFLARE_CHALLENGES`, `KEY_WEBVIEW_ADBLOCK_ENABLED`, `KEY_WEBVIEW_ADBLOCK_LIST_URLS`, `KEY_WEBVIEW_ADBLOCK_PAUSED_HOSTS`. Update `DEVICE_ONLY_KEYS`. |
| `core/preferences/.../PreferenceBackupMetadata.kt` & `app/.../BackupConst.kt` & `app/.../SyncDeviceSkipList.kt` | Automatically inherit `NetworkPreferences.DEVICE_ONLY_KEYS`; add tests in `BackupPreferenceCompatibilityTest` verifying proxy credentials, custom hosts, and custom DoH URLs are excluded from **Backup** and sync. |
| `core/network/.../AppNetworkFactory.kt` | Extend `NetworkConfig`; register interceptor chain order: `UncaughtExceptionInterceptor` → `BaseUrlRewriteInterceptor` → `UserAgentInterceptor` → `ProxyRoutingInterceptor` → `SourceRateLimitBackoffInterceptor` → `CompressionInterceptor` → `CloudflareInterceptor`; configure dynamic `Dns` (`CustomHostsDns` → `DnsOverHttps` / `AndroidDns` / `Dns.SYSTEM`); redact `Proxy-Authorization` & `Proxy-Authenticate` in `SENSITIVE_HEADERS`. |
| `core/network/.../DohProviders.kt` & `FlareSolverr.kt` | Add `PREF_DOH_CUSTOM = 13`, `DohConfig`, `parseCustomDohUrl`, `parseNumericIpLiterals`, fail-closed `FailingDns`, shared `DnsCache`, `includeServiceMetadata`, and `AndroidDns` fallback on API 29+. |
| `core/network/.../WebViewChallengeResolver.kt` & `CloudflareInterceptor.kt` | Wire `CloudflareChallengeQueue`, isolated-world `WIDGET_SCRIPT`, themed `ContextThemeWrapper`, 3-min interactive timeout, `hostCancels` debounce, and `onReceivedHttpAuthRequest` for `LocalProxyRelay`. |
| `app/.../di/AkaReadAppGraph.kt` & `app/.../network/AppNetworkBridge.kt` | Provide `CloudflareChallengeQueue`, `LocalProxyRelay`, `ProxyCredentialStore`, `SourceUrlOverrideRegistry`, `WebViewAdBlockEngine`, and `CookieStoreManager` as `@SingleIn(AppScope::class)` singletons; wire into `AppNetworkFactory`. |
| `app/.../ui/main/MainActivity.kt` & `app/.../ui/reader/ReaderActivity.kt` | Mount `CloudflareChallengeDialog()` inside `AppComposeTheme` (resumed-lifecycle gated). |
| `app/.../ui/webview/BaseWebViewActivity.kt`, `WebViewActivity.kt`, `WebViewScreen.kt` | Hook `WebViewAdBlockEngine` (`shouldInterceptRequest` + popup guard), `LocalProxyRelay` `onReceivedHttpAuthRequest`, and overflow menu items (*"Pause ad blocker on this site"*, *"Inspect cookies"*). |
| `app/.../ui/setting/SettingsAdvancedController.kt` & `AdvancedSettingsScreen.kt` | Add Network settings rows (Custom DoH inline URL, ECH toggle, Proxy config, Custom Hosts editor, Interactive Cloudflare toggle, WebView Ad-Blocking + filter lists, Cookie Manager) to **both** Compose UI and `setupPreferenceScreen` (for Settings search!). |
| `app/.../ui/extension/details/ExtensionDetailsController.kt` & `app/.../ui/source/browse/BrowseSourceController.kt` | Per-Source overrides UI: Base URL override, Per-Source Proxy override, and Per-Source Cookie Inspector entry points; use `effectiveHomeUrl` for `WebViewActivity.newIntent`. |
| `app/src/main/res/values/strings.xml` | Add user-facing strings & plurals (e.g., interactive Cloudflare waiting count plural, proxy/DoH/ECH/adblock/cookie labels and warnings). |

---

## 8. High-Signal JVM Unit Test Plan (`AGENTS.md` Compliant)

All tests below are plain JUnit 4 JVM unit suites (zero Android harness/Robolectric, zero `Thread.sleep` races, deterministic clocks/loopback sockets), targeting real data-integrity, protocol, and security/confinement boundaries under `core/network/src/test/java/app/akaread/network/` and `app/src/test/java/app/akaread/`:

1. **`core/network/.../proxy/LocalProxyRelayTest.kt`** *(Protocol + Security Boundary)*
   - Spins up `LocalProxyRelay` on `127.0.0.1:0` against an in-process fake RFC 1928/1929 SOCKS5 server (capturing auth method negotiation, username/password bytes, and verifying `ATYP=0x03 DOMAINNAME` is sent so local DNS never leaks) and an in-process echo target server.
   - Asserts: (a) unauthenticated or wrong-token client receives `407 Proxy Authentication Required` and connection closes; (b) valid `Proxy-Authorization` + `CONNECT` tunnels bidirectional bytes cleanly across half-close; (c) per-host routing dispatches Source A through SOCKS5, Source B through HTTP proxy, and `127.0.0.1`/bypass host directly; (d) `stop()` closes listener and cancels active sockets without leaking threads.
2. **`core/network/.../proxy/ProxyRoutingInterceptorTest.kt`** *(OkHttp 5.4+ Seam + Redaction)*
   - Verifies precedence (`bypass > source override > global > DIRECT`), confirms `OkHttpClient` uses `chain.withProxy` / `withProxyAuthenticator` dynamically per host, and asserts `createHttpLoggingInterceptor(redactSensitiveHeaders = true)` redacts `Proxy-Authorization` and `Proxy-Authenticate` headers.
3. **`core/network/.../DohProvidersTest.kt` (extend existing)** *(Data Integrity + Fail-Closed + ECH Contract)*
   - Verifies `PREF_DOH_CUSTOM = 13` with valid `https://` URL builds `DnsOverHttps` with `includeServiceMetadata` reflecting the ECH flag; rejects `http://`, userinfo, whitespace, and retired ID `9`.
   - Verifies fail-closed invariant: `PREF_DOH_CUSTOM` with blank/invalid URL throws `UnknownHostException` on both `lookup()` and `newCall()` (never falls back to `Dns.SYSTEM`).
   - Verifies `parseNumericIpLiterals` accepts valid IPv4/IPv6 and rejects hostnames without network calls.
4. **`core/network/.../dns/CustomHostsDnsTest.kt`** *(Protocol + ECH Preservation Invariant)*
   - Parses `/etc/hosts`, `host=ip1,ip2`, IPv6, `#` comments, wildcard `*.example.com`, and rejects malformed lines with line numbers.
   - Uses a fake `Dns` implementing `newCall()` returning `Dns.Record.ServiceMetadata(echConfigList)`: asserts **non-overridden** hosts preserve `ServiceMetadata` end-to-end (proving the decorator does not break OkHttp 5.5 ECH!), while **overridden** hosts return only the configured `IpAddress` records.
5. **`core/network/.../SourceBaseUrlRewriteInterceptorTest.kt`** *(URL/Header Rewrite Integrity)*
   - Asserts path, query, and fragment preservation when rewriting `originalOrigin` → `overrideOrigin`; asserts `Referer` and `Origin` are rewritten **only** when matching `originalOrigin` (third-party `Referer` left intact); asserts non-matching hosts pass through unchanged; asserts URL validator rejects credentials, queries, fragments, and non-HTTP(S) schemes.
6. **`core/network/.../interceptor/CloudflareChallengeQueueTest.kt`** *(Concurrency & Lifecycle Invariant)*
   - Verifies `enqueue()` returns `false` when disabled or when `subscriptionCount == 0` (simulating background `LibraryUpdateJob`), returns `true` when a foreground collector is subscribed, preserves FIFO ordering, and verifies `hostCancels` debounce in `CloudflareInterceptor` fails waiting sibling requests on the same host without re-triggering the resolver.
7. **`core/network/.../adblock/WebViewAdBlockEngineTest.kt`** *(Correctness + Safety Allowlist)*
   - Parses hosts format (`0.0.0.0`), ABP `||domain^`, `$third-party`, and `@@||exception^` rules.
   - Asserts: (a) main-frame requests are never blocked; (b) Cloudflare (`challenges.cloudflare.com`), Turnstile, hCaptcha, reCAPTCHA, DDoS-Guard, and OAuth hosts are **never** blocked even if present in a loaded filter list; (c) same-site requests bypass `$third-party` rules while third-party ad subdomains are blocked; (d) per-site pause allowlist overrides blocking.
8. **`core/network/.../cookie/CookieCodecAndValidatorTest.kt`** *(Format Roundtrip + Domain Confinement Security Boundary)*
   - Table-driven Netscape `cookies.txt` (incl. `#HttpOnly_`, `\r\n`, session expiry `0`, expired skip, 4-digit year clamp) and EditThisCookie/Cookie-Editor JSON roundtrips + auto-detection.
   - Security boundary assertions: rejects public suffixes (`.com`, `.co.uk`), rejects cross-domain cookies in per-Source import (`evil.com` into `manga.example.com`), allows same-eTLD+1 subdomain cookies (`cdn.example.com` into `www.example.com`), rejects CRLF / `;` header injection in name/value, and enforces `__Secure-`, `__Host-`, and `SameSite=None` + `Secure` invariants.
9. **`app/src/test/.../data/backup/BackupPreferenceCompatibilityTest.kt` (extend existing)** *(Backup / Sync Privacy Boundary)*
   - Asserts all new private/device-only network preference keys (`proxy_credentials_enc`, `proxy_global_config`, `proxy_source_overrides`, `custom_dns_hosts`, `doh_custom_url`, `source_base_url_overrides`) are excluded from default **Backup** (`BackupConst.shouldBackupAppPreference`) and that device-only keys remain excluded even with `includePrivate = true` and in `SyncDeviceSkipList`.

---

## 9. Key Blockers, Risks & Design Tradeoffs

1. **No hard blockers** — all platform APIs (`compileSdk 37.2`, `okhttp 5.5.1`, `webkit 1.18.0`) are already on the classpath.
2. **WebView Per-Source Proxy & Custom Hosts Tradeoff:** Because `androidx.webkit.ProxyController` is process-global and WebView lacks a Java host-resolver hook, routing WebView through `LocalProxyRelay` on `127.0.0.1:<port>` is the cleanest way to support authenticated SOCKS5, per-Source WebView proxies, and optional WebView custom-hosts parity without root or VPNService. When no proxies (and no WebView hosts relay) are configured, the relay stays completely shut down and `ProxyController` override is cleared (zero steady-state cost).
3. **Interactive Cloudflare Dialog & Fragment/Activity Switching:** AkaRead uses a hybrid Conductor + Compose host in `MainActivity` and a separate `ReaderActivity`. Mounting `CloudflareChallengeDialog()` in both activities with `Lifecycle.State.RESUMED` collection and reparenting `(webView.parent as? ViewGroup)?.removeView(webView)` ensures smooth transitions without leaking `WebView`s or blocking background workers.
4. **Filter List Licensing:** Keep all GPLv3 filter lists (AdGuard, OISD, EasyList) strictly out of the git repository; use runtime user-fetched lists (or a minimal MIT/clean-room starter list) so AkaRead remains cleanly Apache-2.0.
