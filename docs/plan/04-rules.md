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
- Regler kan delas som URL:er, till exempel
  `kvick://import?rule=<base64>` eller via en QR-kod på webbplatsen.
- **Regelpaket** är kuraterade samlingar som ligger i
  [Hexagon/kvick-rules](https://github.com/Hexagon/kvick-rules): GitHub,
  npm/jsr, MDN, Wikipedia, kartor och svensk kollektivtrafik.
- Den här filen är **källan till sanningen** för syntaxen tills `core/` har
  en parser. Därefter gäller parserns tester.

## Mellanslag i stället för `/` (planerat)

`/` är krångligt att skriva på telefonens tangentbord. Där ett värde har delar som skiljs med `/` ska mellanslag
räcka: `gh cross-org image` ska ge `cross-org/image`, precis som `gh cross-org/image`.

- Det gäller resolvers med sådana delar: `github_repo` (`ägare/repo`), och senare till exempel npm-scope
  (`npm types node` → `@types/node`). En mall som saknar resolver fylls i som i dag.
- Varje sätt att dela upp orden blir en kandidat: `hexagon/cross-org-image`, `cross-org/image` och så vidare.
- Rankningen avgör vilken kandidat som kommer först. Är det första ordet en känd ägare (i repo-indexet, i
  historiken eller `github_owner`) vinner `ägare/resten`. Finns `<github_owner>/<allt>` i indexet vinner den.
  Annars kommer gissningen med det första ordet som ägare före gissningen med standardägaren, när ordet innehåller
  `-` eller ser ut som ett användarnamn och inte som en del av ett reponamn. Ett val som användaren gjort lärs in
  som vanligt.
- I dag ligger `cross-org/image` under `hexagon/cross-org-image` (0,45 mot 0,5), så det första ordet används bara
  som ägare när standardägarens repo saknas.
- Exempel läggs till i github-paketet i kvick-rules: `{ input = "gh denoland deno", open = "https://github.com/denoland/deno" }` (fungerar inte i dag).

## Genvägar från inmatningsrutan

`add <vad> as <namn>` (svenska: `lägg till <vad> som <namn>`) lägger till ett alias utan att du behöver öppna
`rules.toml`. Det gäller inte om din egen `rules.toml` gör `add` eller `lägg` till en trigger.

- `<vad>` kan vara en installerad app (`add juicessh as j`, `add juice ssh as j`), en länk
  (`add news.ycombinator.com as hn`) eller ett kommando vars första träff är en länk (`add gh croner as cr`).
- Resultatet hamnar under `[alias]` som `j = "app:com.sonelli.juicessh"`, med en kommentar om datumet.
- `<namn>` får inte vara en standardtrigger, en egen trigger eller ett befintligt alias. Standardtriggers tar du
  över själv, i `rules.toml`.
- Appar hittas också direkt: `juice` ger JuiceSSH, men rankas under regelträffar.

## Regeleditor i inställningarna (planerat)

I dag redigeras egna regler som rå TOML. En editor i inställningarna ska göra det utan att man kan syntaxen.

- **Listor:** genvägar (`[alias]`) och regler, var för sig, med sökning. Paketens regler visas också, utan att
  kunna ändras, med en knapp för att ta över en trigger som en egen regel.
- **Formulär per regel:** trigger, mönster eller argument, vad som ska hända (öppna länk med mall, timer, alarm,
  inställningar, app), beskrivning. Platshållarna i mönstret listas och kan stoppas in i länken med ett tryck.
- **Testrad:** ett fält där man skriver en inmatning och direkt ser vad regeln ger, via `RuleCheck`. Spara går
  bara när regeln är giltig och exemplet fungerar.
- **`rules.toml` är fortfarande sanningen.** Editorn skriver till filen och behåller kommentarer och ordning
  (samma teknik som `Shortcut.addAlias`). Rå TOML finns kvar som *Avancerat*, för synk och för det formuläret
  inte täcker.
- Logiken (läsa, ändra och skriva tillbaka en regel i texten) ligger i `core/`, så att Windows-appen och senare
  webbläsartillägget får samma editor. Bara formuläret är plattformsspecifikt.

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

