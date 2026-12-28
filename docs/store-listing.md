# Описание для публикации в сторонних магазинах

Готовые тексты и данные для карточки Wy Store 0.8.4. Копировать как есть, при необходимости
подрезая под лимиты конкретной площадки.

## Основное

| Поле | Значение |
|---|---|
| Название | Wy Store |
| Имя пакета | `app.wystore` |
| Версия | 0.8.4 (versionCode 58) |
| Минимальная версия Android | 9.0 (API 28) |
| Целевой API | 36 |
| Категория | Инструменты / Утилиты |
| Разработчик | wyrtensi |
| Сайт | https://wystore.ru |
| Каталог и FAQ | https://wystore.ru/catalog/ и https://wystore.ru/faq/ |
| Исходный код | https://github.com/wyrtensi/wystore |
| Политика конфиденциальности | https://github.com/wyrtensi/wystore/blob/main/PRIVACY.md |
| Лицензия | MIT |
| Цена | Бесплатно, без покупок внутри и без рекламы |
| Возрастной рейтинг | 12+ — приложение устанавливает стороннее ПО, содержимое которого не модерируется |

## Краткое описание (до 80 символов)

```
Российские приложения — и даже больше. Без входа, рекламы и слежки.
```

Запасные варианты, если лимит меньше:

```
RuStore, зарубежные приложения, GitHub и F-Droid — без входа и рекламы
```

```
Единый магазин Android без аккаунта, рекламы и аналитики
```

## Полное описание

```
Wy Store — российские приложения и даже больше. Это открытый магазин приложений для Android и Android TV (MIT), который объединяет четыре источника в одном каталоге — без входа в аккаунт, без рекламы и без аналитики.

ЧЕТЫРЕ ИСТОЧНИКА В ОДНОМ КАТАЛОГЕ

• RuStore: российские банки, госсервисы, маркетплейсы, доставка, транспорт и развлечения — без рекламы и без необходимости входить в аккаунт.
• Wy Store Library: популярные зарубежные приложения, недоступные в российском Google Play и RuStore (ChatGPT, Claude, Perplexity, Spotify, Netflix, Canva, DeepL, Firefox, Brave и др.), в виде оригинальных подписанных split-APK без входа в Google.
• GitHub Releases: более 122 отобранных открытых приложений по категориям плюс кнопка «+» для добавления любого публичного репозитория (URL или owner/repo).
• F-Droid и IzzyOnDroid: поддержка индекса index-v2, готовый пресет IzzyOnDroid и произвольные HTTPS-репозитории с проверкой SHA-256.

ОСОБЕННОСТИ

• Экономичные дельта-обновления ZSTD: скачиваются только сами изменения вместо перекачивания всего приложения целиком (работает для RuStore, Wy Store Library и самообновления самого Wy Store в окне из 3 последних стабильных версий), с автоматическим откатом к полному APK.
• Три способа установки: системный установщик Android, Shizuku / Shizuku Next / Sui для тихой установки одиночных и split-APK без root, либо Root по желанию (Magisk, KernelSU и другие менеджеры).
• Мастер первой установки: 4 шага настройки с принятием уже установленных приложений из RuStore на месте (без удаления и потери данных) и выбором стартовых приложений.
• Умная вкладка «Приложения»: определяет магазины и установщики, показывает статус обновлений, фильтрацию и сортировку, блок «Обновлено за последние 24 часа» и массовые действия.
• Оформление Wy Hub на телефоне и телевизоре: светлая, графитовая тёмная и системная темы, шрифт Manrope, 9 цветов акцента или Material You (Android 12+), студия масштаба и плотности.
• Android TV и Google TV: тот же APK с интерфейсом под пульт, голосовым поиском и отдельным выбором каталога (для телевизора, для телефона или оба).
• Резервная копия настроек, принятых приложений и добавленных репозиториев в один JSON-файл, режим «только Wi-Fi» и тихие уведомления об обновлениях по умолчанию.
• Надёжные фоновые проверки, в том числе в рабочем профиле / Shelter, и установка без окон через adb с компьютера.
• Девять языков интерфейса.

ПРОВЕРКА ПЕРЕД УСТАНОВКОЙ

Перед передачей в установщик сверяются имя пакета, versionCode, комплектность набора split-APK и сертификат подписи (а для F-Droid — ещё и хэш SHA-256). Для уже установленного приложения подпись должна совпадать с установленной копией, а версия — расти. Несовпадение останавливает установку с понятным объяснением причины.

БЕЗ ВХОДА И БЕЗ СЛЕЖКИ

У приложения нет аккаунтов, собственного бэкенда, рекламных SDK, аналитики и краш-репортёров. Запросы идут напрямую к включённым источникам. Всё, что Wy Store хранит, остаётся на устройстве.

ВАЖНО О ВЕБ-ВИТРИНЕ

На сайте wystore.ru/catalog/ показана неполная витрина каталога: часть приложений и категорий скрыта из публичного веб-списка из-за региональных ограничений и законодательных требований. Полный актуальный список доступен непосредственно в приложении Wy Store и в открытых репозиториях.

ЧЕГО НЕТ

• Платных приложений и покупок внутри — только бесплатное.
• Обхода оплаты, лицензий или DRM.

Wy Store — независимый проект с открытым исходным кодом (MIT). Wy Store использует каталог и серверы RuStore, но разрабатывается независимо от его команды и не является официальным клиентом RuStore. Приложение проверяет доставку файлов, но не модерирует содержимое сторонних программ.

Сайт: https://wystore.ru
Исходный код и релизы: https://github.com/wyrtensi/wystore
```

