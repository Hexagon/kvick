# Lokal inferens: så fungerar det

Kvick fungerar fullt ut utan språkmodell. Modellen är en hjälp i tre lägen och har aldrig sista ordet.
Reglerna i `core` avgör alltid vad som får hända.

## Var modellen används

| Läge | När | Vad modellen får göra | Kod |
|---|---|---|---|
| **1. Avgöra vid osäkerhet** | Efter Enter, när de två bästa träffarna ligger inom 6 poäng från varandra | Välja **en av de högst fem kandidater** som reglerna redan tagit fram. Den svarar med ett nummer. | `Assist.isUncertain`, `Assist.choose` |
| **1b. Fritext blir ett kommando** | Efter Enter, när bara webbsöket matchade och inmatningen har minst två ord | Skriva om inmatningen som ett av användarens kommandon (`väck mig halv sju` → `a 6:30`). Motorn måste ge raden en riktig träff. Raden hamnar i rutan och användaren trycker Enter. | `Assist.rewriteCommand`, `Assist.acceptCommand` |
| **2. Föreslå en ny regel** | När ingen regel matchar och användaren trycker *Make a rule for "…"* | Först: skriva om en fritt formulerad genväg ("make j open my ssh app") till `add <app eller länk> as <namn>`. Annars: skriva en regel i TOML. Motorn verifierar regeln, och användaren ser den och dess resultat innan den läggs till. | `Assist.rewriteShortcut`, `Shortcut`, `Assist.proposeRule`, `RuleCheck.check` |

Modellen körs **aldrig** medan du skriver. Träfflistan kommer alltid enbart från reglerna, aliasen och historiken,
och tar några millisekunder.

## 1. Avgöra vid osäkerhet

`Assist.isUncertain` räknar läget som osäkert när alla de här villkoren gäller:

- det finns minst två riktiga träffar (webbsöket räknas inte),
- den bästa träffen är inte ett exakt alias,
- användaren har inte tidigare valt den bästa träffen för exakt samma inmatning,
- skillnaden mellan de två bästa är mindre än `UNCERTAIN_GAP` (6 poäng).

Då frågar appen modellen med en kort prompt. Prompten innehåller kommandot och de numrerade kandidaterna (titel och
mål), och modellen ska svara med ett nummer. Ett svar som inte är ett giltigt nummer ignoreras. Det gäller också en
URL eller ett nummer utanför listan. Då körs den bästa träffen, precis som utan modell. Appen väntar högst 3 sekunder.

Modellen kan alltså bara ändra **ordningen** bland redan godkända mål. Den kan aldrig lägga till ett eget mål.

När du väljer något lär sig frecency-rankningen av det, se `Usage`. Nästa gång är du därför sällan i ett osäkert
läge för samma inmatning.

## 1b. Fritext blir ett kommando

Skriver du något som ingen regel förstår, till exempel `väck mig halv sju` eller `timer tio minuter`, är webbsöket
den enda träffen. Trycker du Enter och modellen finns, frågar Kvick den först:

- Prompten är kort med avsikt, eftersom telefonen läser hela prompten innan den svarar: en rad per trigger i de
  påslagna paketen och dina regler (det längsta exemplet och beskrivningen fram till första kommatecknet), högst 15
  av dina alias, och en rad var för kalkylatorn och enheter. Högst 30 rader; de som delar ett ord med inmatningen
  först. Med alla standardpaket är den cirka 1 500 tecken (runt 400 tokens). Historiken och `rules.toml` skickas inte.
- Modellen svarar med en rad, kommandot, eller `no`.
- `Assist.acceptCommand` godtar svaret bara om det första ordet är en trigger eller ett alias (eller raden är en
  uträkning), och motorns bästa träff för raden är något som kan köras: inte webbsöket, inte en inställningsrad eller
  ett meddelande. Annars ignoreras svaret.
- Ett godtaget kommando läggs i rutan, och listan visar vad det gör. Inget körs förrän du trycker Enter igen. Du ser
  alltså vad modellen menade, och lär dig kommandot.
- Kör du det, sparas också det du först skrev på träffen i historiken (`Usage`). Nästa gång hittar den vanliga
  sökningen `väck mig halv sju` direkt, på några millisekunder, utan modellen.
- Svarar modellen `no`, inget giltigt eller inte inom 4 sekunder, körs webbsöket som förut. Samma inmatning frågar
  inte modellen igen medan rutan är öppen.
- Ett enda ord frågar aldrig modellen (det är en app, ett alias eller ett sökord).

## 2. Föreslå en ny regel

