# 3. Arkitektur

## Upplösningskedjan

Kedjan körs uppifrån och stannar vid första säkra träff.

```
input ──▶ 1. Exakt alias          "cr" → https://github.com/hexagon/croner        (<1 ms)
      ──▶ 2. Mallregel            "gh croner py" → gh-regeln → hexagon/croner-py   (<1 ms)
      ──▶ 3. Frecency + fuzzy     "cron" → senast/oftast valda träffar             (<5 ms)
      ──▶ 4. Semantisk matchning  embeddings mot historik och regelbeskrivningar   (~20 ms)
      ──▶ 5. Lokal LLM (valfri)   fritext → strukturerad åtgärd (JSON)             (0,3–2 s)
      ──▶ 6. Fallback             webbsökning / "skapa regel av detta?"
```

Steg 1–3 visas medan användaren skriver. Steg 4–5 körs först efter Enter, och
bara när inget i steg 1–3 gav en säker träff.

## Hur `gh croner py` löses upp

1. Tokenisera till `gh`, `croner` och `py`. `gh` matchar en regel med argumentlistan `repo...`.
2. Kandidaterna byggs i den här ordningen:
   - lokalt repo-index (se nedan) med en fuzzy-match på `croner-py`,
   - standardägaren (`hexagon`) plus argumenten sammanfogade med `-`,
   - GitHub-sök (`/search/repositories?q=croner-py`), vilket kräver nätet.
3. Det valda repot sparas med frecency. Nästa gång räcker `gh cr p` om det
   leder till en entydig träff.

**Repo-index.** Hämta en gång om dagen `GET /users/{owner}/repos` för de
ägare användaren har lagt in (hexagon, och sedan organisationer man följer). Utan inlagda ägare indexeras
`github_owner`. Ett första ord som börjar ägarens namn är ägaren (`gh h s` → `hexagon/s…`, inte `hexagon/h-s`),
och bland lika bra träffar kommer de mest använda först (frecency räknas in innan listan kortas).
Ägarna hämtas var för sig (`GithubIndex` i `core`, HTTP-anropet ges av appen): en ägare som ger fel behåller sina
gamla repon och stoppar inte de andra. Nytt försök efter en timme, efter ett dygn om ägaren inte finns, och tidigast
när GitHubs gräns nollställs om den är nådd. Felet visas i github-paketets inställningar. ETag används inte: utan
token räknas även ett 304-svar mot gränsen.
Indexet sparas i Room. Ingen token behövs för publika repon, men en valfri PAT
ger högre gräns för antalet anrop och tillgång till privata repon.

## Inlärning

Inlärningen sker på fyra sätt:

- **Frecency.** Varje körning sparas som `(input-prefix, mål, tid)`. Rankning:
  `score = Σ exp(-Δt/τ)` per prefix. Samma princip som Firefox AwesomeBar och zoxide.
- **Förslag från historiken, ord för ord.** `g h c` hittar tidigare körningar där varje ord börjar motsvarande ord,
  även triggern: `gh hexagon croner` och `gh honeywell core`. Ordningen: hur väl orden matchar (samma inmatning,
  samma trigger och lika många ord, början av en tidigare inmatning, samma trigger, förkortad trigger med lika många
  ord, förkortad trigger), sedan frecency. Vid lika matchning kommer det mest använda först, och `g h cr` visar bara
  `croner`. Det gäller bara körningar användaren gjort, så ett kort prefix visar inte främmande träffar
  (`Usage.match`). Appar och alias matchas ännu inte så.
- **Korrigeringar.** Om användaren väljer träff #3 framför #1 för ett visst
  prefix ökar vikten för just det paret.
- **Föreslagna regler.** LLM:en eller en enkel heuristik ser mönster som
  "du har öppnat github.com/hexagon/X 14 gånger via webbsök" och föreslår en
  regel, som användaren godkänner med ett tryck.
