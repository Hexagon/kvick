# 4. Regelsyntax (utkast)

Formatet är TOML. Det är läsbart, enkelt att redigera i telefonen och fungerar
bra i git.

```toml
[defaults]
github_owner = "hexagon"
browser = "custom_tab"        # custom_tab | default | firefox | ...

# Alias: ett ord → ett mål
[alias]
cr  = "https://github.com/hexagon/croner"
mail = "app:com.google.android.gm"

# Mallregler
[[rule]]
trigger = "gh"
args    = "repo..."                     # resten av tokens
resolve = "github_repo"                 # använder repo-index + fuzzy
open    = "https://github.com/{repo}"

[[rule]]
trigger = "gh"
pattern = "{repo...} #{n:int}"          # gh croner #123
open    = "https://github.com/{repo}/issues/{n}"

[[rule]]
trigger = "gh"
pattern = "{repo...} pr"                # gh croner pr
open    = "https://github.com/{repo}/pulls"

[[rule]]
trigger = "npm"
args    = "pkg"
open    = "https://www.npmjs.com/package/{pkg}"

[[rule]]
trigger = "jsr"
args    = "pkg"
open    = "https://jsr.io/@hexagon/{pkg}"

[[rule]]
trigger = "t"
pattern = "{duration}"                  # t 10m, t 1h30
action  = "timer"

# sms 0701234567 hej: {n:phone} är ett nummer (+46…, 070-…), inte ett ord
[[rule]]
trigger = "sms"
pattern = "{number:phone} {message...}"
open    = "sms:{number}?body={message|join:%20}"

# Telefonens inställningar: s, s hotspot, s bt, s <app> (appinfo)
[[rule]]
trigger = "s"
args    = "page..."
action  = "settings"                    # sidor i core/SettingsPages.kt
```

## Metadata i regelpaket

