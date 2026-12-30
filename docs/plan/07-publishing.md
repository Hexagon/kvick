# 7. Publicering, hela vägen ut till användare

Uppgifterna gäller läget i december 2026 och bör kontrolleras mot respektive policy innan varje steg.
Ordningen är vald så att appen når riktiga användare tidigt (via GitHub), medan de långsamma stegen (Play-test och
F-Droid-granskning) pågår parallellt.

## Översikt

| Steg | Kanal | Ledtid | Kräver |
|---|---|---|---|
| 0 | Förberedelser: nyckel, paketnamn, utvecklarverifiering | 1–2 veckor (verifieringen) | Beslut |
| 1 | GitHub Releases + Obtainium | Direkt | Steg 0 |
| 3 | Google Play: internt test, sedan slutet test | 14+ dagar | Play Console, 12 testare |
| 4 | Google Play: produktion | 1–7 dagar (granskning) | Steg 3 |
| 5 | F-Droid (officiellt) | Veckor | Reproducerbart `foss`-bygge |
| 6 | Synlighet: sajt, inlägg, regelgalleri | Löpande | – |

## Steg 0: förberedelser (görs en gång)

- [x] **Paketnamn (app-id): `guru.k56.kvick`.** Det kan aldrig ändras. `56k.guru` baklänges är ogiltigt, eftersom
      varje del måste börja med en bokstav. Kodens paket (`namespace`) är fortfarande `io.github.hexagon.kvick`.
- [x] **Uppladdningsnyckel:**
      `keytool -genkeypair -v -keystore upload.jks -alias kvick -keyalg RSA -keysize 4096 -validity 10000`.
      Spara nyckeln och lösenorden på två ställen, till exempel i en lösenordshanterare och offline. Utan nyckeln går
      det inte att uppdatera APK:er som installerats från GitHub eller F-Droid.
- [x] Lägg in GitHub-secrets i kvick: `KVICK_KEYSTORE_BASE64` (`base64 -w0 upload.jks`), `KVICK_KEYSTORE_PASSWORD`,
      `KVICK_KEY_ALIAS`, `KVICK_KEY_PASSWORD`.
- [ ] **Android-utvecklarverifiering.** Google kräver nu verifierad identitet även för appar som installeras utanför
      Play på certifierade telefoner. Kravet införs stegvis per land 2026 och ska gälla globalt 2027. Registrera dig i
      Android Developer Console, verifiera ID och **registrera paketnamnet med uppladdningsnyckelns certifikat**.
      Gör det innan första publika release, så att sideload-användare inte blockeras senare.
- [x] **Licens:** GPL-3.0-or-later för hela repot (`LICENSE` i roten), även `core/`. F-Droid granskar
      licenserna för allt som byggs in.
- [x] **Integritetspolicy** på `kvick.56k.guru/privacy/`. Play kräver en URL. Innehåll: ingen insamling, data
      stannar på enheten, GitHub API-anrop bara för angivna ägare, och ML Kits diagnostik i Play-bygget.

## Steg 1: GitHub Releases + Obtainium

- Tagga `vX.Y.Z`. Workflowen `release.yml` bygger signerade `kvick-0.1.0.apk` (play) och `kvick-0.1.0-foss.apk`,
  plus en AAB, `SHA256SUMS` och build provenance, och skapar en GitHub-release.
- Användare installerar med **Obtainium**, som pekas mot `https://github.com/Hexagon/kvick` och uppdaterar
  automatiskt. Lägg en "Add to Obtainium"-länk på sajtens nedladdningssida.
- Börja med `v0.x` som pre-release. Samla synpunkter i GitHub Issues.

## Steg 2: IzzyOnDroid (struket)

