# Дорожная карта Wy Store

Этот документ описывает 11 предложений по развитию Wy Store, готовых к поэтапной проработке и реализации. Каждая спецификация привязана к текущей архитектуре проекта (`app/src/main/java/dev/wystore/`), учитывает поддержку телефона и Android TV, а также ограничения безопасности и локализации (9 языков интерфейса).

**Обозначения объёма работ:**
- **S** (Small) — точечное изменение на 1–3 дня: минимум новых сущностей и миграций.
- **M** (Medium) — самостоятельная фича на 4–7 дней: затрагивает модель данных, фоновые задачи и несколько экранов.
- **L** (Large) — крупная подсистема от 1–2 недель: требует отдельной инфраструктуры, внешних маршрутов или сквозного UI-сценария.

Все пункты ниже находятся в статусе **запланировано (черновик спецификации)**.

## Сводная таблица

| № | Функция | Приоритет | Объём | Основные области |
|---|---|---|---|---|
| 1 | Системные Deep Links и «Поделиться в Wy Store» | Высокий | S | `AndroidManifest.xml`, `MainActivity.kt`, `StoreViewModel.kt` |
| 2 | «Пропустить эту версию» (Skip version) | Высокий | S | `Models.kt`, `StoreRepository.kt`, `UpdateCheckWorker.kt`, `UpdatesScreen.kt` |
| 3 | Ярлыки лаунчера (`App Shortcuts`) и виджет обновлений | Высокий | M | `ShortcutManagerCompat`, `AppWidgetProvider`, `LauncherIconPolicy.kt` |
| 4 | «Переезд на новый телефон» поверх бэкапа | Высокий | M | `BackupSettingsSection.kt`, `StoreRepository.kt`, `StoreViewModel.kt` |
| 5 | Установщик локальных `.apk` / `.apks` / `.xapk` / `.apkm` и экспорт установленных APK | Средний | L | `InstallSessionWriter.kt`, `SigningVerifier.kt`, `ShizukuInstaller.kt`, `RootInstaller.kt` |
| 6 | Выбор ветки (Pre-release), закрепление варианта APK для GitHub и импорт из Obtainium | Высокий | M | `GitHubReleasePolicy.kt`, `GitHubAssetChoice.kt`, `GitHubRepositoryParser` |
| 7 | Раздел «Новинки каталога» на Главной | Средний | S | `LibraryModels.kt`, `GitHubCatalog.kt`, `HomeScreen.kt`, `HomeViewModel.kt` |
| 8 | Прозрачность разрешений и AntiFeatures в карточке приложения | Средний | M | `FDroidIndexParser.kt`, `FDroidModels.kt`, `CommonUi.kt`, `TvDetailsScreen.kt` |
| 9 | Настройка прокси (HTTP / SOCKS5) на уровне приложения | Средний | M | `HttpClients.kt`, `SecureArtifactDownloader.kt`, `SettingsScreen.kt` |
| 10 | Закладки («Отложенные / Избранное») | Средний | S | `StoreRepository.kt`, `Models.kt`, `LibraryScreen.kt` |
| 11 | Универсальные веб-ссылки `wystore.ru/app/<package>` и Android App Links | Низкий | L | `docs/.well-known/assetlinks.json`, `AppSourceLinks.kt`, `AndroidManifest.xml` |

---

## Группировка по приоритетам

- **Высокий приоритет:** № 1 (S), № 2 (S), № 3 (M), № 4 (M), № 6 (M). Дают максимальный повседневный эффект поверх уже существующей инфраструктуры приложения.
- **Средний приоритет:** № 7 (S), № 10 (S), № 8 (M), № 9 (M), № 5 (L). Расширяют удобство каталога, прозрачность безопасности и поддержку нестандартных сценариев установки и сети.
- **Низкий приоритет:** № 11 (L). Требует координации между клиентским приложением и статическим сайтом `wystore.ru`.

---

## 1. Системные Deep Links и «Поделиться в Wy Store»

**Приоритет и оценка объёма:** Высокий / **S**

**Зачем пользователю**
Позволяет открывать ссылки на приложения из браузера, мессенджеров и других магазинов прямо в карточке Wy Store вместо ручного копирования имени пакета в поиск. Поддержка `fdroidrepos://` и меню «Поделиться» упрощает добавление F-Droid-репозиториев и GitHub-проектов в одно касание.

**Техническая концепция и точки интеграции**
- **`app/src/main/AndroidManifest.xml`**: добавить `<intent-filter>` на `MainActivity` (он всегда остаётся `enabled="true"` и `exported="true"`, независимо от активного `<activity-alias>` акцента):
  - `ACTION_VIEW` с `BROWSABLE` и `DEFAULT` для схем и путей:
    - `market://details` (параметр `id`);
    - `https://www.rustore.ru/catalog/app/*`;
    - `https://play.google.com/store/apps/details` (параметр `id`);
    - `fdroidrepos://*` (необязательный query-параметр `fingerprint`).
  - `ACTION_SEND` с `mimeType="text/plain"` для отправки ссылок на репозитории GitHub и страниц магазинов из системного меню «Поделиться».
- **`app/src/main/java/dev/wystore/MainActivity.kt`**: расширить обработку входящего `Intent` (рядом с `handleNotificationDeepLink` в `onCreate` и `onNewIntent`) отдельным роутером, например `ExternalLinkRouter` (pure Kotlin для юнит-тестов). Убедиться, что при пересоздании Activity из-за смены стартовой локали (`recreatingForLocale`) ссылка не теряется и не выполняется дважды.
- **`app/src/main/java/dev/wystore/StoreViewModel.kt`**:
  - Для `market://`, `play.google.com` и `rustore.ru`: валидировать имя пакета через `PackageNameValidator.requireValid`, затем вызывать `openDetailsFromSource(packageName, preferred)` (для `rustore.ru` — приоритет `ManagedSource.RUSTORE`, для `market://` / `play.google.com` — поиск по всем включённым источникам, включая `ManagedSource.WY_STORE`).
  - Для `fdroidrepos://`: переиспользовать `FDroidRepositories.createCustom(...)` и `FDroidRepositoryUrlPolicy.normalizeAndValidate(...)` из `data/fdroid/FDroidRepositoryConfig.kt`, показывать диалог подтверждения с именем, базовым HTTPS-URL и SHA-256 fingerprint, после подтверждения вызывать `addFDroidRepository(...)`.
  - Для `ACTION_SEND` с текстом: извлекать первый URL, парсить через `GitHubRepositoryParser.parseOrNull(...)` (`data/GitHubReleaseSource.kt`), проверять через `ReservedGitHubRepository.error(...)` и открывать диалог подтверждения добавления репозитория или страницу приложения `openGitHubApp(...)` / `openAppPage(...)`.
- **`app/src/main/java/dev/wystore/ui/navigation/WyStoreDestination.kt`**: при необходимости передавать начальный контекст источника без поломки существующего `fromRoute` / `Saver`.

