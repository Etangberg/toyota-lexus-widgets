# Toyota & Lexus Home-Screen Widget Companion Apps (Europe)

Two standalone Android companion apps (EU / Sweden region) that install side-by-side with the official **Lexus Link+** and **MyToyota** apps and provide home-screen widgets for remote control:

- **`lexuslink-widget/`** (`se.lexuslinkwidget`) — 3 synchronized widgets:
  - **1×1 Climate** (with car icon, custom name, temperature, and live status)
  - **2×1 Climate & Hazard**
  - **4×2 Full Controls** (Climate, Hazards, Lock, Unlock, Refresh)
- **`mytoyota-widget/`** (`se.mytoyotawidget`) — **4×2 Full Controls** widget (Climate, Hazards, Lock, Unlock, Refresh).

## Features
- Direct EU Connected Services V2 climate control (`POST /v2/remote/climate-control`) and remote lock/unlock/hazards (`POST /v1/global/remote/command`).
- Automatic climate-status sync: wakes `/v1/remote/refresh-climate-status` on refresh, runs lightweight follow-up polls after starting climate (stopping automatically once the car reports `stopped`), auto-expires after the 20-minute limit, and verifies live status before sending `stop`.
- Custom per-VIN vehicle display names (with automatic fallback away from raw VIN nicknames).
- Built-in daily update checker against **GitHub Releases** (1-tap download & native Android update prompt) + daily upstream `pytoyoda` EU API watcher (with safe `CLIENT_VERSION` header quick-override and daily GitHub Actions monitoring).

## Downloads
Grab the latest APKs from [Releases](https://github.com/Etangberg/toyota-lexus-widgets/releases/latest) — or tap **Check for Updates** inside either app.

## Security
- Credentials and OAuth tokens are stored locally on-device via Android `EncryptedSharedPreferences`.
- No credentials, VINs, or signing keys are stored in this repository.
