# Toyota & Lexus Home-Screen Widget Companion Apps (Europe)

Unified **Android** and **iOS (SideStore)** companion apps (EU / Sweden region) that work side-by-side with the official **Lexus Link+** and **MyToyota** apps and automatically adapt their theme, colors, fonts, logos, and widgets to match your car's brand upon sign-in.

## Apps in this Repository

- **`toyota-lexus-widget-android/`** (`se.toyotalexuswidget`) — **Unified Android App (Recommended)**
  - Automatically detects **Lexus** vs **Toyota** across all vehicles on your EU account (supports switching per vehicle or manual Auto/Lexus/Toyota override).
  - Light & Dark themes (Lexus Obsidian + Champagne Gold / Sonic Silver; Toyota Carbon + Red / Architectural Silver).
  - 3 synchronized home-screen widgets: **1×1 Climate**, **2×1 Climate & Hazard**, and **4×2 Full Controls** (Climate, Hazards, Lock, Unlock, Wake Refresh).
- **`toyota-lexus-widget-ios/`** (`se.toyotalexuswidget.ios`) — **Unified iOS 17+ App (SideStore-ready)**
  - Native SwiftUI + interactive iOS 17+ WidgetKit extension (`ALTAppGroups` configured for Free Apple ID / SideStore 3-slot limit) + Siri Shortcuts.
  - 3 interactive widgets (**Small Climate**, **Medium Climate & Hazard**, **Medium 4× Full Controls**) + automatic Lexus/Toyota alternate Home Screen app icons.
  - See [INSTALL-SIDESTORE.md](toyota-lexus-widget-ios/INSTALL-SIDESTORE.md) for the complete Swedish from-scratch installation guide via SideStore & GitHub.
- **`lexuslink-widget/`** & **`mytoyota-widget/`** — Previous standalone Android apps (archived/legacy).

## Features
- Direct EU Connected Services V2 climate control (`POST /v2/remote/climate-control`) and remote lock/unlock/hazards (`POST /v1/global/remote/command`).
- Automatic climate-status sync: wakes `/v1/remote/refresh-climate-status`, runs lightweight follow-up checks, auto-expires after the 20-minute limit, and verifies live status before sending `stop`.
- Custom per-VIN vehicle display names.
- Built-in update checker against **GitHub Releases** (Android 1-tap download & update) + upstream `pytoyoda` EU API watcher (with safe `CLIENT_VERSION` header override in both Android & iOS apps).

## Downloads
- **iOS (SideStore / AltStore — 1-click install & updates):** Add this Source URL under **Sources → `+`**:
  ```text
  https://raw.githubusercontent.com/Etangberg/toyota-lexus-widgets/main/source.json
  ```
- **Direct files:** Grab the latest `.ipa` / `.apk` from [GitHub Releases](https://github.com/Etangberg/toyota-lexus-widgets/releases/latest) — or tap **Check for Updates** inside the Android app.

## Security & Assets
- Credentials and OAuth tokens are stored locally on-device (`EncryptedSharedPreferences` on Android; AES-256-GCM encrypted App Group vault on iOS).
- No credentials, VINs, signing keys, commercial fonts, or trademarked brand logo binaries are committed to this repository.