**Безопасность, приватность и граничные случаи**
- Никогда не добавлять репозиторий и не запускать скачивание/установку автоматически по внешнему `Intent`: только переход на карточку или диалог подтверждения с явным показом домена/репозитория/отпечатка.
- Проверять все имена пакетов через `PackageNameValidator.requireValid`; отбрасывать строки с управляющими символами, пробелами и path traversal.
- Для `fdroidrepos://` сохранять запрет на HTTP, встроенные учётные данные (`userInfo`) и некорректные сегменты пути, уже реализованные в `FDroidRepositoryUrlPolicy`.
- В `ACTION_SEND` обрабатывать только `EXTRA_TEXT` ограниченной длины (например, до 4 КБ), без сетевых запросов по произвольным ссылкам до явного действия пользователя.
- Учесть Android 12+ App Links: не устанавливать `android:autoVerify="true"` на чужие домены (`rustore.ru`, `play.google.com`) — система сама покажет выбор приложения или «Открывать по умолчанию».

**Критерии готовности и план тестирования**
- Ссылки `market://details?id=...`, `https://www.rustore.ru/catalog/app/...`, `https://play.google.com/store/apps/details?id=...` открывают нужную карточку и при холодном, и при тёплом запуске.
- `fdroidrepos://...` с валидным и невалидным `?fingerprint=...` открывает диалог добавления или корректно показывает ошибку валидации.
- Отправка `https://github.com/owner/repo/releases/tag/v1.0` через системное «Поделиться» распознаётся через `GitHubRepositoryParser` и предлагает открыть или сохранить репозиторий.
- Юнит-тесты для `ExternalLinkRouter`: все поддерживаемые форматы, битые URI, `userInfo`, невалидные `packageName`, `ReservedGitHubRepository`, обрезка хвостовой пунктуации в тексте из `ACTION_SEND`.
- Ручная проверка через `adb shell am start -a android.intent.action.VIEW -d "..."` на телефоне и Android TV.

---

## 2. «Пропустить эту версию» (Skip version)

**Приоритет и оценка объёма:** Высокий / **S**

**Зачем пользователю**
Если конкретный релиз приложения вышел с багом, пользователь может скрыть именно эту сборку, не отключая автообновление целиком. Как только разработчик выпустит более новую версию (`versionCode` выше пропущенного), Wy Store автоматически снова предложит обновление.

**Техническая концепция и точки интеграции**
- **`app/src/main/java/dev/wystore/data/Models.kt`**: добавить опциональное поле `val skippedVersionCode: Long? = null` в `ManagedApp`. Поскольку `ManagedApp` сериализуется в JSON через Gson, отсутствие поля в старых записях и бэкапах корректно читается как `null`.
- **`app/src/main/java/dev/wystore/data/StoreRepository.kt`**: добавить методы `skipVersion(packageName: String, versionCode: Long)` и `clearSkippedVersion(packageName: String)` поверх существующего `updateManaged(...)` (под `MANAGED_LOCK`), чтобы изменения не затирались параллельным сканированием или обновлением метаданных. Сбрасывать `skippedVersionCode` в `null` при смене источника (`sourceRevision`) или при успешной установке версии выше пропущенной.
- **`app/src/main/java/dev/wystore/background/UpdateCheckWorker.kt`**:
  - Проверять `managed.skippedVersionCode` рядом с существующей проверкой `CatalogVersionSkipStore` (`updates/CatalogVersionSkipPolicy.kt`), но разделять их семантически: `CatalogVersionSkipStore` запоминает сломанные метаданные каталога/downgrade, а `skippedVersionCode` отражает явный выбор пользователя.
  - Если `candidateVersionCode <= managed.skippedVersionCode`, не ставить обновление в очередь загрузки и не отправлять уведомление; при `candidateVersionCode > managed.skippedVersionCode` — автоматически сбрасывать `skippedVersionCode` и обрабатывать обновление как обычно.
- **`app/src/main/java/dev/wystore/ui/updates/UpdatesScreen.kt`**: в меню действий строки готового или найденного обновления (`PendingUpdateRow` и строки очереди) добавить действие «Пропустить эту версию». При выборе — удалять/отменять ожидающий артефакт для этой версии и пересчитывать счётчик обновлений.
- **`app/src/main/java/dev/wystore/ui/details/AppDetailsScreen.kt`** (и `ui/tv/TvDetailsScreen.kt` для Android TV): отображать компактную плашку, если для приложения пропущена конкретная версия, с кнопкой «Вернуть уведомления об этой версии» (`clearSkippedVersion`).
- **`app/src/main/java/dev/wystore/ui/library/LibraryScreen.kt`**: при желании — визуальная метка/фильтр для приложений с пропущенной версией, чтобы пользователь не забыл о своём выборе.

**Безопасность, приватность и граничные случаи**
- Для самого Wy Store (самообновление через `SelfUpdateChecker.kt`) механизм не применяется через `ManagedApp`, так как `StoreRepository` исключает собственный пакет из реестра `managed_apps`.
- Если пользователь вручную нажимает «Установить» в карточке приложения на пропущенной версии, действие должно срабатывать и сбрасывать `skippedVersionCode`.
- Для GitHub-приложений без предсказуемого `versionCode` (до скачивания APK) опираться на `githubReleaseId` или `versionName` — либо явно документировать, что пропуск версии для GitHub сравнивает ID релиза, чтобы не пропустить пересобранный релиз с новым ID.
- Экспорт/импорт `wystore_backup.json` (`WyStoreBackup`) автоматически сохранит `skippedVersionCode` вместе с `managedApps`.

**Критерии готовности и план тестирования**
- Нажатие «Пропустить эту версию» убирает обновление из вкладки «Обновления», удаляет лишний скачанный файл (если ещё не установлен) и подавляет уведомление при следующей фоновой проверке.
- При появлении версии с более высоким `versionCode` пропуск сбрасывается автоматически.
- На карточке приложения отображается статус пропущенной версии и работает отмена пропуска.
- Юнит-тесты политики (pure Kotlin) на случаи: `null`, равенство, меньший и больший `versionCode`, смена источника, ручная установка, обратная совместимость со старым JSON без поля `skippedVersionCode`.

---

## 3. Ярлыки лаунчера (`App Shortcuts`) и виджет обновлений

**Приоритет и оценка объёма:** Высокий / **M**

**Зачем пользователю**
Долгое нажатие на иконку Wy Store на рабочем столе даёт быстрый доступ к поиску, списку обновлений и запуску проверки прямо с лаунчера. Минималистичный виджет Wy Hub показывает число доступных обновлений без открытия приложения и позволяет обновить статус одним нажатием.

**Техническая концепция и точки интеграции**
- **Ярлыки лаунчера (`ShortcutManagerCompat`)**:
  - Важная особенность Wy Store: в `AndroidManifest.xml` объявлены 9 `<activity-alias>` для смены цвета иконки (`LauncherOrange`, `LauncherRed`, ..., `LauncherAmber`), которые переключает `LauncherIconSwitcher` (`settings/LauncherIconPolicy.kt`). Поэтому статический `<meta-data android:name="android.app.shortcuts">` нужно либо дублировать на все 9 алиасов, либо управлять динамическими ярлыками через `ShortcutManagerCompat.setDynamicShortcuts(...)`, обновляя `Intent` и иконку при смене акцента в `LauncherIconSwitcher.sync(...)`. Динамический подход предпочтительнее: он также позволяет автоматически привязывать цвет иконок ярлыков к `AccentPreset`.
  - Набор ярлыков (3 штуки):
    1. **Поиск** — открывает `WyStoreDestination.Search`.
    2. **Обновления** — открывает `WyStoreDestination.Updates` (при наличии ожидающих обновлений в `shortLabel`/подсказке можно отображать счётчик).
    3. **Проверить сейчас** — запускает одноразовую проверку через `UpdateWorkScheduler` и открывает `Updates`.
  - Передавать явный `Intent` на `MainActivity` (с собственным `action` и `extra_destination`, по аналогии с `NotificationIntentFactory.kt`).
