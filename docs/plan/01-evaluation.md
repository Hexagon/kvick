# 1. Utvärdering av behovet

## Problemet

Dagens väg till `github.com/hexagon/croner`:

1. Svep upp till applådan
2. Skriv "chrome" och tryck på Chrome
3. Tryck i adressfältet
4. Skriv "github.com/hexagon/croner", eftersom förslagen inte räcker
5. Tryck Enter

Det blir **5–6 steg och cirka 30 tangenttryck**. Med Kvick:

1. Svep från hörnet (assistentgesten)
2. Skriv `gh croner` och tryck Enter

Det blir **2 steg och cirka 10 tangenttryck**. Uppgiften är liten men görs
många gånger om dagen, så tiden summeras snabbt.

## Befintliga alternativ

| Alternativ | Vad det klarar | Var det brister |
|---|---|---|
| DuckDuckGo-bangs (`!gh croner`) | Snabb sökning | Leder till en sökresultatsida och inte till repot. Kräver ändå att webbläsaren öppnas först. |
| Sökmotornyckelord i webbläsaren | Firefox för Android har sökgenvägar | Chrome för Android saknar egna nyckelord. Ingen mallsyntax som `{owner}/{repo}-{x}`. |
| **Kvaesitso** (open source-launcher) | Sökning, appar och egna webbsökningar | Det är en launcher som ersätter hela hemskärmen. Saknar mallar och inlärning. |
| T-UI / terminallaunchers | Kommandon | Ersätter också hela hemskärmen. Nischat och föga underhållet. |
| Tasker / Automate | Kan göra nästan allt | Kräver mycket konfiguration och har ingen snabb fritextinmatning. |
| Google Assistant / Gemini | Naturligt språk | Långsam, kräver nätet, ger opålitliga träffar för `hexagon/croner-py` och ser privata data. |
| Hemskärmsgenvägar | Ett tryck | En genväg per mål, så det skalar inte. |

## Slutsats

- **Behovet finns och är verkligt**, men det är nischat. Målgruppen är
  utvecklare och vana användare som redan tänker i kommandon, som Alfred eller
  Raycast på macOS. På Android saknas en riktig motsvarighet till
  Raycast/Alfred som **inte** ersätter hemskärmen. Det är luckan Kvick fyller.
- **Lokal inferens är inte kärnan.** 90 % av värdet kommer från en snabb
  deterministisk regelmotor plus frecency, det vill säga sortering efter hur
  ofta och hur nyligen något används. En LLM i den varma vägen gör appen
  långsam. Rätt roll för modellen:
  1. att tolka fritext som ingen regel matchar ("påminn mig om croner-releasen på fredag"),
  2. att **föreslå nya regler** utifrån historiken. Förslaget sparas som en
     deterministisk regel, så modellen behövs inte nästa gång.
- Det som skiljer Kvick från alternativen: **assistentgesten (0 extra tryck), mallregler, inlärning, och allt sker lokalt.**

## Risker

| Risk | Hantering |
|---|---|
| Startar inte tillräckligt snabbt | Mål under 150 ms till tangentbord. Ingen modell laddas vid start. |
| Tillverkarna (Samsung, Xiaomi) hanterar assistentrollen olika | Ha flera ingångar: snabbinställningsruta, widget och Quick Tap. |
| Lokala modeller är stora (0,5–2 GB) | Modellen är valfri och laddas ner separat. Gemini Nano via AICore används där den finns. |
| Nischat, så få användare | Den bygger främst för egen nytta. Allt annat är en bonus. |
