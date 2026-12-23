# MyToyota Widget (Europe / Sweden)

A lightweight standalone Android companion app that adds a **4×2 home-screen widget** for **MyToyota (Europe)** connected vehicles with:

- **Start / Stop Climate** (with configurable target °C, front defroster, rear defogger, and steering-wheel heater)
- **Hazard Lights** (60-second flash to locate your car)
- **Lock Doors**
- **Unlock Doors** (with optional 5-second double-tap confirmation to prevent pocket unlocks)
- **Live status header + Refresh button**

Installs side-by-side next to the official **MyToyota** app so the official app stays untouched and continues receiving Play Store updates.

## Architecture

- **Auth & API (`se.mytoyotawidget.api`)**: Implements the Toyota Connected Services Europe (`tme` realm, `EU` region) OAuth2/ForgeRock sign-in flow and 2026 migrated endpoints matching [`pytoyoda`](https://github.com/pytoyoda/pytoyoda):
  - `GET /v2/vehicle/guid` — vehicle discovery & capabilities
  - `POST /v2/remote/climate-control` — climate start/stop
  - `POST /v1/global/remote/command` — `door-lock`, `door-unlock`, `hazard-on`, `hazard-off`
  - `GET /v1/vehicle/status`, `POST /v1/remote/status`, `GET /v1/vehicle/climate-status` — live lock & climate state
- **Security (`se.mytoyotawidget.data.WidgetPreferences`)**: Credentials and OAuth tokens are encrypted on-device with Android Keystore (`EncryptedSharedPreferences`).
- **4×2 Widget (`se.mytoyotawidget.widget`)**: Native Android `AppWidgetProvider` (`targetCellWidth="4"`, `targetCellHeight="2"`) backed by `WorkManager` (`RemoteCommandWorker`) so cellular commands complete reliably in the background.

## Building

```bash
gradle testDebugUnitTest assembleDebug
```

The debug APK is output to `app/build/outputs/apk/debug/app-debug.apk`.