- **Tidskontext (senare fas).** Klockslag, veckodag och vilken app som var
  öppen används för att ordna träffarna.

## Lokal inferens

| Nivå | Teknik | Användning |
|---|---|---|
| Embeddings | **EmbeddingGemma** (~300M) eller MiniLM via LiteRT | Semantisk matchning i steg 4. Litet och snabbt. |
| LLM, system | **Gemini Nano** via ML Kit GenAI / AICore (Prompt API) | Används om enheten stöder det (Pixel 9/10, Galaxy S24+ med flera). Ingen nedladdning i appen. |
| LLM, egen | **Gemma 3 1B / Gemma 3n** via LiteRT-LM / MediaPipe LLM Inference | Används på övriga enheter. Användaren laddar ner modellen själv. |
| Alternativ | llama.cpp (GGUF) via JNI | Om större modellval behövs |

- LLM:en anropas med **begränsad avkodning** (JSON-schema), alltså ett
  fast åtgärdsformat: `{"action":"open_url","url":...}`,
  `{"action":"timer","seconds":...}` och så vidare. Den får aldrig köra fritt.
- Modellfilerna levereras **inte** med appen. Gemma-licensen och storleken
  talar emot det. Bygg F-Droid-varianten utan Gemini Nano (se 07).

## Teknikstack

- Kotlin, Jetpack Compose, Coroutines
- Room för historik och index, DataStore för inställningar
- **Regelmotorn som ett rent Kotlin Multiplatform-modul** (`core/`) utan
  Android-beroenden. Samma kod kompileras till JVM för tester och till
  JS/Wasm för playgrounden i [kvick-site](https://github.com/Hexagon/kvick-site)
  och för webbläsartillägget.
- Regler sparas som en textfil (`rules.toml`) som kan exporteras och
  importeras. Användaren kan synka filen via git eller Syncthing.
- minSdk 29 (Android 10, för RoleManager), compileSdk 37.2, targetSdk 37 (Play kräver senaste).
- Två varianter: `play` (Gemini Nano via ML Kit) och `foss` (ingen Google-kod, för F-Droid).
  Se [../local-inference.md](../local-inference.md).

## Moduluppdelning (monorepo)

Kvick är tänkt som monorepo för alla plattformar. **Fokus är 100 % Android tills
appen är klar (Fas 1–4 i [ROADMAP](../../ROADMAP.md)).** Övriga mappar skapas
först när arbetet med dem börjar.

```
kvick/
├── core/          # KMP: parser, regelmotor, ranking. Ingen plattformskod.
├── android/       # NU
│   ├── app/       # UI, overlay, assistent-, tile- och widget-ingångar
│   ├── data/      # Room, repo-index, GitHub-klient
│   └── ai/        # Inferens: Nano/LiteRT bakom ett gemensamt interface
├── desktop/       # SENARE: Windows + Linux (Compose Multiplatform Desktop, global snabbtangent)
├── browser/       # SENARE: Chrome/Edge-tillägg (MV3, omnibox-nyckelord: "k gh croner")
└── docs/
```

| Plattform | Ingång | Status |
|---|---|---|
| Android | Assistentgest, snabbinställningsruta, widget | **Aktiv** |
| Windows | Global snabbtangent (Ctrl+Alt+K, se [09-windows.md](09-windows.md)), systemfält | Senare |
| Linux | Snabbtangent, Walker/Rofi-plugin, CLI | Senare |
| Chrome/Edge | `chrome.omnibox`: skriv `k` + mellanslag i adressfältet | Senare |

`core/` måste därför förbli fri från Android-beroenden redan nu, så att
desktop-appen och webbläsartillägget kan återanvända den utan omskrivning.

Relaterade repon:
- [Hexagon/kvick-rules](https://github.com/Hexagon/kvick-rules): delade regelpaket (`*.toml`).
- [Hexagon/kvick-site](https://github.com/Hexagon/kvick-site): webbplats och playground (ombryt).