IzzyOnDroid söks inte. Deras [inkluderingspolicy](https://izzyondroid.org/docs/general/AppInclusionPolicy/) avvisar
appar vars kod helt eller delvis är skriven med generativ AI, och appar som integrerar med LLM-tjänster. Båda gäller
Kvick.

## Fastlane-metadata

- Fastlane-metadata (`android/fastlane/metadata/android/en-US/` och `sv-SE/`) används av F-Droid. Titel, beskrivningar, changelogs, ikon (`images/icon.png`) och feature graphic
  (`images/featureGraphic.png`, ritas om med `node android/fastlane/art/shot.js`) finns.
- Skärmdumparna (`images/phoneScreenshots/`, sex per språk) tas av den riktiga appen i en emulator med neutrala
  exempeldata: workflowen `screenshots` kör `android/fastlane/art/shoot.py` och lägger bilderna i
  `android/fastlane/art/screens/` på grenen. `node android/fastlane/art/frame.js` lägger på rubrikerna.

## Steg 3–4: Google Play

Kontrollerat mot Googles sidor 2026-12-22. Texterna finns i `android/fastlane/metadata/android/` (`en-US` och
`sv-SE`): titel, kort och lång beskrivning, och changelog per versionCode (`changelogs/10499.txt` för 0.1.4).

| Krav | Kvick |
|---|---|
| [targetSdk](https://support.google.com/googleplay/android-developer/answer/11926878?hl=en) minst 36 sedan 2026-08-31 | 37 |
| Signerad AAB, stigande versionCode | `kvick-<version>.aab` i varje release |
| 16 kB minnessidor | uppfyllt (`libandroidx.graphics.path.so`, det enda inbyggda biblioteket) |
| [Bilder](https://support.google.com/googleplay/android-developer/answer/9866151?hl=en) | ikon 512×512 med alfa, feature graphic 1024×500 utan, sex skärmdumpar per språk (1080×1920, 9:16) |
| Titel 30, kort beskrivning 80, lång 4000 tecken | uppfyllt på båda språken |

### Play Console steg för steg

1. **Skapa appen:** *Create app*, namn *Kvick – command launcher*, standardspråk English (United States), *App*,
   *Free*. Gratis kan inte ändras till betald senare.
2. **Signering, före testerna:** standard är att Google skapar en ny appsigneringsnyckel. Då får Play-versionen en
   annan signatur än APK:erna på GitHub, och den som byter kanal måste avinstallera först. **Välj i stället att
   lämna en kopia av nyckeln i `upload.jks`** på sidan *Play app signing*. Då har Play, GitHub och Obtainium samma
   signatur, och den nyckel som paketnamnet är registrerat med gäller överallt. Priset är att appen inte får
   Googles hybridnyckel (kvantsäker) och att nyckeln inte kan återställas om den tappas bort. Valet
   [kan ändras](https://support.google.com/googleplay/android-developer/answer/9842756?hl=en) fram till första
   releasen i öppet test eller produktion, men testare får då installera om.
3. **Paketnamnet, före punkt 1:** Play Console skapar inte appen förrän `guru.k56.kvick` är registrerat på sidan
   *Android developer verification → Package names* med nyckelns SHA-256. Vill Google ha en APK som bevis: lägg
   kodsnutten i secreten `KVICK_ADI_REGISTRATION`, kör workflowen `register-package` och ladda upp APK:n från
   artefakten. Får appen en Google-nyckel i punkt 2 ska båda nycklarna vara registrerade.
4. **App content** (under *Policy and programs*):
   - *Privacy policy:* `https://kvick.56k.guru/privacy/`
   - *App access:* allt går att nå utan inloggning.
   - *Ads:* inga.
   - *Content rating:* kategori *Utility/Productivity*, nej på alla innehållsfrågor. Appen delar inget mellan
     användare. Förväntat *Everyone/PEGI 3*.
   - *Target audience:* 18+ (eller 13+). Välj inte under 13, då gäller Families-reglerna.
   - *Government apps, Financial features, Health, News:* nej.
   - *Data safety:* se nedan.
5. **Butikssida:** texterna och bilderna ovan. Svenska texter och skärmdumpar under *Manage translations*.
   Kategori *Productivity*, e-post för kontakt (visas publikt), webbplats `https://kvick.56k.guru`.
6. **Internt test:** ladda upp AAB:n från GitHub-releasen. Kontrollera gest, widget, timer, alarm och modellstatus.
7. **Slutet test:** personliga konton skapade efter 2023-11-13 måste ha
   [minst 12 testare anslutna 14 dagar i följd](https://support.google.com/googleplay/android-developer/answer/14151465?hl=en)
   innan de får ansöka om produktion. Använd en Google-grupp som testlista. Rekrytera via sajten, Murmo, GitHub och
   Mastodon. Samla synpunkter: ansökan frågar hur testarna använde appen, vad de tyckte och vad som ändrades.
8. **Produktion:** *Apply for production*, och släpp stegvis, till exempel 20 %. Därefter laddas varje tagg upp till
   internt spår och befordras för hand.

### Data safety

Svara **ja** på att appen samlar in data. "Collect" betyder enligt
[Google](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en) allt som skickas från
enheten, även av ett SDK. Underlaget för ML Kit är
[Googles egen redovisning](https://developers.google.com/ml-kit/android-data-disclosure).

| Datatyp i formuläret | Vad | Insamlad | Delad | Valfri | Syfte |
|---|---|---|---|---|---|
| *Personal info → User IDs* | GitHub-namnet eller ägarna som användaren anger, till `api.github.com` | ja | nej, användaren begär det själv | ja | App functionality |
| *Device or other IDs* | ML Kit: id per installation | ja | nej | nej | Analytics |
| *App info and performance → Diagnostics* | ML Kit: telefonmodell, appversion, svarstider, felkoder | ja | nej | nej | Analytics |
| *App activity → App interactions* | ML Kit: vilka av dess funktioner som anropas | ja | nej | nej | Analytics |

- ML Kit-raderna är *required*, eftersom ML Kit startar med appen och inställningssidan frågar efter modellens status
  även när modellen är avstängd.
- *Encrypted in transit:* ja (HTTPS). *Ephemeral:* nej. *Account creation:* appen har inga konton.
- *Request deletion:* nej. Kvick har ingen server och kan inte radera det som ML Kit skickat till Google.
- *Installed apps* deklareras inte: listan lämnar aldrig enheten.
- Ändras nätverksanrop eller SDK:er, ändra här, i formuläret och i `kvick-site/src/privacy.md`.

### Behörigheter

Ingen av dem kräver ett särskilt formulär i Play Console.

| Behörighet | Varför |
|---|---|
| `INTERNET` | Repo-indexet från GitHub, och ML Kit |
| `ACCESS_NETWORK_STATE` | Läggs till av ML Kit |
| `SET_ALARM` | `t 10m` och `a 7:30` i telefonens klockapp |
| `com.google.android.apps.aicore.service.BIND_SERVICE` | Läggs till av ML Kit, för Gemini Nano |

Appar hittas med `<queries>` för startikoner, inte `QUERY_ALL_PACKAGES`.

Policyfrågor att förbereda svar på:
- **ACTION_ASSIST / assistentroll:** Kvick är en "digital assistant app" enligt användarens eget val. Ingen
  röstinspelning, inga tillgänglighetstjänster.
- **AI-genererat innehåll:** modellen väljer bland Kvicks egna träffar eller föreslår ett kommando. Det är ingen
  chatt- eller bildtjänst, och [policyn](https://support.google.com/googleplay/android-developer/answer/14094294?hl=en)
  undantar appar där AI förbättrar en befintlig funktion.
- **targetSdk:** kravet höjs varje år i augusti. Uppdatera årligen.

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
- **Mät utan spårning:** antal nedladdningar från GitHub Releases, Play Console-statistik och F-Droid.

## Checklista per release

- [ ] `CHANGELOG.md`: flytta *Unreleased* till `## x.y.z`. CI läser versionen därifrån, så den står ingen annanstans.
- [ ] Changelog för butikerna: `android/fastlane/metadata/android/{en-US,sv-SE}/changelogs/<versionCode>.txt`.
  `scripts/version.sh` skriver versionCode, och CI-jobbet `release-ready` är rött tills båda finns (inte för betor).
- [ ] `scripts/sync-rules.sh`, så att paketen följer kvick-rules.
- [ ] `./gradlew :core:jvmTest :android:app:lintPlayDebug :android:app:lintFossDebug` är grönt.
- [ ] CI på main är grön, även `android-release`: den bygger release-APK:erna (R8), startar dem i en emulator genom
  varje ingång och använder dem (`android/smoke/smoke.py`). Starttiden står i jobbets sammanfattning.
- [ ] Tagga `vX.Y.Z` och pusha, och kontrollera att release-workflowen är grön.
- [ ] Testa den signerade APK:n på en telefon.
- [ ] Play: ladda upp AAB:n till internt spår och befordra.
- [ ] kvick-site: releasenotering och nedladdningssida.

## Windows (förhandsversion)

Samma release får `kvick-<version>-windows.zip` och `-windows.msi`, byggda av jobbet `windows` i `release.yml`
(se [09-windows.md](09-windows.md)). Osignerat än så länge: SmartScreen varnar första gången. Nästa steg är
kodsignering (till exempel Azure Trusted Signing eller ett OV-certifikat).

MSI:n finns i winget som `Hexagon.Kvick`. Varje ny version skickas in till
[microsoft/winget-pkgs](https://github.com/microsoft/winget-pkgs) efter releasen.
