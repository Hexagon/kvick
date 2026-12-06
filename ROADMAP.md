# Roadmap

Fokus: **Android-appen.** Desktop och webbläsartillägg påbörjas inte förrän Fas 4 är klar.
När en punkt är klar, bocka av den här i samma ändring.

## Fas 0 – Grund (1–2 helger)
- [ ] Monorepo, licenser, CI-skelett
- [ ] `core/`: tokenizer, alias, mallregler, TOML-parser och tester
- [ ] Beslut om namn och paketnamn (kontrollera Play, F-Droid och domän)

## Fas 1 – MVP för eget bruk
- [ ] Inmatningsruta (Compose) med tangentbordet uppe direkt
- [ ] Ingångar: snabbinställningsruta och assistentroll
- [ ] Öppna URL:er via Custom Tabs
- [ ] `gh`-regel med repo-index för `hexagon` och fuzzy-match
- [ ] Frecency-ranking
- **Klar när:** `gh croner py` fungerar med en gest och tar under 2 sekunder totalt.

## Fas 2 – Bredd
- [ ] Systemåtgärder: timer, alarm, ring, sms, karta
- [ ] Inline-svar: kalkylator, enhetsomvandling
- [ ] Widget, `PROCESS_TEXT`, dela till Kvick
- [ ] Import och export av regler, regelpaket från [kvick-rules](https://github.com/Hexagon/kvick-rules)
- [ ] Release på GitHub, Obtainium och IzzyOnDroid

## Fas 3 – Lokal intelligens
- [ ] Embeddings för semantisk matchning
- [ ] Gemini Nano (`play`-flavor) och LiteRT Gemma (`foss`), bakom ett gemensamt interface
- [ ] Fritext → åtgärd, med JSON-schema som begränsar svaren
- [ ] Regelförslag utifrån historiken

## Fas 4 – Publicering
- [ ] Webbplats och playground i [kvick-site](https://github.com/Hexagon/kvick-site) (kvick.56k.guru)
- [ ] Slutet Play-test (12 testare × 14 dagar). Rekrytera via Murmo, Mastodon och GitHub-följare.
- [ ] Produktion på Play, ansökan till F-Droid

## Senare (efter Android)
- [ ] `browser/`: Chrome/Edge-tillägg med omnibox-nyckelord, `core` via Kotlin/JS
- [ ] `desktop/`: Windows och Linux, global snabbtangent, samma `rules.toml`
- [ ] Synk av `rules.toml` mellan enheter (git, Syncthing)