1. Du skriver något som ingen regel matchar, till exempel `so compose state`.
2. Raden *Make a rule for "so compose state"* visas. Utan modell öppnar den ett utkast i stället (se nedan).
3. Modellen svarar bara med en länk, med `{q}` där resten av kommandot ska in (till exempel
   `https://crates.io/crates/{q}`). Små modeller skriver TOML fel, så Kvick skriver regeln själv (`Assist.ruleFromLink`):
   första ordet blir trigger, `{q}` blir `q...`, och kommandot blir exemplet. Saknar länken platshållare men innehåller
   orden ur kommandot, ersätts de med platshållaren. Det kräver inget nytt modellanrop.
4. `RuleCheck.check` verifierar regeln:
   - Det är giltig TOML med **exakt en** regel. Paket, alias och defaults är inte tillåtna.
   - Triggern är **inte en standardtrigger** från `triggers.toml` i kvick-rules, och den används inte redan i dina
     regler. Kvick tar aldrig över en trigger på egen hand. Det gör bara du, i din egen `rules.toml`.
   - Triggern är kommandots första ord.
   - Regeln öppnar bara `https://`- eller `geo:`-länkar. `intent:`, `file:`, `javascript:` och liknande är inte
     tillåtna.
   - Regeln har exempel, och **alla exempel ger exakt det mål de anger** när motorn kör dem.
   - Ditt kommando ger regelns resultat som första träff.
5. Du ser regeln i klartext (den går att markera och kopiera) och vart ditt kommando kommer att leda. Inget sparas
   förrän du trycker *Add to my rules*. *Edit* öppnar dina regler med förslaget sist, även ett underkänt förslag, och
   inget sparas förrän du trycker *Save*.
6. Regeln läggs sist i din `rules.toml`, med en kommentar om datum och att Kvick lade till den. Du kan ändra eller ta
   bort den som vilken regel som helst.

Underkänns förslaget ser du skälen, och inget sparas.

## 2b. Genvägar i egna ord

`add juicessh as j` (eller `lägg till juicessh som j`) kräver ingen modell. `Shortcut` läser kommandot direkt medan
du skriver och visar *Add "j" → JuiceSSH*. Enter lägger till aliaset `j = "app:com.sonelli.juicessh"` i `[alias]` i
din `rules.toml`. Namnet får inte vara en standardtrigger, en av dina triggers eller ett alias du redan har.

Skriver du samma sak med egna ord, till exempel `make j open my ssh app`, matchar ingen regel. Trycker du då
*Make a rule*, frågar Kvick först modellen om kommandot ber om en genväg:

- Prompten innehåller kommandot och namnen på de installerade apparna (högst 150, de som delar ett ord med
  kommandot först). Namnen är bara appar med startikon, och de lämnar inte telefonen.
- Modellen svarar med en rad, `add <namn> as <ord>`, eller `no`.
- Svaret måste följa exakt samma grammatik som när du själv skriver. Annars ignoreras det.
- Kallar modellen appen något som ingen app heter ("Google Play Store"), byts namnet mot den app som delar flest
  ord med det ("Play Store") (`Assist.closestApp`). Det kräver inget nytt modellanrop.
- Kvick lägger den omskrivna raden i inmatningsrutan. Därefter avgör `Shortcut` precis som när du skriver själv, och
  du trycker Enter för att lägga till genvägen.

Modellen kan alltså bara formulera om ditt kommando. Den kan inte lägga till något själv. Svarar den `no`, går
Kvick vidare till regelförslaget nedan.

## Modeller per plattform

| Plattform | Modell | Status |
|---|---|---|
| Android, `play`-bygget | **Gemini Nano** via ML Kit Prompt API (AICore), på telefoner som har det, till exempel Pixel 9 och senare och nyare Galaxy | Implementerat |
| Android, `foss`-bygget (F-Droid) | Ingen ännu. Planen är en liten öppen modell (Gemma via LiteRT-LM) som användaren själv laddar ner. | Planerat |
| Desktop och webbläsare | Gränssnittet `LocalModel` är detsamma. Implementationen följer plattformen. | Senare |

Integritet: allt körs på enheten. Play-byggets ML Kit kan skicka diagnostik om sin egen användning till
Google (telefonmodell, appversion, ett installations-id, prestanda och fel), men inte dina kommandon. F-Droid-bygget innehåller ingen Google-kod.

## Stänga av

*Settings → On-device model → Use the on-device model.* Utan modellen gäller alltid den bästa träffen.

## Utan modell (reservläge)

Raden *Make a rule* visas även utan modell, till exempel på telefoner utan Gemini Nano eller i `foss`-bygget. Den
öppnar då dina regler i inställningarna med ett utkast sist (`Shortcut.draft`):

- ett ord ger ett alias,
- flera ord ger en regel med första ordet som trigger, en platshållarlänk och ett exempel.

Är triggern tagen, får utkastet ett ledigt namn (`t2`). Inget sparas förrän du ändrar länken och trycker *Save*.
`add <app> as <namn>` fungerar alltid utan modell, och webbsöket finns alltid sist i listan och öppnas i din
standardwebbläsare.
