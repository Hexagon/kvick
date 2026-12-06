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

## Licens (beslutad 2026-12-06)

| Del | Licens | Varför |
|---|---|---|
| `android/` | **GPL-3.0-or-later** | Den som kopierar appen måste publicera hela källkoden, så en sluten betalkopia går inte. |
| `core/`, `desktop/`, `browser/` | Inte beslutad | Lämnas öppet. Så länge `core` byggs in i Android-appen omfattas den koden av GPL som en del av appen. Ägaren kan fortfarande välja en annan licens för `core` separat. |
| kvick-rules | MIT | Regler ska kunna kopieras fritt. |
| kvick-site | MIT | Som croner-site och övriga hexagon-projekt. |

Ingen öppen källkodslicens förbjuder att andra tar betalt, och det gäller GPL också. Skyddet mot betalda kopior är:

- GPL, eftersom källkoden måste följa med och vinsten med att kopiera därför försvinner,
- namnet och logotypen, som licenserna inte omfattar,
- Play Store, där Google tar bort imitationer efter anmälan,
- signeringsnyckeln och utvecklarverifieringen, eftersom bara Hexagon kan ge ut uppdateringar av Kvick.

Namnet "Kvick" och Kvicks logotyp omfattas inte av licenserna. En kopia eller vidareutveckling får inte använda
dem, så att ingen kan ge sig ut för att vara Kvick.

Licenser som förbjuder kommersiell användning, som PolyForm Noncommercial, valdes bort. De är inte öppen källkod,
så F-Droid och IzzyOnDroid tar inte emot appen.