## Что нового (0.8.2)

```
• ZSTD дельта-патчинг для самообновления Wy Store (окно из 3 последних стабильных версий) с проверкой SHA-256, подписи и автоматическим откатом к полному APK.
• Сворачиваемый список «Обновлено за последние 24 часа» во вкладке «Обновления» с версией, источником и временем обновления на всех 9 языках.
• Тихая пакетная установка уже скачанных обновлений через Root с безопасным откатом к Shizuku и системному диалогу Android.
• Исправлено зависание очереди пакетной тихой установки через Shizuku на готовых обновлениях.
• Устранён повтор устаревшего уведомления о прошлой проверке обновлений при перезапуске приложения.
```

## Теги

```
магазин приложений, каталог приложений, RuStore, Wy Store Library, GitHub Releases, F-Droid, IzzyOnDroid, APK, дельта-обновления, ZSTD, Shizuku, Android TV, без рекламы, без регистрации, открытый исходный код, российские приложения
```

## Скриншоты

Лежат в `docs/screenshots/store/`. PNG без альфа-канала (24 бита), 1320 × 2712 — без обрезки
строки состояния, с полями по бокам под цвет экрана. Тот же набор на английском — в
`docs/screenshots/store/en/`, с теми же именами файлов.

| Файл | Что на экране |
|---|---|
| `01-home.png` | Главная: поиск, статус обновлений, разделы, подборка с GitHub |
| `02-categories.png` | Все разделы каталога |
| `03-search.png` | Поиск по каталогу |
| `04-app-page.png` | Карточка приложения: версия, размер, требуемый Android, отпечаток подписи |
| `05-github.png` | Подборка проектов с GitHub |
| `06-updates.png` | Обновления: ход проверки, готовые к установке и принятые приложения |
| `07-library.png` | Приложения: установленное на телефоне, принятые и не принятые |
| `08-settings.png` | Настройки |

Экрана с отзывами в наборе нет намеренно: он целиком состоит из оценок и попадает под запрет
показывать в скриншотах информацию о рейтинге. Карточка приложения выбрана такая, у которой в
галерее обычные снимки интерфейса, а не рекламные баннеры с кешбэком.

## Баннер

`docs/banner-1024x500.png` — 1024 × 500, PNG без альфа-канала. Английский вариант:
`docs/banner-en-1024x500.png`. Исходные баннеры 1280 × 440 остались для README.

## Файлы релиза

APK: `wystore-0.8.4.apk` (и постоянная ссылка `wystore.apk`), подписаны тем же ключом, что и все
релизы на GitHub — отпечаток сертификата SHA-256
`33dcb50061a08190f68bbee2d743be38ad4f7307d98dc18dd7e76719c815a258`. Дополнительные файлы
`wystore-deltas.json`, `sigblock-*.bin` и `delta-*.zst` нужны клиенту для экономичного
дельта-самообновления.

---

# Store listing (English)

## Core metadata