Paket i [kvick-rules](https://github.com/Hexagon/kvick-rules) har dessutom:

```toml
[pack]
name = "github"
description = "Snabbt till GitHub-repon."
tags = ["dev", "github"]          # blir taggsidor i galleriet på kvick-site

[[rule]]
# ... trigger/args/pattern/open som ovan
description = "Öppna ett repo"    # visas i appen och i galleriet
examples = [                       # körs som tester mot core
  { input = "gh croner py", open = "https://github.com/hexagon/croner-py" },
  { input = "t 10m", action = "timer", seconds = 600 },
]
```

## Principer

- `{x...}` tar resten av argumenten. Utan uttryckligt filter sammanfogas de
  med `-`, och med `{x...|join: }` sammanfogas de med mellanslag.
- Har en regel `resolve` rankas kandidaterna med frecency. Utan `resolve`
  fylls mallen i rakt av.
- Regler kan senare delas som URL:er, till exempel
  `kvick://import?rule=<base64>` eller via en QR-kod på webbplatsen.
- **Regelpaket** är kuraterade samlingar som ligger i
  [Hexagon/kvick-rules](https://github.com/Hexagon/kvick-rules): GitHub,
  npm/jsr, MDN, Wikipedia, kartor och svensk kollektivtrafik.
- Den här filen är **källan till sanningen** för syntaxen tills `core/` har
  en parser. Därefter gäller parserns tester.

## Mellanslag i stället för `/`

`/` är krångligt att skriva på telefonens tangentbord. Där ett värde har delar som skiljs med `/` räcker
mellanslag: `gh cross-org image` ger `cross-org/image`, precis som `gh cross-org/image`.

- Det gäller resolvers med sådana delar: `github_repo` (`ägare/repo`), och senare till exempel npm-scope
  (`npm types node` → `@types/node`). En mall som saknar resolver fylls i som i dag.
- Varje sätt att dela upp orden blir en kandidat: `hexagon/cross-org-image`, `cross-org/image` och så vidare (ägaren
  får vara högst tre ord, `gh rust lang rust` → `rust-lang/rust`).
- Rankningen avgör vilken kandidat som kommer först:
  - Finns `<github_owner>/<allt>` eller något annat som matchar väl i indexet vinner det.
  - Är ägaren känd (i repo-indexet, `github_owner` eller `github_index`) vinner `ägare/resten`, även när repot
    saknas i indexet.
  - Annars kommer gissningen med orden som ägare före gissningen med standardägaren när det första ordet innehåller
    `-` (`cross-org`) eller när ägaren innehåller namnet (`denoland deno`, `rust lang rust`). I övriga fall vinner
    standardägaren (`gh kvick rules` → `hexagon/kvick-rules`).
  - Ett val som användaren gjort lärs in som vanligt, så en ägare som bara finns i historiken behöver väljas en gång
    per repo.

## Genvägar från inmatningsrutan

`add <vad> as <namn>` (svenska: `lägg till <vad> som <namn>`) lägger till ett alias utan att du behöver öppna
`rules.toml`. Det gäller inte om din egen `rules.toml` gör `add` eller `lägg` till en trigger.

- `<vad>` kan vara en installerad app (`add juicessh as j`, `add juice ssh as j`), en länk
  (`add news.ycombinator.com as hn`) eller ett kommando vars första träff är en länk (`add gh croner as cr`).
- Resultatet hamnar under `[alias]` som `j = "app:com.sonelli.juicessh"`, med en kommentar om datumet.
- `<namn>` får inte vara en standardtrigger, en egen trigger eller ett befintligt alias. Standardtriggers tar du
  över själv, i `rules.toml`.
- Appar hittas också direkt: `juice` ger JuiceSSH, men rankas under regelträffar.

## Regeleditor i inställningarna

Egna regler redigeras i formulär, utan att man behöver kunna syntaxen. Logiken finns i `core/RulesEditor.kt`, så
Android och Windows har samma editor; bara formulären är plattformsspecifika.

- **Listor:** genvägar (`[alias]`) och kommandon (`[[rule]]`), var för sig, med *+ Lägg till* på rubrikraden. Sökfältet
  visas först när det finns fler än sex poster. Ett tryck öppnar posten i ett formulär där den kan ändras eller tas
  bort (Ta bort frågar en gång till). *Standardkommandon* listar paketens triggers som användaren inte
  har tagit över; *Ta över* kopierar alla paketets regler för triggern till `rules.toml`.
- **Formulär för genvägar:** namn och vad den öppnar (länk eller `app:`). Installerade appar föreslås som chips medan
  man skriver. En länk utan schema (`news.ycombinator.com`) sparas med `https://` (`RulesEditor.aliasValue`). Samma kontroller som `add … as …` (`Shortcut.problem`).
- **Formulär för kommandon:** trigger, vad som händer (chips: länk, timer, alarm, inställningar), orden efter
  triggern (mönstret, med en hjälptext för den valda sorten), länken och beskrivning. Platshållarna i mönstret visas
  och stoppas in i länken med ett tryck. Är orden oförändrade behålls `args`; `resolve` behålls men visas bara.
- **Länk från ett exempel:** klistrar man in länken efter en sökning på sajten
  (`https://stackoverflow.com/search?q=kotlin+flow`) och skriver samma sökning som testrad (`so kotlin flow`),
  föreslår formuläret `{q|join:+}` i stället för orden, med rätt skiljetecken (`+`, `%20`, `-`, `_`). En platshållare
  i taget, den längsta först (`Form.linkFromExample`).
- Byts triggern följer testraderna med (`so kotlin` → `st kotlin`), och fel visas först när formuläret har ändrats.
- **Testrad:** kommandon att prova regeln med. Varje rad visar direkt vad motorn ger med den ändrade filen. Spara
  går bara när regeln är giltig och varje testrad matchas av en regel. Testraderna sparas som regelns `examples`,
  med det de ger.
- **`rules.toml` är fortfarande sanningen.** Editorn byter bara ut den post som ändras och behåller kommentarer,
  ordning och tomma rader runt den (kommentarer inne i en ändrad regel försvinner). Varje ändring kontrolleras
  genom att resultatet tolkas; har filen en form editorn inte kan ändra rad för rad (till exempel en inline-tabell
  `alias = { … }`) säger den det och hänvisar till *Avancerat*, den råa filen, som finns kvar för synk och för det
  formulären inte täcker (`[defaults]`).
- Paketinställningar av typen `list` visas som en lista där varje post ändras eller tas bort för sig. De sparas som
  förut, kommaseparerade.

## Länkar som öppnas

En policy för allt som öppnas (`core/Links.kt`), oavsett om regeln är skriven, inklistrad eller importerad:

| Schema | Egna regler | Import |
|---|---|---|
| `https`, `http`, `geo`, `tel`, `sms`, `mailto`, och `app:` i genvägar | öppnas | förvalt |
| Andra appars scheman (`spotify:`, `obsidian:` …), eller ett schema som kommer ur en platshållare | öppnas | visas, inte förvalt |
| `file:`, `javascript:`, `intent:`, `content:`, `data:` med flera, och sökvägar utan schema | öppnas aldrig, raden säger varför | visas, går inte att välja |

Den ifyllda länken kontrolleras, så värden i `[defaults]` och gammal historik omfattas också. Modellens regelförslag är
snävare ([local-inference](../local-inference.md)). En genväg utan schema (`news.ycombinator.com`) får `https://`.

## Import och export

Under *Your rules* → *Import and export*. Logiken finns i `core/RulesImport.kt`, så Android och Windows gör likadant.

- **Export** är `rules.toml` som den är, till en fil eller via dela (Windows: urklipp). Paketens inställningar, historiken
  och repo-indexet följer inte med.
- **Import** läser en `rules.toml` eller en paketfil, från en fil (systemets filväljare, så ingen behörighet behövs)
  eller urklipp, högst 256 kB. Inget sparas förrän användaren har sett innehållet och valt.
- **Förhandsgranskningen** har en rad per genväg, trigger (alla dess regler hör ihop) och värde i `[defaults]`, med
  alla länkar utskrivna. Raden säger om den ersätter en standardtrigger eller något eget. Det som ersätter något
  eget är inte förvalt. Det som redan finns listas för sig.
- Valda delar läggs in med `RulesEditor`, så egna kommentarer och ordning finns kvar. En genväg och ett kommando med
  samma namn ersätter varandra.
- Är den egna filen orörd och allt väljs blir den importerade filen `rules.toml` precis som den är, med kommentarer.
- Ur en paketfil tas reglerna och standardvärdena för inställningar som appen inte känner till (till `[defaults]`).
  Krävs en inställning utan standardvärde säger förhandsgranskningen vilken.

## Åtgärder

| `action` | Gör | Exempel i `examples` |
|---|---|---|
| `timer` | Startar en timer med `{duration}` | `{ input = "t 10m", action = "timer", seconds = 600 }` |
| `alarm` | Sätter ett alarm i telefonens klockapp med `{time}` (`7`, `7:30`, `0730`, `7pm`). Övriga ord blir etikett. | `{ input = "a 6:45", action = "alarm", time = "06:45" }` |
| `settings` | Öppnar en sida i enhetens inställningar. Orden matchas mot sidorna i `core/SettingsPages.kt` (`hotspot`, `bt`, `wifi` …) och mot installerade appar (appinfo). Utan ord: huvudinställningarna. Okänt: huvudinställningarna. | `{ input = "s hotspot", action = "settings", page = "hotspot" }` |

Sidornas id:n är plattformsneutrala. Android översätter dem i `SettingsScreens.kt`, med reservsidor där en skärm
saknar publik åtgärd (hotspot → nätverk). Desktop gör samma sak med sina egna sidor.

## Underkommandon

En regel med bara bokstavlig text (`pattern = "feed"`) slår en regel med platshållare för samma trigger, eftersom den
är mer specifik. `gh feed` öppnar därför ditt flöde och inte `<owner>/feed`. Repot nås med `gh hexagon feed` eller
`gh hexagon/feed`. Underkommandon är lika permanenta som triggers. Lägg därför till dem sparsamt, och bara där
ordet är självklart.

## Paketinställningar

Ett paket deklarerar vad användaren kan ställa in med `[[setting]]`. Appen bygger en undermeny per paket av det, under
*Rule packs* i inställningarna. Förebilder är preferences i Raycast-tillägg, konfigurationen av Alfred-workflows och
inställningarna i Ulauncher-tillägg.

```toml
[[setting]]
key = "github_owner"      # används som {github_owner} i open; unik över alla paket och byter aldrig namn
title = "Your GitHub user or organization"
description = "gh croner opens <this>/croner."
type = "text"             # text | list (kommaseparerad) | choice (med options = [...])
default = ""              # gäller tills användaren sätter ett värde
placeholder = "hexagon"
required = true           # tills den är satt ger paketets triggers en rad som öppnar inställningen
```

Värdena läggs i lager. Först kommer paketets `default`, sedan användarens värde i appen och sist `[defaults]` i
användarens `rules.toml`. Ett senare lager vinner.

Användaren kan också stänga av ett helt paket på sin telefon. Paketets triggers är fortfarande reserverade och kan
användas i egna regler.

