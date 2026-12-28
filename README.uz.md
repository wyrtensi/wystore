<div align="center">

<img src="docs/banner.png" alt="Wy Store" width="760">

**Rossiya ilovalari — va undan ham koʻproq**

Android uchun yagona ilovalar doʻkoni: RuStore, xorijiy ilovalar, GitHub’dagi 122+ loyiha va F-Droid — kirishsiz, reklamasiz, ochiq kodli (MIT)

[![APK yuklab olish](https://img.shields.io/badge/APK%20yuklab%20olish-A85A38?style=for-the-badge&logo=android&logoColor=white)](https://github.com/wyrtensi/wystore/releases/latest/download/wystore.apk)
[![Yuklashlar](https://img.shields.io/endpoint?url=https%3A%2F%2Fstats.wyrtensi.ru%2Fdata%2Fwystore-downloads.json&style=for-the-badge&logo=github&logoColor=white&label=yuklashlar&labelColor=A85A38&color=BC7048)](https://github.com/wyrtensi/wystore/releases)

[![VirusTotal](https://img.shields.io/endpoint?url=https%3A%2F%2Fraw.githubusercontent.com%2Fwyrtensi%2Fwystore%2Frelease-reports%2Fvirustotal-latest.json&style=flat&logo=virustotal&logoColor=white&labelColor=202938&cacheSeconds=300)](https://wystore.ru/virustotal/)

[![Oxirgi reliz](https://img.shields.io/github/v/release/wyrtensi/wystore?style=flat-square&label=reliz&color=A85A38)](https://github.com/wyrtensi/wystore/releases/latest)
[![Android 9.0+](https://img.shields.io/badge/Android-9.0%2B-5E8F6E?style=flat-square&logo=android&logoColor=white)](#talablar)
[![Telegram-suhbat](https://img.shields.io/badge/Telegram-suhbat-4F83A6?style=flat-square&logo=telegram&logoColor=white)](https://t.me/+_YytpJdDHgQ4OTYy)
[![MIT litsenziyasi](https://img.shields.io/github/license/wyrtensi/wystore?style=flat-square&color=6B7280&label=litsenziya)](LICENSE)

[Loyiha sayti](https://wystore.ru/uz/) · [Katalog](https://wystore.ru/catalog/) · [Savollar va javoblar](https://wystore.ru/faq/) · [Loyihani qoʻllab-quvvatlash](https://wystore.ru/donate/)

[Русский](README.md) · [English](README.en.md) · [Українська](README.uk.md) · [Беларуская](README.be.md) · [Қазақша](README.kk.md) · **Oʻzbekcha** · [Latviešu](README.lv.md) · [简体中文](README.zh.md) · [Српски](README.sr.md)

[Relizlar](https://github.com/wyrtensi/wystore/releases) · [Oʻzgarishlar tarixi](CHANGELOG.md) · [Maxfiylik](PRIVACY.md) · [Xavfsizlik](SECURITY.md) · [Loyiha haqida bayonot](DISCLAIMER.md) · [Litsenziya](LICENSE)

</div>

Wy Store — Android uchun ochiq kodli (MIT) yagona ilovalar doʻkoni. U RuStore’dagi Rossiya ilovalarini, Rossiya mintaqasida mavjud boʻlmagan mashhur xorijiy ilovalarni ochiq [Wy Store Library](https://github.com/wyrtensi/wystore-library) indeksi orqali, GitHub relizlarini va F-Droid repozitoriylarini bitta joyda birlashtiradi — akkauntga kirishsiz, analitikasiz va reklamasiz.

[Wy Store Library](https://github.com/wyrtensi/wystore-library) indeksi GitHub’dagi statik JSON sifatida saqlanadi: yuqori xizmatlarning hisob ma’lumotlari klientga kiritilmagan, foydalanuvchidan Google akkauntiga kirish talab qilinmaydi. [wystore.ru/catalog/](https://wystore.ru/catalog/) saytida katalogning toʻliq boʻlmagan vitrinasi koʻrsatilgan: ayrim ilovalar va toifalar mintaqaviy cheklovlar sababli yashirilgan. Toʻliq dolzarb roʻyxat bevosita Wy Store ilovasida va ochiq repozitoriylarda mavjud.

Wy Store RuStore katalogi va serverlaridan foydalanadi, ammo uning jamoasidan mustaqil ravishda ishlab chiqiladi va RuStore’ning rasmiy mijozi emas. Tafsilotlar — [DISCLAIMER.md](DISCLAIMER.md) faylida.

<table>
  <tr>
    <th width="33%" align="center">Asosiy</th>
    <th width="33%" align="center">Ilova sahifasi</th>
    <th width="33%" align="center">Ilovalar</th>
  </tr>
  <tr>
    <td width="33%" align="center"><img src="docs/screenshots/home.png" alt="Asosiy" width="260"></td>
    <td width="33%" align="center"><img src="docs/screenshots/app-page.png" alt="Ilova sahifasi" width="260"></td>
    <td width="33%" align="center"><img src="docs/screenshots/library.png" alt="Ilovalar" width="260"></td>
  </tr>
</table>

[Ekranlar boʻyicha tahlil](https://telegra.ph/Wy-Store-magazin-prilozhenij-kotoryj-ne-prosit-vojti-v-akkaunt-09-09) — ilova ishda qanday koʻrinishi va unda nima har doim ham ishlamasligi haqida (rus tilida).

## Imkoniyatlar

- **Bitta katalogda toʻrtta manba.** RuStore, [Wy Store Library](https://github.com/wyrtensi/wystore-library), GitHub Releases va F-Droid yozuvlari paket nomi boʻyicha manba belgilari hamda tanlovi bor bitta kartochkaga birlashtiriladi.
- **Wy Store Library.** Rossiya mintaqasida mavjud boʻlmagan mashhur xorijiy ilovalarning Google’ga kirishni talab qilmaydigan ochiq statik indeksi. Qurilma mosligini Android SDK (`minSdk`/`maxSdk`), ABI arxitekturasi (64/32-bit zaxirasi bilan), ekran zichligi va til resurslari boʻyicha aqlli aniqlaydi. Katalogda oddiy «Xorijiy» boʻlimi bor (tahririyat ayrim ilovalarni undan chiqarishi mumkin), shuningdek **Sozlamalar → Ilova manbalari** da Wy Store ostida ilovalar soni, oxirgi yangilanish vaqti va «Katalogni yangilash» tugmasi mavjud (fonda yengil ETag tekshiruvi har 30 daqiqada va qoʻlda yangilanish tekshiruvida ishlaydi). Toʻliq split-APK toʻplami yuklanadi va oʻrnatishdan oldin yaxlitlik, paket hamda imzo tekshiriladi.
- **GitHub Releases.** Toifalar boʻyicha 122 dan ortiq saralangan ochiq kodli ilova hamda `+` tugmasi orqali shaxsiy repozitoriy qoʻshish dialogi — toʻliq URL ham, qisqa `owner/repo` yozuvi ham qabul qilinadi. Barqaror relizlar va mos APK fayllari avtomatik tanlanadi (nightly teglari va yaroqli APK’si yoʻq relizlar oʻtkazib yuboriladi).
- **F-Droid.** `index-v2` indeksini qoʻllab-quvvatlash, rasmiy F-Droid repozitoriysi, alohida yoqiladigan **IzzyOnDroid** preseti va istalgan HTTPS repozitoriylar (`https://` va `fdroidrepos://`). 6 soatlik TTL disk keshi (ETag / `Last-Modified`), ABI/SDK boʻyicha versiya tanlash va yuklab olingan APK’larning SHA-256 tekshiruvi.
- **Uchta oʻrnatish usuli.** Android’ning standart tizim oʻrnatgichi, root’siz bitta va split-APK’larni jimgina oʻrnatish va yangilash uchun **Shizuku / Shizuku Next / Sui** — xizmat tayyor boʻlmasa tizim oʻrnatgichiga avtomatik qaytadi, yoki ixtiyoriy **Root** (Magisk, KernelSU va boshqa menejerlar, kuchaytirilgan `su` tekshiruvi va sessiyali oʻrnatish bilan).
- **Birinchi oʻrnatish ustasi.** Birinchi ishga tushirishda 4 bosqichli sozlash: ilova manbalari, oʻrnatish usuli va ruxsatlar, RuStore ilovalarini oʻchirmasdan va ma’lumotlarni yoʻqotmasdan joyida aqlli qabul qilish (qolgan manbalar yigʻilgan va tanlanmagan) va keyin RuStore’ni oʻchirish tavsiyasi, hamda toʻrtinchi bosqichda — toifalar boʻyicha asosiy ilovalarni tanlash (qolgan ilova va oʻyinlarni sozlashdan soʻng Qidiruv va Katalogdan topish mumkinligi haqidagi eslatma bilan). Oldingi versiyadan yangilashda usta avtomatik oʻtkazib yuboriladi; uni istalgan payt **Sozlamalar → Qurilma va ma’lumotlar → Birinchi oʻrnatish ustasi** orqali qayta ishga tushirish mumkin.
- **Aqlli «Ilovalar» yorligʻi.** Qurilmada mavjud oʻrnatgichlar va doʻkonlarni (Wy Store, RuStore, Google Play, AppGallery, Galaxy Store, GetApps, F-Droid va boshqalar) avtomatik aniqlab, har bir ilovani oʻrnatgich belgisi bilan koʻrsatadi. Saralash («Nomi boʻyicha» / «Yangilanish sanasi» teskari tartib bilan), «Manba» va «Holat» / avtoyangilanish uchun ixcham ochiluvchi menyular, bir bosishda «Tiklash» tugmasi va yangilangan qidiruv maydoni («Ilova yoki paket nomi»). Xulosali ommaviy qabul qilish (Android 14 dan past versiyalarda takroriy qayta oʻrnatish oynalarisiz), bitta roʻyxatdan yangilash va oʻchirish.
- **ZSTD delta yangilanishlar.** RuStore, Wy Store Library va Wy Store’ning oʻzini yangilashi (oxirgi 3 ta barqaror reliz oynasi) uchun ZSTD delta patchlar qoʻllab-quvvatlanadi: trafikni tejash uchun APK faylining faqat oʻzgargan qismi yuklab olinadi. HTTP Range orqali davom ettirish, patchlangan splitlarni qayta ishlatish, SHA-256 va imzo tekshiruvi mavjud; rejimni **Sozlamalar → Oʻrnatish va yangilanishlar** da yoqish yoki oʻchirish mumkin, xatolik yuz bersa toʻliq APK’ga avtomatik qaytadi.
- **«Oxirgi 24 soatda yangilangan» yigʻiluvchi roʻyxati.** «Yangilanishlar» yorligʻida sukut boʻyicha yigʻilgan, hisoblagichli blok oxirgi 24 soatda yangilangan qabul qilingan va Wy Store orqali oʻrnatilgan ilovalarni (jumladan Wy Store’ning oʻzini) eng yangisidan boshlab versiyasi, manbasi va vaqti bilan koʻrsatadi.
- **Yangilangan Wy Hub interfeysi.** Ravon kapsula animatsiyasiga ega suzuvchi 4+1 pastki panel (Asosiy, Yangilanishlar, Ilovalar, Sozlamalar + alohida Qidiruv tugmasi); yorugʻ va grafit qorongʻi mavzularga moslashuvchi fon gradienti; tizim mavzusi, Manrope shrifti (qozoq, oʻzbek va xitoy tillarida barcha harflari bor tizim shrifti) va 9 ta urgʻu rangi yoki Material You fon rasmi ranglari (Android 12+).
- **Yagona masshtab va zichlik studiyasi.** **Sozlamalar → Tashqi koʻrinish → Masshtab va zichlik** boʻlimida tayyor andozalar va jonli oldindan koʻrish bilan interfeys masshtabi, matn hajmi hamda zichligini silliq sozlash.
- **Ish profili / Shelter’da ishonchli fon tekshiruvlari.** Profil qulfi ochilganda va ilova yangilanganda tekshiruvlarni avtomatik qayta rejalashtirish, oʻtkazib yuborilgan tekshiruvlarni yetkazib olish, ish profili uchun alohida batareya optimallashtirish tavsiyalari va diagnostika hisobotida ish profili holatini koʻrsatish.
- **Yagona qidiruv va ilova sahifasi.** Barcha yoqilgan manbalar boʻyicha «Manba» va «Toifa» ochiladigan filtrlari bilan qidiruv. Ilova sahifasida: skrinshotlar tepasida yigʻiluvchi «Nima yangi» bloki (sukut boʻyicha yigʻilgan, reliz sanasi doim koʻrinadi), «Oʻrnatish» tugmasi ostida yuklab olishlar soni, paket identifikatori va SHA-256 barmoq izini koʻrsatadigan yigʻiluvchi «Qoʻshimcha ma’lumot» boʻlimi, shuningdek RuStore ilovalari uchun reyting va sharhlar.
- **Animatsiyali yuklamalar va barqaror navbat.** Bazada saqlanadi, qayta yuklanish va aloqa uzilishidan omon chiqadi, HTTP Range orqali uzilgan joyidan davom ettiradi. Pauza sabablarini aniq koʻrsatadi (`USER`, Wi-Fi kutish, tarmoq yoʻq, pulli mobil tarmoq) va sharoit tiklanganda avtomatik davom etadi. Yangi ilovalarni yuklab olish va oʻrnatish navbatdagi yangilanishlardan ustuvor bajariladi; qoʻlda yangilash rejimida birinchi tizim oʻrnatish oynasini bekor qilish qolgan toʻplamni toza toʻxtatadi; yangilanish tekshiruvlari allaqachon oʻrnatilgan yoki katalog ma’lumotlariga mos kelmaydigan versiyalarni qayta yuklab olmaydi. Navbatdan va «Yangilanishlar» yorligʻidan ilova sahifasini ochish hamda roʻyxatdan chiqmasdan «Nima yangi»ni koʻrish mumkin.
- **Oʻrnatishdan oldin APK tekshiruvi.** Paket nomi, `versionCode`, split-APK toʻplamining toʻliqligi va imzo sertifikati fayllar oʻrnatgichga berilishidan oldin tekshiriladi. Mos imzo yangilashga imkon beradi; haqiqiy imzo ziddiyati yoki versiya pasayishida oʻchirish va qayta oʻrnatish ma’lumotlar yoʻqolishi haqidagi ogohlantirish bilan aniq rozilikdan keyingina taklif etiladi.
- **Jim yangilanish bildirishnomalari.** Oʻrnatishga tayyor yangilanishlar haqidagi bildirishnomalar sukut boʻyicha ovozsiz keladi; ovozni **Sozlamalar → Bildirishnomalar → Yangilanish bildirishnomalari ovozi** orqali alohida yoqish mumkin.
- **Katalog boʻlimlari va tushunarli xabarlar.** Bosh sahifada va alohida ekranda RuStore boʻlimlari, Wy Store’ning oʻz boʻlimlar toʻplamiga oʻtish imkoniyati bilan. Tarmoqsiz katalog va qidiruv qayta urinish tugmasi bilan «Server bilan aloqa yoʻq» deb yozadi, yangiroq Android kerak boʻlgan ilovada esa «Oʻrnatish» darhol kerakli versiyani aytadi.
- **Zaxira nusxa va trafikni tejash.** Sozlamalar, qabul qilingan ilovalar va qoʻshilgan repozitoriylarni bitta JSON faylga eksport va import qilish. Fondagi yuklamalar uchun «faqat Wi-Fi» rejimi va mobil tarmoq orqali qoʻlda yuklashda tasdiqlash soʻrovi.
- **Android TV va adb orqali oʻrnatish.** Aynan shu APK pultga moslangan interfeys bilan Android TV va Google TV’da ishlaydi (tafsilotlar — [Android TV](#android-tv)), agentlar va skriptlar esa ilovalarni kompyuter orqali oynalarsiz va root’siz oʻrnatishi mumkin (tafsilotlar — [adb orqali oʻrnatish](#adb-orqali-oʻrnatish-rootsiz)).
- **Toʻqqizta til.** Русский, English, Українська, Беларуская, Қазақша, Oʻzbekcha, Latviešu, 简体中文, Српски.

## Android TV

<table>
  <tr>
    <th width="33%" align="center">Asosiy</th>
    <th width="33%" align="center">Ilova sahifasi</th>
    <th width="33%" align="center">Ilovalar</th>
  </tr>
  <tr>
    <td width="33%" align="center"><img src="docs/screenshots/tv/home.png" alt="Televizordagi Asosiy sahifa" width="280"></td>
    <td width="33%" align="center"><img src="docs/screenshots/tv/app-page.png" alt="Televizordagi ilova sahifasi" width="280"></td>
    <td width="33%" align="center"><img src="docs/screenshots/tv/my-apps.png" alt="Televizordagi «Ilovalar»" width="280"></td>
  </tr>
</table>

Alohida yigʻma yoʻq: aynan shu APK Android 9 va undan yangi Android TV va Google TV’ga oʻrnatiladi
va televizor lancherida paydo boʻladi. Qurilma turi oʻzi aniqlanadi; agar pristavka telefon deb
aniqlangan boʻlsa, turni **Sozlamalar → Tashqi koʻrinish → Qurilma turi** da qoʻlda tanlash mumkin
(Avto, Telefon, Televizor).

- **Pult bilan boshqarish.** Menyu yuqorida yorliqlar koʻrinishida — Asosiy, Qidiruv,
  Ilovalar, Sozlamalar; sarlavhada takrorlanuvchi kvadrat belgisiz toza `Wy Store` yozuvi va
  «TV» belgisi turadi. Sovuq ishga tushirishda fokus ishonchli ravishda Asosiy sahifaga tushadi,
  D-pad harakati esa yorliqlar chegarasida qoladi. «Orqaga» tugmasi tashqariga olib chiqadi:
  kontentdan menyuga, menyudan Asosiy sahifaga, Asosiy sahifadan — chiqish. Qaytgandan keyin
  fokus ochilgan kartochkada turadi. «Ilovalar» yorligʻida pult orqali nomi yoki yangilanish
  sanasi boʻyicha saralash mavjud.
- **Asosiy sahifa.** Yangilanishlar kartochkasi, boʻlim plitkalari, boʻlimlar boʻyicha qatorlar va
  «GitHub manbasidan» qatori. Televizorda bildirishnomalar yoʻq, shuning uchun oʻrnatish yoki
  yangilashga tayyor ilovalar Asosiy sahifaning yuqorisidagi qatorga yigʻilgan.
- **Ilova sahifasi.** Televizor uchun skrinshotlar, sharhlar va «Nima yangi»; yuklash yoki
  oʻrnatishni kutayotgan ilovalarda ham «Nima yangi» bor, u «Ilovalar» yorligʻida.
- **Koʻrinish.** Telefondagi bilan bir xil Wy Hub, urgʻu rangini tanlash ham shunday: boʻlim
  plitkalarida belgilar bor, kartochka qatorlari ekran chetigacha yetadi, kartochkalardagi nomlar
  uch qatorgacha oladi.
- **Qidiruv.** Matn yoki ovoz bilan. Natijalar — TV katalogidan, telefon katalogi yoqilgan boʻlsa,
  butun RuStore’dan ham, shuningdek GitHub, Wy Store Library va F-Droid’dan.
- **Katalog.** RuStore’da televizorlar uchun alohida katalog bor. **«Televizordagi katalog»**
  sozlamasi: «Televizor uchun» (sukut boʻyicha), «Telefon uchun» yoki «Ikkalasi». «Ikkalasi»
  rejimida telefon ilovalari oʻz qatorlarida boradi va «Telefon uchun» deb belgilanadi: ularning
  koʻpchiligi pultga moʻljallanmagan. Istalgan katalogdan oʻrnatilgan ilovalar har qanday tanlovda
  yangilanishda davom etadi.
- **Manbalar.** GitHub, Wy Store Library va F-Droid kataloglari telefonda ham, televizorda ham bor;
  **Sozlamalar → Ilova manbalari** da boshqariladi.

## Oʻrnatish

1. [Oxirgi relizdan](https://github.com/wyrtensi/wystore/releases/latest) `wystore-<versiya>.apk`
   faylini yuklab oling.
2. Faylni oching. Android bir marta shu manbadan oʻrnatishga ruxsat soʻraydi.
3. Birinchi ishga tushirishda qisqa sozlash ustasidan (4 qadam) oʻting — yoki uni oʻtkazib yuborib, keyinroq sozlang.
4. Keyin Wy Store oʻzini oʻzi yangilaydi — u shu repozitoriydagi relizlarni kuzatib boradi va oxirgi 3 ta versiyadan biri oʻrnatilgan boʻlsa, toʻliq APK oʻrniga faqat ZSTD delta patchini yuklab oladi.

Har bir relizda ikki asosiy fayl bor: `wystore-<versiya>.apk` va `wystore.apk`. Bu bir xil imzoli
aynan bitta yigʻma: ikkinchisi `releases/latest/download/wystore.apk` doimiy havolasi uchun kerak.
Qoʻshimcha `wystore-deltas.json`, `sigblock-*.bin` va `delta-*.zst` fayllari Wy Store tomonidan
delta oʻzini yangilash uchun ishlatiladi; ularni qoʻlda yuklab olish shart emas.

APK doimiy kalit bilan imzolangan, uning barmoq izini CI har bir nashrda chop etadi. Yuklab olingan
faylni tekshirish:

```bash
apksigner verify --print-certs wystore-<versiya>.apk
```

### Televizorga

APK’ni televizorga fayl menejeri bilan yuklab oling yoki kompyuterdan oʻrnating:

```bash
adb install wystore.apk
```

Televizorning oʻzidan oʻrnatilganda Android bir marta noma’lum ilovalarni oʻrnatishga ruxsat soʻraydi.

### Avvalgi versiyalardan 0.2.0 ga oʻtish

0.2.0 versiyasida ilova identifikatori oʻzgardi: `dev.wystore` → `app.wystore`. Android uchun bu
boshqa ilova, shuning uchun yangilanishni bir marta qoʻlda oʻrnatishga toʻgʻri keladi:

1. Eski Wy Store ilovasida: **Sozlamalar → Zaxira nusxa va koʻchirish → Eksport**, faylni saqlang.
2. Yangi APK’ni oʻrnating.
3. Yangi Wy Store ilovasida: **Sozlamalar → Zaxira nusxa va koʻchirish → Import**, shu faylni
   tanlang. Sozlamalar, qabul qilingan ilovalar va qoʻshilgan GitHub repozitoriylari koʻchiriladi.
4. Eski versiyani oʻchiring, aks holda ikkita doʻkon bir xil ilovalarni tekshiraveradi.
5. Yangi ilovaga batareya optimallashtirishidan istisno bering va birinchi yangilanishda
   yangilanishlarni uzatishni tasdiqlang: ikkala ruxsat identifikatorga bogʻlangan va koʻchmaydi.

Keyin oʻzini oʻzi yangilash avvalgidek ishlaydi.

## Yangilanishlar qanday ishlaydi

Ilova yangilanishni topish va yuklab olishni har doim oʻzi uddalaydi. Ammo uni bitta ham bosishsiz
oʻrnatish hamma joyda ham chiqavermaydi va buni aniq tushuntirish kerak, chunki yoʻlda ikkita tasdiq
bor va ular bir-biridan mustaqil.

### Birinchisi: Android tizim oʻrnatgichi

Android 12 dan boshlab tizim ilovani oʻrnatgan tomonga uni oʻz oynasisiz yangilashga ruxsat beradi.
Shartlar toʻrtta va ular butunlay bajariladi yoki bajarilmaydi:

- bu yangilanish, birinchi oʻrnatish emas;
- Wy Store shu ilovaning oʻrnatgichi sifatida qayd etilgan;
- yangilanayotgan ilova API 33 (Android 13) yoki undan yangisiga moʻljallab yigʻilgan;
- ilovaning yangilanishlari boshqa egaga tegishli emas — masalan, Google Play’ga.

Mos kelsa — tizim oynasi umuman koʻrsatilmaydi. Android 9, 10 va 11 da buni hech bir uchinchi
tomon doʻkoni, jumladan RuStore ham, qila olmaydi. Google Play istalgan versiyada qila oladi, lekin
sirni bilgani uchun emas: u tizimli imtiyozli ilova va oddiy ilovaga hech qachon berilmaydigan
`INSTALL_PACKAGES` ruxsatiga ega.

### Ikkinchisi: Google Play Protect

Agar telefonda Google xizmatlari boʻlsa, Play Protect ilgari koʻrmagan har bir APK’ni tekshiradi va
istalgan sokin oʻrnatish ustidan **oʻzining** oynasini — «ilovani tekshiruvga yuborish» —
koʻrsatadi. U bosishni qancha kerak boʻlsa shuncha kutadi; unga javob berilmaguncha oʻrnatish
boʻlmaydi.

Play Protect ilovani emas, faylni eslab qoladi: aynan oʻsha APK ikkinchi marta indamay oʻtadi.
Bundan amaliy xulosa: kam tanilgan ilovaning yangi yigʻmasi uni birinchilardan boʻlib olgan odamdan
deyarli aniq tasdiq soʻraydi, Google allaqachon koʻrgan mashhur ilova esa — yoʻq. Google xizmatlari
yoʻq telefonlarda bu qadam umuman yoʻq.

Bu mulohaza emas, qurilmada koʻrinadigan narsa. Android 16 da tekshirilgan: yangilashda tizim oynasi
bironta ham chiqmadi, Play Protect oynasi esa har bir yangi faylda chiqdi va allaqachon
tekshirilganida chiqmadi.

### Bezaksiz xulosa

- **Shizuku / Shizuku Next / Sui bilan (root’siz)** — bitta va split-APK’lar Shizuku, Shizuku Next yoki Sui xizmati orqali tizim dialogisiz jimgina oʻrnatiladi va yangilanadi. Xizmat toʻxtatilgan yoki ruxsat qaytarib olingan boʻlsa, Wy Store avtomatik ravishda standart tizim oʻrnatgichiga qaytadi.
- **Root bilan** — hammasi Android oynalarisiz oʻrnatiladi, birinchi oʻrnatish ham: oʻrnatish root huquqi bilan `pm` orqali, tizim oʻrnatgichi dialogini chetlab oʻtadi. Sukut boʻyicha root oʻchirilgan.
- **Standart tizim oʻrnatgichi orqali** — omadga qarab. Android 12+ da koʻpincha ishlaydi, lekin kafolat yoʻq: Google xizmatlari bor qurilmalarda soʻnggi soʻz Play Protect’da, u esa Google shu aniq faylni koʻrgan-koʻrmaganiga bogʻliq.

Yuklab olish esa har qanday holatda va soʻroqsiz sodir boʻladi; bosish, agar kerak boʻlsa, — bu
oʻrnatishni tasdiqlash, qaytadan yuklab olish emas.

### Zanjir sozlamalari

Uchalasi ham sukut boʻyicha yoqilgan:

| Sozlama | Nima qiladi |
|---|---|
| Yangilanishlarni darhol yuklab olish | Topilgan yangilanish oʻzi yuklana boshlaydi. Fondagi tekshiruv bunda «faqat Wi-Fi» rejimini hurmat qiladi. |
| Yuklab olingandan keyin darhol oʻrnatish | Yuklab olingani qoʻshimcha bosishsiz oʻrnatishga ketadi. |
| Soʻroqsiz yangilash | Tizim ruxsat bergan joyda undan oʻz dialogini oʻtkazib yuborishni soʻrash. |

### Shizuku

Shizuku, Shizuku Next va Sui Wy Store’ga bitta va split-APK’larni tizim oynalarisiz va root huquqisiz oʻrnatish hamda yangilash imkonini beradi. Bu usulni birinchi ishga tushirishda sozlash ustasida yoki **Sozlamalar → Oʻrnatish va yangilanishlar** boʻlimida tanlash mumkin.

- **Shizuku** usulini tanlagach, «Ruxsat berish» tugmasini bosing (Shizuku xizmati simsiz nosozliklarni tuzatish yoki adb orqali ishga tushirilgan boʻlsa).
- Oʻrnatish APK fayllarini `pm` sessiyasiga oqim orqali yozish bilan bajariladi, tugallanmagan sessiyalar avtomatik tozalanadi va oʻrnatgich sifatida Wy Store yoziladi.
- Imzo, paket nomi va APK yaxlitligining barcha tekshiruvlari toʻliq kuchda qoladi.
- Agar Shizuku xizmati ishlamayotgan, oʻchirilgan yoki ruxsat berilmagan boʻlsa, Wy Store oʻrnatishni toʻxtatmaydi, balki avtomatik ravishda standart tizim oʻrnatgichiga qaytadi.

### Root

Root shart emas va sukut boʻyicha oʻchirilgan. Yoqish uchun: **Sozlamalar → Ruxsatlar markazi →
«Root tekshirish»** (yoki **Oʻrnatish va yangilanishlar** boʻlimida). Root menejeri (Magisk,
KernelSU va boshqalar) oʻz soʻrovini koʻrsatadi — Wy Store (`app.wystore`) ga ruxsat bering.
Kartochkada «Mavjud», rad etilganda — «Berilmagan» koʻrinadi. `su` qurilmaning standart yoʻllarida
kuchaytirilgan tekshiruv bilan qidiriladi (`PATH`, `/system/bin`, `/system/xbin`, `/sbin`, `/su/bin`,
`/debug_ramdisk`, Magisk dinamik yoʻllari); root faqat `id` uid 0 ni xabar qilgandagina berilgan
hisoblanadi. KernelSU uchun alohida yoʻriqnoma bor — [KERNELSU_ROOT_RU.md](KERNELSU_ROOT_RU.md)
(rus tilida).

Almashtirgichlar sozlamalarda, «Fondagi yangilanishlar» guruhida joylashgan va faqat root berilgan
paytda ishlaydi:

| Sozlama | Nima qiladi |
|---|---|
| Jimgina root orqali oʻrnatish | Barcha manbalardan (RuStore, Wy Store Library, GitHub, F-Droid) birinchi oʻrnatishlar va yangilanishlar root huquqi bilan `pm` orqali, Android oynasisiz oʻtadi (SELinux cheklovlarida stdin oqimi va split-sessiyalarni tozalash bilan). Wy Store ilovaning oʻrnatgichi sifatida, Android 14 va undan yangisida esa yangilanishlar egasi sifatida ham qayd etiladi — xuddi dialog orqali oʻrnatilgandagidek. |
| Jimgina root orqali oʻchirish | Sukut boʻyicha oʻchirilgan. «Oʻchirib tashlash» tugmasi ilovani root orqali darhol, hech qanday tasdiqsiz oʻchiradi — ma’lumotlari bilan birga va soʻramasdan. Agar shu paytda root berilmagan boʻlsa, Android’ning odatdagi oʻchirish oynasi ochiladi. |
| Yangilanishlarni fonda yuklab olish (root) | Jadval boʻyicha fondagi tekshiruv «Topilgan yangilanishlarni darhol yuklab olish» oʻchirilgan boʻlsa ham yangilanishlarni yuklab oladi. |

Root bilan fondagi tekshiruv Wy Store yopiq paytda yangilanishni oʻzi topadi, yuklab oladi va root
orqali oʻrnatadi — bitta ham bosishsiz.

Agar root qaytarib olinsa, «Root tekshirish» «Berilmagan» ni koʻrsatadi, jimgina oʻrnatish oʻchadi va
oʻrnatish yana Android oynasiga qaytadi.

`su` qachon chaqiriladi — agar ruxsat doimiy berilmagan boʻlsa, root menejeri har safar soʻrashi
mumkin:

- «Root tekshirish» tugmasi bosilganda;
- ishga tushganda, agar jimgina oʻrnatish yoki jimgina oʻchirish yoqilgan boʻlsa;
- fondagi tekshiruvda — faqat «Topilgan yangilanishlarni darhol yuklab olish» oʻchirilgan, «Yangilanishlarni
  fonda yuklab olish (root)» esa yoqilgan boʻlsa;
- oʻrnatish va oʻchirishda, agar tegishli almashtirgich yoqilgan boʻlsa.

Katalog, qidiruv va ilova sahifalari hech qachon root soʻramaydi.

### adb orqali oʻrnatish (rootsiz)

adb bor kompyuter Wy Store’ga ilovalar roʻyxatini berishi mumkin: doʻkon ularni RuStore’dan yuklab oladi
va oʻzinikidek tekshiradi, oʻrnatishni esa kompyuterning oʻzi bajaradi — telefonda oynalarsiz va root’siz.
Ilovalarning oʻrnatgichi sifatida Wy Store qayd etiladi, ular «Ilovalar» yorligʻiga tushadi va keyin doʻkondan
yangilanib boradi. Bu telefonni sozlaydigan agentlar va skriptlar uchun qulay.

```bash
python tools/wystore_adb_install.py ru.ozon.app.android ru.nspk.mirpay
```

[ADB diagnostics](docs/adb-diagnostics.md)

Skript Wy Store’ni old planga chiqaradi, paketlarni navbatga qoʻyadi, yuklab olishni kutadi, har birini
`pm` sessiyasi orqali (`pm install-create -i app.wystore`) oʻrnatadi va Wy Store’dan oʻrnatishni
tasdiqlashni soʻraydi. Tasdiq faqat telefondagi versiya va imzo yuklab olishda tekshirilgan versiya va
imzo bilan bir xil boʻlsagina beriladi. Qaytish kodi 0 — hammasi oʻrnatildi.

Skriptsiz xuddi shuni `content://app.wystore.agent` manziliga `content call` buyruqlari bilan qilish
mumkin:

| Metod | Argument | Javob |
|---|---|---|
| `install` | `pkg1,pkg2,...` (50 tagacha) | navbat satrlarining id’lari, rad etilgan nomlar |
| `status` | vergul bilan id’lar yoki hech narsa | holat, xato, versiya va tekshirilgan APK’larga havolalar |
| `installed` | id | oʻrnatishni tasdiqlaydi: Wy Store ilovani oʻzinikidek qabul qiladi |
| `cancel` | id | yuklab olishni bekor qiladi |

Tekshirilgan APK’lar `content://app.wystore.agent/artifact/<id>/<n>` sifatida oʻqiladi, masalan
`content read --uri ... | pm install-write -S <size> <session> <n>.apk -`. Interfeys faqat adb
qobigʻiga (va root’ga) javob beradi: telefondagi boshqa ilovalar uni chaqira olmaydi.

Xiaomi’da adb orqali oʻrnatish uchun «Dasturchi parametrlari» ichida «USB orqali nosozliklarni
tuzatish (xavfsizlik sozlamalari)» bandini yoqish kerak, aks holda Android `INSTALL_FAILED_USER_RESTRICTED`
deb javob beradi.

### Yana chegaralar

- Ilovaning birinchi oʻrnatilishi har doim tasdiqlanadi — Shizuku, root rejimlari va adb orqali oʻrnatishdan tashqari.
- Boshqa doʻkon oʻrnatgan ilova tasdiq bilan yangilanadi. Uning yangilanishlarini kartochkadagi
  tugma orqali Wy Store’ga berish mumkin: ilova ustidan qayta oʻrnatiladi, bir marta tasdiq bilan,
  shundan keyin oʻrnatish egasi Wy Store boʻladi. Android 14 dan past versiyalarda ommaviy qabul qilish
  takroriy qayta oʻrnatish oynalarisiz kuzatuvni joyida yoqadi.
- Agar katalogdagi versiya oʻrnatilganidan past boʻlsa yoki ilova boshqa kalit bilan imzolangan
  boʻlsa, ustidan oʻrnatishning hech qanday iloji yoʻq — Android rad etadi. U holda ilova oʻchirib,
  qaytadan oʻrnatishni taklif qiladi; ilova ma’lumotlari bunda, odatda, yoʻqoladi.
- Google Play’dan oʻrnatilgan ilovalarga sukut boʻyicha tegilmaydi, toki bu aniq bir ilova uchun
  yoqilmaguncha; Google Play yangilanishni oʻz zimmasiga olsa, tekshiruvlar foydalanuvchining aniq
  roziligigacha toʻxtatib turiladi.

## Xavfsizlik

- Oʻrnatishdan oldin paket nomi, `versionCode`, toʻplamda aynan bitta bazaviy APK borligi va imzo
  sertifikati tekshiriladi (F-Droid uchun qoʻshimcha SHA-256 xeshi ham). Allaqachon oʻrnatilgan ilova
  uchun imzo oʻrnatilgan nusxa bilan solishtiriladi, `versionCode` esa oʻsib borishi kerak.
- Yuklamalar faqat ruxsat etilgan xostlardan boradi, qayta yoʻnaltirishlar aniq tahlil qilinadi.
- Yuklab olingan APK’lar ilovaning shaxsiy katalogida yotadi va belgilangan saqlash muddati hamda
  joy limiti boʻyicha oʻchiriladi.
- Sokin oʻrnatish (tizim, Shizuku va root) tekshiruvlarni zaiflashtirmaydi: begona imzoli APK har
  qanday rejimda rad etiladi.

Wy Store yetkazib berishni tekshiradi, ilovalar mazmunini emas. Oʻrnatilgan dastur nima qilishi —
uning ishlab chiquvchisiga savol, manba esa har bir kartochkada koʻrsatilgan.

Zaiflik topdingizmi — [SECURITY.md](SECURITY.md): nima zaiflik hisoblanadi, qayerga yozish kerak va
nega ochiq masalaga emas.

## Maxfiylik

- Na akkaunt, na roʻyxatdan oʻtish, na tizimga kirish.
- Analitika, reklama SDK’lari va krash-reporterlar yoʻq.
- Soʻrovlar faqat yoqilgan manbalarga yuboriladi: RuStore, GitHub, Wy Store Library, F-Droid repozitoriylari va fayl omborlari. Library yuqori xizmatlarining hisob ma’lumotlari klientda yoʻq; Google’ga kirish talab qilinmaydi.
- Klient oʻzini `WyStore/<versiya>` deb tanishtiradi va RuStore’ning `User-Token` ini yaratmaydi.
- Ilova saqlaydigan hamma narsa qurilmada qoladi. Zaxira nusxa sizning buyrugʻingiz bilan yaratiladi
  va siz koʻrsatgan joyga saqlanadi.

Toʻliq matn — [PRIVACY.md](PRIVACY.md) faylida.

## Ruxsatlar

| Ruxsat | Nima uchun |
|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | Kataloglar va APK’larni yuklash, «faqat Wi-Fi» rejimi uchun tarmoq turini tekshirish |
| `REQUEST_INSTALL_PACKAGES` | Yuklab olingan APK’larni oʻrnatish |
| `UPDATE_PACKAGES_WITHOUT_USER_ACTION`, `ENFORCE_UPDATE_OWNERSHIP` | Wy Store oʻzi oʻrnatgan narsalarni dialogsiz yangilash |
| `REQUEST_DELETE_PACKAGES` | Ilovani «Ilovalar» roʻyxatidan oʻchirish |
| `QUERY_ALL_PACKAGES` | Kataloglarni oʻrnatilganlari bilan solishtirish: versiyalar, holatlar, oʻrnatgichlar, yangilanishlarni qidirish |
| `POST_NOTIFICATIONS` | Topilgan yangilanishlar (sukut boʻyicha ovozsiz) va yuklash jarayoni haqida bildirishnomalar |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `RUN_USER_INITIATED_JOBS` | Tizim yarim yoʻlda oʻldirmaydigan yuklash |
| `RECEIVE_BOOT_COMPLETED` | Qayta yuklashdan keyin tekshiruvlar jadvalini tiklash |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Ixtiyoriy ravishda soʻraladi: istisnosiz fondagi tekshiruvlar jadval boʻyicha kelmaydi |

## Ma’lumot manbai va uning cheklovlari

Ilova RuStore’ning ochiq veb-endpointlarini oʻqiydi — sayt brauzerga beradigan narsaning oʻzini. Bu
qoʻllab-quvvatlanadigan klient API emas va u ogohlantirishsiz oʻzgarishi mumkin. Integratsiya
`RuStoreSource` ichida izolyatsiya qilingan, shuning uchun manba tomonidagi oʻzgarish katalogdagi
buzilgan ma’lumot sifatida emas, format xatosi sifatida namoyon boʻladi.

Bepul ilovalar qoʻllab-quvvatlanadi. Pullik ilova, ichki xaridlar va RuStore’da avtorizatsiya talab
qiladigan hamma narsa mavjud emas.

Endpointlar tahlili, HTTP 419 ning sababi va zaxira variantning xatti-harakati —
[docs/RUSTORE_API_COMPATIBILITY_RU.md](docs/RUSTORE_API_COMPATIBILITY_RU.md) faylida (rus tilida).

## Talablar

- **Android 9.0 (API 28)** yoki undan yangisi. Bu Wy Store’ning oʻz talabi; katalogdagi ilovalarga
  koʻpincha yangiroq versiya kerak boʻladi va u har birining sahifasida koʻrsatilgan — yuklab
  olishdan oldin, keyin emas. Yangiroq Android kerak boʻlgan ilovada «Oʻrnatish» ni bosish darhol
  qaysi versiya kerakligini aytadi.
- Noma’lum ilovalarni oʻrnatishga ruxsat: Android uni birinchi oʻrnatishda soʻraydi.
- Shizuku va root shart emas. Ularsiz tasdiqsiz oʻrnatish faqat yangilanishlar uchun, faqat Android 12
  va undan yangisida va faqat uni Play Protect toʻxtatmaguncha mumkin. Shizuku bilan bitta va
  split-APK’larni jimgina oʻrnatish root’siz ishlaydi. Root bilan hammasi Android oynalarisiz
  oʻrnatiladi, birinchi oʻrnatish ham, oʻchirish esa xohishga koʻra tasdiqsiz oʻtadi. Tafsilotlar —
  «Yangilanishlar qanday ishlaydi» boʻlimida.
- **Android TV va Google TV** — Android 9 va undan yangisida, aynan shu APK bilan. Televizorda
  bildirishnomalar yoʻq, oʻrnatishga tayyor narsa Asosiy sahifada koʻrsatiladi.
- Arxitektura, SDK versiyasi (`minSdk`/`maxSdk`), ekran zichligi va tillar avtomatik aniqlanadi:
  mos APK toʻplami tanlanadi.

## Savollar

**RuStore yoki Google akkaunti kerakmi?** Yoʻq. Ilova akkaunt yaratmaydi va RuStore’ga ham, Google’ga ham kirishni talab qilmaydi.

**Wy Store RuStore klientining oʻrnini bosadimi?** Bepul ilovalarni oʻrnatish va yangilash uchun —
ha. Pullik kontent va xaridlar rasmiy klientda qoladi.

**Wy Store oʻchirilsa, ilovalarga nima boʻladi?** Hech narsa: ular tizim tomonidan oʻrnatilgan va
joyida qoladi. Faqat avtomatik yangilanishlar kelmay qoʻyadi.

**Oʻrnatilgan dasturlar roʻyxatiga kirish nima uchun kerak?** Katalogda haqiqiy holatni koʻrsatish
uchun: oʻrnatilgan, yangilanish mavjud, versiya mos, qaysi doʻkon oʻrnatgan. Roʻyxat hech qayerga yuborilmaydi.

**GitHub yoki F-Droid repozitoriyimni qoʻsha olamanmi?** Ha. GitHub boʻlimida `+` tugmasini bosing va repozitoriy havolasini yoki qisqa `owner/repo` nomini kiriting (nightly teglari va yaroqli APK’si yoʻq relizlar oʻtkazib yuboriladi). F-Droid manba sozlamalarida IzzyOnDroid’ni yoqish va istalgan HTTPS `index-v2` repozitoriyini qoʻshish mumkin.

**Wy Store Library’ga Google Play ilovasini qoʻshishni qanday soʻrash mumkin?** [wystore.ru/feedback/](https://wystore.ru/feedback/) veb-formasi orqali — kirish shart emas, faqat ilova nomini yozish kifoya (Google Play havolasi ixtiyoriy). Shuningdek [hamjamiyat Telegram-suhbatiga](https://t.me/+_YytpJdDHgQ4OTYy) ham yozish mumkin.

## Yigʻish

JDK 17 yoki undan yangisi va Android SDK Platform 36 kerak.

```bash
./gradlew :app:assembleDebug
```

APK `app/build/outputs/apk/debug/app-debug.apk` da paydo boʻladi.

Testlar:

```bash
./gradlew :app:testDebugUnitTest
```

Instrumental testlar, ulangan qurilma yoki emulyator bilan:

```bash
./gradlew :app:connectedDebugAndroidTest
```

### Reliz imzosi

Imzo tekshiruvi Wy Store’ning oʻziga ham tegishli, shuning uchun mahalliy yigʻilgan yigʻma nashr
etilgan reliz bilan yangilanmaydi va aksincha: Android uchun bular boshqa-boshqa ilovalar.

Kalit yaratish (parolni `keytool` oʻzi soʻraydi, uni buyruqda yozish shart emas):

```bash
keytool -genkeypair -v -keystore outputs/wystore-release.jks -alias wystore -keyalg RSA -keysize 4096 -validity 10000
```

Imzolash ma’lumotlari repozitoriy ildizidagi `keystore.properties` faylidan (fayl `.gitignore` da,
namuna — [keystore.properties.example](keystore.properties.example)) yoki `WYSTORE_KEYSTORE`,
`WYSTORE_KEYSTORE_PASSWORD`, `WYSTORE_KEY_ALIAS`, `WYSTORE_KEY_PASSWORD` muhit oʻzgaruvchilaridan
olinadi. Toʻrttasi ham kerak: birortasi yetishmasa, release-yigʻma imzolanmagan holicha qoladi,
indamay debug-kalit bilan imzolanmaydi.

### Nashr qilish

Avval [CHANGELOG.md](CHANGELOG.md) ga yangi versiya raqami ostida yozuv, keyin teg. GitHub’dagi
reliz matni shu boʻlimdan olinadi, yozuvsiz teg esa yigʻishni yiqitadi.

```bash
git tag v<versiya> && git push origin v<versiya>
```

Relizni CI teg boʻyicha yigʻadi — [.github/workflows/release.yml](.github/workflows/release.yml).
Repozitoriy sirlarida `WYSTORE_KEYSTORE_BASE64` (base64 dagi kalit fayli),
`WYSTORE_KEYSTORE_PASSWORD`, `WYSTORE_KEY_ALIAS` va `WYSTORE_KEY_PASSWORD` yotishi kerak. Workflow
APK imzolanganini tekshiradi va imzolanmagan boʻlsa, yiqiladi.

CI sirlaridagi imzo kaliti shu repozitoriydagi workflow’ni oʻzgartira oladigan har qanday odamga
ochiq. Agar bu maqbul boʻlmasa, relizni mahalliy yigʻing va APK’ni qoʻlda yuklang.

## Loyiha tuzilmasi

| Yoʻl | U yerda nima bor |
|---|---|
| `app/src/main/java/dev/wystore/data` | Manbalar (RuStore, Library, GitHub, F-Droid), katalog, modellar, APK tekshiruvi |
| `app/src/main/java/dev/wystore/updates` | Yuklamalar navbati, tizim va Shizuku oʻrnatish, rejalashtirgichlar |
| `app/src/main/java/dev/wystore/root` | Ixtiyoriy root oʻrnatgich va `su` tekshiruvi |
| `app/src/main/java/dev/wystore/background` | Vorkerlar, bildirishnomalar va batareya siyosati |
| `app/src/main/java/dev/wystore/selfupdate` | Wy Store’ning oʻzini yangilash |
| `app/src/main/java/dev/wystore/localization` | Xato kodlarini matnga oʻgirish |
| `app/src/main/java/dev/wystore/ui` | Compose ekranlari, sozlash ustasi, Wy Hub mavzusi, umumiy komponentlar |
| `app/src/test` | Yunit-testlar, jumladan manbadan olingan HTML-fiksturalar |
| `app/src/androidTest` | Instrumental testlar |

Manbalar katalogi `dev/wystore` boʻlib qoldi: bu Java paketining `namespace` i. Android uchun ilova
identifikatori alohida beriladi va u `app.wystore` ga teng.

## Qayta aloqa, xatolar haqida xabarlar, gʻoyalar va Google Play ilovalari uchun soʻrovlar

- **Veb-forma (kirishsiz va akkauntsiz):** [wystore.ru/feedback/](https://wystore.ru/feedback/) — xatolar haqida xabar berish, yaxshilash gʻoyalari va Wy Store Library’ga ilovalar qoʻshish soʻrovlari (faqat ilova nomi kifoya, Google Play havolasi ixtiyoriy).
- **Hamjamiyat muhokamasi:** [Telegram-suhbat](https://t.me/+_YytpJdDHgQ4OTYy).
- **Masalalar trekeri:** [GitHub Issues](https://github.com/wyrtensi/wystore/issues).
- **Loyihani qoʻllab-quvvatlash:** [wystore.ru/donate/](https://wystore.ru/donate/).

Xato haqidagi xabarga hisobotni ilova qilish yordam beradi: **Sozlamalar → Ilova haqida → Diagnostika
hisoboti**. Unda Android versiyasi, qurilma modeli, Shizuku, root va ruxsatlar holati, navbat va
soʻnggi nosozliklar bor — akkauntlar, havolalar va fayl yoʻllarisiz.

## Litsenziya

MIT, [LICENSE](LICENSE) ga qarang.
