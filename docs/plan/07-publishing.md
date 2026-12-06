# 7. Publicering, hela vägen ut till användare

Uppgifterna gäller läget i december 2026 och bör kontrolleras mot respektive policy innan varje steg.
Ordningen är vald så att appen når riktiga användare tidigt (via GitHub), medan de långsamma stegen (Play-test och
F-Droid-granskning) pågår parallellt.

## Översikt

| Steg | Kanal | Ledtid | Kräver |
|---|---|---|---|
| 0 | Förberedelser: nyckel, paketnamn, utvecklarverifiering | 1–2 veckor (verifieringen) | Beslut |
| 1 | GitHub Releases + Obtainium | Direkt | Steg 0 |
| 2 | IzzyOnDroid | Dagar | Steg 1, `foss`-APK |
| 3 | Google Play: internt test, sedan slutet test | 14+ dagar | Play Console, 12 testare |
| 4 | Google Play: produktion | 1–7 dagar (granskning) | Steg 3 |
| 5 | F-Droid (officiellt) | Veckor | Reproducerbart `foss`-bygge |
| 6 | Synlighet: sajt, inlägg, regelgalleri | Löpande | – |

## Steg 0: förberedelser (görs en gång)

- [x] **Paketnamn (app-id): `guru.k56.kvick`.** Det kan aldrig ändras. `56k.guru` baklänges är ogiltigt, eftersom
      varje del måste börja med en bokstav. Kodens paket (`namespace`) är fortfarande `io.github.hexagon.kvick`.
- [ ] **Uppladdningsnyckel:**
      `keytool -genkeypair -v -keystore upload.jks -alias kvick -keyalg RSA -keysize 4096 -validity 10000`.
      Spara nyckeln och lösenorden på två ställen, till exempel i en lösenordshanterare och offline. Utan nyckeln går
      det inte att uppdatera APK:er som installerats från GitHub eller IzzyOnDroid.
- [ ] Lägg in GitHub-secrets i kvick: `KVICK_KEYSTORE_BASE64` (`base64 -w0 upload.jks`), `KVICK_KEYSTORE_PASSWORD`,
      `KVICK_KEY_ALIAS`, `KVICK_KEY_PASSWORD`.
- [ ] **Android-utvecklarverifiering.** Google kräver nu verifierad identitet även för appar som installeras utanför
      Play på certifierade telefoner. Kravet införs stegvis per land 2026 och ska gälla globalt 2027. Registrera dig i
      Android Developer Console, verifiera ID och **registrera paketnamnet med uppladdningsnyckelns certifikat**.
      Gör det innan första publika release, så att sideload-användare inte blockeras senare.
- [x] **Licens:** GPL-3.0-or-later för appen (`android/LICENSE`). Licensen för `core/` är inte beslutad. Ta
      ställning före F-Droid-ansökan, eftersom F-Droid granskar licenserna för allt som byggs in.
- [ ] **Integritetspolicy** på `kvick.56k.guru/privacy/`. Play kräver en URL. Innehåll: ingen insamling, data
      stannar på enheten, GitHub API-anrop bara för angivna ägare, och ML Kit-statistik i Play-bygget.

## Steg 1: GitHub Releases + Obtainium

- Tagga `v0.1.0`. Workflowen `release.yml` bygger signerade `kvick-0.1.0.apk` (play) och `kvick-0.1.0-foss.apk`,
  plus en AAB, `SHA256SUMS` och build provenance, och skapar en GitHub-release.
- Användare installerar med **Obtainium**, som pekas mot `https://github.com/Hexagon/kvick` och uppdaterar
  automatiskt. Lägg en "Add to Obtainium"-länk på sajtens nedladdningssida.
- Börja med `v0.x` som pre-release. Samla synpunkter i GitHub Issues.

## Steg 2: IzzyOnDroid

- Ansök via IzzyOnDroids repo (issue eller merge request) med länk till GitHub och `foss`-APK:n.
  Krav: FOSS-licens, ingen proprietär kod i APK:n (därför `foss`) och inget `dependenciesInfo`-block (det är redan
  avstängt i bygget).
- Fastlane-metadata (`android/fastlane/metadata/android/en-US/`: titel, kort och lång beskrivning, ikon,
  skärmdumpar, changelogs) används både av IzzyOnDroid och F-Droid. Skapa den innan ansökan.
