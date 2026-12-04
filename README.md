# PRISM Glass (Android companion for boAt Ultima Prism WA37V1)

Liquid-glass Compose app. Package `com.prism.glass` (different from the old `com.prism.companion`, so both can be installed).

## Build the APK with GitHub
1. Create a new GitHub repo, upload this folder's contents (keep `.github/workflows/build.yml`).
2. Open the Actions tab, run "Build APK" (it also runs on every push).
3. Download the artifact `prism-glass-debug-apk` and install `app-debug.apk`.
If the build fails, send me the red log lines; this code has NOT been compiled yet (no Android toolchain in my sandbox).

## What it does automatically after connecting
Time sync, 24h clock, phone type, app-alert enable, battery read, live HR/steps request. Then weather (Open-Meteo, every 15 min, pushed to the watch at most every 3 h), followed-match score (ESPN, every 60 s, pushed on change), phone notifications (Notification access needed), navigation prompts.

## Honest limits
- Protocol comes from your earlier APK; none of it is tested on the real watch.
- Weather, sports and navigation reach the watch only as notification text.
- SpO2, sleep and brightness: no known command, shown as unavailable.
- The 40 faces are phone-side designs; installing them on the watch needs the KaHa CA3 upload (needs templates from the boAt Crest APK) and is not implemented. Only "switch to stock face id" exists.
- Safety: allow-list of 10 opcodes only; OTA/DFU UUIDs d0ff/6287/ffd1 are never written. No flashing.
