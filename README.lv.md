<div align="center">

<img src="docs/banner-en.png" alt="Wy Store" width="760">

**Krievijas lietotnes — un vēl vairāk**

Vienots Android lietotņu veikals: RuStore, starptautiskās lietotnes, 122+ GitHub Releases lietotnes un F-Droid — bez pieteikšanās, bez reklāmām, atvērtā pirmkoda (MIT)

[![Lejupielādēt APK](https://img.shields.io/badge/Lejupiel%C4%81d%C4%93t%20APK-A85A38?style=for-the-badge&logo=android&logoColor=white)](https://github.com/wyrtensi/wystore/releases/latest/download/wystore.apk)
[![Lejupielādes](https://img.shields.io/endpoint?url=https%3A%2F%2Fstats.wyrtensi.ru%2Fdata%2Fwystore-downloads.json&style=for-the-badge&logo=github&logoColor=white&label=lejupiel%C4%81des&labelColor=A85A38&color=BC7048)](https://github.com/wyrtensi/wystore/releases)

[![VirusTotal](https://img.shields.io/endpoint?url=https%3A%2F%2Fraw.githubusercontent.com%2Fwyrtensi%2Fwystore%2Frelease-reports%2Fvirustotal-latest.json&style=flat&logo=virustotal&logoColor=white&labelColor=202938&cacheSeconds=300)](https://wystore.ru/virustotal/)

[![Jaunākais laidiens](https://img.shields.io/github/v/release/wyrtensi/wystore?style=flat-square&label=laidiens&color=A85A38)](https://github.com/wyrtensi/wystore/releases/latest)
[![Android 9.0+](https://img.shields.io/badge/Android-9.0%2B-5E8F6E?style=flat-square&logo=android&logoColor=white)](#prasības)
[![Telegram čats](https://img.shields.io/badge/Telegram-%C4%8Dats-4F83A6?style=flat-square&logo=telegram&logoColor=white)](https://t.me/+_YytpJdDHgQ4OTYy)
[![MIT licence](https://img.shields.io/github/license/wyrtensi/wystore?style=flat-square&color=6B7280&label=licence)](LICENSE)

[Projekta vietne](https://wystore.ru/lv/) · [Katalogs](https://wystore.ru/en/catalog/) · [BUJ](https://wystore.ru/en/faq/) · [Atbalstīt projektu](https://wystore.ru/donate/)

[Русский](README.md) · [English](README.en.md) · [Українська](README.uk.md) · [Беларуская](README.be.md) · [Қазақша](README.kk.md) · [Oʻzbekcha](README.uz.md) · **Latviešu** · [简体中文](README.zh.md) · [Српски](README.sr.md)

[Laidieni](https://github.com/wyrtensi/wystore/releases) · [Izmaiņu žurnāls](CHANGELOG.md) · [Privātums](PRIVACY.md) · [Drošība](SECURITY.md) · [Paziņojums par projektu](DISCLAIMER.md) · [Licence](LICENSE)

</div>

Wy Store ir vienots atvērtā pirmkoda (MIT) Android lietotņu veikals. Tas apvieno Krievijas lietotnes no RuStore, populāras starptautiskās lietotnes, kas nav pieejamas Krievijas reģionā, caur atvērto [Wy Store Library](https://github.com/wyrtensi/wystore-library) indeksu, GitHub laidienus un F-Droid repozitorijus — bez pieteikšanās kontā, bez analītikas un bez reklāmām.

[Wy Store Library](https://github.com/wyrtensi/wystore-library) indekss ir statisks JSON fails GitHub: augšējo pakalpojumu piekļuves dati klientā neatrodas, un lietotājam nav jāpiesakās Google kontā. Publiskais tīmekļa katalogs vietnē [wystore.ru/en/catalog/](https://wystore.ru/en/catalog/) ir saīsināta vitrīna: daļa lietotņu un kategoriju reģionālu ierobežojumu dēļ tīmeklī nav parādītas. Pilns aktuālais saraksts pieejams lietotnē Wy Store un atvērtajos repozitorijos.

Galvenais katalogs ir paredzēts lietotājiem Krievijā, tāpēc liela daļa satura ir krievu valodā; pats interfeiss ir pieejams visās deviņās iepriekš uzskaitītajās valodās.

Wy Store izmanto RuStore katalogu un serverus, taču tiek izstrādāts neatkarīgi no RuStore komandas un nav oficiāls RuStore klients. Sk. [DISCLAIMER.md](DISCLAIMER.md).

<table>
  <tr>
    <th width="33%" align="center">Sākums</th>
    <th width="33%" align="center">Lietotnes lapa</th>
    <th width="33%" align="center">Lietotnes</th>
  </tr>
  <tr>
    <td width="33%" align="center"><img src="docs/screenshots/en/home.png" alt="Sākums" width="260"></td>
    <td width="33%" align="center"><img src="docs/screenshots/en/app-page.png" alt="Lietotnes lapa" width="260"></td>
    <td width="33%" align="center"><img src="docs/screenshots/en/library.png" alt="Lietotnes" width="260"></td>
  </tr>
</table>

[Apskats pa ekrāniem](https://telegra.ph/Wy-Store-magazin-prilozhenij-kotoryj-ne-prosit-vojti-v-akkaunt-09-09) — lietotne ekrānu pēc ekrāna un tas, kas tajā ne vienmēr strādā (krievu valodā).

## Iespējas

- **Četri avoti vienā katalogā.** RuStore, [Wy Store Library](https://github.com/wyrtensi/wystore-library), GitHub Releases un F-Droid ieraksti pēc pakotnes nosaukuma tiek apvienoti vienā kartītē ar avotu atzīmēm un avota izvēli.
- **Wy Store Library.** Atvērts statisks populāru starptautisko lietotņu indekss, kas nav pieejamas Krievijas reģionā, bez pieteikšanās Google. Vieda ierīces saderības atlase pēc Android SDK (`minSdk`/`maxSdk`), ABI arhitektūras (ar 64/32-bitu rezerves izvēli), ekrāna blīvuma un valodas resursiem. Iekļauj parastu „Ārvalstu“ kategoriju (ar iespēju redakcijai izslēgt atsevišķas lietotnes), kā arī sadaļā **Iestatījumi → Lietotņu avoti → Wy Store** parāda lietotņu skaitu, pēdējā atjauninājuma laiku un pogu „Atjaunināt katalogu“ (vieglā fona ETag pārbaude notiek ik pēc 30 minūtēm un manuālas atjauninājumu pārbaudes laikā). Lejupielādē pilnu split-APK kopu ar integritātes, pakotnes un paraksta pārbaudi pirms instalēšanas.
- **GitHub Releases.** Vairāk nekā 122 atlasītas atvērtā pirmkoda lietotnes kategorijās un ātrs `+` dialogs sava repozitorija pievienošanai — pieņem gan pilnus URL, gan īso formu `owner/repo`. Automātiski atlasa stabilus laidienus un atbilstošos APK (izlaiž nightly tagus un laidienus bez izmantojama APK).
- **F-Droid.** Straumēts `index-v2` atbalsts oficiālajam F-Droid repozitorijam, pārslēdzams **IzzyOnDroid** sagatavojums un pielāgoti HTTPS repozitoriji (`https://` un `fdroidrepos://`). 6 stundu TTL diska kešatmiņa (ETag / `Last-Modified`), ABI/SDK versiju atlase un lejupielādēto APK SHA-256 pārbaude.
- **Trīs instalēšanas metodes.** Standarta Android sistēmas instalētājs, **Shizuku / Shizuku Next / Sui** klusai viena APK un split-APK instalēšanai un atjaunināšanai bez root ar automātisku atkāpšanos uz sistēmas instalētāju, vai izvēles **Root** (Magisk, KernelSU un citi pārvaldnieki ar nostiprinātu `su` pārbaudi un sesiju instalēšanu).
- **Pirmās iestatīšanas vednis.** 4 soļu sākotnējā iestatīšana pirmajā palaišanas reizē: lietotņu avoti, instalēšanas metode un atļaujas, viedā RuStore lietotņu pārņemšana uz vietas (bez atinstalēšanas un datu zuduma; pārējie avoti paliek sakļauti un neatzīmēti) ar ieteikumu pēc tam atinstalēt RuStore, kā arī 4. solis — sākuma lietotņu izvēle pa kategorijām (ar norādi, ka pārējās lietotnes un spēles pēc iestatīšanas atrodamas Meklēšanā un Katalogā). Atjauninot no iepriekšējas versijas, vednis tiek izlaists automātiski; to jebkurā laikā var palaist atkārtoti sadaļā **Iestatījumi → Ierīce un dati → Pirmās iestatīšanas vednis**.
- **Viedā cilne „Lietotnes“.** Automātiski atpazīst ierīcē esošos instalētājus un veikalus (Wy Store, RuStore, Google Play, AppGallery, Galaxy Store, GetApps, F-Droid u.c.) un katrai lietotnei pievieno instalētāja atzīmi. Kompaktas nolaižamās izvēlnes kārtošanai („Pēc nosaukuma“ / „Pēc atjauninājuma“ ar apgrieztu secību), „Avots“ un „Statuss“ / automātiskajai atjaunināšanai, viena pieskāriena poga „Atiestatīt“ un atjaunināts meklēšanas lauka teksts („Lietotnes vai pakotnes nosaukums“). Masveida pārņemšanas kopsavilkums (ērts Android versijās zem 14 bez liekiem pārinstalēšanas logiem), atjaunināšana un atinstalēšana no viena saraksta.
- **ZSTD delta atjauninājumi.** RuStore, Wy Store Library un paša Wy Store pašatjaunināšanai (pēdējo 3 stabilo laidienu logs) tiek atbalstīti ZSTD delta ielāpi, kas datu taupīšanai lejupielādē tikai mainīto APK daļu. Atbalsta HTTP Range atsākšanu, jau ielāpītu splitu atkārtotu izmantošanu, SHA-256 un paraksta pārbaudi; režīmu var ieslēgt vai izslēgt sadaļā **Iestatījumi → Instalēšana un atjauninājumi**, ar automātisku atkāpšanos uz pilna APK lejupielādi.
- **Sakļaujams saraksts „Atjaunināts pēdējo 24 stundu laikā“.** Cilnē „Atjauninājumi“ pēc noklusējuma sakļauts bloks ar skaitītāju parāda pārņemtās un caur Wy Store instalētās lietotnes (ieskaitot paša Wy Store atjauninājumu), kas atjauninātas pēdējo 24 stundu laikā, sakārtotas no jaunākās uz senākajām ar versiju, avotu un laiku.
- **Pārveidots Wy Hub interfeiss.** Peldoša 4+1 apakšējā navigācijas josla (Sākums, Atjauninājumi, Lietotnes, Iestatījumi + atsevišķa Meklēšanas poga) ar plūstošu kapsulas animāciju; adaptīvs gaišās un grafīta tumšās tēmas fona gradients; sistēmas tēma, Manrope burtveidols (kazahu, uzbeku un ķīniešu valodā sistēmas burtveidols ar visiem burtiem) un 9 akcenta krāsas vai Material You fona attēla krāsas (Android 12+).
- **Vienotā mēroga un blīvuma studija.** Plūstoša saskarnes mēroga, teksta izmēra un blīvuma pielāgošana ar sagatavēm un tiešraides priekšskatījumu sadaļā **Iestatījumi → Izskats → Mērogs un blīvums**.
- **Uzticamas fona pārbaudes darba profilā / Shelter.** Automātiska pārbaužu pārplānošana pēc profila atbloķēšanas un lietotnes atjaunināšanas, nokavēto pārbaužu kompensēšana, atsevišķi darba profila akumulatora optimizācijas norādījumi un darba profila statuss diagnostikas atskaitē.
- **Vienota meklēšana un lietotnes lapa.** Meklēšana visos ieslēgtajos avotos ar „Avots“ un „Kategorija“ nolaižamajiem filtriem. Lietotnes lapā: sakļaujama sadaļa „Kas jauns“ virs ekrānuzņēmumiem (pēc noklusējuma sakļauta, izlaišanas datums vienmēr redzams), lejupielāžu skaits zem pogas „Instalēt“, sakļaujama sadaļa „Papildinformācija“ (pakotnes ID un SHA-256 sertifikāta dati), kā arī RuStore lietotņu vērtējumi un atsauksmes.
- **Animētas lejupielādes un izturīga rinda.** Glabājas datubāzē, pārdzīvo pārstartēšanu un tīkla pārtraukumus, turpina no pārtrauktās vietas ar HTTP Range. Rāda skaidrus pauzes iemeslus (`USER`, Wi-Fi gaidīšana, nav tīkla, tarificēts tīkls) un automātiski atsāk darbu, kad apstākļi atjaunojas. Jaunu lietotņu lejupielādēm un instalēšanai ir prioritāte pār rindā esošajiem atjauninājumiem; manuālajā atjaunināšanas režīmā pirmā sistēmas instalēšanas dialoga atcelšana tīri aptur pārējo sēriju; atjauninājumu pārbaudes atkārtoti nelejuplādē jau instalētas vai katalogam neatbilstošas versijas. No rindas un cilnes „Atjauninājumi“ var atvērt lietotnes lapu un apskatīt „Kas jauns“ neizejot no saraksta.
- **APK pārbaude pirms instalēšanas.** Pakotnes nosaukums, `versionCode`, split-APK komplekta pilnība un paraksta sertifikāts tiek pārbaudīti pirms nodošanas instalētājam. Saderīgs paraksts ļauj atjaunināt uz vietas; reāla paraksta konflikta vai versijas pazemināšanas gadījumā dzēšana un atkārtota instalēšana tiek piedāvāta tikai ar skaidru piekrišanu un brīdinājumu par datu zudumu.
- **Klusi atjauninājumu paziņojumi pēc noklusējuma.** Paziņojumi par instalēšanai gataviem atjauninājumiem pēc noklusējuma pienāk bez skaņas; skaņu var ieslēgt sadaļā **Iestatījumi → Paziņojumi → Atjauninājumu paziņojumu skaņa**.
- **Kataloga sadaļas un saprotami ziņojumi.** RuStore sadaļas sākuma ekrānā un visu sadaļu lapā, ar iespēju pārslēgties uz Wy Store paša sadaļām. Bez tīkla katalogs un meklēšana rāda „Nav savienojuma ar serveri“ ar atkārtošanas pogu, un lietotnei, kurai vajag jaunāku Android, poga „Instalēt“ uzreiz norāda nepieciešamo versiju.
- **Rezerves kopija un trafika kontrole.** Iestatījumu, pārņemto lietotņu un pievienoto repozitoriju eksports un imports vienā JSON failā. Tikai Wi-Fi režīms fona lejupielādēm un apstiprinājuma pieprasījums manuālai lejupielādei pa mobilo tīklu.
- **Android TV un instalēšana caur adb.** Tas pats APK darbojas Android TV un Google TV ar pultij pielāgotu saskarni (sk. [Android TV](#android-tv)), savukārt aģenti un skripti var instalēt lietotnes no datora bez logiem un bez root (sk. [Instalēšana caur adb](#instalēšana-caur-adb-bez-root)).
- **Deviņas valodas.** Русский, English, Українська, Беларуская, Қазақша, Oʻzbekcha, Latviešu, 简体中文, Српски.

## Android TV

<table>
  <tr>
    <th width="33%" align="center">Sākums</th>
    <th width="33%" align="center">Lietotnes lapa</th>
    <th width="33%" align="center">Lietotnes</th>
  </tr>
  <tr>
    <td width="33%" align="center"><img src="docs/screenshots/tv/en/home.png" alt="Sākums televizorā" width="280"></td>
    <td width="33%" align="center"><img src="docs/screenshots/tv/en/app-page.png" alt="Lietotnes lapa televizorā" width="280"></td>
    <td width="33%" align="center"><img src="docs/screenshots/tv/en/my-apps.png" alt="Lietotnes televizorā" width="280"></td>
  </tr>
</table>

Atsevišķa būvējuma nav: tas pats APK instalējas Android TV un Google TV ar Android 9 un jaunāku
versiju un parādās televizora palaidējā. Ierīces veids tiek noteikts automātiski; ja televizora
pierīce ir noteikta kā tālrunis, to var izvēlēties ar roku sadaļā **Iestatījumi → Izskats → Ierīces
veids** (Automātiski, Tālrunis, Televizors).

- **Vadība ar pulti.** Izvēlne ar cilnēm augšā — Sākums, Meklēt, Lietotnes, Iestatījumi;
  galvenē ir tīrs `Wy Store` uzraksts ar atzīmi „TV“ bez liekas kvadrātveida ikonas. Pēc aukstās
  palaišanas fokuss droši nokļūst uz Sākumu, bet D-pad navigācija paliek cilņu joslas robežās.
  Poga „Atpakaļ“ ved uz āru: no satura uz izvēlni, no izvēlnes uz Sākumu, no Sākuma — iziešana.
  Pēc atgriešanās fokuss ir uz tās kartītes, kas tika atvērta. Cilnē „Lietotnes“ pieejama
  kārtošana ar pulti pēc nosaukuma vai atjaunināšanas datuma.
- **Sākums.** Atjauninājumu kartīte, sadaļu elementi, rindas pa sadaļām un rinda „No GitHub“.
  Paziņojumu televizorā nav, tāpēc lietotnes, kas gatavas instalēšanai vai atjaunināšanai, ir
  savāktas rindā Sākuma augšā.
- **Lietotnes lapa.** Ekrānuzņēmumi televizoram, atsauksmes un „Kas jauns“; „Kas jauns“ ir arī
  lietotnēm, kas gaida lejupielādi vai instalēšanu, cilnē „Lietotnes“.
- **Izskats.** Tas pats Wy Hub, kas tālrunī, ar tādu pašu akcenta krāsas izvēli: sadaļu elementiem ir
  ikonas, kartīšu rindas sniedzas līdz ekrāna malām, un nosaukumi uz kartītēm aizņem līdz trim rindām.
- **Meklēšana.** Ar tekstu vai balsi. Rezultāti nāk no TV kataloga, bet, ja ieslēgts tālruņa
  katalogs, arī no visa RuStore, kā arī no GitHub, Wy Store Library un F-Droid.
- **Katalogs.** RuStore ir atsevišķs katalogs televizoriem. Iestatījums **„Katalogs televizorā“**:
  „Televizoram“ (pēc noklusējuma), „Tālrunim“ vai „Abi“. Režīmā „Abi“ tālruņa lietotnes ir savās
  rindās un atzīmētas ar „Tālrunim“: daudzas no tām nav paredzētas pultij. No jebkura kataloga
  instalētās lietotnes turpina atjaunināties pie jebkuras izvēles.
- **Avoti.** GitHub, Wy Store Library un F-Droid katalogi darbojas gan tālrunī, gan televizorā;
  tos pārvalda sadaļā **Iestatījumi → Lietotņu avoti**.

## Instalēšana

1. Lejupielādējiet `wystore-<version>.apk` no
   [jaunākā laidiena](https://github.com/wyrtensi/wystore/releases/latest).
2. Atveriet failu. Android vienu reizi prasa atļauju instalēt no šī avota.
3. Pirmajā palaišanā izejiet 4 soļu iestatīšanas vedni — vai izlaidiet to un pielāgojiet vēlāk.
4. Pēc tam Wy Store atjaunina sevi pats: tas seko laidieniem šajā repozitorijā un, atjauninot no kādas no 3 pēdējām stabilajām versijām, pilna APK vietā lejupielādē tikai ZSTD delta ielāpu.

Katrā laidienā ir divi galvenie APK faili, `wystore-<version>.apk` un `wystore.apk`. Tas ir viens
un tas pats būvējums ar vienu un to pašu parakstu; otrs uztur darbībā pastāvīgo saiti
`releases/latest/download/wystore.apk`. Papildu failus `wystore-deltas.json`, `sigblock-*.bin` un
`delta-*.zst` izmanto pats Wy Store delta pašatjaunināšanai, un manuāli tie nav jālejupielādē.

APK ir parakstīts ar pastāvīgu atslēgu, kuras nospiedumu CI izdrukā katrā publikācijā. Lai
pārbaudītu lejupielādēto failu:

```bash
apksigner verify --print-certs wystore-<version>.apk
```

### Televizorā

Lejupielādējiet APK televizorā ar failu pārvaldnieku vai instalējiet no datora:

```bash
adb install wystore.apk
```

Instalējot no televizora, Android vienu reizi prasīs atļauju instalēt nezināmas lietotnes.

### Pāreja uz 0.2.0 no agrākas versijas

Versijā 0.2.0 mainījās lietotnes identifikators: `dev.wystore` → `app.wystore`. Android tā ir cita
lietotne, tāpēc šis viens atjauninājums jāinstalē ar roku:

1. Vecajā Wy Store: **Iestatījumi → Rezerves kopija un pārnese → Eksportēt**, saglabājiet failu.
2. Instalējiet jauno APK.
3. Jaunajā Wy Store: **Iestatījumi → Rezerves kopija un pārnese → Importēt**, izvēlieties šo failu.
   Pārnesas iestatījumi, pārņemtās lietotnes un pievienotie GitHub repozitoriji.
4. Atinstalējiet veco versiju, citādi divi veikali dzīsies pēc vieniem un tiem pašiem
   atjauninājumiem.
5. Piešķiriet jaunajai lietotnei izņēmumu no akumulatora optimizācijas vēlreiz un pirmajā
   atjauninājumā apstipriniet atjauninājumu pārņemšanu: abi ir piesaistīti lietotnes
   identifikatoram un nepārnesas.

Turpmāk pašatjaunināšanās darbojas kā iepriekš.

## Kā darbojas atjauninājumi

Atrast atjauninājumu un lejupielādēt to lietotne vienmēr spēj pati. Instalēt to bez neviena
pieskāriena izdodas ne visur, un tas ir pelnījis precīzu atbildi, jo ceļā ir divi apstiprinājumi un
tie ir neatkarīgi viens no otra.

### Pirmais: Android sistēmas instalētājs

Kopš Android 12 sistēma ļauj tam, kurš lietotni instalējis, to atjaunināt, nerādot savu dialogu.
Nosacījumi ir četri, un tie izpildās visi kopā vai nemaz:

- tas ir atjauninājums, nevis pirmā instalēšana;
- Wy Store ir reģistrēts kā šīs lietotnes instalētājs;
- atjaunināmā lietotne ir būvēta ar API 33 (Android 13) vai jaunāku mērķa versiju;
- lietotnes atjauninājumiem nav cita īpašnieka — piemēram, Google Play.

Kad tie izpildās, sistēmas dialogs neparādās vispār. Android 9, 10 un 11 to nespēj neviens trešās
puses veikals, arī RuStore ne. Google Play to spēj jebkurā versijā — ne ar triku, bet tāpēc, ka tā
ir priviliģēta sistēmas lietotne ar atļauju `INSTALL_PACKAGES`, kuru parastai lietotnei nepiešķir
nekad.

### Otrais: Google Play Protect

Telefonā ar Google servisiem Play Protect pārbauda katru APK, ko iepriekš nav redzējis, un virs
jebkuras klusās instalēšanas rāda **savu** dialogu — „nosūtīt šo lietotni Google drošības
pārbaudei“. Tas gaida pieskārienu tik ilgi, cik vajag; kamēr uz to nav atbildēts, nekas netiek
instalēts.

Play Protect atceras failu, nevis lietotni: tas pats APK otrreiz paiet cauri klusi. Praksē tas
nozīmē: maz zināmas lietotnes svaigs būvējums gandrīz noteikti prasīs apstiprinājumu tam, kurš to
saņem vienā no pirmajiem, bet populāra lietotne, ko Google jau ir redzējis, — ne. Telefonos bez
Google servisiem šī soļa nav vispār.

Tas nav prātojums, bet tas, ko dara ierīce. Pārbaudīts Android 16: sistēmas dialogs atjauninājumam
neparādījās ne reizi, bet Play Protect dialogs parādījās katram jaunam failam un neparādījās
nevienam jau pārbaudītam.

### Godīgs kopsavilkums

- **Ar Shizuku / Shizuku Next / Sui (bez root)** — viena APK un split-APK instalēšana un atjaunināšana notiek klusi caur Shizuku, Shizuku Next vai Sui pakalpojumu, bez sistēmas dialoga. Ja pakalpojums tiek apturēts vai atļauja atsaukta, Wy Store automātiski atgriežas pie standarta sistēmas instalētāja.
- **Ar root** — viss instalējas bez Android logiem, arī pirmās instalēšanas: instalēšana iet caur `pm` ar root tiesībām, garām sistēmas instalētāja dialogam. Pēc noklusējuma root ir izslēgts.
- **Ar standarta instalētāju** — kā nu kuro reizi. Android 12+ parasti strādā, bet garantijas nav: ierīcēs ar Google servisiem pēdējais vārds pieder Play Protect atkarībā no tā, vai Google jau ir redzējis tieši šo failu.

Lejupielāde notiek jebkurā gadījumā un neko neprasa. Pieskāriens, kur tāds ir vajadzīgs, apstiprina
instalēšanu — tas nesāk lejupielādi no jauna.

### Iestatījumi, kas veido šo ķēdi

Visi trīs pēc noklusējuma ir ieslēgti:

| Iestatījums | Ko tas dara |
|---|---|
| Lejupielādēt atjauninājumus uzreiz | Atrasts atjauninājums sāk lejupielādēties pats. Fona pārbaudes ievēro tikai Wi-Fi režīmu. |
| Instalēt uzreiz pēc lejupielādes | Lejupielādēts atjauninājums nonāk instalētājā bez vēl viena pieskāriena. |
| Atjaunināt bez jautājumiem | Lūgt sistēmai izlaist savu dialogu tur, kur sistēma to atļauj. |

### Shizuku

Shizuku, Shizuku Next un Sui ļauj Wy Store instalēt un atjaunināt viena APK un split-APK pakotnes bez sistēmas dialogiem un bez root piekļuves. Šo metodi var izvēlēties pirmās iestatīšanas vednī vai sadaļā **Iestatījumi → Instalēšana un atjauninājumi**.

- Pēc **Shizuku** izvēles nospiediet „Piešķirt atļauju“, kad Shizuku pakalpojums ir palaists (caur bezvadu atkļūdošanu vai adb).
- APK faili tiek straumēti `pm` sesijā ar automātisku nepabeigto sesiju tīrīšanu, kā instalētāju reģistrējot Wy Store.
- Visas paraksta, pakotnes un integritātes pārbaudes paliek pilnā spēkā.
- Ja Shizuku nedarbojas, nav instalēts vai trūkst atļaujas, Wy Store nebloķē instalēšanu un automātiski pārslēdzas uz standarta sistēmas instalētāju.

### Root

Root nav obligāts un pēc noklusējuma ir izslēgts. Lai to ieslēgtu: **Iestatījumi → Atļauju centrs →
„Pārbaudīt Root“** (vai sadaļā **Instalēšana un atjauninājumi**). Root pārvaldnieks (Magisk,
KernelSU un citi) parādīs savu pieprasījumu — piešķiriet piekļuvi Wy Store (`app.wystore`). Kartīte
rādīs „Pieejama“, atteikuma gadījumā — „Nav piešķirta“. `su` tiek meklēts ar nostiprinātu pārbaudi
standarta ierīces ceļos (`PATH`, `/system/bin`, `/system/xbin`, `/sbin`, `/su/bin`, `/debug_ramdisk`,
dinamiskie Magisk ceļi); root tiek uzskatīts par piešķirtu tikai tad, ja `id` ziņo uid 0. KernelSU
ir atsevišķa instrukcija — [KERNELSU_ROOT_RU.md](KERNELSU_ROOT_RU.md) (krievu valodā).

Slēdži atrodas iestatījumos, grupā „Fona atjauninājumi“, un darbojas tikai tik ilgi, kamēr root ir
piešķirts:

| Iestatījums | Ko tas dara |
|---|---|
| Klusā root instalēšana | Pirmās instalēšanas un atjauninājumi no visiem avotiem (RuStore, Wy Store Library, GitHub, F-Droid) iet caur `pm` ar root tiesībām bez Android loga (ar stdin straumēšanu SELinux ierobežojumu gadījumā un split-sesiju tīrīšanu). Wy Store tiek ierakstīts kā lietotnes instalētājs, bet Android 14 un jaunākās versijās — arī kā atjauninājumu īpašnieks, tāpat kā instalējot caur dialogu. |
| Klusā root atinstalēšana | Pēc noklusējuma izslēgts. Poga „Atinstalēt“ atinstalē lietotni caur root uzreiz, bez jebkāda apstiprinājuma — kopā ar tās datiem un bez jautājuma. Ja tajā brīdī root nav piešķirts, atveras parastais Android atinstalēšanas logs. |
| Lejupielādēt atjauninājumus fonā (root) | Plānotā fona pārbaude lejupielādē atjauninājumus arī tad, kad „Lejupielādēt atjauninājumus, tiklīdz tie ir atrasti“ ir izslēgts. |

Ar root fona pārbaude pati atrod atjauninājumu, lejupielādē to un instalē caur root, kamēr Wy Store
ir aizvērts, bez neviena pieskāriena.

Ja root tiek atsaukts, „Pārbaudīt Root“ rādīs „Nav piešķirta“, klusā instalēšana izslēgsies, un
instalēšana atgriezīsies pie Android loga.

Kad tiek izsaukts `su` — root pārvaldnieks var jautāt katru reizi, ja piekļuve nav piešķirta uz
visiem laikiem:

- nospiežot „Pārbaudīt Root“;
- palaišanas brīdī, ja ieslēgta klusā instalēšana vai klusā atinstalēšana;
- fona pārbaudē — tikai tad, kad „Lejupielādēt atjauninājumus, tiklīdz tie ir atrasti“ ir izslēgts,
  bet „Lejupielādēt atjauninājumus fonā (root)“ ir ieslēgts;
- instalējot un atinstalējot, ja ieslēgts attiecīgais slēdzis.

Katalogs, meklēšana un lietotņu lapas root nepieprasa nekad.

### Instalēšana caur adb (bez root)

Dators ar adb var nodot Wy Store lietotņu sarakstu: veikals lejupielādē tās no RuStore un pārbauda
tieši tā, kā savas, bet instalē tās pats dators — bez logiem telefonā un bez root. Kā instalētājs
tiek ierakstīts Wy Store, lietotnes nonāk cilnē „Lietotnes“, un turpmāk tās atjaunina veikals. Tas ir
domāts aģentiem un skriptiem, kas iestata telefonu.

```bash
python tools/wystore_adb_install.py ru.ozon.app.android ru.nspk.mirpay
```

[ADB diagnostics](docs/adb-diagnostics.md)

Skripts izceļ Wy Store priekšplānā, ieliek pakotnes rindā, gaida lejupielādes, instalē katru caur
`pm` sesiju (`pm install-create -i app.wystore`) un lūdz Wy Store apstiprināt instalēšanu.
Apstiprinājums tiek dots tikai tad, ja versija un paraksts telefonā ir tie, kas pārbaudīti
lejupielādes brīdī. Izejas kods 0 nozīmē, ka viss ir instalēts.

Bez skripta to pašu var izdarīt ar `content call` pret `content://app.wystore.agent`:

| Metode | Arguments | Atbilde |
|---|---|---|
| `install` | `pkg1,pkg2,...` (līdz 50) | rindas ieraksta id, noraidītie nosaukumi |
| `status` | id, atdalīti ar komatiem, vai nekas | stāvoklis, kļūda, versija un saites uz pārbaudītajiem APK |
| `installed` | id | apstiprina instalēšanu: Wy Store pieņem lietotni kā savu |
| `cancel` | id | atceļ lejupielādi |

Pārbaudītie APK tiek lasīti kā `content://app.wystore.agent/artifact/<id>/<n>`, piemēram,
`content read --uri ... | pm install-write -S <size> <session> <n>.apk -`. Saskarne atbild tikai
adb čaulai (un root): citas lietotnes telefonā to izsaukt nevar.

Uz Xiaomi instalēšanai caur adb izstrādātāja opcijās jāieslēdz „USB atkļūdošana (drošības
iestatījumi)“, citādi Android atbildēs ar `INSTALL_FAILED_USER_RESTRICTED`.

### Vēl ierobežojumi

- Pirmā instalēšana vienmēr tiek apstiprināta — izņemot Shizuku režīmā, root režīmā un instalējot caur adb.
- Lietotne, ko instalējis cits veikals, atjauninās ar apstiprinājumu. Tās atjauninājumus var nodot
  Wy Store no pašas lietotnes lapas: tā vienu reizi tiek instalēta virsū, ar apstiprinājumu, pēc kā
  Wy Store ir reģistrētais instalētājs. Android versijās zem 14 masveida pārņemšana ieslēdz izsekošanu
  uz vietas bez atkārtotiem pārinstalēšanas dialogiem.
- Ja kataloga versija ir zemāka par instalēto vai lietotne ir parakstīta ar citu atslēgu, virsū
  neinstalēsies vispār nekas — Android atteiks. Tad lietotne piedāvā atinstalēt un instalēt no
  jauna; lietotnes dati pie tam parasti tiek zaudēti.
- No Google Play instalētās lietotnes netiek aiztiktas, kamēr tas nav skaidri ieslēgts konkrētai
  lietotnei; ja Google Play pārņem atjauninājumus, pārbaudes tiek apturētas līdz lietotāja skaidrai piekrišanai.

## Drošība

- Pirms instalēšanas: pakotnes nosaukums, `versionCode`, tieši viens bāzes APK komplektā un paraksta
  sertifikāts (F-Droid arī SHA-256 kontrolsumma). Jau instalētai lietotnei paraksts tiek salīdzināts ar
  instalēto kopiju, un `versionCode` ir jāpieaug.
- Lejupielādes ir ierobežotas ar atļauto hostu sarakstu, un pāradresācijas tiek apstrādātas
  nepārprotami.
- Lejupielādētie APK glabājas lietotnes privātajā krātuvē un tiek dzēsti pēc jūsu norādītā
  glabāšanas termiņa un izmēra ierobežojuma.
- Klusā instalēšana (sistēmas, Shizuku un root) neatslābina nevienu no pārbaudēm: APK ar svešu
  parakstu tiek noraidīts jebkurā režīmā.

Wy Store pārbauda piegādi, nevis pašas lietotnes. Ko dara instalētā programma, ir tās izstrādātāja
lieta, un katrā lapā ir nosaukts avots.

Atradāt ievainojamību? [SECURITY.md](SECURITY.md) apraksta, kas skaitās ievainojamība, kur to sūtīt
un kāpēc ne publiskā uzdevumā.

## Privātums

- Nav konta, nav reģistrācijas, nav pieteikšanās.
- Nav analītikas, reklāmas SDK vai avāriju ziņotāju.
- Pieprasījumi tiek sūtīti tikai ieslēgtajiem avotiem: RuStore, GitHub, Wy Store Library, F-Droid repozitorijiem un failu krātuvēm. Library augšējo pakalpojumu piekļuves dati klientā nav iekļauti; Google pieteikšanās nav vajadzīga.
- Klients piesakās kā `WyStore/<version>` un nekad neizveido RuStore `User-Token`.
- Viss, ko lietotne glabā, paliek ierīcē. Rezerves kopija tiek izveidota pēc jūsu komandas un
  saglabāta tur, kur jūs norādāt.

Pilns teksts ir [PRIVACY.md](PRIVACY.md).

## Atļaujas

| Atļauja | Kāpēc |
|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | Katalogu un APK lejupielāde, tīkla veida pārbaude tikai Wi-Fi režīmam |
| `REQUEST_INSTALL_PACKAGES` | Lejupielādēto APK instalēšana |
| `UPDATE_PACKAGES_WITHOUT_USER_ACTION`, `ENFORCE_UPDATE_OWNERSHIP` | Tā atjaunināšana bez dialoga, ko Wy Store instalējis pats |
| `REQUEST_DELETE_PACKAGES` | Atinstalēšana no saraksta „Lietotnes“ |
| `QUERY_ALL_PACKAGES` | Katalogu salīdzināšana ar instalēto: versijas, statusi, instalētāji, pieejamie atjauninājumi |
| `POST_NOTIFICATIONS` | Paziņojumi par atrastajiem atjauninājumiem (pēc noklusējuma klusi) un lejupielādes gaitu |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `RUN_USER_INITIATED_JOBS` | Lejupielādes, ko sistēma nepārtrauks pusceļā |
| `RECEIVE_BOOT_COMPLETED` | Pārbaužu grafika atjaunošana pēc pārstartēšanas |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Tiek pieprasīta pēc izvēles: bez izņēmuma fona pārbaudes pienāk tad, kad sistēmai ienāk prātā |

## Datu avots un tā ierobežojumi

Lietotne lasa RuStore publiskos tīmekļa galapunktus — to pašu, ko vietne izdala pārlūkam. Tas nav
atbalstīts klienta API, un tas var mainīties bez brīdinājuma. Integrācija ir izolēta
`RuStoreSource`, tāpēc izmaiņas avota pusē parādās kā formāta kļūda, nevis kā sabojāti dati
katalogā.

Atbalstītas ir bezmaksas lietotnes. Maksas lietotnes, pirkumi lietotnē un viss, kam vajadzīga
pieteikšanās RuStore, nav.

Galapunkti, HTTP 419 iemesls un rezerves varianta uzvedība ir aprakstīti failā
[docs/RUSTORE_API_COMPATIBILITY_RU.md](docs/RUSTORE_API_COMPATIBILITY_RU.md) (krievu valodā).

## Prasības

- **Android 9.0 (API 28)** vai jaunāka. Tā ir paša Wy Store minimālā prasība; kataloga lietotnēm
  bieži vajag ko jaunāku, un katras lietotnes lapā nepieciešamā versija ir norādīta pirms
  lejupielādes, nevis pēc tās. Pieskāriens „Instalēt“ lietotnei, kurai vajag jaunāku Android, uzreiz
  pasaka, kuru tieši.
- Atļauja instalēt nezināmas lietotnes: Android to prasa pirmajā instalēšanā.
- Shizuku un root nav obligāti. Bez tiem instalēšana bez apstiprinājuma ir iespējama tikai
  atjauninājumiem, tikai Android 12 un jaunākās versijās un tikai tik ilgi, kamēr to neaptur Play
  Protect. Ar Shizuku klusā viena un split-APK instalēšana darbojas bez root. Ar root viss instalējas
  bez Android logiem, arī pirmās instalēšanas, un atinstalēšana pēc izvēles notiek bez apstiprinājuma.
  Sīkāk sadaļā „Kā darbojas atjauninājumi“.
- **Android TV un Google TV** ar Android 9 un jaunāku versiju — ar to pašu APK. Paziņojumu
  televizorā nav, gatavais instalēšanai tiek rādīts Sākumā.
- ABI, SDK (`minSdk`/`maxSdk`), ekrāna blīvums un lokāles tiek noteiktas automātiski, un tiek
  izvēlēts atbilstošais APK komplekts.

## Jautājumi

**Vai ir vajadzīgs RuStore vai Google konts?** Nē. Lietotne neveido kontus un neprasa pieteikšanos ne RuStore, ne Google.

**Vai Wy Store aizstāj RuStore klientu?** Bezmaksas lietotņu instalēšanai un atjaunināšanai — jā.
Maksas saturs un pirkumi paliek oficiālajam klientam.

**Kas notiek ar instalētajām lietotnēm, ja Wy Store tiek noņemts?** Nekas: tās instalēja sistēma,
un tās paliek. Apstājas tikai automātiskie atjauninājumi.

**Kāpēc tam vajadzīgs instalēto pakotņu saraksts?** Lai katalogā rādītu īstu statusu — instalēts,
pieejams atjauninājums, versijas sakrīt un kurš veikals lietotni instalēja. Saraksts nekur netiek sūtīts.

**Vai var pievienot savu GitHub vai F-Droid repozitoriju?** Jā. Sadaļā GitHub nospiediet `+` un ievadiet repozitorija saiti vai īso formu `owner/repo` (ritošie nightly tagi un laidieni bez izmantojama APK tiek izlaisti). F-Droid avota iestatījumos var ieslēgt IzzyOnDroid un pievienot jebkuru HTTPS `index-v2` repozitoriju.

**Kā pieprasīt Google Play lietotnes pievienošanu Wy Store Library?** Izmantojiet tīmekļa formu [wystore.ru/feedback/](https://wystore.ru/feedback/) — pieteikšanās nav nepieciešama, pietiek norādīt lietotnes nosaukumu (Google Play saite ir neobligāta). Pieejams arī [kopienas Telegram čats](https://t.me/+_YytpJdDHgQ4OTYy).

## Būvēšana

JDK 17 vai jaunāks un Android SDK Platform 36.

```bash
./gradlew :app:assembleDebug
```

APK nonāk `app/build/outputs/apk/debug/app-debug.apk`.

Testi:

```bash
./gradlew :app:testDebugUnitTest
```

Instrumentētie testi, ar pievienotu ierīci vai emulatoru:

```bash
./gradlew :app:connectedDebugAndroidTest
```

### Laidiena parakstīšana

Paraksta pārbaude attiecas arī uz pašu Wy Store, tāpēc lokāli uzbūvētu versiju publicēts laidiens
neatjauninās, un otrādi: Android tās ir dažādas lietotnes.

Izveidojiet atslēgu (`keytool` paroli prasa pats — nelieciet to komandā):

```bash
keytool -genkeypair -v -keystore outputs/wystore-release.jks -alias wystore -keyalg RSA -keysize 4096 -validity 10000
```

Paraksta dati nāk no `keystore.properties` repozitorija saknē (fails ir gitignore sarakstā; veidne —
[keystore.properties.example](keystore.properties.example)) vai no vides mainīgajiem
`WYSTORE_KEYSTORE`, `WYSTORE_KEYSTORE_PASSWORD`, `WYSTORE_KEY_ALIAS`, `WYSTORE_KEY_PASSWORD`.
Vajadzīgi visi četri: ja kāda no tām trūkst, release būvējums paliek neparakstīts, nevis tiek klusi
parakstīts ar debug atslēgu.

### Publicēšana

Vispirms ieraksts [CHANGELOG.md](CHANGELOG.md) zem jaunās versijas numura, tikai tad tags. GitHub
laidiena teksts tiek ņemts no šīs sadaļas, un tags bez ieraksta nogāž būvējumu.

```bash
git tag v<version> && git push origin v<version>
```

Laidienu no taga būvē CI — [.github/workflows/release.yml](.github/workflows/release.yml).
Repozitorija noslēpumos jāglabājas `WYSTORE_KEYSTORE_BASE64` (atslēgas fails base64 formātā),
`WYSTORE_KEYSTORE_PASSWORD`, `WYSTORE_KEY_ALIAS` un `WYSTORE_KEY_PASSWORD`. Workflow pārbauda, vai
APK ir parakstīts, un krīt, ja nav.

Paraksta atslēga CI noslēpumos ir pieejama ikvienam, kas šajā repozitorijā var mainīt workflow. Ja
tas nav pieņemami, būvējiet laidienus lokāli un augšupielādējiet APK ar roku.

## Projekta struktūra

| Ceļš | Kas tur atrodas |
|---|---|
| `app/src/main/java/dev/wystore/data` | Avoti (RuStore, Library, GitHub, F-Droid), katalogs, modeļi, APK pārbaude |
| `app/src/main/java/dev/wystore/updates` | Lejupielāžu rinda, sistēmas un Shizuku instalēšana, plānotāji |
| `app/src/main/java/dev/wystore/root` | Izvēles root instalētājs un `su` pārbaude |
| `app/src/main/java/dev/wystore/background` | Workeri, paziņojumu un akumulatora politika |
| `app/src/main/java/dev/wystore/selfupdate` | Paša Wy Store atjauninājumi |
| `app/src/main/java/dev/wystore/localization` | Tipizētu kļūdu kodu pārvēršana tekstā |
| `app/src/main/java/dev/wystore/ui` | Compose ekrāni, iestatīšanas vednis, Wy Hub tēma, koplietotie komponenti |
| `app/src/test` | Vienībtesti, tostarp no avota noņemtas HTML fikstūras |
| `app/src/androidTest` | Instrumentētie testi |

Pirmkoda koks joprojām ir `dev/wystore`: tā ir Java pakotnes `namespace`. Android lietotnes
identifikators tiek iestatīts atsevišķi un ir `app.wystore`.

## Atsauksmes, kļūdu ziņojumi, idejas un Google Play lietotņu pieprasījumi

- **Tīmekļa forma (bez pieteikšanās):** [wystore.ru/feedback/](https://wystore.ru/feedback/) — kļūdu ziņojumi, uzlabojumu idejas un pieprasījumi pievienot lietotnes Wy Store Library (pietiek ar lietotnes nosaukumu, Google Play saite nav obligāta).
- **Kopienas diskusija:** [Telegram čats](https://t.me/+_YytpJdDHgQ4OTYy).
- **Uzdevumu sekotājs:** [GitHub Issues](https://github.com/wyrtensi/wystore/issues).
- **Atbalstīt projektu:** [wystore.ru/donate/](https://wystore.ru/donate/).

Ar pievienotu diagnostikas atskaiti kļūdas ziņojumu ir vieglāk apstrādāt: **Iestatījumi → Par
lietotni → Diagnostikas atskaite**. Tajā ir Android versija, ierīces modelis, Shizuku, root un atļauju
statuss, rinda un pēdējās kļūmes — bez kontiem, saitēm un failu ceļiem.

## Licence

MIT, sk. [LICENSE](LICENSE).
