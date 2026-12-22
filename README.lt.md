# OLED HUD – senas Android telefonas tampa automobilio HUD ekranu

[English](README.md) · **Lietuviškai**

> **Neišmesk seno Android telefono, ypač su OLED ekranu.**
> Padėk jį ant panelės, įjunk į maitinimą, ir jis rodys greitį, leistiną greitį, posūkių rodykles ir juostas.

OLED HUD – maža, nemokama, atviro kodo programa, papildanti [OsmAnd](https://osmand.net). Žemėlapiais ir maršrutu
rūpinasi OsmAnd, o OLED HUD dideliais ženklais juodame fone rodo tik tai, ko reikia važiuojant. OLED ekrane juodi
taškai visai nešviečia, todėl naktį matai tik skaičius.

Be paskyros, reklamų, sekimo ir serverių. Duomenys neišeina iš tavo telefonų.

<p>
<img src="docs/img/1-route.png" width="400" alt="Greitis 50, leistinas 50, už 600 m posūkis dešinėn, juostos">
<img src="docs/img/3-near.png" width="400" alt="Artėjant posūkiui rodyklė pagelsta">
<img src="docs/img/2-speed.png" width="400" alt="Be maršruto: didelis greitis ir leistino greičio ženklas">
<img src="docs/img/5-windshield.png" width="400" alt="Stiklo režimas: vaizdas apverstas, kad atspindys būtų skaitomas">
</p>

*Nuotraukos iš emuliatoriaus: važiavimas imituotas, OsmAnd žemėlapis ir maršrutas tikri.*

> **Ankstyva versija.** Mūsų pačių versija su tuo pačiu kodu veikia Samsung Galaxy S8 (Android 9). Pirmose tikrose
> kelionėse greitis ir ribojimai veikė, bet paaiškėjo klaida, slėpusi OsmAnd posūkius. 0.7 versijoje ji pataisyta ir
> patikrinta su tos kelionės įrašu, bet kelyje dar ne. Visada žiūrėk į kelio ženklus, ne į HUD.

## Atsisiuntimas

Abu APK yra [leidimų puslapyje](https://github.com/edname/oled-hud-android/releases/latest):

| Failas | Kur diegti |
|---|---|
| `oled-hud-<versija>.apk` | Senas telefonas: tai pats HUD |
| `oled-hud-link-<versija>.apk` | Pagrindinis telefonas, tik bandymams su Waze posūkiais |

Kad gautum atnaujinimus, [Obtainium](https://obtainium.imranr.dev) programoje pridėk
`https://github.com/edname/oled-hud-android`. APK yra du, todėl APK filtre sename telefone įrašyk `oled-hud-\d`, o
pagrindiniame – `oled-hud-link`.

## Ką rodo

- **Greitį** iš GPS. Veikia ir be OsmAnd, žemėlapio ar interneto.
- **Leistiną greitį** iš OsmAnd atsisiųsto žemėlapio. Viršijus greitis parausta.
- **Kitą posūkį** iš OsmAnd maršruto: rodyklę, atstumą, gatvę, juostas, žiedo išvažiavimą. Artėjant rodyklė pagelsta.
- **Įspėjimą**, jei važiuojant atstumai nustoja keistis: posūkiai paslepiami, kad nematytum seno atstumo.

Yra du režimai: žiūrėti tiesiai į ekraną arba paguldyti telefoną ir žiūrėti į **atspindį priekiniame stikle**.
Atsiradus maitinimui (užvedus) HUD atsidaro pats.

## Ko reikia

- Seno telefono su GPS ir **Android 8 ar naujesne** sistema. Geriausia OLED; LCD ekrano juoda spalva naktį šviečia.
- [OsmAnd](https://osmand.net) tame pačiame telefone. **OsmAnd~ iš [F-Droid](https://f-droid.org/packages/net.osmand.plus/)**
  neriboja žemėlapių atsisiuntimo, o nemokama Google Play versija leidžia tik kelis.
- Laikiklio arba neslystančio kilimėlio ir įkroviklio, kuris veikia įjungus degimą.

Leistinas greitis veikia Android 8–10. Naujesnės sistemos greičiausiai neleis skaityti OsmAnd žemėlapio (nebandyta),
bet greitis ir posūkiai turėtų veikti.

## Paruošimas

1. **Įdiek OsmAnd** ir atsisiųsk žemėlapius. Prieš kelionę atsisiųsk visus pakeliui esančius regionus.
2. **Įdiek OLED HUD**, atidaryk ir leisk naudoti vietą (greičiui) bei failus (žemėlapiui skaityti).
3. **Leisk matyti posūkius** (vieną kartą, prieš tai bent kartą atidaręs HUD):
   - *OsmAnd 5.4 ir senesnė:* OsmAnd → Meniu → Įskiepiai → **OLED HUD** → įjungti.
   - *OsmAnd 5.5 ir naujesnė:* palaikyk pirštą ant HUD → **Leisti matyti maršrutą** → įjunk **Mano vieta** → **Leisti**.
4. Palaikyk pirštą → **Leisti veikti fone**. Android 10 ir naujesnėje – dar ir **Leisti pačiam atsidaryti**.
5. Jei nori, kad HUD atsirastų be atrakinimo, telefono nustatymuose išjunk ekrano užraktą.

## Naudojimas

1. Užvedi automobilį – HUD atsidaro.
2. Reikia posūkių? OsmAnd programoje įvesk tikslą, paleisk navigaciją ir atidaryk OLED HUD.
3. Be maršruto matysi greitį ir ribojimą, pavyzdžiui, kai kelią kitame ekrane rodo Waze.

| Veiksmas | Kas vyksta |
|---|---|
| Braukti aukštyn / žemyn | Ryškumas |
| Palaikyti pirštą | Nustatymai |
| Paguldyti telefoną | Stiklo režimas |
| Pakelti telefoną | Ekrano režimas |

**Stiklo režimas** geriausias tamsoje, ryškioje saulėje atspindžio beveik nesimato. Jei atspindys apverstas, įjunk
**Telefonas paguldytas kita puse**. Jei vaizdas dvejinasi, padeda HUD atspindinti plėvelė.

## Waze posūkiai (bandoma)

Waze veikia pagrindiniame telefone, taip pat ir per Android Auto. Ten įdiegta **OLED HUD Link** perskaito Waze pranešimą
ir kitą posūkį nusiunčia į HUD per pagrindinio telefono Hotspot.

> **Vien su Android Auto neveikia.** Išbandėme tikrame automobilyje: telefonų ryšys geras, bet kol Waze rodomas per
> Android Auto, jo pranešime tik „Running. Tap to open.“ Vos atjungus Android Auto, Waze parodė pranešimą su
> atstumu ir rodyklės paveikslėliu, bet jo programa dar nesupranta.

Jei multimedijoje gali paleisti savo programą, ji gali siųsti posūkius į OLED HUD Link, o ši perduos juos į HUD. Žinutės
aprašytos [čia (angliškai)](docs/how-it-works.md#turns-from-the-main-phone).

1. Pagrindiniame telefone įjunk Hotspot, seną telefoną prijunk prie jo.
2. Sename telefone palaikyk pirštą ant HUD → **Rodyti Waze posūkius**.
3. Pagrindiniame telefone įdiek ir atidaryk OLED HUD Link. Turi būti **HUD: rastas**. Išbandyk **Siųsti bandomąjį posūkį į HUD**.
   Pranešimas **Posūkiai perduodami į HUD** lieka matomas: be jo Android, užgesus ekranui, nutraukia ryšį. **Stabdyti**
   jame tai išjungia, kol vėl atidarysi programą.
4. Ten pat **Leisti skaityti pranešimus** → įjunk OLED HUD Link. Android šį leidimą duoda visoms programoms iš karto, bet
   programa palieka tik Waze, o kitų pranešimų neskaito.

Android arba „Google Play Protect“ gali neleisti įdiegti ne iš parduotuvės atsisiųstos programos ar suteikti jai prieigos
prie pranešimų, nes tokia prieiga galima piktnaudžiauti. Ši apsauga naudinga, dėl šios programos jos neišjunk.

Kol Waze veda, rodomi jo, o ne OsmAnd posūkiai. Juostų iš Waze nėra.

## Svarbu žinoti

- Ribojimai skirti **lengviesiems automobiliams**. Furgonams ir priekaboms jie dažnai mažesni.
- Daug kelių OpenStreetMap žemėlapyje neturi ribojimo, tada ženklas nerodomas. Pilkas ženklas – tik spėjimas (Lietuvoje).
- OsmAnd nežino apie kamščius.
- Viską nustatyk stovėdamas. Telefoną pritvirtink taip, kad neskristų ir neužstotų vaizdo ar oro pagalvės. Už vairavimą
  atsako vairuotojas, ne programa.

## Licencija

[GPL-3.0](LICENSE). Žemėlapio duomenys © [OpenStreetMap](https://www.openstreetmap.org/copyright). Nepriklausomas
projektas, nesusijęs su OsmAnd, Google ar Waze.