| Field | Value |
|---|---|
| Name | Wy Store |
| Package name | `app.wystore` |
| Version | 0.8.4 (versionCode 58) |
| Minimum Android | 9.0 (API 28) |
| Target API | 36 |
| Category | Tools / Utilities |
| Developer | wyrtensi |
| Website | https://wystore.ru/en/ |
| Catalog & FAQ | https://wystore.ru/en/catalog/ and https://wystore.ru/en/faq/ |
| Source code | https://github.com/wyrtensi/wystore |
| Privacy policy | https://github.com/wyrtensi/wystore/blob/main/PRIVACY.md |
| Licence | MIT |
| Price | Free, no in-app purchases, no ads |
| Age rating | 12+ — installs third-party software whose content is not moderated |

## Short description (up to 80 characters)

```
Russian apps — and even more. Zero login, zero ads, zero telemetry.
```

## Full description

```
Wy Store — Russian apps, and even more. An open-source (MIT) app store for Android and Android TV that combines four sources in one catalogue — with zero login, zero ads, and zero telemetry.

FOUR SOURCES IN ONE CATALOGUE

• RuStore: Russian banks, public services, marketplaces, delivery, transport, and entertainment — without RuStore's ads or account requirement.
• Wy Store Library: popular international apps unavailable in Russian Google Play and RuStore (ChatGPT, Claude, Perplexity, Spotify, Netflix, Canva, DeepL, Firefox, Brave, and more), delivered as unmodified publisher-signed split APKs with no Google login.
• GitHub Releases: 122+ curated open-source apps across categories plus a quick "+" button to add any public repository (URL or owner/repo).
• F-Droid & IzzyOnDroid: index-v2 support, toggleable IzzyOnDroid preset, and custom HTTPS repositories with SHA-256 verification.

HIGHLIGHTS

• ZSTD delta updates: downloads only the actual update changes instead of re-downloading the entire app for RuStore, Wy Store Library, and Wy Store self-updates (3-release window), with automatic fallback to full APKs.
• Three install modes: standard Android system installer, Shizuku / Shizuku Next / Sui for silent single and split-APK installs without root, or optional Root (Magisk, KernelSU, and others).
• 4-step first-install setup wizard: adopt existing RuStore apps in place without data loss and pick starter apps by category.
• Smart Apps tab: detects installed stores and installers, offers compact sorting and filters, a collapsible "Updated in the last 24 hours" list, and bulk actions.
• Wy Hub design on phone and TV: light, graphite dark, and system themes, Manrope typeface, 9 accent colours or Material You (Android 12+), plus a Scale & Density studio.
• Android TV and Google TV: the same APK with a remote-friendly UI, voice search, and TV/phone/both catalogue selection.
• Single-file JSON backup, Wi-Fi-only background downloads, silent-by-default update notifications, reliable Work Profile / Shelter scheduling, and dialog-free adb installs.
• Nine interface languages.

VERIFICATION BEFORE INSTALL

Before reaching the installer, package name, versionCode, split-APK completeness, and signing certificate (plus SHA-256 for F-Droid) are verified. For already installed apps, signatures must match and versionCode must increase.

ZERO LOGIN AND ZERO TRACKING

No accounts, no private backend, no ad SDKs, no analytics, and no crash reporters. Requests go straight to enabled sources. Everything Wy Store stores stays on the device.

WEB CATALOGUE NOTE

The public web catalogue at wystore.ru/en/catalog/ is an abridged showcase rather than the full directory: some apps and categories are omitted on the website due to regional regulatory restrictions. The full live index is available inside the Wy Store app and open repositories.

WHAT IT DOES NOT DO

• No paid apps or in-app purchases — free apps only.
• No payment, licence, or DRM circumvention.

Wy Store is an independent open-source project (MIT). It uses RuStore's catalogue and servers, but is developed independently of the RuStore team and is not an official RuStore client. The app verifies file delivery rather than moderating third-party app internals.

Website: https://wystore.ru/en/
Source code and releases: https://github.com/wyrtensi/wystore
```

## What's new (0.8.2)

```
• ZSTD delta patching for Wy Store self-updates (3-release window) with SHA-256, signature verification, and transparent full-APK fallback.
• Collapsible "Updated in the last 24 hours" list on the Updates tab showing version, source, and timestamp in all 9 languages.
• Silent batch installation of already-downloaded updates via Root with safe fallback to Shizuku and the Android system dialog.
• Fixed a stall in Shizuku batch silent installation for ready-to-install updates.
• Prevented stale previous update-check snackbars from reappearing after app restart.
```
