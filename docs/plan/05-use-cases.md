# 5. Fler användningsområden

## Utvecklare

| Kommando | Resultat |
|---|---|
| `gh croner #42` | Öppnar issue 42 |
| `gh croner actions` | Öppnar CI-körningarna |
| `npm croner` / `jsr croner` / `deno croner` | Öppnar paketsidan |
| `mdn array flat` | Söker i MDN-dokumentationen |
| `cr release` | Öppnar senaste release eller changelog |
| `ci` | Visar status för egna repon (GitHub API) direkt i listan, utan att öppna något |

## Vardag

| Kommando | Resultat |
|---|---|
| `t 12m` | Startar en timer |
| `larm 6:45` | Sätter ett alarm |
| `ring mamma` / `sms anna kommer 10 min sen` | Ringer eller skickar sms till en kontakt |
| `nav jobbet` / `karta ica` | Startar navigering, med sparade platser som alias |
| `sl centralen` / `vt brunnsparken` | Visar avgångar i kollektivtrafiken (Trafiklab-API) |
| `= 23*1.25` / `15% of 80` / `72f c` / `5 km to mi` | Räknar ut och omvandlar enheter direkt i listan; Enter kopierar svaret (`core/Answer.kt`). Valutor (`5 usd sek`) kräver kurser från nätet och väntar. |
| `tr hej → en` | Översätter (ML Kit Translate, lokalt) |
| `w` | Visar vädret i listan |

## Anteckningar och flöden

| Kommando | Resultat |
|---|---|
| `n köp mjölk` | Lägger till raden i en anteckningsfil (Markdown via SAF, Obsidian eller ett git-repo) |
| `todo …` | Skickar till valfri todo-app via intent |
| `cb` | Visar urklippshistorik, eller kör urklippet som kommando ("öppna URL:en i urklippet") |
| `qr` | Gör en QR-kod av urklippet |

## Smarta hem och automation

| Kommando | Resultat |
|---|---|
| `lampa vardagsrum av` | Anropar Home Assistant via REST |
| `tasker <uppgift>` | Kör en Tasker-uppgift (Tasker-intent) |
| `hook deploy` | Skickar en POST till en egen webhook |

## Där LLM:en gör skillnad

Fritext som ingen regel matchar tolkas till en strukturerad åtgärd:

- "påminn mig om croner-releasen fredag 9" → kalenderhändelse eller påminnelse
- "öppna senaste issuen jag kommenterade" → GitHub API-anrop plus öppning
- "gör en regel som öppnar hexagon-repon med hx" → genererar regeln och visar en förhandsgranskning

## Ej i scope (medvetet)

- Röststyrning i första versionen. Det är en annan produkt.
- Åtgärder som kräver tillgänglighetstjänsten (accessibility). Play granskar dem hårt, och de är en säkerhetsrisk.
