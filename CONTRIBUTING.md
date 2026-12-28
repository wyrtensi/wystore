# Вклад в Wy Store / Contributing to Wy Store

Спасибо за интерес к Wy Store. Ниже — как сообщать о проблемах, предлагать приложения и отправлять изменения.

*[English version below](#contributing-to-wy-store)*

## Как помочь и куда писать

- **Ошибка в приложении:** откройте issue по шаблону [Bug report](https://github.com/wyrtensi/wystore/issues/new?template=bug_report.yml) и по возможности приложите отчёт из **Настройки → О приложении → Отчёт для сообщения об ошибке**.
- **Идея по улучшению:** откройте issue по шаблону [Feature request](https://github.com/wyrtensi/wystore/issues/new?template=feature_request.yml).
- **Предложить open-source приложение (GitHub Releases / F-Droid):** используйте [GitHub / F-Droid app request](https://github.com/wyrtensi/wystore/issues/new?template=github_app_request.yml).
- **Запросить приложение из Google Play (для Wy Store Library):** используйте веб-форму [wystore.ru/feedback/?tab=app](https://wystore.ru/feedback/?tab=app) (без входа в аккаунт) или создайте запрос в [wyrtensi/wystore-library](https://github.com/wyrtensi/wystore-library/issues/new).
- **Уязвимость безопасности:** не публикуйте её в открытых issue — см. [SECURITY.md](SECURITY.md).
- **Вопросы и обсуждение:** [FAQ](https://wystore.ru/faq/) или [Telegram-чат](https://t.me/+_YytpJdDHgQ4OTYy).

## Сборка и тесты

Требования: JDK 17+ и Android SDK Platform 36.

```bash
# Отладочная сборка APK
./gradlew :app:assembleDebug

# Юнит-тесты
./gradlew :app:testDebugUnitTest

# Инструментальные тесты (при подключённом устройстве или эмуляторе)
./gradlew :app:connectedDebugAndroidTest
```

Если изменения затрагивают сайт `wystore.ru` (`docs/`), соберите и проверьте его локально (Node.js 24+):

```bash
node .github/scripts/site-build.mjs
node --test .github/scripts/*.test.mjs
```

## Ожидания к Pull Request

- Один PR — одна понятная задача; держите diff минимальным и не смешивайте несвязанные правки.
- Код, комментарии, названия веток и коммитов пишите на английском языке.
- Не ослабляйте проверки подписи, имени пакета, `versionCode`, целостности split-APK или SHA-256.
- Не добавляйте аналитику, рекламные SDK, обязательный логин или приватные секреты.
- Для пользовательских строк в `app/` обновляйте соответствующие переводы, когда это уместно, и сохраняйте аккуратный стиль интерфейса Wy Hub.
- Перед отправкой PR убедитесь, что сборка и релевантные тесты проходят, и укажите в описании, что именно проверялось.
- Изменения в `CHANGELOG.md` нужны при подготовке релиза; обычные PR не должны менять версию приложения в `app/build.gradle.kts` без согласования.

## Правила поведения

Участвуя в проекте, вы соглашаетесь соблюдать [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md).

---

# Contributing to Wy Store

Thank you for your interest in Wy Store. Below is how to report issues, request apps, and submit pull requests.

## Where to report or ask

- **App bug:** open a [Bug report](https://github.com/wyrtensi/wystore/issues/new?template=bug_report.yml) and, when helpful, attach the report from **Settings → About → Diagnostics report**.
- **Feature idea:** open a [Feature request](https://github.com/wyrtensi/wystore/issues/new?template=feature_request.yml).
- **Curated GitHub Releases / F-Droid app addition:** use [GitHub / F-Droid app request](https://github.com/wyrtensi/wystore/issues/new?template=github_app_request.yml).
- **Google Play app request (for Wy Store Library):** use the no-login form at [wystore.ru/feedback/?tab=app](https://wystore.ru/feedback/?tab=app) or file an issue in [wyrtensi/wystore-library](https://github.com/wyrtensi/wystore-library/issues/new).
- **Security vulnerability:** do not post it publicly — see [SECURITY.md](SECURITY.md).
- **Questions and discussion:** see the [FAQ](https://wystore.ru/en/faq/) or join the [Telegram chat](https://t.me/+_YytpJdDHgQ4OTYy).

## Build and test

Requirements: JDK 17+ and Android SDK Platform 36.

```bash
# Debug APK build
./gradlew :app:assembleDebug

# Unit tests
./gradlew :app:testDebugUnitTest

# Instrumented tests (with a device or emulator connected)
./gradlew :app:connectedDebugAndroidTest
```

If your changes touch the `wystore.ru` website (`docs/`), build and test it locally (Node.js 24+):

```bash
node .github/scripts/site-build.mjs
node --test .github/scripts/*.test.mjs
```

## Pull request expectations

- Keep each PR focused on one clear change with a minimal diff.
- Write code, comments, branch names, and commit messages in English.
- Never weaken signature, package name, `versionCode`, split-APK completeness, or SHA-256 verification checks.
- Do not introduce analytics, ad SDKs, mandatory sign-in, or secrets.
- For UI string changes in `app/`, update affected translations where appropriate and follow the Wy Hub design language.
- Run relevant builds and tests before opening a PR and note exactly what you verified in the PR description.
- Do not bump the app version in `app/build.gradle.kts` or edit release tags unless explicitly preparing a release.

## Code of Conduct

By participating in this project, you agree to abide by [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md).
