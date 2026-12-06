# 9. Windows (senare, efter Android)

Samma motor (`core`), samma `rules.toml` och samma regelpaket. Bara ingången och körningen är plattformsspecifika.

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

Samma desktop-app, med snabbtangenten satt via skrivbordsmiljön (GNOME/KDE/Hyprland), plus en CLI (`kvick gh croner`)
och en Walker/Rofi-plugin.
