# Lokal inferens: så fungerar det

Kvick fungerar fullt ut utan språkmodell. Modellen är en hjälp i två lägen och har aldrig sista ordet.
Reglerna i `core` avgör alltid vad som får hända.

## Var modellen används

| Läge | När | Vad modellen får göra | Kod |
|---|---|---|---|
| **1. Avgöra vid osäkerhet** | Efter Enter, när de två bästa träffarna ligger inom 6 poäng från varandra | Välja **en av de högst fem kandidater** som reglerna redan tagit fram. Den svarar med ett nummer. | `Assist.isUncertain`, `Assist.choose` |
| **2. Föreslå en ny regel** | När ingen regel matchar och användaren trycker *Make a rule for "…"* | Skriva en regel i TOML. Motorn verifierar regeln, och användaren ser den och dess resultat innan den läggs till. | `Assist.proposeRule`, `RuleCheck.check` |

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

## 2. Föreslå en ny regel

1. Du skriver något som ingen regel matchar, till exempel `so compose state`.
2. Raden *Make a rule for "so compose state"* visas, men bara om modellen finns och är påslagen.
3. Modellen får en prompt med syntaxen, ett exempel, och listan över triggers som redan är tagna.
4. `RuleCheck.check` verifierar svaret:
   - Det är giltig TOML med **exakt en** regel. Paket, alias och defaults är inte tillåtna.
   - Triggern är **inte en standardtrigger** från `triggers.toml` i kvick-rules, och den används inte redan i dina
     regler. Kvick tar aldrig över en trigger på egen hand. Det gör bara du, i din egen `rules.toml`.
   - Triggern är kommandots första ord.
   - Regeln öppnar bara `https://`- eller `geo:`-länkar. `intent:`, `file:`, `javascript:` och liknande är inte
     tillåtna.
   - Regeln har exempel, och **alla exempel ger exakt det mål de anger** när motorn kör dem.
   - Ditt kommando ger regelns resultat som första träff.
5. Du ser regeln i klartext och vart ditt kommando kommer att leda. Inget sparas förrän du trycker *Add to my rules*.
6. Regeln läggs sist i din `rules.toml`, med en kommentar om datum och att Kvick lade till den. Du kan ändra eller ta
   bort den som vilken regel som helst.

Underkänns förslaget ser du skälen, och inget sparas.

## Modeller per plattform

| Plattform | Modell | Status |
|---|---|---|
| Android, `play`-bygget | **Gemini Nano** via ML Kit Prompt API (AICore), på telefoner som har det, till exempel Pixel 9 och senare och nyare Galaxy | Implementerat |
| Android, `foss`-bygget (F-Droid) | Ingen ännu. Planen är en liten öppen modell (Gemma via LiteRT-LM) som användaren själv laddar ner. | Planerat |
| Desktop och webbläsare | Gränssnittet `LocalModel` är detsamma. Implementationen följer plattformen. | Senare |

Integritet: allt körs på enheten. Play-byggets ML Kit kan skicka anonym statistik om sin egen användning till
Google. Den innehåller inte dina kommandon. F-Droid-bygget innehåller ingen Google-kod.

## Stänga av

*Settings → On-device model → Use the on-device model.* Utan modellen gäller alltid den bästa träffen, och raden
*Make a rule* visas inte.
