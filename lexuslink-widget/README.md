# Lexus Link Widget (Europe / Sweden)

A standalone Android companion app for **Lexus Link+ (Europe)** providing **three synchronized home-screen widget layouts**:

1. **1×1 Climate (`Lexus Klimat (1×1)`)** — One compact tile showing target temperature / active status to start or stop remote climate.
2. **2×1 Climate & Hazard (`Lexus Klimat & Hazard (2×1)`)** — Side-by-side compact tiles for Climate and 60-second Hazard Lights.
3. **4×2 Full Controls (`Lexus Kontroller (4×2)`)** — Vehicle status header + Refresh button + 2×2 grid for **Climate**, **Hazard Lights**, **Lock**, and **Unlock**.

Installs side-by-side next to both the official **Lexus Link+** app and **MyToyota Widget** (`se.lexuslinkwidget`).

## Highlights

- **Lexus Link+ Europe API (`se.lexuslinkwidget.api`)**: Uses the Toyota/Lexus Connected Services Europe (`tme` realm, `EU` region) OAuth2 flow with Lexus brand headers (`x-brand: L`, `x-appbrand: L`, `brand: L`).
- **Swedish Winter Climate Presets**: Configurable target temperature (16–28 °C), Front Defroster, Rear Defogger, Steering Wheel Heater, and Driver/Passenger Seat Heater levels (`Off / Low / Medium / High`).
- **Safety Guard**: Optional 5-second double-tap confirmation on Unlock (on by default) and Climate (to protect Toyota/Lexus's 2-start per ignition cycle quota).
- **Encrypted Storage**: Credentials and OAuth tokens stored locally via Android Keystore (`EncryptedSharedPreferences`).
- **Swedish & English UI**: Automatically adapts to Swedish (`sv`) or English device language.

## Building

```bash
gradle testDebugUnitTest assembleDebug
```

Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`.
