# KURD Browser (`kurd-browser`)

Original, ad-free-by-default cross-platform web browser for **Android (9+)**, **Windows 10/11**, and **iOS (iPhone)** with custom KURD branding, real platform web engines, tab management, private browsing, Theme Studio, English & Sorani Kurdish (RTL) support, and local-first privacy.

### Install (No coding, no ZIP)
Open the **Releases** section on the right side of this GitHub repository and pick your device:
- **Android (9+):** Tap **`KURD-Browser-v1.8-android.apk`**
- **Windows 10 & 11 (64-bit / ARM64):** Download **`KURD-Browser-v1.8-windows-x64-setup.exe`** (self-contained installer with Start Menu & Desktop shortcuts — no .NET download required)
- **iOS 18+ (iPhone & iPad):** Download **`KURD-Browser-v1.8-ios18-unsigned.ipa`** (install via AltStore, SideStore, or Sideloadly with your Apple ID — Apple blocks installing `.ipa` files directly from Safari)

> **Do not** download `Source code (zip)` or `Source code (tar.gz)` — GitHub adds those automatically and they are not installable apps.

---

## Architecture & Platform Stack

We evaluated cross-platform UI frameworks versus platform-native web engines and chose **platform-native web engines with clean modular architecture per platform** so every platform delivers real, reliable browser capabilities:

| Platform | UI & Language | Browser Engine | Local Storage | Directory |
| :--- | :--- | :--- | :--- | :--- |
| **Android** | Kotlin + Jetpack Compose + Material 3 | Android `WebView` | Room SQLite + DataStore Preferences | `app/` |
| **Windows 10/11** | C# (.NET 8) + WPF Desktop | Microsoft Edge `WebView2` | Local app profile & JSON/SQLite | `windows/` |
| **iOS (iPhone)** | Swift + SwiftUI | Apple `WKWebView` (`nonPersistent` for Private) | Local storage / UserDefaults | `ios/` |

### Android Modules (`app/src/main/java/com/example/`)
- `engine/` — `WebViewRegistry` (real browsing, external app safety, file chooser, desktop/mobile UA, preview capture)
- `tabs/` — `TabManager` (normal/private separation, tab groups, search, reorder, duplicate, restore, memory suspension)
- `search/` — `SearchEngine` (DuckDuckGo default + Startpage, Brave, Google, Bing, Wikipedia) & `SearchSuggestionService`
- `adblock/` — `AdBlockerEngine` (local domain/tracker filter interception via `shouldInterceptRequest`)
- `storage/` — Room database (`BookmarkEntity`, `HistoryEntity`, `DownloadEntity`, `SitePermissionEntity`, `SavedTabEntity`) & `PreferencesRepository`
- `downloads/` — `RealDownloadManager` (OkHttp streaming, HTTP `Range` pause/resume, `MediaStore.Downloads`, `FileProvider`)
- `permissions/` — `BrowserPermissionManager` (per-website & default Allow / Ask / Block policies)
- `auth/` — `GoogleAuthManager` (optional Google Sign-In via Jetpack Credential Manager + Firebase Auth; local-only data notice)
- `theme/` & `ui/theme/` — Theme Studio presets (Light, Dark, System, Midnight, Purple), custom accents, wallpapers, toolbar/tab/icon styles
- `localization/` — English & Sorani Kurdish (`ckb`) with automatic RTL layout

---

## Build & Installation Instructions

### 1. Android (Tested & Compiled in this Project)
- **Requirements**: JDK 17+, Android SDK (API 36), Gradle Wrapper (`./gradlew`).
- **Build Debug APK**:
  ```bash
  ./gradlew :app:assembleDebug
  ```
- **Run Unit & Robolectric Tests**:
  ```bash
  ./gradlew :app:testDebugUnitTest
  ```
- **Note on Google Sign-In**: Optional Google Sign-In uses `app/google-services.json` and Jetpack Credential Manager. Bookmarks, history, downloads, and themes are stored locally on-device.

### 2. Windows 10 & Windows 11 (`.exe` Installer)
- **End-user install:** Download **`KURD-Browser-v1.8-windows-x64-setup.exe`** from GitHub **Releases** and double-click it (works on Windows 10 1809+ and Windows 11, including Windows 11 ARM64). If Windows SmartScreen warns that the installer is unsigned, click **More info → Run anyway**. Microsoft Edge WebView2 Runtime is pre-installed on Windows 11 and most Windows 10 PCs (if missing, KURD Browser offers a direct download button).
- **Build & package from source** (on Windows with [.NET 8 SDK](https://dotnet.microsoft.com/download) and [Inno Setup 6](https://jrsoftware.org/isinfo.php)):
  ```powershell
  dotnet publish windows/KurdBrowser.csproj -c Release -r win-x64 --self-contained true -o windows/publish/win-x64
  & "C:\Program Files (x86)\Inno Setup 6\ISCC.exe" windows/setup.iss
  ```

### 3. iPhone & iPad (iOS 18+ `.ipa`)
- **End-user install:** Download **`KURD-Browser-v1.8-ios18-unsigned.ipa`** from GitHub **Releases** and sideload it using **AltStore**, **SideStore**, or **Sideloadly** (Apple does not allow installing `.ipa` files directly by tapping them in Safari). After installing, go to **Settings → General → VPN & Device Management** on your iPhone/iPad and trust your profile.
- **Build from source** (on macOS with Xcode 16+ and [XcodeGen](https://github.com/yonaskolb/XcodeGen)):
  ```bash
  cd ios
  xcodegen generate
  open KurdBrowser.xcodeproj
  ```
- **Signing & Distribution Cost Disclosure**:
  - Personal device testing with a free Apple ID is **$0**, but apps expire every **7 days** and require re-signing.
  - Publishing to the Apple App Store, TestFlight, or Ad-Hoc distribution requires an **Apple Developer Program** membership (**$99 USD/year**).
  - On iOS, all third-party browsers must use WebKit (`WKWebView`) per Apple App Store guidelines (outside EU DMA browser-engine entitlements).

---

## Honest Technical & Privacy Limitations

1. **Multi-Platform Build Environment**: The Android application (`app/`) is compiled and tested in this Linux Android build environment. The Windows (`windows/`) and iOS (`ios/`) projects require Windows/.NET and macOS/Xcode respectively to compile and package executables/IPAs.
2. **Private Browsing**: Private tabs do not record history, form data, or saved tab state, and closing private tabs clears session cookies/storage (`WKWebsiteDataStore.nonPersistent()` on iOS, separate `UserDataFolder` on Windows WebView2, session cookie & storage clearing on Android WebView). Private mode does **not** hide your IP address or traffic from your ISP, local network, or visited websites (it is not a VPN or Tor).
3. **Ad-Blocking**: KURD Browser never injects its own ads, pop-ups, or sponsored cards. The built-in host/tracker blocker filters known ad networks locally, though some first-party ads may still appear or certain embedded site widgets may break when blocking is enabled.
4. **Google Sign-In & Cloud Sync**: Signing in on Google's website inside KURD Browser keeps you signed in across Gmail, YouTube, Drive, and websites using "Continue with Google" in all normal tabs (via the browser's shared cookie store and OAuth popup support). Optional native profile sign-in shows your account profile locally. Cloud sync is **not** enabled; bookmarks, history, themes, and downloads stay on your device.

---

## License
Licensed under the [MIT License](LICENSE).
