# Contributing to Kvick

This repository is the app and the engine. The full guide, for all three Kvick repositories, is on the site:
**[kvick.56k.guru/contributing](https://kvick.56k.guru/contributing/)**; the part for this repository is
[kvick.56k.guru/contributing/app](https://kvick.56k.guru/contributing/app/).

| You want to | Go to |
|---|---|
| Report a bug or a crash, or suggest a feature | [Issues](https://github.com/Hexagon/kvick/issues) here |
| Change the app or the engine | This repository: a pull request against `main` |
| Suggest a default command, without git | A [*Suggest a command*](https://github.com/Hexagon/kvick-rules/issues/new?template=command.yml) issue in kvick-rules |
| Add or fix a default command (`gh`, `yt`, `sms` …) | [kvick-rules](https://github.com/Hexagon/kvick-rules) (`rules/` here is a copy) |
| Fix the website | [kvick-site](https://github.com/Hexagon/kvick-site) |

## Bug reports

Say what you typed, what you expected and what happened; the Kvick version (*Settings → About*); the phone or PC
and its Android or Windows version. For the on-device model, paste *Settings → On-device model → Copy error
details*. Check that nothing personal is in what you paste.

## Pull requests

Open an issue first for anything larger than a fix. Then:

```sh
./gradlew :core:jvmTest :core:compileKotlinJs :android:app:lintPlayDebug :android:app:lintFossDebug \
  :android:app:assemblePlayDebug :desktop:test
```

must pass (JDK 21 and the Android SDK). One change per pull request, in English, with a line under *Unreleased* in
[CHANGELOG.md](CHANGELOG.md) if users will notice it.

## Principles

- **Fast first:** nothing slow (network, disk, model) between a keystroke and the results.
- **On the device:** no data leaves it unless the user chose it, and only for what a rule is for. No analytics.
- **One engine:** `core/` has no platform dependencies, and a feature there works in both the Android and the
  Windows app.
- **The model is a helper:** only after Enter, only as [docs/local-inference.md](docs/local-inference.md) says.
- **`foss` has no Google code.**
- **No new permissions or dependencies** without an issue first.
- **Tests** for new behavior in `core/`.

## License

| Part | License |
|---|---|
| `android/`, `desktop/` | [GPL-3.0-or-later](android/LICENSE) |
| `core/` | Not decided yet. Open an issue before a larger change to it. |

Your contribution is licensed under the license of the part you change. The name "Kvick" and its logo are not
covered by the licenses. See [Licenses](https://kvick.56k.guru/contributing/licenses/).