- Dagens IzzyOnDroid-klienter (Neo Store, Droid-ify) och F-Droid-klienten med Izzy-repot tillagt hittar sedan appen.

## Steg 3–4: Google Play

1. Skapa ett Play Console-konto. Det är ett personligt konto som kostar 25 USD en gång och kräver ID-verifiering.
2. Skapa appen, slå på **Play App Signing** och ladda upp uppladdningsnyckelns certifikat.
3. Butikssida på engelska plus svenska: titeln *Kvick – command launcher*, kort beskrivning (80 tecken), lång
   beskrivning, ikon 512 px, feature graphic 1024×500 och 4–8 skärmdumpar.
4. **Data safety:** ingen data samlas in och ingen delas. ML Kit: deklarera det enligt Googles vägledning för ML
   Kit GenAI. Innehållsklassning (enkätsvar), målgrupp 18+ eller alla, inga annonser.
5. **Internt test.** Ladda upp AAB:n från releasen och testa på egna telefoner: Pixel med Gemini Nano, en Samsung och
   en telefon utan modell.
6. **Slutet test.** Nya personliga konton måste ha **minst 12 testare i 14 dagar i följd** innan de får ansöka om
   produktion. Rekrytera via sajten, Murmo, GitHub och Mastodon. Använd en Google-grupp som testlista.
7. Ansök om **produktion** och svara på Googles frågor om testet. Släpp först stegvis, till exempel 20 %.
8. Därefter: varje tagg laddas upp till internt spår och befordras manuellt. Automatisering med Gradle Play Publisher
   eller `r0adkll/upload-google-play` och ett service account görs när flödet har satt sig.

Policyfrågor att förbereda svar på:
- **ACTION_ASSIST / assistentroll:** Kvick är en "digital assistant app" enligt användarens eget val. Ingen
  röstinspelning, inga tillgänglighetstjänster.
- **SET_ALARM:** används bara för `t 10m` (timer).
- **targetSdk:** Play kräver senaste API-nivån senast cirka ett år efter dess release. Uppdatera årligen.

## Steg 5: F-Droid

- Ansök i `fdroiddata` med en build recipe som bygger `foss`-varianten från taggen.
- Krav: inga proprietära beroenden (därför `foss`), ingen nedladdning av binärer under bygget, gärna
  **reproducerbart bygge**. Då kan F-Droid publicera APK:n med din signatur, så att användare kan växla mellan
  GitHub- och F-Droid-versionen.
- F-Droid och utvecklarverifieringen: följ F-Droids besked om hur deras signerade APK:er hanteras.

## Steg 6: nå användare

- **Sajten** (kvick.56k.guru): nedladdningssida med alla kanaler, guider (assistentgest per tillverkare), sidor om
  regler och lokal AI, och god SEO (se `kvick-site/docs/PLAN.md`).
- **Lansering:** ett inlägg med en 20 sekunder lång film (`gh croner py` med en gest) på r/androidapps, r/fossdroid,
  Hacker News (Show HN), Mastodon, Android Police/XDA tips och Murmo.
- **Regelpaket som tillväxt:** varje nytt paket i kvick-rules blir en sida på sajten ("Kvick for GitHub", "Kvick
  for npm") som kan hittas i sök.
- **Mät utan spårning:** antal nedladdningar från GitHub Releases, Play Console-statistik, F-Droid och IzzyOnDroid.

## Checklista per release

- [ ] `CHANGELOG.md`: flytta *Unreleased* till `## x.y.z`.
- [ ] `scripts/sync-rules.sh`, så att paketen följer kvick-rules.
- [ ] `./gradlew :core:jvmTest :android:app:lintPlayDebug :android:app:lintFossDebug` är grönt.
- [ ] Tagga `vX.Y.Z` och pusha, och kontrollera att release-workflowen är grön.
- [ ] Testa den signerade APK:n på en telefon.
- [ ] Play: ladda upp AAB:n till internt spår och befordra.
- [ ] kvick-site: releasenotering och nedladdningssida.

## Windows (förhandsversion)

Samma release får `kvick-<version>-windows.zip` och `-windows.msi`, byggda av jobbet `windows` i `release.yml`
(se [09-windows.md](09-windows.md)). Osignerat än så länge: SmartScreen varnar första gången. Nästa steg är
kodsignering (till exempel Azure Trusted Signing eller ett OV-certifikat) och ett winget-manifest
(`Hexagon.Kvick`) som pekar på MSI:n.