- **Виджет обновлений (`AppWidgetProvider`)**:
  - Новый пакет `app/src/main/java/dev/wystore/widget/`: `UpdatesWidgetProvider.kt` (на базе `AppWidgetProvider` + `RemoteViews` — минимальный вес APK и стабильная работа на всех лаунчерах, включая Android 9+, без обязательной зависимости от Glance, либо Glance при обосновании веса).
  - Разметка `res/layout/widget_updates_small.xml` (2x1) и `res/layout/widget_updates_compact.xml` (1x1 бейдж) в стиле Wy Hub: скруглённая карточка, счётчик ожидающих обновлений (`PendingUpdateCatalog` / `UpdateQueueDao`), дата последней проверки (`StoreRepository.lastUpdateCheck`), кнопка быстрого обновления (broadcast `ACTION_REFRESH`, ставящий задачу в `UpdateWorkScheduler`) и переход в `Updates` по клику на карточку.
  - Регистрация `<receiver>` и `res/xml/widget_updates_info.xml` в `AndroidManifest.xml`.
  - Палитра и тема: пересчитывать цвета фона/текста/акцента при обновлении виджета на основе `StoreSettings.accent`, `StoreSettings.themeMode` и `StoreSettings.dynamicColorEnabled` (с поддержкой `ThemePolicy.isDark`).
  - Точки триггера обновления виджета: окончание `UpdateCheckWorker`, изменения очереди в `QueueCoordinator` / `StoreViewModel`, сохранение настроек темы/акцента в `SettingsRepository`, `PackageChangedReceiver`.

**Безопасность, приватность и граничные случаи**
- Не регистрировать виджет и динамические ярлыки, если профиль запущен в режиме без поддержки лаунчера, а на Android TV (`DeviceProfile`) ограничить/скрыть нерелевантные вызовы, если `ShortcutManager` недоступен.
- При переключении `<activity-alias>` в `LauncherIconSwitcher.sync(...)` убедиться, что закреплённые (pinned) ярлыки не пропадают — существующее правило «сначала включить новый алиас, потом отключить старый» остаётся критически важным.
- Все `PendingIntent` создавать с `PendingIntent.FLAG_IMMUTABLE`.
- Не запускать сетевые запросы напрямую из `onReceive` виджета — только делегировать `WorkManager` через `UpdateWorkScheduler` с соблюдением `wifiOnly`, quiet hours и ограничений батареи (для ручного нажатия на кнопку Refresh — явно инициированная проверка).
- Не показывать на экране блокировки или в виджете чувствительные списки установленных приложений: только агрегированный счётчик обновлений и время последней проверки.

**Критерии готовности и план тестирования**
- При долгом нажатии на иконку Wy Store отображаются 3 локализованных ярлыка; каждый открывает нужный экран или запускает проверку.
- После смены цвета акцента ярлыки и виджет не ломаются и перенимают новый цвет.
- Виджет корректно отображается в светлой и графитовой тёмной темах, показывает актуальный счётчик (0 — «Всё обновлено», N — число готовых/найденных обновлений) и реагирует на кнопку обновления.
- Юнит-тесты формирования состояния виджета (количество обновлений, форматирование времени, палитра под `AccentPreset` и `ThemeMode`).
- Ручная проверка на Pixel Launcher / One UI Home (с переключением `LauncherOrange` -> `LauncherBlue` и обратно).

---

## 4. «Переезд на новый телефон» поверх бэкапа

**Приоритет и оценка объёма:** Высокий / **M**

**Зачем пользователю**
При смене устройства или сбросе телефона пользователь импортирует `wystore_backup.json` и хочет не просто восстановить настройки и список репозиториев, а быстро доустановить отсутствующие приложения из их прежних источников (RuStore, Wy Store Library, GitHub, F-Droid) одним пакетным действием.

**Техническая концепция и точки интеграции**
- **`app/src/main/java/dev/wystore/data/Models.kt`**: расширить `BackupRestoreSummary` списком `missingApps: List<ManagedApp> = emptyList()` (или отдельным объектом `RestoreMigrationPlan`, чтобы сохранить обратную совместимость существующих вызовов).
- **`app/src/main/java/dev/wystore/data/StoreRepository.kt`**: в `restoreBackup(backup: WyStoreBackup, merge: Boolean)` (или отдельном методе `findMissingManagedApps(installedPackages: Set<String>)`) после восстановления `managedApps` сверять их с `installedApps()` (свежий скан без собственного пакета `context.packageName` и с учётом `InstalledPackageLookup`). Исключать приложения, для которых источник сейчас выключен (с показом подсказки включить источник) или отсутствует `githubRepository` у GitHub-записи.
- **`app/src/main/java/dev/wystore/ui/settings/BackupSettingsSection.kt`**: после успешного импорта JSON-файла (через `OpenDocument` или текстовый диалог), если `missingApps` не пуст, показывать баннер/диалог «Найдено N неустановленных приложений из резервной копии — перейти к установке?».
- **Новый экран / модальный чеклист** `app/src/main/java/dev/wystore/ui/settings/MigrationChecklistScreen.kt` (или шаг в `ui/onboarding/OnboardingScreen.kt` для сценария нового устройства):
  - Группировка по источникам (`ManagedSource.RUSTORE`, `WY_STORE`, `GITHUB`, `FDROID`), отображение названия (`label`), имени пакета, иконки (при доступности метаданных) и источника.
  - Чекбоксы на каждое приложение (по умолчанию выбраны все с включённым источником), кнопки «Выбрать все» / «Снять все», индикатор общего статуса (если `wifiOnly` включён и сейчас мобильная сеть — предупреждение).
  - Кнопка «Установить выбранные (N)»: по очереди добавляет выбранные приложения в существующую очередь через `QueueCoordinator` / `StoreViewModel` (`requestInstall` / пакетное постановка в очередь) с отображением прогресса во вкладке «Обновления».
- **Поддержка Android TV**: адаптировать чеклист с D-pad фокусом или использовать упрощённый диалог подтверждения поверх `TvSettings`.

**Безопасность, приватность и граничные случаи**
- Обязательно сохранять `ReservedGitHubRepository.requireAllowedManaged(...)` и существующее исключение `deviceType` / `onboardingCompleted` при восстановлении бэкапа.
- Для приложений, у которых в бэкапе сохранены `pinnedDigests`, сверять подпись скачанного APK с сохранённым отпечатком перед установкой и предупреждать пользователя, если подпись изменилась.
- Не запускать массовую загрузку сразу после импорта бэкапа — только после явного подтверждения пользователем на экране чеклиста.
- Учитывать ограничения места на диске (`artifactStorageLimitMb`) и тарифицируемую сеть (`MeteredDownloads`).
- Если часть приложений из бэкапа больше не найдена в источнике (404 / удалено) или несовместима по ABI/SDK (`AndroidSdkCompatibility`, `LibraryVariantPolicy`), не ломать всю пачку — помечать такие строки причиной ошибки и продолжать установку остальных.
- Учесть ограничение Binder на Android 17 при чтении большого списка установленных пакетов (использовать существующий безопасный путь в `StoreRepository`).

