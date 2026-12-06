# Instruktioner för kodagenter

Kvick består av tre repon. Det här är huvudrepot.

| Repo | Roll | Lokal sökväg i agentsessioner (om utcheckat) |
|---|---|---|
| **Hexagon/kvick** | Monorepo: `core/` + `android/` (senare `desktop/`, `browser/`) | `../kvick` |
| [Hexagon/kvick-rules](https://github.com/Hexagon/kvick-rules) | Regelpaket (`packs/*.toml`) som appen importerar | `../kvick-rules` |
| [Hexagon/kvick-site](https://github.com/Hexagon/kvick-site) | kvick.56k.guru (ombryt). Sammanfattar planen och roadmapen på engelska. | `../kvick-site` |

## Regler

- **Fokus är Android.** Skapa inte `desktop/` eller `browser/` och lägg ingen tid
  på dem förrän [ROADMAP.md](ROADMAP.md) säger det.
- `core/` får inte ha Android- eller plattformsberoenden. Den ska kunna
  kompileras till JVM, Android och JS/Wasm.
- Regelsyntaxen definieras i [docs/plan/04-rules.md](docs/plan/04-rules.md)
  och senare av parserns tester i `core/`. Ändras syntaxen ska du uppdatera
  exempelpaketen i kvick-rules och playgrounden i kvick-site, eller skapa
  issues där, i samma arbetspass.
- Lägg aldrig in en modell i snabba vägen (tangenttryck → träfflista). LLM
  körs bara efter Enter när reglerna inte gav en säker träff.
- Lägg inte till beroenden eller behörigheter i manifestet (särskilt
  `QUERY_ALL_PACKAGES`, `SYSTEM_ALERT_WINDOW`, accessibility) utan att fråga.
- Ingen data får lämna enheten utan att användaren uttryckligen valt det.
  Det enda undantaget är anrop som är regelns syfte, som GitHub API-anrop för
  repo-indexet.
- Kör `./gradlew :core:jvmTest :core:compileKotlinJs :android:app:lintPlayDebug :android:app:lintFossDebug
  :android:app:assemblePlayDebug` innan du säger att något är klart, och redovisa utfallet som det blev.
- `rules/` är en kopia av kvick-rules. Ändra den aldrig för hand, kör `scripts/sync-rules.sh`.
- Modellen får bara användas som [docs/local-inference.md](docs/local-inference.md) beskriver. Nya
  användningar kräver att dokumentet uppdateras och att användaren frågas. `foss` får inte få Google-beroenden.
- Ändras funktioner, syntax eller roadmap i `docs/plan/` eller `ROADMAP.md`, uppdatera motsvarande sida i
  kvick-site (se tabellen i dess AGENTS.md) eller skapa en issue där.
- Planerat arbete finns i [ROADMAP.md](ROADMAP.md). Bocka av eller uppdatera
  punkterna i samma ändring.
