# Brother Smart Print (Ad-Free Android App)

A 100% free, ad-free, offline-first Android printing application built with **Kotlin**, **Jetpack Compose**, and **Material 3**, optimized for the **Brother DCP-T535** network printer.

## Protocol Verification Strategy (Brother DCP-T535)
Rather than assuming direct PDF or proprietary PDL support, this app uses a two-layer verified protocol design:
1. **Live IPP Capability Probing (`IppClient.kt`)**: Sends RFC 8010/8011 `Get-Printer-Attributes` over port 631 (`/ipp/print`, `/ipp`, `/ipp/port1`) to inspect the printer's real `document-format-supported`, `color-supported`, `sides-supported`, `print-quality-supported`, and `printer-state`.
2. **Safe Print Routing**:
   - If the printer advertises `application/pdf`, Direct IPP `Print-Job` is enabled alongside Android Print Framework.
   - If the printer advertises raster-only IPP (`image/pwg-raster` / `image/urf`, common on Brother DCP-T series Ink Tank printers), the app explicitly shows those capabilities and routes print jobs through **Android Print Framework (`PrintManager`)**, allowing Android's built-in **Default Print Service (Mopria)** or **Brother Print Service Plugin** to rasterize cleanly without gibberish output.

## Building the Verified APK

### Option A: Zero-PC Cloud Build via GitHub Actions (Recommended from Android)
1. Unzip `BrotherSmartPrint_Android.zip` and push the folder to a GitHub repository.
2. Open the repository's **Actions** tab and run **Build, Lint, Test & Export APK**.
3. GitHub Actions automatically runs `gradle clean lintDebug testDebugUnitTest assembleDebug`.
4. Download `BrotherSmartPrint-debug-apk` (`app-debug.apk`) directly to your Android phone and install it.

### Option B: Local Build (Android Studio or CLI with JDK 17 + Android SDK 35)
```bash
gradle clean lintDebug testDebugUnitTest assembleDebug
```
Output APK location: `app/build/outputs/apk/debug/app-debug.apk`

## Privacy Guarantee
- Zero ads, zero subscriptions, zero analytics, zero cloud uploads.
- Only 3 network permissions (`INTERNET`, `ACCESS_NETWORK_STATE`, `CHANGE_WIFI_MULTICAST_STATE`).
- File picking uses Android Storage Access Framework & Photo Picker (no broad storage permission).