**Критерии готовности и план тестирования**
- Импорт `wystore_backup.json` с 5 управляемыми приложениями, из которых на устройстве нет 3, предлагает открыть чеклист ровно из 3 приложений с указанием их источников.
- Снятие галочек исключает приложения из очереди; оставшиеся ставятся в очередь и проходят стандартную проверку подписи (`SigningVerifier`) и установку (Standard / Shizuku / Root).
- При отсутствии сети или отключённом источнике чеклист не падает и объясняет причину.
- Юнит-тесты на вычисление `missingApps` (установленные vs отсутствующие, дубликаты, собственный пакет, выключенный источник, отсутствие `githubRepository`, проверка смены подписи).

---

## 5. Установщик локальных `.apk` / `.apks` / `.xapk` / `.apkm` и экспорт установленных APK

**Приоритет и оценка объёма:** Средний / **L**

**Зачем пользователю**
Позволяет устанавливать скачанные вручную пакеты и split-бандлы прямо через Wy Store с единой проверкой подписи и поддержкой Shizuku/Root (без необходимости держать отдельный Split APK Installer). Экспорт установленных APK (включая split-комплекты) даёт возможность сохранить рабочую версию приложения перед рискованным обновлением.

**Техническая концепция и точки интеграции**
- **Приём локальных файлов (`ACTION_VIEW`)**:
  - В `AndroidManifest.xml` добавить отдельный `<intent-filter>` (или специализированную `LocalInstallActivity` / роутинг в `MainActivity`) для `ACTION_VIEW` с `content://` (и `file://` для совместимости) по MIME-типам `application/vnd.android.package-archive`, `application/octet-stream` / `application/zip` с расширениями `.apk`, `.apks`, `.xapk`, `.apkm`.
  - Новый модуль `app/src/main/java/dev/wystore/data/local/LocalPackageExtractor.kt` (на базе потокового `ZipInputStream`):
    - `.apk` — копирование в изолированный временный каталог `cacheDir/local_install/<uuid>/`.
    - `.apks` — извлечение всех `.apk` (опционально с разбором `toc.pb` / `info.json`, если присутствуют).
    - `.xapk` — извлечение `.apk` по `manifest.json` (учёт `split_apks` и предупреждение о наличии `.obb`, если они не поддерживаются автоматически).
    - `.apkm` — извлечение `.apk` с фильтрацией по ABI/плотности/локали устройства (по аналогии с `LibraryVariantPolicy` / `LibraryDeviceSpec`).
  - Повторное использование ядра Wy Store:
    - Проверка имени пакета, `versionCode`, целостности набора сплитов и сертификатов через `SigningVerifier.verifyArtifacts(...)` (`data/SigningVerifier.kt`).
    - Экран подтверждения с названием, пакетом, версией, списком сплитов, размером, сравнением подписи с уже установленной версией (если есть) и выбором способа установки.
    - Установка через существующие `InstallSessionWriter.kt` (системный установщик), `ShizukuInstaller.kt` (тихая установка через Shizuku) и `RootInstaller.kt` (сессионная root-установка).
- **Экспорт установленных APK**:
  - Новый помощник `app/src/main/java/dev/wystore/data/ApkExporter.kt`: для выбранного `packageName` читает `ApplicationInfo.sourceDir` и `splitSourceDirs` (через `PackageManager`).
    - Если split-частей нет — сохраняет одиночный `<packageName>-<versionName>.apk`.
    - Если есть `splitSourceDirs` — упаковывает `base.apk` + все split-APK + минимальный `info.json` в архив `<packageName>-<versionName>.apks`.
  - Запись через SAF (`ActivityResultContracts.CreateDocument`), чтобы не требовать широких разрешений на хранилище; при отсутствии DocumentsUI (некоторые ТВ-приставки) — показывать честное сообщение или сохранять в доступный каталог приложения с предложением «Поделиться».
  - Точки входа в UI: действие «Экспортировать APK» в карточке установленного приложения (`ui/details/AppDetailsScreen.kt`, `ui/library/LibraryAppRow.kt`) и, опционально, подсказка перед обновлением со сменой подписи / крупным обновлением.

**Безопасность, приватность и граничные случаи**
- Защита от zip-slip и zip-bomb при распаковке `.apks`/`.xapk`/`.apkm`: проверять канонический путь каждого zip-entry (запрет `..`, абсолютных путей, симлинков), ограничивать максимальное число записей и суммарный распакованный размер относительно свободного места на диске.
- Удалять временные файлы в `cacheDir/local_install/` сразу после завершения/отмены установки и при старте приложения (подключить к логике `ArtifactCleanupPolicy.kt`).
- Всегда показывать явный экран подтверждения перед установкой локального файла: локальный файл не имеет проверенного каталога-источника и не должен ставиться автоматически без просмотра подписи/версии/пакета.
- Не добавлять локально установленные приложения в `managed_apps` по умолчанию (спрашивать отдельно, если пользователь захочет искать обновления).
- Учитывать права чтения для `splitSourceDirs` (недоступно только для редких зашифрованных/ограниченных контейнеров — обрабатывать `IOException` с понятным сообщением).
- На Android 14+ не подменять `updateOwnerPackageName` без явного предупреждения.

**Критерии готовности и план тестирования**
- Открытие одиночного `.apk` и split-архива `.apks`/`.xapk`/`.apkm` из файлового менеджера открывает карточку проверки (имя пакета, версия, подпись, сплиты) и успешно ставит пакет через Standard / Shizuku / Root.
- Повреждённый архив, zip-slip путь и архив без совместимого ABI отклоняются с понятным сообщением и не оставляют мусора в кэше.
- Экспорт одиночного приложения создаёт рабочий `.apk`, экспорт split-приложения — рабочий `.apks`, который затем успешно устанавливается обратно через этот же установщик.
- Юнит-тесты для `LocalPackageExtractor`: zip-slip, превышение лимита размера, фильтрация `.apkm`/`.xapk` по ABI, пустой архив, несколько базовых APK.

---

## 6. Выбор ветки (Pre-release), закрепление варианта APK для GitHub и импорт из Obtainium

**Приоритет и оценка объёма:** Высокий / **M**

**Зачем пользователю**
Продвинутым пользователям GitHub-приложений важно получать бета/nightly-релизы по желанию, не терять выбранный вариант сборки (например, `foss` вместо `gms` или `universal` вместо `arm64`) при следующем обновлении, а также быстро перенести свой существующий список GitHub-репозиториев из Obtainium без ручного добавления каждого проекта.

