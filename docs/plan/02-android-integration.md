# 2. Android-integration med minsta antal tryck

Ingångarna i prioritetsordning. Alla öppnar samma inmatningsruta, som är en
genomskinlig `Activity` där tangentbordet redan är uppe.

| # | Ingång | Tryck | Kommentar |
|---|---|---|---|
| 1 | **Digital assistent** (`RoleManager.ROLE_ASSISTANT` + `VoiceInteractionService`) | 1 gest | Svep från nedre hörnet eller långtryck på hemknappen/strömknappen. Ersätter Gemini som standardassistent. **Detta är huvudvägen.** |
| 2 | **Snabbinställningsruta** (`TileService`) | 2 | Svep ner och tryck. Fungerar på alla tillverkare. |
| 3 | **Quick Tap / Back Tap** (Pixel, vissa ROM:ar) | 1 | Dubbeltryck på telefonens baksida öppnar appen. Kräver ingen kod. |
| 4 | **Hemskärmswidget** | 1 | Ett sökfält i samma stil som Googles, med ett utgråat förslag (som platshållaren i rutan) i stället för texten "Kvick". Byts när Kvick har körts, när historiken rensas och när widgeten uppdateras av systemet; ingen egen timer som drar batteri. |
| 5 | **App-genvägar** (långtryck på ikonen) | 2 | Statiska genvägar till "Ny regel" och "Senaste". |
| 6 | **`ACTION_PROCESS_TEXT`** | 2 | Markera text i valfri app, välj "Kvick" och kör den markerade texten som kommando. |
| 7 | **Dela till Kvick** (`ACTION_SEND`) | 2 | Dela en URL och spara den som alias: "spara som `cr`". |
| 8 | **Telefonens sökning** (global sökning: `searchable` med `includeInGlobalSearch` + `SuggestionProvider`) | 2 | Kvicks träffar i Samsung Finder och andra sökappar som läser globala sökförslag. Läses bara av appar med `GLOBAL_SEARCH`. Sökfältet på hemskärmen går inte att byta ut: Samsung erbjuder bara Google och Finder. Experiment, ej verifierat på One UI 8. Kvick tar också emot `WEB_SEARCH` och `SEARCH` från appar och launchers. |
| 9 | Valfri launcher-integration | – | Kvaesitso och andra launchers kan anropa en `kvick://`-intent. |

## Inmatningsrutan (overlay)

- Använd `Theme.Translucent.NoTitleBar` och `windowSoftInputMode="stateAlwaysVisible|adjustResize"`.
- Ge fokus och visa tangentbordet direkt (`WindowInsetsController.show(ime())`).
- Visa resultaten i en lista under fältet. Enter kör översta träffen och
  höger-svep på en rad öppnar alternativen.
- Rutan stängs själv när ett kommando har körts (`finishAndRemoveTask()`), så
  den lämnar inga spår i listan över senaste appar.
- **Slumpad platshållare (planerat).** I stället för alltid `gh croner` visar den tomma rutan ett exempel som
  fungerar just där, valt slumpvis varje gång rutan öppnas: ur användarens historik (det som körts mer än en
  gång), egna alias och `examples` i de påslagna paketen. Det lär ut kommandon utan en hjälpsida. Samma i
  Windows-appen.
- Använd inte `SYSTEM_ALERT_WINDOW`. Behörigheten behövs inte och skrämmer
  användare.

## Att öppna målet

| Mål | Metod |
|---|---|
| Webb-URL | `CustomTabsIntent`, som är snabbast och behåller Chromes inloggning. Inställningen "Öppna i vald webbläsare" använder vanlig `ACTION_VIEW`. |
| Appdjuplänk | `ACTION_VIEW` med `https://`-URL:en, så App Links väljer GitHub-appen om den finns installerad. |
| Systemåtgärder | `AlarmClock.ACTION_SET_TIMER`, `ACTION_DIAL`, `Settings.ACTION_*`. |
| Andra appar | `PackageManager.getLaunchIntentForPackage`. Kräver `<queries>` i manifestet. Undvik `QUERY_ALL_PACKAGES`, eftersom Play granskar den hårt. |

## Begränsningar att känna till

- Sedan Android 10 är det begränsat att starta en activity från bakgrunden.
  Assistentrollen och `TileService.startActivityAndCollapse(PendingIntent)`
  (krävs från API 34) är tillåtna ingångar.
- Samsung låter användaren mappa sidoknappen till "Digital assistent" under
  *Avancerade funktioner → Sidoknapp*. Det bör beskrivas i onboarding.
