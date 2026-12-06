# Kvick

> En gest, några tecken, rätt sak händer.

Kvick snabbstartar saker med korta kommandon: `gh croner py` öppnar
`github.com/hexagon/croner-py`. Kvick lär sig av hur du använder den och
tolkar allt lokalt. En språkmodell på enheten tar bara de fall som reglerna
inte klarar.

**Status:** första versionen av Android-appen är byggd men inte släppt. Fokus ligger helt på Android. Windows,
Linux och ett Chrome/Edge-tillägg kommer senare i samma repo.

## Repon

| Repo | Innehåll |
|---|---|
| **Hexagon/kvick** (detta) | Monorepo: `core/` (regelmotor), `android/`, senare `desktop/` och `browser/` |
| [Hexagon/kvick-rules](https://github.com/Hexagon/kvick-rules) | Delade regelpaket |
| [Hexagon/kvick-site](https://github.com/Hexagon/kvick-site) | Webbplats och playground, byggd med [ombryt](https://github.com/Hexagon/ombryt) |

## Plan

| Dokument | Innehåll |
|---|---|
| [ROADMAP.md](ROADMAP.md) | Faser och milstolpar |
| [docs/plan/01-evaluation.md](docs/plan/01-evaluation.md) | Behov, befintliga alternativ, slutsats |
| [docs/plan/02-android-integration.md](docs/plan/02-android-integration.md) | Hur appen nås med så få tryck som möjligt |
| [docs/plan/03-architecture.md](docs/plan/03-architecture.md) | Regelmotor, inlärning, lokal inferens, moduler |
| [docs/plan/04-rules.md](docs/plan/04-rules.md) | Utkast till regelsyntax |
| [docs/plan/05-use-cases.md](docs/plan/05-use-cases.md) | Användningsområden |
| [docs/plan/06-naming-license.md](docs/plan/06-naming-license.md) | Namn, repon och licens |
| [docs/plan/07-publishing.md](docs/plan/07-publishing.md) | Publicering: Play, F-Droid, Obtainium |
| [docs/plan/08-speculation.md](docs/plan/08-speculation.md) | Fria idéer |
| [docs/plan/09-windows.md](docs/plan/09-windows.md) | Windows och Linux (senare) |
| [docs/local-inference.md](docs/local-inference.md) | **Hur den lokala modellen används** |

Webbplatsplanen ligger i [kvick-site/docs/PLAN.md](https://github.com/Hexagon/kvick-site/blob/main/docs/PLAN.md).

## Bygga

Kräver JDK 21 och Android SDK (`local.properties` med `sdk.dir`, eller `ANDROID_HOME`).

```sh
./gradlew :core:jvmTest                          # motorn, och alla exempel i rules/packs
./gradlew :android:app:assemblePlayDebug         # med Gemini Nano (ML Kit)
./gradlew :android:app:assembleFossDebug         # utan Google-kod (F-Droid)
scripts/sync-rules.sh                            # hämta paketen från kvick-rules
```

Release: tagga `vX.Y.Z` (se [07-publishing.md](docs/plan/07-publishing.md)).

## Licens

| Del | Licens |
|---|---|
| `android/` (Android-appen) | [GPL-3.0-or-later](android/LICENSE) |
| `core/` och kommande plattformar | Inte beslutad ännu |
| [kvick-rules](https://github.com/Hexagon/kvick-rules), [kvick-site](https://github.com/Hexagon/kvick-site) | MIT |

Namnet "Kvick" och Kvicks logotyp omfattas inte av licenserna. En kopia eller vidareutveckling får inte använda
dem, så att ingen kan ge sig ut för att vara Kvick.
