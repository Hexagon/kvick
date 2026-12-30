# Kvick

> One gesture, a few letters, the right thing happens.

Kvick is a command launcher for Android. Short commands start things: `gh croner py` opens
`github.com/hexagon/croner-py`, `t 5m` starts a timer, `a 7:30` sets an alarm, `s hotspot` opens the hotspot
settings. Kvick learns from how you use it and interprets everything on the device. An on-device language model
(Gemini Nano, where available) only handles what the rules cannot.

**Status:** [stable on Android](https://github.com/Hexagon/kvick/releases/latest); a first preview on Windows. Linux and a Chrome/Edge extension come later, in this repo.
Website: [kvick.56k.guru](https://kvick.56k.guru).

> [!IMPORTANT]
> **Android testers wanted.** Kvick is in a closed test on Google Play, and we need testers for at least 14 days.
> Email the Google account you use in Google Play, and your country, to
> [hexagon@56k.guru](mailto:hexagon@56k.guru?subject=Kvick%20tester) to be included.
> Everyone else can install Kvick from GitHub.

## Quick install

### Android

1. On the phone, open the [latest release](https://github.com/Hexagon/kvick/releases) and download
   `kvick-<version>.apk` (with the on-device model) or `kvick-<version>-foss.apk` (no Google code).
2. Open the file and allow installs from your browser when Android asks. If Play Protect warns, choose
   **More details → Install anyway**.
3. Open Kvick once and pick a way to open it: the assistant gesture (recommended) or the home screen search bar.

Requires Android 10 or later. For automatic updates, add `https://github.com/Hexagon/kvick` in
[Obtainium](https://github.com/ImranR98/Obtainium); releases from 0.1.0 are regular releases, so *Include prereleases*
can stay off. Signature check and details:
[kvick.56k.guru/download](https://kvick.56k.guru/download/).

### Windows (preview)

With [winget](https://learn.microsoft.com/windows/package-manager/winget/), in a terminal:

```powershell
winget install Hexagon.Kvick
```

Then start Kvick from the Start menu. Update with `winget upgrade Hexagon.Kvick`.

Or by hand:

1. From the [latest release](https://github.com/Hexagon/kvick/releases), download `kvick-<version>-windows.msi`
   (installs for you only, no admin rights) or the portable `kvick-<version>-windows.zip` (unzip anywhere, run
   `Kvick.exe`).
2. SmartScreen warns because the app is not code-signed yet: **More info → Run anyway**.

Kvick goes to the tray. Press **Ctrl+Alt+K** anywhere to open it; change the shortcut in its settings.
Windows 10 or 11, 64-bit.

## Repositories

| Repo | Contents |
|---|---|
| **Hexagon/kvick** (this one) | Monorepo: `core/` (rule engine), `android/`, `desktop/` (Windows), later `browser/` |
| [Hexagon/kvick-rules](https://github.com/Hexagon/kvick-rules) | Shared rule packs |
| [Hexagon/kvick-site](https://github.com/Hexagon/kvick-site) | Website, built with [ombryt](https://github.com/Hexagon/ombryt) |

## Plan (in Swedish)

| Document | Contents |
|---|---|
| [ROADMAP.md](ROADMAP.md) | Phases and milestones |
| [docs/plan/01-evaluation.md](docs/plan/01-evaluation.md) | Needs, existing alternatives, conclusion |
| [docs/plan/02-android-integration.md](docs/plan/02-android-integration.md) | Reaching the app in as few taps as possible |
| [docs/plan/03-architecture.md](docs/plan/03-architecture.md) | Rule engine, learning, local inference, modules |
| [docs/plan/04-rules.md](docs/plan/04-rules.md) | Rule syntax |
| [docs/plan/05-use-cases.md](docs/plan/05-use-cases.md) | Use cases |
| [docs/plan/06-naming-license.md](docs/plan/06-naming-license.md) | Name, repositories and license |
| [docs/plan/07-publishing.md](docs/plan/07-publishing.md) | Publishing: Play, F-Droid, Obtainium |
| [docs/plan/08-speculation.md](docs/plan/08-speculation.md) | Loose ideas |
| [docs/plan/09-windows.md](docs/plan/09-windows.md) | Windows (preview) and Linux |
| [docs/local-inference.md](docs/local-inference.md) | **How the on-device model is used** |

The website plan is in [kvick-site/docs/PLAN.md](https://github.com/Hexagon/kvick-site/blob/main/docs/PLAN.md).

## Build

Requires JDK 21 and the Android SDK (`local.properties` with `sdk.dir`, or `ANDROID_HOME`).

```sh
./gradlew :core:jvmTest                          # the engine, and every example in rules/packs
./gradlew :android:app:assemblePlayDebug         # with Gemini Nano (ML Kit)
./gradlew :android:app:assembleFossDebug         # without Google code (F-Droid)
./gradlew :desktop:run                           # the Windows app from source (runs on Linux too, without the global shortcut)
./gradlew :desktop:createDistributable           # an app folder with Kvick.exe and its own Java (on Windows)
./gradlew :desktop:packageMsi                    # the MSI (on Windows; jpackage cannot cross-build)
scripts/sync-rules.sh                            # fetch the packs from kvick-rules
```

Release: tag `vX.Y.Z` (see [07-publishing.md](docs/plan/07-publishing.md)). The workflow builds the APKs and writes the release notes from [CHANGELOG.md](CHANGELOG.md).

## Contributing

Bug reports, rule packs and code are welcome: see [CONTRIBUTING.md](CONTRIBUTING.md) and
[kvick.56k.guru/contributing](https://kvick.56k.guru/contributing/).

## License

| Part | License |
|---|---|
| This repository: `core/`, `android/`, `desktop/` and future platforms | [GPL-3.0-or-later](LICENSE) |
| [kvick-rules](https://github.com/Hexagon/kvick-rules), [kvick-site](https://github.com/Hexagon/kvick-site) | MIT |

The name "Kvick" and the Kvick logo are not covered by the licenses. A copy or fork may not use them, so that no
one can pass themselves off as Kvick.
