# 10. Fria spekulationer

Idéer som inte är beslutade. Tänk högt, välj senare.

- **Kvick för skrivbordet.** `core/` är plattformsoberoende, så samma
  `rules.toml` kan drivas av en Walker- eller Rofi-plugin på Linux,
  Raycast-tillägg på macOS och en Deno-CLI (`kvick gh croner py`).
  En regelfil skulle då styra alla enheter, synkad via git.
- **Kommandon som MCP-verktyg.** Exponera regler som verktyg så att en
  AI-agent kan anropa "öppna repot X på Robins telefon", eller omvänt:
  `ask …` skickar en fråga till Claude och visar svaret direkt i listan.
- **Kontextmedvetna förslag utan inmatning.** Rutan visar förslag innan
  användaren skriver något: på morgonen "sl jobbet", efter ett möte
  "n …", och när kalendern visar en händelse med Meet-länk, länken.
- **Kedjor.** `gh croner pr && n granska PR` kör flera åtgärder i följd.
- **Parametriserade djuplänkar** till appar som saknar egna sökvägar, med
  intent-mallar: `spotify lofi`, `yt croner tutorial`.
- **Delbara "kort".** En regel blir en QR-kod eller länk som går att dela i
  Murmo, för team som vill ha gemensamma genvägar som `jira 123` eller
  `runbook db`.
- **Intent-proxy.** Andra appar kan anropa Kvick för att lösa upp
  ett kommando, till exempel Tasker: `kvick://resolve?q=gh croner`.
- **Wear OS-ingång.** Snabba kommandon från klockan som körs på telefonen.
- **Lärande av webbhistorik.** Användaren väljer det själv (opt-in).
  Webbläsarhistorik delas till Kvick för att föreslå alias. Genomförbart via
  Firefox-export eller Custom Tabs-callbacks, men är integritetskänsligt och
  bör vara lokalt och explicit.
- **Stöd för tangentbord.** Med Bluetooth-tangentbord på surfplatta eller
  i DeX öppnar ett kortkommando som `Meta+Space` Kvick, alltså en riktig
  Alfred-upplevelse.