**Техническая концепция и точки интеграции**
- **Настройки на уровне GitHub-репозитория**:
  - Расширить `ManagedApp` (`data/Models.kt`) опциональными полями:
    - `val githubIncludePrereleases: Boolean = false` — разрешает выбирать `prerelease` и нестабильные теги (`nightly`, `beta`, `rc`) для этого репозитория.
    - `val githubAssetNamePattern: String? = null` — пользовательский или запомненный шаблон выбора APK-артефакта (regex или безопасная маска с экранированием).
  - Альтернатива/дополнение для неотслеживаемых, но сохранённых репозиториев (`github_repositories` в `StoreRepository`): хранить структуру настроек репозитория с обратной совместимостью при чтении списка `List<GitHubRepository>`.
- **Канал Pre-release (`data/GitHubReleasePolicy.kt`, `data/GitHubInstallState.kt`)**:
  - Добавить параметр `includePrereleases: Boolean = false` в `GitHubReleasePolicy.selectRelease(releases, assetPattern, includePrereleases)`.
  - При `includePrereleases = false` сохранить текущее поведение (приоритет `isStable(it)` -> не `prerelease` -> любой).
  - При `includePrereleases = true` разрешить выбор самого свежего релиза с пригодным APK независимо от флага `prerelease` и `UNSTABLE_TAG`, используя существующее сравнение `GitHubVersion` (`GitHubInstallState.kt`) в `UpdateCheckWorker.kt`.
- **Закрепление варианта APK (`updates/GitHubAssetChoice.kt`)**:
  - Сейчас `GitHubAssetChoice` запоминает конкретный `assetId`/файл только на время одной строки очереди (`queueId`). Добавить в настройках GitHub-приложения (`ui/github/GitHubAppScreen.kt`, `ui/github/GitHubReleaseDetailsScreen.kt`) переключатель/кнопку «Запоминать этот вариант для будущих обновлений».
  - При выборе конкретного APK генерировать устойчивый шаблон (например, заменяя номер версии и хэш на маску, сохраняя суффикс вроде `foss`, `gms`, `universal`, `arm64-v8a`) либо позволять ввести собственный regex в диалоге с живым предпросмотром совпадений по файлам последнего релиза.
  - Передавать `effectiveAssetPattern` (пользовательский имеет приоритет над `GitHubCatalogEntry.assetNamePattern`) в `GitHubReleasePolicy.apkAssets(...)` в `UpdateCheckWorker.kt` и `UpdateDownloadWorker.kt`.
- **Импорт из Obtainium (JSON)**:
  - В `ui/github/GitHubScreen.kt` (рядом с добавлением репозитория по `+`) и в `ui/settings/BackupSettingsSection.kt` добавить кнопку «Импорт из Obtainium».
  - Новый парсер `app/src/main/java/dev/wystore/data/ObtainiumImportParser.kt`: читает JSON-экспорт Obtainium (массив `apps` или корневой массив объектов с полями `url`, `id`, `name`, `additionalSettings` — в частности `includePrereleases`, `apkFilterRegEx`).
  - Фильтрует только GitHub-ссылки через `GitHubRepositoryParser.parseOrNull(...)`, пропускает дубликаты и `ReservedGitHubRepository`, для неподдерживаемых источников формирует понятную сводку («Импортировано: X, уже есть: Y, пропущено не-GitHub: Z»).
  - Показывает экран предпросмотра со списком найденных репозиториев, их `prerelease`/`apkFilterRegEx` и чекбоксами перед сохранением через `StoreRepository`.

**Безопасность, приватность и граничные случаи**
- Защита от ReDoS (катастрофического бэктрекинга) в пользовательских и импортированных из Obtainium `apkFilterRegEx`: ограничивать длину регулярного выражения (например, до 200 символов), валидировать компиляцию в `runCatching { Regex(...) }` и отклонять очевидно небезопасные вложенные квантификаторы, либо применять таймаут/ограничение длины имени файла при сопоставлении.
- Импорт из Obtainium не должен перезаписывать существующие настройки `ManagedApp` без подтверждения — режим по умолчанию «Добавить только новые».
- Убедиться, что при отказе выбранного `githubAssetNamePattern` совпасть с файлами нового релиза обновление не ставит случайный APK (например, OpenWrt/Alpine), а сообщает о несовпадении шаблона с предложением выбрать файл вручную.
- Все новые поля `ManagedApp` автоматически попадают в `wystore_backup.json` без поломки старых бэкапов.
- Не добавлять в диагностику пользовательские тексты импортированных JSON-файлов.

**Критерии готовности и план тестирования**
- Включение pre-release для одного репозитория заставляет `UpdateCheckWorker` предлагать свежие `alpha`/`beta`/`rc`/`nightly` только для него, не затрагивая остальные GitHub-приложения.
- Закрепление варианта APK (через выбор файла или regex) стабильно выбирает нужный flavor (`foss` vs `gms`) на следующем релизе с другим номером версии.
- Импорт реального JSON-экспорта Obtainium добавляет все GitHub-репозитории с сохранением `includePrereleases` и безопасного `apkFilterRegEx`, корректно игнорируя дубликаты и не-GitHub записи.
- Юнит-тесты для `GitHubReleasePolicy.selectRelease(..., includePrereleases = true)`, генератора шаблона из имени APK, `ObtainiumImportParser` и валидатора regex.

---

## 7. Раздел «Новинки каталога» на Главной

**Приоритет и оценка объёма:** Средний / **S**

**Зачем пользователю**
Сейчас пользователь узнаёт о новых приложениях в Wy Store Library и отобранном каталоге GitHub, только если специально ищет их или заглядывает в журнал изменений. Компактный ряд «Новинки каталога» на Главной (последние 14–30 дней) помогает сразу находить свежие пополнения.

**Техническая концепция и точки интеграции**
- **Модель данных**:
  - В `app/src/main/java/dev/wystore/data/library/LibraryModels.kt` добавить опциональное поле `val addedAt: String? = null` (или `addedAtMillis: Long? = null`) в `LibraryCard`. Поскольку в индексе `wystore-library` это новое поле метаданных, парсер (`LibraryJson.kt`) должен спокойно принимать его отсутствие.
  - В `app/src/main/java/dev/wystore/data/GitHubCatalog.kt` добавить опциональное поле `val addedAt: String? = null` (ISO-8601 дата `YYYY-MM-DD`) в `GitHubCatalogEntry` для новых записей в `GitHubCatalog.CURATED`.
- **Политика отбора**:
  - В `app/src/main/java/dev/wystore/ui/home/HomeUiPolicy.kt` (рядом с существующей логикой формирования рядов Главной) добавить чистую функцию `recentCatalogAdditions(libraryApps, githubEntries, nowMillis, windowDays = 30, limit = 12)`:
    - Оставляет элементы с валидной датой `addedAt` за последние 14–30 дней (не в будущем более чем на сутки из-за часовых поясов).
    - Уважает переключатели источников `settings.libraryEnabled` и `settings.githubEnabled`.
    - Сортирует по убыванию даты добавления, при равенстве — по названию, дедуплицирует по `packageName` (если совпадает).
    - При пустом результате секция на Главной полностью скрывается (не занимает место пустой заглушкой).
