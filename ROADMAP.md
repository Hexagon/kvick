# Roadmap

Fokus: **Android-appen**, och Windows som förhandsversion (Fas 5). Webbläsartillägget påbörjas inte förrän Fas 4 är klar.
När en punkt är klar, bocka av den här i samma ändring.

## Fas 0 – Grund (1–2 helger)
- [x] Monorepo och CI
- [x] Licenser: GPL-3.0-or-later för hela kvick (`core/`, appar, kommande plattformar), MIT för kvick-rules och
  kvick-site
- [x] `core/`: alias, mallregler, TOML (tomlkt), rankning med inlärning, tester mot alla paketexempel
- [x] Namn Kvick, domän kvick.56k.guru
- [x] Paketnamn (app-id) `guru.k56.kvick`, registrerat i Android Developer Console

## Fas 1 – MVP för eget bruk
- [x] Inmatningsruta (Compose) med tangentbordet uppe direkt
- [x] Ingångar: assistentgest (ACTION_ASSIST), snabbinställningsruta, markerad text, dela
- [x] Öppna länkar (ACTION_VIEW, så att appar som GitHub tar sina länkar)
- [x] `gh`-regel med repo-index och ordprefix (`gh h c`)
- [x] Frecency-ranking och inlärning av tidigare inmatningar
- [ ] Testa på riktiga telefoner (Pixel, Samsung) och mät tid till tangentbord. Galaxy S26: inmatning, inställningar
  och modellstatus fungerar; Gemini Nano-nedladdningen följs upp.
- **Klar när:** `gh croner py` fungerar med en gest och tar under 2 sekunder totalt.

## Fas 2 – Bredd
- [x] Timer, karta
- [x] Alarm (`a 7:30`)
- [x] Ring, sms till nummer (`call`, `sms`, regler med `{n:phone}`). Kontakter kräver `READ_CONTACTS`: fråga först.
- [x] Inline-svar: kalkylator, enhetsomvandling (Enter kopierar svaret)
- [ ] Valutor i listan (kräver nätverk för kurserna: fråga först)
- [x] Widget (sökfält på hemskärmen), `PROCESS_TEXT`, dela till Kvick
- [ ] Träffar i telefonens sökning (Samsung Finder) via globala sökförslag: byggt, testas på Galaxy S26
- [x] Sök bland installerade appar, genvägar med `add <app> as <namn>`
- [x] Mellanslag i stället för `/` där en resolver har delar: `gh cross-org image` → `cross-org/image`
  ([04-rules](docs/plan/04-rules.md))
- [x] Förslag från historiken ord för ord, även triggern: `g h c` → `gh hexagon croner`, bäst matchning och sedan
  mest använt först ([03-architecture](docs/plan/03-architecture.md))
- [x] Slumpad platshållare i inmatningsrutan, ur historik, alias och paketens exempel
- [x] Widgeten visar ett utgråat förslag i stället för "Kvick"
- [x] Regeleditor i inställningarna (listor, formulär, testrad); `rules.toml` finns kvar som Avancerat
  ([04-rules](docs/plan/04-rules.md))
- [x] Import och export av regler, även paketfiler, via fil, urklipp och dela, med förhandsgranskning
  ([04-rules](docs/plan/04-rules.md))
- [ ] Hämta regelpaket från [kvick-rules](https://github.com/Hexagon/kvick-rules) direkt i appen (kräver nätverk: fråga
  först) och importera från en länk (`kvick://import`)
- [x] Release på GitHub och Obtainium (betor)

## Fas 3 – Lokal intelligens
- [x] Visa varför modellen saknas och följ nedladdningen (förlopp, fel); R8 får inte ta bort ML Kit
- [ ] Embeddings för semantisk matchning
- [x] `LocalModel` i core och Gemini Nano i `play`
- [ ] LiteRT-LM/Gemma i `foss`
- [x] Modellen avgör vid osäkerhet, bara bland kandidaterna ([docs/local-inference.md](docs/local-inference.md))
- [x] Föreslå en regel ad hoc, verifierad av `RuleCheck` och godkänd av användaren
- [x] Fritext blir ett kommando efter Enter (`väck mig halv sju` → `a 6:30`), verifierat av motorn och inlärt i
  historiken ([docs/local-inference.md](docs/local-inference.md))
- [ ] Nyckelord för appar och inställningssidor, genererade en gång av modellen och sparade, så att `terminal` hittar
  JuiceSSH utan modell i snabba vägen
- [ ] Regelförslag utifrån historiken

## Fas 4 – Publicering
- [ ] Webbplats och playground i [kvick-site](https://github.com/Hexagon/kvick-site) (kvick.56k.guru)
- [ ] Följ [docs/plan/07-publishing.md](docs/plan/07-publishing.md)
- [ ] Slutet Play-test (12 testare × 14 dagar), öppet sedan 2026-12-23. Rekrytera via Murmo, Mastodon och GitHub-följare.
- [ ] Produktion på Play, ansökan till F-Droid

## Fas 5 – Windows ([docs/plan/09-windows.md](docs/plan/09-windows.md))
- [x] `desktop/`: Compose Multiplatform med samma `core`, paket och `rules.toml`
- [x] Systemfältet, global snabbtangent (Ctrl+Alt+K) som går att ändra, autostart
- [x] Appar från Startmenyn, `s` till Windows-inställningar, timer och alarm som notiser
- [x] Bygge på windows-latest: portabel zip och MSI i varje release
- [ ] Testa på riktiga datorer (Windows 10 och 11, hög DPI, flera skärmar)
- [x] winget: `winget install Hexagon.Kvick`
- [ ] Kodsignering (SmartScreen)
- [ ] Lokal modell: Windows AI APIs (Phi Silica) på Copilot+-datorer

## Fas 6 – Linux ([docs/plan/09-windows.md](docs/plan/09-windows.md#linux))
- [ ] GUI: samma `desktop/`-app, med systemfält (StatusNotifierItem), appar från `.desktop`-filer, `s` till
  skrivbordsmiljöns inställningar (GNOME, KDE) och timer och alarm som notiser
- [ ] Snabbtangent via skrivbordsmiljön: kortkommandot kör `kvick`, och en körande instans öppnar rutan (Wayland
  låter inte appen ta en global tangent själv)
- [ ] Paket: AppImage och Flatpak (Flathub) i varje release
- [ ] CLI: `kvick gh croner` öppnar översta träffen (`xdg-open`), `kvick --list gh cr` skriver träffarna. Samma
  `core`, `rules.toml` och historik som GUI:t.
- [ ] Walker/Rofi-plugin ovanpå CLI:n

## Senare
- [ ] `browser/`: Chrome/Edge-tillägg med omnibox-nyckelord, `core` via Kotlin/JS
- [ ] Synk av `rules.toml` mellan enheter (git, Syncthing)
