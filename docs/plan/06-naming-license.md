# 6. Namn, repo och licens

## Namnförslag

| Namn | Plus | Minus |
|---|---|---|
| **Kvick** (förslag) | Svenskt ("snabb, rask"), kort, lätt att uttala internationellt | Uttalet är inte självklart för engelsktalande |
| Hopp | Svenskt, "hoppa dit" | Krockar lätt med andra namn |
| Ricochet | Beskrivande | Långt |
| Snabel | Roligt (snabel-a) | Lite skämtsamt |
| Kast | "Kasta dig dit" | Krock med Kast (Go-verktyg) |
| Hex Launch | Kopplar till hexagon | Låter för generiskt och ser ut som en launcher |

**Rekommendation:** **Kvick**, med paketnamnet `org.hexagon.kvick` eller
`dev.hexagon.kvick`. Använd en domän du själv kontrollerar, eftersom
paketnamnet inte går att byta efter publicering.

**Att kontrollera innan beslut:** sök efter namnet i Play Store, på F-Droid
och på GitHub. Domän: `kvick.56k.guru` (som ombryt.56k.guru), och eventuellt `kvick.app` senare.
Kolla också varumärken i EUIPO:s databas (TMview).

## Repo

- [`Hexagon/kvick`](https://github.com/Hexagon/kvick): monorepo med `core/` och `android/`, och senare `desktop/` och `browser/`.
- [`Hexagon/kvick-rules`](https://github.com/Hexagon/kvick-rules): delade regelpaket. Användare bidrar via pull requests.
- [`Hexagon/kvick-site`](https://github.com/Hexagon/kvick-site): webbplats och playground, byggd med ombryt.

## Licens

| Licens | Passar om |
|---|---|
| **MIT** | Samma licens som croner och övriga hexagon-projekt. Ingen friktion, men vem som helst får göra en sluten kopia. |
| **Apache-2.0** | Som MIT plus patentklausul. Samma licens som MediaPipe och LiteRT. |
| **GPL-3.0** | Hindrar slutna kopior. Vanligt för F-Droid-appar som Kvaesitso. |

**Rekommendation:**
- **Appen:** GPL-3.0-or-later. Den är en slutprodukt, och skyddet mot
  slutna kopior väger tyngre än för ett bibliotek.
- **`core/`:** MIT, så att regelmotorn kan återanvändas fritt, till exempel i
  ett Deno- eller npm-paket.
- **Regelpaketen:** CC0.
- **Modellvikterna** omfattas av egna villkor (Gemma Terms of Use) och
  levereras därför inte med appen.

Vill du hellre ha en enda licens överallt för enkelhetens skull, välj MIT.