- **UI и ViewModel**:
  - **`app/src/main/java/dev/wystore/ui/home/HomeViewModel.kt`**: подгружать список карточек Wy Store Library из кэшированного `LibraryRepository.catalog()` без лишнего блокирования первичного показа Главной (обновлять реактивно при появлении свежего кэша).
  - **`app/src/main/java/dev/wystore/ui/home/HomeScreen.kt`**: добавить компактный горизонтальный `LazyRow` («Новинки каталога») с `SectionHeader`, бейджем источника (`SourceLabel`) и переходом в карточку приложения.
  - **`app/src/main/java/dev/wystore/ui/tv/TvHomeScreen.kt`**: добавить аналогичный D-pad-ряд, сохраняя текущее восстановление фокуса и стиль `TvHubStyle`.

**Безопасность, приватность и граничные случаи**
- Никаких дополнительных сетевых запросов при открытии Главной: используются только уже кэшированный `catalog.json` из `LibraryRepository` и встроенный `GitHubCatalog.CURATED`.
- Невалидные или отсутствующие даты `addedAt` безопасно пропускаются, не ломая парсинг каталога старых версий приложения.
- На устройстве с неверно выставленной датой (например, сбитые часы) не показывать будущее как новинку и не падать при разборе дат.
- Учитывать региональную фильтрацию и настройки видимости `foreignCategory`, уже действующие в `LibraryCatalogPolicy`.

**Критерии готовности и план тестирования**
- При наличии записей с `addedAt` за последние 30 дней на Главной появляется ряд «Новинки каталога», отсортированный от свежих к более ранним.
- При выключении Wy Store Library или GitHub в настройках соответствующие карточки сразу исчезают из ряда.
- Если новинок нет, секция не рендерится.
- Юнит-тесты для `recentCatalogAdditions`: границы окна 14/30 дней, отсутствующий `addedAt`, некорректный формат даты, даты из будущего, отключение одного источника, дедупликация и лимит.

---

## 8. Прозрачность разрешений и AntiFeatures в карточке приложения

**Приоритет и оценка объёма:** Средний / **M**

**Зачем пользователю**
Перед установкой или обновлением приложения пользователь может проверить, какие разрешения оно запрашивает (камера, микрофон, доступ ко всем файлам, автозапуск) и какие нежелательные особенности (`AntiFeatures`: трекинг, реклама, несвободные зависимости, устаревший SDK) отмечены в репозитории F-Droid — прямо в карточке приложения, без дополнительных запросов в сеть.

**Техническая концепция и точки интеграции**
- **F-Droid `index-v2.json` (`data/fdroid/FDroidIndexParser.kt`, `data/fdroid/FDroidModels.kt`)**:
  - `antiFeatures` уже разбирается методом `readAntiFeatures(json)` в `FDroidVersion.antiFeatures: Set<String>` — нужно пробросить его в `StoreApp` (например, новое поле `val antiFeatures: Set<String> = emptySet()` в `data/Models.kt`).
  - Разрешения в `index-v2.json` (`manifest.usesPermission` и `manifest.usesPermissionSdk23`) сейчас пропускаются потоковым `JsonReader` (`else -> json.skipValue()` в `readVersion`). Добавить лёгкий потоковый парсер `readUsesPermissions(json)` (сохранять только уникальные имена `name`, например `android.permission.CAMERA`, без удержания лишних объектов), чтобы не раздувать heap на больших индексах.
  - Проверить лимит памяти при кэшировании `FDroidIndex` в `FDroidSource.kt` — хранить компактные строки разрешений только для актуальной/выбранной версии (или интернировать повторяющиеся имена стандартных разрешений Android).
- **Локальные разрешения через `PackageManager`**:
  - Для уже установленных приложений читать `PackageInfo.requestedPermissions` (флаг `PackageManager.GET_PERMISSIONS`) — работает мгновенно и без сети.
  - Для скачанного, но ещё не установленного APK (`PendingUpdate`) читать через `packageManager.getPackageArchiveInfo(path, PackageManager.GET_PERMISSIONS)`.
  - Создать единый pure-Kotlin классификатор `app/src/main/java/dev/wystore/data/AppPermissionsCatalog.kt`:
    - Группирует известные Android-разрешения по категориям (Опасные / Приватность, Сеть и фон, Специальные возможности, Прочее) с понятными локализованными подписями (`PermissionInfo.loadLabel` как fallback для неизвестных разрешений).
    - Маппит стандартные ключи F-Droid `AntiFeatures` (`Ads`, `Tracking`, `NonFreeNet`, `NonFreeDep`, `NonFreeAdd`, `NSFW`, `UpstreamNonFree`, `DisabledAlgorithm`, `KnownVuln`, `NoSourceSince`) на краткие русскоязычные и переведённые пояснения.
- **UI**:
  - **`app/src/main/java/dev/wystore/ui/components/CommonUi.kt`**: внутри сворачиваемого блока `details_extra_info_title` в `DetailFacts(...)` (используется на `ui/details/AppDetailsScreen.kt`) добавить вложенный сворачиваемый раздел «Разрешения» (по умолчанию свёрнут, показывает счётчик) и заметные компактные чипы `AntiFeatures`, если они есть (даже до раскрытия технической информации — или внутри блока с индикатором в заголовке).
  - **`app/src/main/java/dev/wystore/ui/tv/TvDetailsScreen.kt`**: добавить аналогичные строки и вложенный список внутри `TvCollapsiblePanel` (`additional-info`).
  - Не показывать пустую секцию для неустановленных приложений из RuStore / GitHub / Wy Store Library, если данных о разрешениях ещё нет (либо выводить нейтральное «Доступно после загрузки APK»).

**Безопасность, приватность и граничные случаи**
- Никаких дополнительных HTTP-запросов: используются только уже загружаемый F-Droid `index-v2.json` и локальный `PackageManager`.
- Учесть потребление ОЗУ при разборе официального F-Droid индекса на ТВ-приставках с 1–2 ГБ RAM: использовать пул строк (intern/dedup map) для часто встречающихся `android.permission.*`, чтобы избежать тысяч дублирующихся объектов `String`.
- При обновлении приложения по желанию (или в следующем шаге) подсвечивать новые разрешения, появившиеся в `PendingUpdate` относительно установленной версии.
- Убедиться, что добавление полей в `StoreApp` не нарушает кэширование в `CatalogCacheStore.kt` / `CatalogCacheEntities.kt`.

**Критерии готовности и план тестирования**
- Для приложений из F-Droid в карточке отображаются `AntiFeatures` с понятными пояснениями и список `usesPermission` из `index-v2`.
- Для любого установленного приложения (из любого источника) или готового `PendingUpdate` отображаются фактические разрешения из `PackageManager`.
- На телефоне и Android TV секция свёрнута по умолчанию и не перегружает основной экран.
- Юнит-тесты для `FDroidIndexParser` (разбор `usesPermission`, `usesPermissionSdk23`, `antiFeatures` и пропуск некорректных записей) и для `AppPermissionsCatalog` (группировка, неизвестные разрешения, маппинг ключей `AntiFeatures`).
- Замер потребления памяти при разборе полного `index-v2.json` F-Droid (не должно приводить к резкому росту пика heap).

---

## 9. Настройка прокси (HTTP / SOCKS5) на уровне приложения

**Приоритет и оценка объёма:** Средний / **M**

**Зачем пользователю**
В нестабильных, корпоративных или ограниченных сетях часть источников может быть недоступна напрямую или работать с перебоями. Встроенный опциональный HTTP/SOCKS5-прокси с маршрутизацией по источникам позволяет направлять запросы, например, только для GitHub / Wy Store Library / F-Droid через заданный прокси, оставляя RuStore напрямую (или наоборот).

