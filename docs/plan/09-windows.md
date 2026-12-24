# 9. Windows

Samma motor (`core`), samma `rules.toml` och samma regelpaket. Bara ingången och körningen är plattformsspecifika.

**Status:** förhandsversion i `desktop/` sedan 0.1.0-beta.6. Den ligger i systemfältet och öppnas med en global
snabbtangent som går att ändra i inställningarna.

## Snabbtangent

Det måste gå att öppna Kvick med en tangentkombination var som helst i systemet. Många kombinationer är redan tagna:

| Kombination | Upptagen av |
|---|---|
| Win+K | Windows: Cast / Anslut till trådlös skärm |
| Win+Space | Windows: byta tangentbordsspråk |
| Alt+Space | Fönstermenyn; PowerToys Run och Copilot-appen använder den ofta |
| Win+Alt+Space | PowerToys Command Palette (standard) |
| Win+S, Win+Q | Windows-sök |

**Förslag:** standard **Ctrl+Alt+K** ("K för Kvick"), som Windows inte använder, och som ska gå att ändra i
inställningarna. Registrera med `RegisterHotKey`. Misslyckas det, för att ett annat program redan har kombinationen,
ska Kvick säga det och be användaren välja en annan. Erbjud också **Win+Alt+K** för den som vill ha en
Windows-tangent. Det är inte verifierat att den är ledig på alla datorer.

## Teknik

| Alternativ | Plus | Minus |
|---|---|---|
| **Compose Multiplatform Desktop** (rekommenderas) | Samma Kotlin och UI-modell som Android, `core` direkt | JVM-runtime, cirka 50 MB i paketet med jlink |
| Tauri + `core` till JS/Wasm | Litet och snabbt | Två språk |
| WinUI/C# | Mest nativt | Ingen kodåtervinning |

- Ett litet fönster mitt på skärmen, ingen aktivitetsfältsknapp, ikon i systemfältet, autostart.
- Öppna mål med `ShellExecute`, vilket ger standardwebbläsaren. Timer: Windows Klocka via `ms-clock:` eller en egen notis.
- Lokal modell: Windows AI APIs (Phi Silica) på Copilot+-datorer, annars ingen eller ONNX Runtime.
- Distribution: winget, GitHub Releases och eventuellt Microsoft Store. Kodsignering behövs för att slippa
  SmartScreen-varningen.

## Linux

Fas 6 i [ROADMAP](../../ROADMAP.md). Samma desktop-app, med snabbtangenten satt via skrivbordsmiljön
(GNOME/KDE/Hyprland): kortkommandot kör `kvick`, och en körande instans öppnar rutan, eftersom Wayland inte låter en
app ta en global tangent själv. Appar läses från `.desktop`-filer, systemfältet går via StatusNotifierItem och timer
och alarm blir notiser. Paket: AppImage och Flatpak.

Plus en CLI på samma `core`, `rules.toml` och historik: `kvick gh croner` öppnar översta träffen med `xdg-open`, och
`kvick --list gh cr` skriver träffarna, en per rad. Den blir grunden för en Walker/Rofi-plugin.

## Så är det byggt (desktop/)

| Del | Hur |
|---|---|
| UI | Compose Multiplatform för desktop (Material 3), samma Kotlin som Android-appen |
| Snabbtangent | `RegisterHotKey` via JNA på en egen tråd med meddelandeloop (`Hotkey.kt`). Sparas som text ("Ctrl+Alt+K") i `settings.json`. Är den upptagen behålls den gamla och inställningarna säger det. |
| Systemfältet | Compose `Tray`: öppna, inställningar, pågående timrar, avsluta |
| En instans | Lås och lokal port i datamappen. Startas Kvick igen öppnas rutan, vilket också ger Linux en väg in (skrivbordsmiljöns kortkommando kör `kvick`). |
| Appar | `Get-StartApps` (PowerShell), både vanliga program och Store-appar; startas med `explorer shell:AppsFolder\<id>` |
| Öppna | `Desktop.browse`, annars `rundll32 url.dll,FileProtocolHandler` (inget skal emellan) |
| `s <sida>` | `ms-settings:`-adresser (`Runner.windowsSettings`), ett test kräver en sida för varje id i `SettingsPages` |
| Timer, alarm | Windows har inget API för Klockans timer, så Kvick håller dem själv och säger till med en notis |
| Autostart | `HKCU\…\Run` med `--tray`, bara från Kvick.exe |
| Data | `%APPDATA%\Kvick`: `settings.json`, `rules.toml`, `usage.json`, `repo-index.json`. En fil som inte går att läsa sparas som `<namn>.bad` och inställningarna säger det. |

## Bygget

jpackage kan inte bygga för ett annat OS, så Windows-paketen byggs på `windows-latest`:

- `ci.yml`, jobbet `windows`: `:desktop:test :desktop:createDistributable`, mappen sparas som artefakt i 14 dagar.
- `release.yml`, jobbet `windows` (efter Android-jobbet): `kvick-<version>-windows.zip` (portabel, egen Java) och
  `kvick-<version>-windows.msi` (per användare, utan admin), plus `SHA256SUMS-windows`, med attestering.
- MSI kräver versionen `MAJOR.MINOR.BUILD` som växer: BUILD = patch × 100 + betanumret, eller + 99 för den
  slutliga. 0.1.0-beta.6 blir 0.1.6, 0.1.0 blir 0.1.99. `upgradeUuid` får aldrig ändras.
- Lokalt: `./gradlew :desktop:run` (även på Linux, utan global snabbtangent) och `:desktop:test`.

Kvar: kodsignering (annars varnar SmartScreen), winget-manifest, och att mäta storleken (runt 60 MB zippat, mest
Java-runtime och Skia).
