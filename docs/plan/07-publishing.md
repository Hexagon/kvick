# 7. Publicera en Android-app

Uppgifterna gäller läget i slutet av 2026. Kontrollera dem mot aktuella
policyer innan du går vidare.

## Kanaler

| Kanal | Kostnad | Krav | Kommentar |
|---|---|---|---|
| **GitHub Releases + Obtainium** | 0 | En signerad APK | Snabbast att komma igång med. Obtainium uppdaterar direkt från GitHub. |
| **IzzyOnDroid** (F-Droid-repo) | 0 | FOSS-licens, APK från GitHub | Går fortare än officiella F-Droid |
| **F-Droid** | 0 | Byggs från källkoden, inga proprietära beroenden | Gemini Nano/AICore (Google Play services) är **inte** tillåtet, så det krävs en egen `foss`-flavor. |
| **Google Play** | 25 USD (engångsavgift) | Identitetsverifiering. Nya personliga konton måste göra ett **slutet test med minst 12 testare i 14 dagar** innan produktion. | Ger störst räckvidd |

## Utvecklarverifiering (viktigt 2026–2027)

Google kräver nu att utvecklare verifierar sin identitet även för appar som
**installeras utanför Play** (sideload) på certifierade enheter. Kravet införs
stegvis per land under 2026 och ska gälla globalt 2027. Registrera dig i
*Android Developer Console* i tid och registrera paketnamn och signeringsnyckel.
F-Droid-byggen signeras av F-Droid, vilket innebär särskild hantering. Följ
F-Droids och Googles besked om hur det löses.

## Steg för Play

1. Skapa ett Play Console-konto (personligt), verifiera ID och registrera paketnamnet.
2. Använd Play App Signing och lägg uppladdningsnyckeln i CI-hemligheter.
3. Bygg en AAB med `targetSdk` = senaste krav (Play kräver normalt senaste API-nivån senast cirka ett år efter release).
4. Fyll i butikssidan, **Data safety** ("ingen data samlas in" om allt är lokalt), innehållsklassning och integritetspolicy (en URL på webbplatsen).
5. Motivera assistentrollen eller `VoiceInteractionService` i deklarationen, om Play frågar om den.
6. Gör ett internt test, sedan ett slutet test (12 testare × 14 dagar) och sist produktion.

## CI (GitHub Actions)

- PR: `./gradlew check` + `core` tester (JVM + JS).
- Tagg `v*`: bygger signerad APK + AAB → GitHub Release (APK) + Play (via `r0adkll/upload-google-play` eller Gradle Play Publisher till internt spår).
- Reproducerbara byggen (fastställda versioner, ingen tidsstämpel i APK) för F-Droid/IzzyOnDroid.
- Fastlane-metadata i `android/fastlane/metadata/` så att Play, F-Droid och IzzyOnDroid läser samma beskrivningar och skärmdumpar.

## Flavors

| Flavor | Inferens | Kanal |
|---|---|---|
| `play` | Gemini Nano (AICore) + LiteRT | Play, GitHub |
| `foss` | Endast LiteRT/llama.cpp, ingen GMS | F-Droid, IzzyOnDroid |