**Техническая концепция и точки интеграции**
- **Модель настроек (`data/Models.kt`, `settings/AppSettings.kt`, `settings/SettingsCodec.kt`)**:
  - Добавить настройки прокси:
    - `proxyEnabled: Boolean = false`
    - `proxyType: ProxyType` (`HTTP`, `SOCKS5`)
    - `proxyHost: String`
    - `proxyPort: Int`
    - `proxyScope` / выборочная маршрутизация: набор `Set<ManagedSource>` или флаги per-source (`proxyForRuStore`, `proxyForGitHub`, `proxyForLibrary`, `proxyForFDroid`, `proxyForSelfUpdate`).
  - Учётные данные (`proxyUsername`, `proxyPassword`) хранить **отдельно** от `AppSettings` / `StoreSettings` — в защищённом хранилище (EncryptedSharedPreferences / Keystore-backed `ProxyCredentialsStore`), чтобы они гарантированно не попадали в `WyStoreBackup` и логи.
- **Сетевой слой (`data/HttpClients.kt`, `data/SecureArtifactDownloader.kt`, `data/RussianTrustStore.kt`)**:
  - В `HttpClients` перевести кэширование клиентов на реактивное перестроение (сброс пула соединений и создание нового производного `OkHttpClient` при изменении конфигурации прокси, без пересоздания на каждый запрос).
  - Собрать `java.net.Proxy(Proxy.Type.HTTP | Proxy.Type.SOCKS, InetSocketAddress.createUnresolved(host, port))` — использование `createUnresolved` гарантирует, что разрешение DNS для целевого хоста выполняется на стороне прокси (важно для корпоративных сетей и SOCKS5).
  - Для HTTP-прокси с авторизацией подключать `proxyAuthenticator` (OkHttp `Credentials.basic(user, pass)` с защитой от бесконечного цикла при 407).
  - Для SOCKS5 с авторизацией: учесть ограничение стандартного `java.net.Authenticator` (он глобален на JVM-процесс) — либо явно ограничить/задокументировать поддержку аутентификации SOCKS5 через изолированный `Authenticator` только при совпадении хоста/порта прокси, либо поддержать HTTP CONNECT auth на первом этапе и аккуратную SOCKS5-авторизацию через scoped handler.
  - Выборочная маршрутизация:
    - `HttpClients.ruStore(context)` — использует прокси только если включён `RUSTORE`.
    - `HttpClients.gitHub(context)` — использует прокси только если включён `GITHUB` / `WY_STORE` / `SELF_UPDATE` (при необходимости выделить отдельные клиентские обёртки для `FDROID` и `WY_STORE`, чтобы не смешивать маршрутизацию разных хостов на одном `OkHttpClient`).
    - `SecureArtifactDownloader.kt` и `UpdateDownloadWorker.kt` — передавать `ManagedSource`, чтобы скачивание APK и ZSTD-дельт шло по тому же правилу маршрутизации, что и API-запросы.
- **UI настроек (`ui/settings/SettingsScreen.kt` -> новый экран `ui/settings/NetworkSettingsScreen.kt`)**:
  - Переключатель включения прокси, выбор типа (HTTP / SOCKS5), поля хост, порт, необязательные логин/пароль, переключатели «Для каких источников использовать прокси», кнопка «Проверить соединение» (выполняет лёгкий HEAD/GET-запрос к выбранному хосту с показом кода ответа и задержки, без утечки пароля в сообщении об ошибке).
- **Диагностика (`data/DiagnosticsSettingsDump.kt`)**:
  - Помнить о тесте `StoreSettingsCoverageTest`, который проверяет наличие всех полей `StoreSettings` в `DiagnosticsSettingsDump.of(...)`. Выводить только безопасные флаги (`proxyEnabled`, `proxyType`, `proxySources`, `proxyAuthConfigured=true/false`), а хост/порт/логин/пароль никогда не выводить (маскировать или не хранить в `StoreSettings`).

**Безопасность, приватность и граничные случаи**
- Никогда не экспортировать логин и пароль прокси в `wystore_backup.json` (`WyStoreBackup`) и никогда не логировать их в `EventLog` или `DiagnosticsCollector`.
- В `proxyAuthenticator` ограничивать число попыток ответа `Proxy-Authorization` (например, не более 2), чтобы неверный пароль не вызывал бесконечные запросы и блокировку.
- Запрещать пустой хост и порт вне диапазона `1..65535`; очищать пробелы и отбрасывать схемы (`http://`) или валидировать ввод в UI.
- При сохранении `proxyEnabled = true` и невалидных параметрах — не ломать фоновые проверки молча, а показывать явную ошибку в `NetworkSettingsScreen` и в `UpdateCheckProblem`.
- Сохранять все проверки сертификатов (`RussianTrustStore` для RuStore, системное хранилище + HTTPS-валидация для остальных источников) и `followRedirects(false)` в `SecureArtifactDownloader` — прокси не должен ослаблять TLS-верификацию.

**Критерии готовности и план тестирования**
- При выключенном прокси поведение `HttpClients` идентично текущему.
- При включённом HTTP или SOCKS5-прокси запросы только выбранных источников идут через прокси; остальные идут напрямую.
- Кнопка «Проверить соединение» корректно отражает успех, ошибку 407 (неверная авторизация) и недоступность прокси.
- Экспорт `wystore_backup.json` и отчёт диагностики не содержат паролей, токенов и приватных адресов прокси.
- `StoreSettingsCoverageTest` обновлён и проходит.
- Юнит-тесты для валидатора настроек прокси, политики маршрутизации per-source и защиты от цикла 407 в `proxyAuthenticator`.

---

## 10. Закладки («Отложенные / Избранное»)

**Приоритет и оценка объёма:** Средний / **S**

**Зачем пользователю**
Позволяет сохранять интересные приложения «на потом» (например, чтобы установить после переезда на новый телефон, при подключении к Wi-Fi или когда появится место) без немедленной загрузки и засорения списка установленных приложений.

**Техническая концепция и точки интеграции**
- **Модель данных (`app/src/main/java/dev/wystore/data/Models.kt`)**:
  - Добавить `data class BookmarkedApp`:
    - `val packageName: String`
    - `val name: String`
    - `val iconUrl: String? = null`
    - `val source: ManagedSource`
    - `val githubRepository: GitHubRepository? = null`
    - `val addedAt: Long = System.currentTimeMillis()`
  - Добавить `val bookmarks: List<BookmarkedApp> = emptyList()` в `WyStoreBackup` (со значением по умолчанию `emptyList()`, чтобы старые бэкапы открывались без ошибок; при необходимости поднять `version` с 3 до 4 с обратной совместимостью).
- **Хранение (`app/src/main/java/dev/wystore/data/StoreRepository.kt`)**:
  - Методы `bookmarks()`, `toggleBookmark(app: StoreApp)`, `isBookmarked(packageName: String)`, `removeBookmark(packageName: String)` в `SharedPreferences` (`wy_store`, ключ `"bookmarks"`, под отдельным lock) — просто, синхронно и по тому же паттерну, что и `managed_apps`.
  - При экспорте/импорте `createBackup()` / `restoreBackup(backup, merge)` объединять закладки по `packageName` (при `merge = true`) или заменять (при `merge = false`), исключая `ReservedGitHubRepository`.
