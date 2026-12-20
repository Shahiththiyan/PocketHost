# PocketHost

**Turn any old Android phone into a 24/7 public HTTPS web server & backend tunnel — no root, no router port forwarding, and zero complicated setup.**

[![Release](https://img.shields.io/badge/Release-v1.5.0-0ea5e9?style=flat)](https://github.com/Shahiththiyan/PocketHost/releases/latest)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Ktor CIO](https://img.shields.io/badge/Ktor-CIO%20Server-087CFA?logo=ktor&logoColor=white)](https://ktor.io)
[![Cloudflare Tunnel](https://img.shields.io/badge/Cloudflare-Quick%20%26%20Custom%20Domain-F38020?logo=cloudflare&logoColor=white)](https://developers.cloudflare.com/cloudflare-one/connections/connect-networks/)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

---

## Why PocketHost?

PocketHost combines a fast embedded **Ktor CIO static web server** and Cloudflare's official **`cloudflared` tunnel** inside one clean, beginner-friendly Android app with a **3-Step Quick Setup** dashboard.

### Key Features

- **Simple 3-Step Quick Setup + Built-In `?` Help Guide** — Plain-English setup flow (`Step 1: What to host` → `Step 2: Pick folder or port` → `Step 3: How people open it`), smart next-step hints, collapsible **Advanced Settings**, and 1-tap **Copy**, **Open**, and **QR Code** sharing.
- **Website Folder Mode (Embedded Ktor CIO Server)**
  - Serves HTML, CSS, JS, images, SVG, fonts, JSON, and media directly from any folder picked via Android's **Storage Access Framework (SAF / `DocumentFile`)**.
  - Supports **Modern Web App Mode (React / Vue / Vite SPA routing)**, **HTTP `Range` (`206 Partial Content`)** video/audio seeking, trailing-slash `301` subdirectory redirects, weak `ETag` / `304 Not Modified`, directory caching, and **1-tap Recent Folders** switching.
- **Backend / Termux Mode (Port Forwarding)**
  - Expose **any** local backend running on your phone (**Node.js / Express / Next.js**, **Python Flask / FastAPI / Django**, **PHP / WordPress**, **Go / Rust** in Termux) with 1-tap presets (`3000 · Node.js`, `5000 · Flask`, `8000 · Python`, `8080 · PHP`) over public Cloudflare HTTPS.
- **Three Link & Domain Modes**
  - **Free Public Link (`*.trycloudflare.com`):** Instant public HTTPS URL with zero account or credit card required.
  - **Custom Domain (Cloudflare Zero Trust):** Paste your Tunnel Token (or the full `cloudflared service install ...` command — auto-extracted!) to host permanently on your own domain with automatic Cloudflare SSL.
  - **Wi-Fi Only:** Fast offline LAN server (`0.0.0.0:<port>`) for local devices on the same router.
- **Android Native DNS & 24/7 Uptime**
  - Bundles `libcloudflared.so` for both `arm64-v8a` and `armeabi-v7a` (`useLegacyPackaging = true` for Android 10+ W^X compatibility).
  - Resolves Cloudflare edge endpoints in parallel via Android's native DNS (`--edge <ip>:7844`) to bypass Go's `/etc/resolv.conf` DNS failure on Android.
  - Single `HostForegroundService` (`specialUse`) with persistent notification, `PARTIAL_WAKE_LOCK`, `WifiLock`, battery optimization exemption helper, and automatic `ConnectivityManager` reconnect with exponential backoff.

---

## Security & Hardening

- **Encrypted Credentials at Rest:** Cloudflare Tunnel Tokens are encrypted via **Android Keystore AES-256-GCM** (`SecureTokenCipher`) with random 96-bit IVs and excluded from cloud backups and device transfers (`allowBackup="false"` + `data_extraction_rules.xml`).
- **Screenshot & Process Protection:** Enables `FLAG_SECURE` dynamically whenever a Tunnel Token is unmasked on screen, passes tokens to `cloudflared` strictly via environment variable (`TUNNEL_TOKEN`, never CLI args), scrubs token patterns from logs, and zero-overwrites ephemeral Quick Tunnel credentials before deletion.
- **Hardened HTTP & Tunnel Layer:**
  - Blocks `..`, `%2e%2e`, dotfiles (`.env`, `.git/`), backslashes, control characters, protocol-relative open redirects (`//evil.com`), CRLF injection, oversized `Range` headers, and excessive path depth/length.
  - Sets `X-Content-Type-Options: nosniff`, `X-Frame-Options: SAMEORIGIN`, `Referrer-Policy`, `Permissions-Policy`, and `X-Permitted-Cross-Domain-Policies: none`.
  - Enforces TLS 1.2+ (`ConnectionSpec.MODERN_TLS`), disables redirects, and caps upstream Quick Tunnel API responses at 64 KB.

---

## Architecture

```mermaid
flowchart LR
    Internet["Public Internet (HTTPS)"] <--> CF["Cloudflare Global Edge (:7844)"]
    CF <-->|"Outbound HTTP/2"| CFD["libcloudflared.so (Subprocess)"]

    subgraph Phone["Android Phone — PocketHost (HostForegroundService)"]
        CFD <-->|"Website Folder (:8080)"| Ktor["Ktor CIO HTTP Server"]
        CFD <-->|"Backend / Termux (:3000/:8000)"| Termux["Termux Local Backend"]
        Ktor -->|"Streaming Read + Range + ETag"| SAF["SAF / DocumentFile Tree"]
        DNS["Parallel Android DNS + OkHttp + Keystore AES-GCM"] --> CFD
        WD["NetworkWatchdog + WakeLock + WifiLock"] --> CFD
        UI["Jetpack Compose 3-Step Dashboard + QR + Activity Log"] <--> Ktor
    end
```

---

## Quick Start (Install Prebuilt APK)

1. Download **`PocketHost-v1.5.0-release.apk`** from the [**Releases**](https://github.com/Shahiththiyan/PocketHost/releases/latest) page (universal `arm64-v8a` + `armeabi-v7a`, Android 8.0+).
2. Install the APK on your Android phone.
3. Open **PocketHost** and follow the 3 steps:
   - **Step 1:** Pick **Website Folder** (or **Backend / Termux**).
   - **Step 2:** Tap **Pick Folder** to select any website folder with `index.html` (try the included [`sample-site/`](sample-site/) or any of the 6 sites in [`showcase-sites/`](showcase-sites/)).
   - **Step 3:** Choose **Free Public Link**, **Wi-Fi Only**, or **Custom Domain** and tap **Start**!
4. Scan the on-screen **QR code** or copy your live HTTPS link to open your site from anywhere.

---

## Included Test Websites

- [`sample-site/`](sample-site/) — Lightweight multi-file test website (HTML, CSS, JS, JSON, SVG, JPG, PNG).
- [`showcase-sites/`](showcase-sites/) — **6 interactive, high-craft test websites** + a unified Hub (`index.html`):
  1. `01-SaaS-NebulaAI` — Dark-mode AI SaaS with live token-streaming simulator & pricing toggle
  2. `02-Restaurant-Saffron` — Michelin fine-dining site with filterable tasting menu & table reservation
  3. `03-Ecommerce-Veloce` — Luxury hardware e-commerce store with slide-over shopping bag & demo checkout
  4. `04-Portfolio-Kairo` — Architectural & industrial design portfolio with case-study modals
  5. `05-Fitness-ApexPulse` — Athletic club with live class booking & BMI/calorie calculator
  6. `06-Dashboard-FinPulse` — Multi-view client-side FinTech SPA with live market ticker & transfer simulator

---

## Building from Source

### Prerequisites
- **JDK 17**
- **Android SDK** (API 35 / Build Tools 35.0.0) or **Android Studio**

### 1. Download `libcloudflared.so` Binaries
The native `cloudflared` binaries are kept out of Git history. Fetch both ARM ABIs automatically:

**Windows (PowerShell):**
```powershell
.\scripts\download-cloudflared.ps1
```

**macOS / Linux:**
```bash
mkdir -p app/src/main/jniLibs/arm64-v8a app/src/main/jniLibs/armeabi-v7a
curl -fSL https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-arm64 \
  -o app/src/main/jniLibs/arm64-v8a/libcloudflared.so
curl -fSL https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-armhf \
  -o app/src/main/jniLibs/armeabi-v7a/libcloudflared.so
```

### 2. Run Unit Tests & Build
```bash
# Run JVM unit tests (path sanitization, open-redirect/CRLF defense, token parser, DNS edge resolver)
./gradlew testDebugUnitTest testReleaseUnitTest

# Run Android Lint & build R8-minified Release APK
./gradlew lintVitalRelease assembleRelease
```

---

## Project Structure

```text
PocketHost/
├── app/src/main/
│   ├── AndroidManifest.xml
│   ├── res/xml/
│   │   ├── data_extraction_rules.xml
│   │   └── network_security_config.xml
│   └── java/com/pockethost/app/
│       ├── data/        # DataStore prefs, Keystore AES-256-GCM cipher, state models, log bus
│       ├── server/      # Ktor CIO embedded server & hardened SAF DocumentFile resolver
│       ├── tunnel/      # Parallel Android DNS resolver, TryCloudflare client, token parser, cloudflared runner
│       ├── service/     # 24/7 ForegroundService (WakeLock/WifiLock) & NetworkWatchdog
│       └── ui/          # Jetpack Compose 3-Step dashboard, cached QR card, Help guide & Activity Log
├── app/src/test/        # Security, parser, and protocol JVM unit tests
├── sample-site/         # Minimal multi-asset starter website
├── showcase-sites/      # 6 full interactive test websites + unified showcase hub
└── scripts/
    └── download-cloudflared.ps1
```

---

## License

Released under the [MIT License](LICENSE).