- **UI**:
  - **`app/src/main/java/dev/wystore/ui/details/AppDetailsScreen.kt`** (и `ui/github/GitHubAppScreen.kt`, `ui/tv/TvDetailsScreen.kt`): кнопка-иконка закладки (залитая / контурная) в шапке рядом с кнопкой «Поделиться».
  - **`app/src/main/java/dev/wystore/ui/library/LibraryScreen.kt`**: добавить фильтр/чип «Избранное» (или сворачиваемый раздел «Отложенные» для неустановленных закладок), где отображаются сохранённые приложения с кнопками «Открыть», «Установить» и «Убрать из закладок».
  - **`app/src/main/java/dev/wystore/ui/tv/TvMyAppsScreen.kt`**: аналогичный раздел/фильтр под пульт.
  - **`app/src/main/java/dev/wystore/StoreViewModel.kt`**: включить `bookmarks: List<BookmarkedApp>` в `StoreUiState` и пробросить действия `toggleBookmark` / `removeBookmark`.

**Безопасность, приватность и граничные случаи**
- Закладки хранятся только локально (и в пользовательском `wystore_backup.json`), никуда не отправляются и не запускают фоновые запросы на проверку обновлений.
- Если приложение уже установлено, пользователь может как оставить его в «Избранном» (как метку важного приложения), так и убрать — никаких принудительных автоудалений, но в списке неустановленных «Отложенных» можно помечать установленные как «Установлено».
- Защититься от невалидных записей при восстановлении из чужого JSON (`PackageNameValidator`, проверка `ManagedSource` на `null` через безопасное чтение Gson, по аналогии с `withKnownChoices()`).
- Не дублировать закладки при повторном добавлении того же `packageName` из другого источника — обновлять `source` / `iconUrl` или оставлять выбор пользователя.

**Критерии готовности и план тестирования**
- Иконка закладки в карточке приложения (телефон и Android TV) добавляет и удаляет запись, состояние переживает перезапуск приложения.
- В разделе «Приложения» -> «Избранное» отображаются все сохранённые приложения с переходом в карточку и быстрой установкой.
- Экспорт и импорт `wystore_backup.json` (в режимах `merge = true` и `merge = false`) корректно сохраняют и восстанавливают закладки, не ломая старые файлы версии 3.
- Юнит-тесты для `StoreRepository` (CRUD, дедупликация, `merge` / replace в бэкапе, обратная совместимость с бэкапом без поля `bookmarks`).

---

## 11. Универсальные веб-ссылки `wystore.ru/app/<package>` и Android App Links

**Приоритет и оценка объёма:** Низкий / **L**

**Зачем пользователю**
Когда пользователь делится приложением из Wy Store, получатель получает короткую универсальную ссылку `https://wystore.ru/app/<package>`. Если Wy Store уже установлен — ссылка открывается сразу внутри приложения без окна выбора браузера; если нет — открывается аккуратная веб-страница с предпросмотром приложения и кнопкой скачивания APK Wy Store.

**Техническая концепция и точки интеграции**
- **Веб-часть (`wystore.ru` / каталог `docs/`)**:
  - Добавить `docs/.well-known/assetlinks.json` с привязкой `package_name` (фактический `applicationId` релизной сборки) и отпечатка SHA-256 релизного ключа подписи Wy Store (массив `sha256_cert_fingerprints`). Отдавать с заголовком `Content-Type: application/json` и без редиректов (требование Android Asset Links verification).
  - Добавить статический маршрут/обработчик `wystore.ru/app/<package>` (SPA/fallback через `docs/404.html` или отдельный генератор страниц на этапе сборки сайта для популярных приложений с открытыми метаданными):
    - Валидирует `<package>` по regex Android package name (защита от XSS).
    - Показывает название, описание/иконку (если приложение есть в публичной витрине `wystore.ru/catalog/`), либо аккуратную универсальную карточку пакета с кнопкой «Открыть в Wy Store» (intent-ссылка / deep link) и «Скачать Wy Store APK».
    - Учитывать действующее ограничение публичной витрины из `README.md`: часть приложений и категорий скрыта из публичного веб-списка; для таких пакетов показывать нейтральную страницу без раскрытия скрытых метаданных каталога.
- **Клиентская часть**:
  - **`app/src/main/AndroidManifest.xml`**: добавить `<intent-filter android:autoVerify="true">` на `MainActivity` для `ACTION_VIEW` (`DEFAULT`, `BROWSABLE`), `scheme="https"`, `host="wystore.ru"`, `pathPrefix="/app/"`.
  - **`app/src/main/java/dev/wystore/MainActivity.kt` и `StoreViewModel.kt`**: извлекать `<package>` из `uri.pathSegments`, валидировать через `PackageNameValidator.requireValid`, учитывать необязательный query-параметр источника (например, `?source=fdroid` или `?repo=owner/name` с валидацией через `GitHubRepositoryParser`), открывать `openDetailsFromSource(...)`.
  - **`app/src/main/java/dev/wystore/data/AppSourceLinks.kt` и `app/src/main/java/dev/wystore/ui/components/ShareLink.kt`**: добавить режим/опцию формирования универсальной ссылки `https://wystore.ru/app/<package>` (наряду с прямой ссылкой на источник `shareUrl(app)` — можно давать пользователю выбор в листе «Поделиться» или настройку по умолчанию).

**Безопасность, приватность и граничные случаи**
- Никогда не коммитить приватные ключи подписи — в `assetlinks.json` попадает только публичный SHA-256 fingerprint релизного сертификата.
- Проверить заголовки и HTTP-статус `https://wystore.ru/.well-known/assetlinks.json` (строго `200 OK`, HTTPS, без редиректов, иначе Android `autoVerify` молча провалится).
- На веб-странице строго экранировать `<package>` и любые query-параметры (запрет вставки в `innerHTML` без санитизации) и не подключать внешние трекеры/аналитику сверх существующей политики сайта.
- Если `package` не найден ни в одном включённом источнике внутри Wy Store, показывать понятное сообщение и кнопку поиска по названию/пакету, а не пустой экран.
- Для форков или debug-сборок с другим `applicationId` / ключом подписи верификация App Links не пройдёт — они должны продолжать открываться через ручной выбор или fallback.

**Критерии готовности и план тестирования**
- `https://wystore.ru/.well-known/assetlinks.json` доступен по HTTPS со статусом 200 и проходит проверку Android (`adb shell pm get-app-links <package>` возвращает `verified`).
- Нажатие на `https://wystore.ru/app/<package>` при установленном Wy Store открывает карточку приложения напрямую без диалога выбора.
- При неустановленном Wy Store открывается веб-страница с безопасным предпросмотром и кнопкой скачивания APK.
- Невалидный `<package>` и потенциальные XSS-пейлоады безопасно отвергаются и на клиенте, и на веб-странице.
- Юнит-тесты парсера маршрута `wystore.ru/app/<package>` (валидные пакеты, trailing slash, query-параметр источника, пустой/невалидный сегмент).
