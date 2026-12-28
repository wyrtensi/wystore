(() => {
  'use strict';

  const THEME_STORAGE_KEY = 'wystore-color-scheme';
  const PAGE_LOADED_AT = Date.now();
  const MIN_HUMAN_MS = 1500;
  const SUBMIT_COOLDOWN_MS = 3000;
  const PACKAGE_RE = /^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$/;
  const GITHUB_BUG_NEW = 'https://github.com/wyrtensi/wystore/issues/new';
  const GITHUB_APP_NEW = 'https://github.com/wyrtensi/wystore-library/issues/new';
  const MAX_GH_BODY_CHARS = 5500;
  const CONTACT_CODES = [126, 128, 121, 123, 108, 117, 122, 112, 71, 110, 116, 104, 112, 115, 53, 106, 118, 116];
  const CONTACT_SHIFT = 7;

  const I18N = {
    ru: {
      docTitle: 'Обратная связь — Wy Store',
      brandAria: 'Wy Store — на главную',
      navAria: 'Навигация',
      ghAria: 'Исходный код на GitHub',
      langGroupAria: 'Язык интерфейса',
      themeSwitchToLight: 'Включить светлую тему',
      themeSwitchToDark: 'Включить тёмную тему',
      pageTitle: 'Обратная связь',
      pageLead: 'Анонимно, без аккаунта и входа. Сообщите об ошибке в Wy Store, предложите идею или запросите добавление приложения из Google Play в каталог.',
      tgCtaTitle: 'Чат сообщества в Telegram',
      tgCtaText: 'Обсуждение Wy Store, помощь с настройкой и новости проекта.',
      tgChatBtn: 'Открыть чат в Telegram',
      tablistAria: 'Тип обращения',
      tabBug: 'Сообщить об ошибке',
      tabApp: 'Запрос приложения',
      tabIdea: 'Идея',
      requiredNote: 'Поля со звёздочкой * обязательны.',
      appRequiredNote: 'Укажите название приложения или вставьте ссылку на него в Google Play — достаточно любого одного поля.',
      bugTitleLabel: 'Коротко о проблеме',
      bugTitleHint: 'Например: не скачивается обновление банка на Android 14.',
      bugTitlePlaceholder: 'Короткий заголовок ошибки',
      bugTitleError: 'Укажите короткий заголовок проблемы (минимум 4 символа).',
      bugDetailsLabel: 'Описание и шаги воспроизведения',
      bugDetailsHint: 'Что вы сделали, что ожидали увидеть и что произошло на самом деле.',
      bugDetailsPlaceholder: '1. Открыл вкладку Обновления\n2. Нажал Обновить...\n3. Появилась ошибка...',
      bugDetailsError: 'Опишите проблему подробнее (минимум 10 символов).',
      bugVersionLabel: 'Версия Wy Store',
      bugDeviceLabel: 'Android и модель телефона',
      bugDevicePlaceholder: 'Например: Samsung S24, Android 15',
      optionalHint: 'Необязательно',
      bugPackageLabel: 'Приложение, с которым возникла проблема',
      bugPackageHint: 'Необязательно. Можно написать обычное название (например, СберБанк), ссылку на Google Play или ID приложения.',
      bugPackagePlaceholder: 'Например: СберБанк, Telegram или ссылка',
      bugDiagnosticsLabel: 'Техническая информация (по желанию)',
      bugDiagnosticsHint: 'Если в приложении появилась ошибка, можно скопировать отчёт: Настройки → О Wy Store → Диагностика. Пароли и личные данные не нужны.',
      bugDiagnosticsPlaceholder: 'Текст ошибки или скопированный отчёт...',
      bugSubmit: 'Отправить отчёт',
      appInputLabel: 'Ссылка на приложение в Google Play',
      appInputHint: 'Необязательно, если указано название. Откройте страницу приложения в Google Play → «Поделиться» → вставьте ссылку сюда (или ID вида com.example.app).',
      appInputError: 'Похоже, это не ссылка Google Play. Вставьте ссылку из кнопки «Поделиться» в Google Play или оставьте поле пустым и укажите название выше.',
      appAtLeastOneError: 'Укажите название приложения или вставьте ссылку на него в Google Play.',
      pkgDetectedLabel: 'Приложение найдено по ссылке',
      pkgOpenPlay: 'Открыть в Google Play',
      appNameLabel: 'Название приложения',
      appNameHint: 'Достаточно указать только название, если ссылки под рукой нет.',
      appNoteLabel: 'Комментарий или заметка об устройстве',
      appNoteHint: 'Необязательно. Например: нужна версия для Android TV или приложение недоступно в РФ.',
      appNotePlaceholder: 'Дополнительные детали...',
      appSubmit: 'Отправить запрос',
      ideaTitleLabel: 'Коротко об идее',
      ideaTitleHint: 'Например: автоматическая проверка обновлений только по Wi-Fi.',
      ideaTitlePlaceholder: 'Короткий заголовок предложения',
      ideaTitleError: 'Укажите короткий заголовок идеи (минимум 4 символа).',
      ideaDetailsLabel: 'Описание предложения',
      ideaDetailsHint: 'Что вы предлагаете добавить или улучшить и какую задачу это решит.',
      ideaDetailsPlaceholder: 'Опишите сценарий использования и желаемое поведение...',
      ideaDetailsError: 'Опишите предложение подробнее (минимум 10 символов).',
      ideaAreaLegend: 'Область',
      ideaAreaHint: 'Необязательно. Повторное нажатие снимает выбор.',
      areaInterface: 'Интерфейс',
      areaSources: 'Источники',
      areaInstall: 'Установка',
      areaNotifications: 'Уведомления',
      areaOther: 'Другое',
      ideaSubmit: 'Отправить идею',
      resetBtn: 'Очистить',
      sending: 'Отправка...',
      privacyNotePrefix: 'Анонимно: без аккаунта и cookie. Обращение отправляется напрямую на wystore.ru и передаётся разработчику. Просмотры страниц считает наш собственный счётчик без сторонних сервисов и хранения IP-адресов: ',
      backHome: 'На главную Wy Store',
      footerPrivacy: 'Политика конфиденциальности',
      footerChat: 'Чат в Telegram',
      footerIssues: 'GitHub Issues',
      rightsholdersLabel: 'Для правообладателей (удаление или вопросы по каталогу):',
      rightsholdersReveal: 'Показать email',
      rightsholdersCopy: 'Копировать',
      rightsholdersCopied: 'Скопировано',
      rightsholdersCopyFail: 'Скопируйте вручную',
      tooFastTitle: 'Слишком быстрая отправка',
      tooFastText: 'Подождите пару секунд и нажмите кнопку отправки ещё раз.',
      sentTitle: 'Обращение принято',
      sentBugText: 'Спасибо! Отчёт об ошибке отправлен анонимно.',
      sentAppText: 'Спасибо! Запрос на добавление приложения отправлен анонимно.',
      sentIdeaText: 'Спасибо! Ваше предложение отправлено анонимно.',
      sentRefLabel: 'Номер обращения:',
      sentOpenLink: 'Открыть ссылку',
      submitAnother: 'Отправить ещё одно обращение',
      fallbackTitle: 'Отчёт готов — выберите, как его передать',
      fallbackText: 'Анонимный приёмник /api/feedback на этом сервере пока не подключён, поэтому данные не покидали ваш браузер. Скопируйте готовый Markdown-отчёт или откройте предзаполненный GitHub Issue.',
      copyBtn: 'Скопировать готовый отчёт',
      copiedMsg: 'Отчёт скопирован в буфер обмена',
      copyFailMsg: 'Не удалось скопировать автоматически — разверните текст ниже и скопируйте вручную.',
      openGhBtn: 'Открыть предзаполненный GitHub Issue',
      previewSummary: 'Посмотреть готовый Markdown',
      truncatedNote: '(фрагмент диагностики сокращён для URL; полную версию можно скопировать кнопкой «Скопировать готовый отчёт»)',
      serverErrTitle: 'Не удалось отправить на сервер',
      serverErrText: 'Сервер вернул ошибку. Вы всё равно можете скопировать готовый отчёт или открыть предзаполненный GitHub Issue.'
    },
    en: {
      docTitle: 'Feedback — Wy Store',
      brandAria: 'Wy Store — home page',
      navAria: 'Navigation',
      ghAria: 'Source code on GitHub',
      langGroupAria: 'Interface language',
      themeSwitchToLight: 'Switch to light theme',
      themeSwitchToDark: 'Switch to dark theme',
      pageTitle: 'Feedback',
      pageLead: 'Anonymous, with no account or sign-in required. Report a Wy Store bug, suggest an idea, or request a Google Play app for the catalogue.',
      tgCtaTitle: 'Telegram community chat',
      tgCtaText: 'Discuss Wy Store, ask for help, and follow project updates.',
      tgChatBtn: 'Open Telegram chat',
      tablistAria: 'Feedback type',
      tabBug: 'Report a bug',
      tabApp: 'Request an app',
      tabIdea: 'Idea',
      requiredNote: 'Fields marked with * are required.',
      appRequiredNote: 'Enter the app name or paste its Google Play link — either one is enough.',
      bugTitleLabel: 'Short summary',
      bugTitleHint: 'For example: bank app update fails to download on Android 14.',
      bugTitlePlaceholder: 'Short bug title',
      bugTitleError: 'Enter a short summary of the problem (at least 4 characters).',
      bugDetailsLabel: 'Details and steps to reproduce',
      bugDetailsHint: 'What you did, what you expected to happen, and what happened instead.',
      bugDetailsPlaceholder: '1. Opened the Updates tab\n2. Tapped Update...\n3. Saw an error...',
      bugDetailsError: 'Describe the issue in more detail (at least 10 characters).',
      bugVersionLabel: 'Wy Store version',
      bugDeviceLabel: 'Android version & phone model',
      bugDevicePlaceholder: 'e.g. Pixel 8, Android 15',
      optionalHint: 'Optional',
      bugPackageLabel: 'Affected app',
      bugPackageHint: 'Optional. Enter the app name, a Google Play link, or the app ID if you know it.',
      bugPackagePlaceholder: 'e.g. Telegram, Spotify, or link',
      bugDiagnosticsLabel: 'Technical details (optional)',
      bugDiagnosticsHint: 'Optional. You can copy a diagnostics report in the app: Settings → About Wy Store → Diagnostics. Please avoid passwords or tokens.',
      bugDiagnosticsPlaceholder: 'Error message or copied report...',
      bugSubmit: 'Send bug report',
      appInputLabel: 'Google Play app link',
      appInputHint: 'Optional if you entered an app name. Open the app page in Google Play → Share → paste the link here (or an ID like com.example.app).',
      appInputError: 'This does not look like a Google Play link. Paste a link from Google Play\'s Share button, or leave this empty and enter the app name above.',
      appAtLeastOneError: 'Enter an app name or paste its Google Play link.',
      pkgDetectedLabel: 'App found from link',
      pkgOpenPlay: 'Open on Google Play',
      appNameLabel: 'App name',
      appNameHint: 'Just the app name is enough if you do not have a link handy.',
      appNoteLabel: 'Comment or device note',
      appNoteHint: 'Optional. For example: Android TV build needed or region restriction note.',
      appNotePlaceholder: 'Additional notes...',
      appSubmit: 'Send request',
      ideaTitleLabel: 'Short summary',
      ideaTitleHint: 'For example: automatic update checks over Wi-Fi only.',
      ideaTitlePlaceholder: 'Short idea title',
      ideaTitleError: 'Enter a short summary of your idea (at least 4 characters).',
      ideaDetailsLabel: 'Details',
      ideaDetailsHint: 'What you would like to add or improve, and what problem it solves.',
      ideaDetailsPlaceholder: 'Describe the use case and desired behavior...',
      ideaDetailsError: 'Describe your idea in more detail (at least 10 characters).',
      ideaAreaLegend: 'Area',
      ideaAreaHint: 'Optional. Click the selected option again to clear.',
      areaInterface: 'Interface',
      areaSources: 'Sources',
      areaInstall: 'Installation',
      areaNotifications: 'Notifications',
      areaOther: 'Other',
      ideaSubmit: 'Send idea',
      resetBtn: 'Clear',
      sending: 'Sending...',
      privacyNotePrefix: 'Anonymous: no account or cookies. Submissions go straight to wystore.ru and are forwarded to the maintainer. Page views are counted by our own server without third-party services or stored IP addresses: ',
      backHome: 'Back to Wy Store home',
      footerPrivacy: 'Privacy Policy',
      footerChat: 'Telegram chat',
      footerIssues: 'GitHub Issues',
      rightsholdersLabel: 'For rights holders (takedown or catalog inquiries):',
      rightsholdersReveal: 'Show email',
      rightsholdersCopy: 'Copy',
      rightsholdersCopied: 'Copied',
      rightsholdersCopyFail: 'Copy manually',
      tooFastTitle: 'Submitted too quickly',
      tooFastText: 'Please wait a couple of seconds and submit again.',
      sentTitle: 'Submission received',
      sentBugText: 'Thank you. Your bug report was sent anonymously.',
      sentAppText: 'Thank you. Your app request was sent anonymously.',
      sentIdeaText: 'Thank you. Your idea was sent anonymously.',
      sentRefLabel: 'Reference ID:',
      sentOpenLink: 'Open link',
      submitAnother: 'Submit another request',
      fallbackTitle: 'Report ready — choose how to send it',
      fallbackText: 'The anonymous /api/feedback relay is not enabled on this server yet, so nothing left your browser. Copy the formatted Markdown report or open a prefilled GitHub Issue.',
      copyBtn: 'Copy formatted report',
      copiedMsg: 'Report copied to clipboard',
      copyFailMsg: 'Could not copy automatically — expand the preview below and copy manually.',
      openGhBtn: 'Open prefilled GitHub Issue',
      previewSummary: 'View formatted Markdown',
      truncatedNote: '(diagnostics truncated for URL length; use "Copy formatted report" for the full text)',
      serverErrTitle: 'Could not reach the feedback relay',
      serverErrText: 'The server returned an error. You can still copy the formatted report or open a prefilled GitHub Issue.'
    }
  };

  let currentLang = 'ru';
  const lastResults = { bug: null, app_request: null, idea: null };
  const lastSubmittedAt = new WeakMap();

  const t = (key) => (I18N[currentLang] && I18N[currentLang][key]) || I18N.ru[key] || key;

  /* -------------------------------------------------------------------------
   * Theme & dynamic accent management (?theme=dark|light, ?accent=RRGGBB)
   * ---------------------------------------------------------------------- */
  const metaColorScheme = document.querySelector('meta[name="color-scheme"]');
  const metaThemeColor = document.getElementById('theme-color-meta');
  const darkQuery = window.matchMedia('(prefers-color-scheme: dark)');
  const initialParams = new URLSearchParams(window.location.search);
  const rawUrlTheme = (initialParams.get('theme') || '').toLowerCase();
  let urlThemeOverride = rawUrlTheme === 'light' || rawUrlTheme === 'dark' ? rawUrlTheme : null;
  const rawUrlAccent = (initialParams.get('accent') || '').trim().replace(/^#/, '');
  const customAccentHex = /^[0-9a-f]{6}$/i.test(rawUrlAccent) ? rawUrlAccent.toLowerCase() : null;

  function mixChannel(a, b, ratio) {
    return Math.round(a + (b - a) * ratio);
  }

  function rgbToHex(r, g, b) {
    return `#${[r, g, b].map((n) => Math.max(0, Math.min(255, n)).toString(16).padStart(2, '0')).join('')}`;
  }

  function srgbChannel(c) {
    const v = c / 255;
    return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
  }

  function relativeLuminance(r, g, b) {
    return 0.2126 * srgbChannel(r) + 0.7152 * srgbChannel(g) + 0.0722 * srgbChannel(b);
  }

  function contrastRatio(l1, l2) {
    return (Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05);
  }

  function applyCustomAccent(hexNoHash, isDark) {
    if (!hexNoHash) return;
    const hex = `#${hexNoHash}`;
    const r = parseInt(hexNoHash.slice(0, 2), 16);
    const g = parseInt(hexNoHash.slice(2, 4), 16);
    const b = parseInt(hexNoHash.slice(4, 6), 16);
    const accentLum = relativeLuminance(r, g, b);
    const darkInkLum = relativeLuminance(20, 21, 24);
    const accentInk = contrastRatio(accentLum, 1) >= contrastRatio(accentLum, darkInkLum) ? '#ffffff' : '#141518';
    const hoverTarget = isDark ? (accentLum > 0.72 ? 0 : 255) : (accentLum < 0.06 ? 255 : 0);
    const accentHover = rgbToHex(
      mixChannel(r, hoverTarget, 0.14),
      mixChannel(g, hoverTarget, 0.14),
      mixChannel(b, hoverTarget, 0.14)
    );
    const surfaceLum = isDark ? relativeLuminance(29, 30, 36) : 1;
    const textTarget = isDark ? 255 : 20;
    let tr = r;
    let tg = g;
    let tb = b;
    for (let i = 0; i < 12 && contrastRatio(relativeLuminance(tr, tg, tb), surfaceLum) < 4.5; i++) {
      tr = mixChannel(tr, textTarget, 0.18);
      tg = mixChannel(tg, textTarget, 0.18);
      tb = mixChannel(tb, textTarget, 0.18);
    }
    const accentText = rgbToHex(tr, tg, tb);
    const accentSoft = `rgba(${r}, ${g}, ${b}, ${isDark ? 0.15 : 0.11})`;
    const accentBorder = `rgba(${r}, ${g}, ${b}, 0.44)`;
    const accentGlow = `rgba(${r}, ${g}, ${b}, ${isDark ? 0.16 : 0.14})`;
    const accentGlowB = `rgba(${r}, ${g}, ${b}, 0.08)`;
    const st = document.documentElement.style;
    st.setProperty('--accent', hex);
    st.setProperty('--accent-hover', accentHover);
    st.setProperty('--accent-soft', accentSoft);
    st.setProperty('--accent-border', accentBorder);
    st.setProperty('--accent-glow', accentGlow);
    st.setProperty('--accent-ink', accentInk);
    st.setProperty('--fb-accent', hex);
    st.setProperty('--fb-accent-btn', hex);
    st.setProperty('--fb-accent-btn-hover', accentHover);
    st.setProperty('--fb-accent-btn-ink', accentInk);
    st.setProperty('--fb-accent-text', accentText);
    st.setProperty('--fb-accent-wash', accentSoft);
    st.setProperty('--fb-accent-border', accentBorder);
    st.setProperty('--fb-glow-a', accentGlow);
    st.setProperty('--fb-glow-b', accentGlowB);
  }

  function readStoredTheme() {
    try {
      const value = localStorage.getItem(THEME_STORAGE_KEY);
      return value === 'light' || value === 'dark' ? value : null;
    } catch {
      return null;
    }
  }

  function writeStoredTheme(value) {
    try {
      if (value === 'light' || value === 'dark') {
        localStorage.setItem(THEME_STORAGE_KEY, value);
      } else {
        localStorage.removeItem(THEME_STORAGE_KEY);
      }
    } catch {
      // Storage blocked: still apply in-memory to document.
    }
  }

  function getSystemTheme() {
    return darkQuery.matches ? 'dark' : 'light';
  }

  function getActiveThemeSetting() {
    return urlThemeOverride || readStoredTheme();
  }

  function getResolvedTheme(active = getActiveThemeSetting()) {
    return active || getSystemTheme();
  }

  function applyTheme(active) {
    if (active === 'light' || active === 'dark') {
      if (metaColorScheme) metaColorScheme.content = active;
      document.documentElement.setAttribute('data-theme', active);
    } else {
      if (metaColorScheme) metaColorScheme.content = 'light dark';
      document.documentElement.removeAttribute('data-theme');
    }
    const resolved = getResolvedTheme(active);
    if (metaThemeColor) {
      metaThemeColor.content = resolved === 'dark' ? '#15161a' : '#f4f3ef';
    }
    if (customAccentHex) {
      applyCustomAccent(customAccentHex, resolved === 'dark');
    }
  }

  applyTheme(getActiveThemeSetting());

  const themeToggle = document.getElementById('theme-toggle');
  if (themeToggle) {
    themeToggle.addEventListener('click', () => {
      const currentResolved = getResolvedTheme();
      const target = currentResolved === 'dark' ? 'light' : 'dark';
      const system = getSystemTheme();
      const nextStored = target === system ? null : target;
      urlThemeOverride = null;
      writeStoredTheme(nextStored);
      applyTheme(nextStored);
      updateUrlParam('theme', null);
    });
  }

  // Keep meta theme-color in sync when OS scheme changes; never clear user's stored override.
  darkQuery.addEventListener('change', () => {
    applyTheme(getActiveThemeSetting());
  });

  window.addEventListener('storage', (event) => {
    if (event.key === THEME_STORAGE_KEY && !urlThemeOverride) {
      applyTheme(readStoredTheme());
    }
  });

  /* -------------------------------------------------------------------------
   * Language toggle (default RU, respects ?lang=en)
   * ---------------------------------------------------------------------- */
  const brandLink = document.getElementById('brand-link');
  const footerHomeLink = document.getElementById('footer-home-link');
  const footerPrivacyLink = document.getElementById('footer-privacy-link');
  const langButtons = [...document.querySelectorAll('.fb-lang-btn')];

  function renderPrivacyNote(el) {
    const link = document.createElement('a');
    link.href = 'https://stats.wyrtensi.ru/';
    link.target = '_blank';
    link.rel = 'noopener';
    link.textContent = 'stats.wyrtensi.ru';
    el.replaceChildren(
      document.createTextNode(t('privacyNotePrefix')),
      link,
      document.createTextNode('.')
    );
  }

  function updateUrlParam(key, value) {
    try {
      const url = new URL(window.location.href);
      if (value) url.searchParams.set(key, value);
      else url.searchParams.delete(key);
      window.history.replaceState(null, '', url.pathname + url.search + url.hash);
    } catch {
      // Ignore history API restrictions (e.g. file://).
    }
  }

  function applyLanguage(lang, syncUrl = false) {
    currentLang = lang === 'en' ? 'en' : 'ru';
    document.documentElement.lang = currentLang;
    document.title = t('docTitle');

    for (const el of document.querySelectorAll('[data-i18n]')) {
      const key = el.dataset.i18n;
      if (key === 'privacyNote') {
        renderPrivacyNote(el);
      } else {
        el.textContent = t(key);
      }
    }
    for (const el of document.querySelectorAll('[data-i18n-placeholder]')) {
      el.setAttribute('placeholder', t(el.dataset.i18nPlaceholder));
    }
    for (const el of document.querySelectorAll('[data-i18n-aria]')) {
      el.setAttribute('aria-label', t(el.dataset.i18nAria));
    }
    for (const el of document.querySelectorAll('[data-i18n-title]')) {
      el.setAttribute('title', t(el.dataset.i18nTitle));
    }

    const homeHref = currentLang === 'en' ? '../en/' : '../';
    const privacyHref = currentLang === 'en' ? '../en/privacy/' : '../privacy/';
    if (brandLink) brandLink.setAttribute('href', homeHref);
    if (footerHomeLink) footerHomeLink.setAttribute('href', homeHref);
    if (footerPrivacyLink) footerPrivacyLink.setAttribute('href', privacyHref);

    for (const btn of langButtons) {
      btn.setAttribute('aria-pressed', btn.dataset.lang === currentLang ? 'true' : 'false');
    }

    // Re-validate smart Google Play input so custom validity message matches language.
    validatePlayInput(false);

    // Re-render any open result panels in the newly selected language.
    if (lastResults.bug) renderResult(document.getElementById('bug-result'), lastResults.bug);
    if (lastResults.app_request) renderResult(document.getElementById('app-result'), lastResults.app_request);
    if (lastResults.idea) renderResult(document.getElementById('idea-result'), lastResults.idea);
    if (contactSlot && contactSlot.dataset.revealed === '1') {
      const copyBtn = contactSlot.querySelector('.fb-contact-copy');
      if (copyBtn) copyBtn.textContent = t('rightsholdersCopy');
    }

    if (syncUrl) {
      updateUrlParam('lang', currentLang === 'en' ? 'en' : null);
    }
  }

  for (const btn of langButtons) {
    btn.addEventListener('click', () => {
      if (btn.dataset.lang !== currentLang) {
        applyLanguage(btn.dataset.lang, true);
      }
    });
  }

  /* -------------------------------------------------------------------------
   * Accessible segmented tabs (role="tablist", arrow/Home/End, ?tab=app)
   * ---------------------------------------------------------------------- */
  const tabs = [...document.querySelectorAll('[role="tab"]')];
  const panels = new Map(
    tabs.map((tab) => [tab.dataset.tab, document.getElementById(tab.getAttribute('aria-controls'))])
  );

  function activateTab(tabName, { focus = false, syncUrl = false } = {}) {
    const validName = panels.has(tabName) ? tabName : 'bug';
    for (const tab of tabs) {
      const selected = tab.dataset.tab === validName;
      tab.setAttribute('aria-selected', selected ? 'true' : 'false');
      tab.tabIndex = selected ? 0 : -1;
      const panel = panels.get(tab.dataset.tab);
      if (panel) panel.hidden = !selected;
      if (selected && focus) tab.focus();
    }
    if (syncUrl) {
      updateUrlParam('tab', validName === 'bug' ? null : validName);
    }
  }

  for (const tab of tabs) {
    tab.addEventListener('click', () => {
      activateTab(tab.dataset.tab, { syncUrl: true });
    });

    tab.addEventListener('keydown', (event) => {
      const idx = tabs.indexOf(tab);
      let nextIdx = null;
      if (event.key === 'ArrowRight') nextIdx = (idx + 1) % tabs.length;
      else if (event.key === 'ArrowLeft') nextIdx = (idx - 1 + tabs.length) % tabs.length;
      else if (event.key === 'Home') nextIdx = 0;
      else if (event.key === 'End') nextIdx = tabs.length - 1;
      if (nextIdx === null) return;
      event.preventDefault();
      activateTab(tabs[nextIdx].dataset.tab, { focus: true, syncUrl: true });
    });
  }

  for (const radio of document.querySelectorAll('input[type="radio"][data-optional-radio]')) {
    let wasChecked = false;
    const wrapper = radio.closest('.fb-pill') || radio;
    wrapper.addEventListener('pointerdown', () => {
      wasChecked = radio.checked;
    });
    radio.addEventListener('click', () => {
      if (wasChecked) {
        radio.checked = false;
        wasChecked = false;
      }
    });
  }

  /* -------------------------------------------------------------------------
   * Smart Google Play URL / package name parser & live preview
   * ---------------------------------------------------------------------- */
  const appNameInput = document.getElementById('app-name');
  const appInput = document.getElementById('app-input');
  const appPreview = document.getElementById('app-preview');
  const appPreviewPkg = document.getElementById('app-preview-pkg');
  const appPreviewLink = document.getElementById('app-preview-link');

  function extractPackageName(raw) {
    const text = (raw || '').trim();
    if (!text) return { valid: false, empty: true, packageName: null, sourceUrl: null };

    if (PACKAGE_RE.test(text)) {
      return {
        valid: true,
        empty: false,
        packageName: text,
        sourceUrl: `https://play.google.com/store/apps/details?id=${encodeURIComponent(text)}`
      };
    }

    // Attempt to parse as Google Play URL (with or without explicit scheme)
    let candidate = text;
    if (/^(?:www\.)?play\.google\.com\//i.test(candidate)) {
      candidate = 'https://' + candidate;
    }

    try {
      const parsed = new URL(candidate);
      const host = parsed.hostname.toLowerCase();
      const isPlayAppUrl = host === 'play.google.com' && /^\/store\/apps(?:\/|$)/i.test(parsed.pathname);
      const isMarketUrl = parsed.protocol === 'market:' && (host === 'details' || parsed.pathname === '//details');
      if (isPlayAppUrl || isMarketUrl) {
        const id = (parsed.searchParams.get('id') || '').trim();
        if (PACKAGE_RE.test(id)) {
          return {
            valid: true,
            empty: false,
            packageName: id,
            sourceUrl: `https://play.google.com/store/apps/details?id=${encodeURIComponent(id)}`
          };
        }
      }
    } catch {
      // Fall through to invalid state.
    }

    return { valid: false, empty: false, packageName: null, sourceUrl: null };
  }

  function validatePlayInput(updateVisual = true, requireEither = false) {
    if (!appInput) return null;
    const parsed = extractPackageName(appInput.value);
    const hasName = Boolean(appNameInput && appNameInput.value.trim());

    if (parsed.empty) {
      appInput.setCustomValidity('');
      if (appPreview) appPreview.hidden = true;
    } else if (parsed.valid) {
      appInput.setCustomValidity('');
      if (appPreview && appPreviewPkg && appPreviewLink) {
        appPreviewPkg.textContent = parsed.packageName;
        appPreviewLink.href = parsed.sourceUrl;
        appPreview.hidden = false;
      }
    } else {
      appInput.setCustomValidity(t('appInputError'));
      if (appPreview) appPreview.hidden = true;
    }

    if (appNameInput) {
      if (hasName || !parsed.empty) {
        appNameInput.setCustomValidity('');
        appNameInput.classList.remove('user-invalid-fallback');
      } else if (requireEither) {
        appNameInput.setCustomValidity(t('appAtLeastOneError'));
      } else if (appNameInput.validity.customError) {
        appNameInput.setCustomValidity(t('appAtLeastOneError'));
      }
    }

    if (updateVisual) {
      syncAria(appInput, false);
      if (appNameInput) syncAria(appNameInput, false);
    }
    return parsed;
  }

  if (appInput) {
    appInput.addEventListener('input', () => validatePlayInput(true, false));
    appInput.addEventListener('blur', () => validatePlayInput(true, false));
  }
  if (appNameInput) {
    appNameInput.addEventListener('input', () => validatePlayInput(true, false));
    appNameInput.addEventListener('blur', () => validatePlayInput(true, false));
  }

  /* -------------------------------------------------------------------------
   * Accessible validation & ARIA sync (modern-web-guidance:
   * accessible-error-announcement + validate-input-after-interaction)
   * ---------------------------------------------------------------------- */
  const announcer = document.getElementById('sr-announcer');
  const supportsUserInvalid = typeof CSS !== 'undefined' && CSS.supports && CSS.supports('selector(:user-invalid)');
  const flagged = new WeakSet();
  const announced = new WeakSet();
  const fallbackDirty = new WeakMap();
  let announceTimer = null;
  let announcedField = null;

  function linkError(el, shown) {
    const errorId = el.dataset.error;
    if (!errorId) return;
    const ids = (el.getAttribute('aria-describedby') || '')
      .split(/\s+/)
      .filter((id) => id && id !== errorId);
    if (shown) ids.push(errorId);
    if (ids.length) el.setAttribute('aria-describedby', ids.join(' '));
    else el.removeAttribute('aria-describedby');
  }

  function spokenText(node) {
    const copy = node.cloneNode(true);
    copy.querySelectorAll('[aria-hidden="true"]').forEach((n) => n.remove());
    return copy.textContent.replace(/\s+/g, ' ').trim();
  }

  function announcePolite(message, delayMs = 0) {
    if (!announcer) return;
    clearTimeout(announceTimer);
    announcer.textContent = '';
    if (delayMs > 0) {
      announceTimer = setTimeout(() => {
        announcer.textContent = message;
      }, delayMs);
    } else {
      requestAnimationFrame(() => {
        announcer.textContent = message;
      });
    }
  }

  function announceError(el) {
    const errorEl = el.dataset.error ? document.getElementById(el.dataset.error) : null;
    if (!errorEl) return;
    const labelText = el.labels && el.labels[0] ? `${spokenText(el.labels[0])}: ` : '';
    announcedField = el;
    announcePolite(labelText + spokenText(errorEl), 500);
  }

  function isFieldUserInvalid(el) {
    return (supportsUserInvalid && el.matches(':user-invalid')) || el.classList.contains('user-invalid-fallback');
  }

  function syncAria(el, announce = false) {
    if (!el || !el.matches || !el.matches('input, select, textarea')) return;
    if (el.name === 'website' || el.type === 'radio') return;

    const invalid = isFieldUserInvalid(el);
    if (invalid) {
      if (announce && !announced.has(el)) {
        announceError(el);
        announced.add(el);
      }
      el.setAttribute('aria-invalid', 'true');
      linkError(el, true);
      flagged.add(el);
    } else if (flagged.has(el) || el.getAttribute('aria-invalid') !== 'true') {
      el.setAttribute('aria-invalid', 'false');
      linkError(el, false);
      flagged.delete(el);
      announced.delete(el);
      if (announcedField === el) {
        clearTimeout(announceTimer);
        if (announcer) announcer.textContent = '';
      }
    }
  }

  function updateFallbackState(el) {
    if (supportsUserInvalid || !el || !el.validity) return;
    const valid = el.validity.valid;
    el.classList.toggle('user-invalid-fallback', !valid);
    el.classList.toggle('user-valid-fallback', valid);
  }

  // Initialize every text/textarea field at aria-invalid="false" to avoid premature AT alerts.
  for (const el of document.querySelectorAll('form input, form select, form textarea')) {
    syncAria(el, false);
  }

  document.addEventListener('blur', (event) => {
    const el = event.target;
    if (!el || !el.matches || !el.matches('input, select, textarea')) return;
    if (el.id === 'bug-package' && el.value !== el.value.trim()) {
      el.value = el.value.trim();
    }
    if (el.classList.contains('user-invalid-fallback') && el.validity && el.validity.valid) {
      el.classList.remove('user-invalid-fallback');
    }
    if (!supportsUserInvalid) {
      const state = fallbackDirty.get(el) || { interacted: false, blurred: false };
      state.blurred = true;
      fallbackDirty.set(el, state);
      if (state.interacted) updateFallbackState(el);
    }
    syncAria(el, true);
  }, true);

  document.addEventListener('input', (event) => {
    const el = event.target;
    if (!el || !el.matches || !el.matches('input, select, textarea')) return;
    if (el.classList.contains('user-invalid-fallback') && el.validity && el.validity.valid) {
      el.classList.remove('user-invalid-fallback');
    }
    if (!supportsUserInvalid) {
      const state = fallbackDirty.get(el) || { interacted: false, blurred: false };
      state.interacted = true;
      fallbackDirty.set(el, state);
      if (state.blurred) updateFallbackState(el);
    }
    if (el.hasAttribute('aria-invalid')) syncAria(el, false);
  });

  document.addEventListener('change', (event) => {
    const el = event.target;
    if (!el || !el.matches || !el.matches('input, select, textarea')) return;
    if (el.classList.contains('user-invalid-fallback') && el.validity && el.validity.valid) {
      el.classList.remove('user-invalid-fallback');
    }
    if (!supportsUserInvalid) {
      const state = fallbackDirty.get(el) || { interacted: false, blurred: false };
      state.interacted = true;
      fallbackDirty.set(el, state);
      if (state.blurred) updateFallbackState(el);
    }
    syncAria(el, true);
  }, true);

  document.addEventListener('invalid', (event) => {
    const el = event.target;
    // Flag submit-failed fields explicitly since novalidate suppresses native :user-invalid promotion.
    el.classList.add('user-invalid-fallback');
    if (!supportsUserInvalid) {
      fallbackDirty.set(el, { interacted: true, blurred: true });
      updateFallbackState(el);
    }
    announced.add(el);
    syncAria(el, false);
  }, true);

  document.addEventListener('reset', (event) => {
    const form = event.target;
    if (!form || form.tagName !== 'FORM') return;
    const preserveResult = form.dataset.preserveResult === '1';
    delete form.dataset.preserveResult;
    const kind = form.dataset.kind;
    if (kind && !preserveResult) {
      lastResults[kind] = null;
      const resultId = kind === 'bug' ? 'bug-result' : kind === 'idea' ? 'idea-result' : 'app-result';
      const resultBox = document.getElementById(resultId);
      if (resultBox) {
        resultBox.hidden = true;
        resultBox.replaceChildren();
      }
    }
    if (form.id === 'app-form') {
      if (appInput) appInput.setCustomValidity('');
      if (appNameInput) appNameInput.setCustomValidity('');
      if (appPreview) appPreview.hidden = true;
    }
    setTimeout(() => {
      for (const el of form.elements) {
        fallbackDirty.delete(el);
        el.classList.remove('user-invalid-fallback', 'user-valid-fallback');
        syncAria(el, false);
      }
    });
  }, true);

  /* -------------------------------------------------------------------------
   * Markdown formatting & GitHub prefilled issue URL builder
   * ---------------------------------------------------------------------- */
  function buildBugMarkdown(payload) {
    const lines = [
      `## ${payload.title}`,
      '',
      '### Details',
      payload.details
    ];
    const envLines = [];
    if (payload.appVersion) envLines.push(`- **Wy Store version:** ${payload.appVersion}`);
    if (payload.device) envLines.push(`- **Device / Android:** ${payload.device}`);
    if (payload.packageName) envLines.push(`- **Affected app:** ${payload.packageName}`);
    if (envLines.length) {
      lines.push('', '### Environment', ...envLines);
    }
    if (payload.diagnostics) {
      lines.push('', '### Diagnostics', '```text', payload.diagnostics, '```');
    }
    return lines.join('\n');
  }

  function buildAppMarkdown(payload) {
    const heading = payload.appName && payload.packageName
      ? `${payload.appName} (${payload.packageName})`
      : (payload.appName || payload.packageName || 'App request');
    const lines = [
      `## App request: ${heading}`,
      ''
    ];
    if (payload.appName) lines.push(`- **App name:** ${payload.appName}`);
    if (payload.packageName) lines.push(`- **Package name:** \`${payload.packageName}\``);
    if (payload.playUrl) lines.push(`- **Google Play:** ${payload.playUrl}`);
    if (payload.note) {
      lines.push('', '### Notes', payload.note);
    }
    return lines.join('\n');
  }

  function buildIdeaMarkdown(payload) {
    const lines = [
      `## ${payload.title}`,
      '',
      '### Idea / Suggestion',
      payload.details
    ];
    if (payload.area) {
      lines.push('', `- **Area:** ${payload.area}`);
    }
    return lines.join('\n');
  }

  function buildGitHubUrl(kind, payload, fullMarkdown) {
    let body = fullMarkdown;
    if (body.length > MAX_GH_BODY_CHARS) {
      body = `${body.slice(0, MAX_GH_BODY_CHARS)}\n\n${t('truncatedNote')}`;
    }

    if (kind === 'bug') {
      const url = new URL(GITHUB_BUG_NEW);
      url.searchParams.set('title', payload.title);
      url.searchParams.set('labels', 'bug');
      url.searchParams.set('body', body);
      return url.toString();
    }

    if (kind === 'idea') {
      const url = new URL(GITHUB_BUG_NEW);
      url.searchParams.set('title', payload.title);
      url.searchParams.set('labels', 'enhancement');
      url.searchParams.set('body', body);
      return url.toString();
    }

    const url = new URL(GITHUB_APP_NEW);
    const issueTitle = payload.appName && payload.packageName
      ? `Add ${payload.appName} (${payload.packageName})`
      : `Add ${payload.appName || payload.packageName}`;
    url.searchParams.set('title', issueTitle);
    url.searchParams.set('labels', 'app-request');
    url.searchParams.set('body', body);
    return url.toString();
  }

  async function copyText(text) {
    if (navigator.clipboard && window.isSecureContext) {
      try {
        await navigator.clipboard.writeText(text);
        return true;
      } catch {
        // Fall through to execCommand fallback.
      }
    }
    const helper = document.createElement('textarea');
    helper.value = text;
    helper.setAttribute('readonly', '');
    helper.style.position = 'fixed';
    helper.style.insetInlineStart = '-9999px';
    document.body.appendChild(helper);
    helper.select();
    let ok = false;
    try {
      ok = document.execCommand('copy');
    } catch {
      ok = false;
    }
    helper.remove();
    return ok;
  }

  /* -------------------------------------------------------------------------
   * Result panel rendering (safe DOM nodes, zero HTML string injection)
   * ---------------------------------------------------------------------- */
  function createSvg(paths) {
    const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
    svg.setAttribute('viewBox', '0 0 20 20');
    svg.setAttribute('width', '20');
    svg.setAttribute('height', '20');
    svg.setAttribute('fill', 'none');
    svg.setAttribute('stroke', 'currentColor');
    svg.setAttribute('stroke-width', '1.7');
    svg.setAttribute('stroke-linecap', 'round');
    svg.setAttribute('stroke-linejoin', 'round');
    svg.setAttribute('aria-hidden', 'true');
    for (const def of paths) {
      const node = document.createElementNS('http://www.w3.org/2000/svg', def.tag);
      for (const [k, v] of Object.entries(def.attrs)) node.setAttribute(k, v);
      svg.appendChild(node);
    }
    return svg;
  }

  const ICON_OK = [
    { tag: 'circle', attrs: { cx: '10', cy: '10', r: '7.5' } },
    { tag: 'path', attrs: { d: 'M6.8 10.2 9 12.4 13.4 7.8' } }
  ];
  const ICON_INFO = [
    { tag: 'circle', attrs: { cx: '10', cy: '10', r: '7.5' } },
    { tag: 'path', attrs: { d: 'M10 9v4.5M10 6.4h.01' } }
  ];
  const ICON_WARN = [
    { tag: 'circle', attrs: { cx: '10', cy: '10', r: '7.5' } },
    { tag: 'path', attrs: { d: 'M10 6.2v4.6M10 13.6h.01' } }
  ];

  function renderResult(container, state) {
    if (!container || !state) return;
    container.replaceChildren();
    container.className = 'fb-result';

    if (state.mode === 'ok') {
      container.classList.add('fb-result--ok');
      const head = document.createElement('div');
      head.className = 'fb-result-head';
      head.appendChild(createSvg(ICON_OK));

      const title = document.createElement('h2');
      title.className = 'fb-result-title';
      title.textContent = t('sentTitle');
      head.appendChild(title);
      container.appendChild(head);

      const text = document.createElement('p');
      text.className = 'fb-result-text';
      text.textContent = state.kind === 'bug'
        ? t('sentBugText')
        : state.kind === 'idea'
          ? t('sentIdeaText')
          : t('sentAppText');
      container.appendChild(text);

      if (state.ref || state.issueUrl) {
        const refRow = document.createElement('p');
        refRow.className = 'fb-result-ref';
        if (state.ref) {
          const label = document.createElement('span');
          label.textContent = `${t('sentRefLabel')} ${state.ref}`;
          refRow.appendChild(label);
        }
        if (state.issueUrl && /^https:\/\//i.test(state.issueUrl)) {
          const link = document.createElement('a');
          link.href = state.issueUrl;
          link.target = '_blank';
          link.rel = 'noopener';
          link.textContent = t('sentOpenLink');
          refRow.appendChild(link);
        }
        container.appendChild(refRow);
      }

      const actions = document.createElement('div');
      actions.className = 'fb-result-actions';
      const anotherBtn = document.createElement('button');
      anotherBtn.type = 'button';
      anotherBtn.className = 'fb-btn-secondary';
      anotherBtn.textContent = t('submitAnother');
      anotherBtn.addEventListener('click', () => {
        lastResults[state.kind] = null;
        container.hidden = true;
        container.replaceChildren();
        const formId = state.kind === 'bug' ? 'bug-form' : state.kind === 'idea' ? 'idea-form' : 'app-form';
        const form = document.getElementById(formId);
        if (form) {
          form.hidden = false;
          const firstField = form.querySelector('input:not([tabindex="-1"]), textarea');
          if (firstField) firstField.focus();
        }
      });
      actions.appendChild(anotherBtn);
      container.appendChild(actions);
    } else if (state.mode === 'too-fast') {
      container.classList.add('fb-result--warn');
      const head = document.createElement('div');
      head.className = 'fb-result-head';
      head.appendChild(createSvg(ICON_WARN));
      const title = document.createElement('h2');
      title.className = 'fb-result-title';
      title.textContent = t('tooFastTitle');
      head.appendChild(title);
      container.appendChild(head);

      const text = document.createElement('p');
      text.className = 'fb-result-text';
      text.textContent = t('tooFastText');
      container.appendChild(text);
    } else {
      // 'fallback' (404/405/network) or 'server-error' (5xx/4xx with fallback actions)
      container.classList.add(state.mode === 'server-error' ? 'fb-result--warn' : 'fb-result--fallback');
      const head = document.createElement('div');
      head.className = 'fb-result-head';
      head.appendChild(createSvg(state.mode === 'server-error' ? ICON_WARN : ICON_INFO));

      const title = document.createElement('h2');
      title.className = 'fb-result-title';
      title.textContent = state.mode === 'server-error' ? t('serverErrTitle') : t('fallbackTitle');
      head.appendChild(title);
      container.appendChild(head);

      const text = document.createElement('p');
      text.className = 'fb-result-text';
      text.textContent = state.serverMessage || (state.mode === 'server-error' ? t('serverErrText') : t('fallbackText'));
      container.appendChild(text);

      const actions = document.createElement('div');
      actions.className = 'fb-result-actions';

      const copyStatus = document.createElement('span');
      copyStatus.className = 'fb-copy-status';
      copyStatus.setAttribute('aria-live', 'polite');

      const copyBtn = document.createElement('button');
      copyBtn.type = 'button';
      copyBtn.className = 'fb-btn-primary';
      copyBtn.textContent = t('copyBtn');
      copyBtn.addEventListener('click', async () => {
        const copied = await copyText(state.markdown);
        copyStatus.textContent = copied ? t('copiedMsg') : t('copyFailMsg');
        announcePolite(copyStatus.textContent);
      });
      actions.appendChild(copyBtn);

      const ghLink = document.createElement('a');
      ghLink.className = 'fb-btn-secondary';
      ghLink.href = buildGitHubUrl(state.kind, state.payload, state.markdown);
      ghLink.target = '_blank';
      ghLink.rel = 'noopener';
      ghLink.textContent = t('openGhBtn');
      actions.appendChild(ghLink);

      container.appendChild(actions);
      container.appendChild(copyStatus);

      const details = document.createElement('details');
      details.className = 'fb-md-details';
      const summary = document.createElement('summary');
      summary.textContent = t('previewSummary');
      const pre = document.createElement('pre');
      pre.className = 'fb-md-pre';
      pre.textContent = state.markdown;
      details.appendChild(summary);
      details.appendChild(pre);
      container.appendChild(details);
    }

    container.hidden = false;
  }

  /* -------------------------------------------------------------------------
   * Form submission handler (anti-spam + pluggable POST endpoint + fallback)
   * ---------------------------------------------------------------------- */
  function collectPayload(form) {
    const kind = form.dataset.kind;
    const data = new FormData(form);
    const honeypot = String(data.get('website') || '').trim();

    if (kind === 'bug') {
      const payload = {
        kind: 'bug',
        lang: currentLang,
        title: String(data.get('title') || '').trim(),
        details: String(data.get('details') || '').trim(),
        appVersion: String(data.get('appVersion') || '').trim(),
        device: String(data.get('device') || '').trim(),
        packageName: String(data.get('packageName') || '').trim(),
        diagnostics: String(data.get('diagnostics') || '').trim()
      };
      return { kind, honeypot, payload, markdown: buildBugMarkdown(payload) };
    }

    if (kind === 'idea') {
      const payload = {
        kind: 'idea',
        lang: currentLang,
        title: String(data.get('title') || '').trim(),
        details: String(data.get('details') || '').trim(),
        area: String(data.get('area') || '').trim()
      };
      return { kind, honeypot, payload, markdown: buildIdeaMarkdown(payload) };
    }

    const parsed = extractPackageName(String(data.get('appInput') || ''));
    const payload = {
      kind: 'app_request',
      lang: currentLang,
      packageName: parsed.packageName || '',
      playUrl: parsed.sourceUrl || '',
      rawInput: String(data.get('appInput') || '').trim(),
      appName: String(data.get('appName') || '').trim(),
      note: String(data.get('note') || '').trim()
    };
    return { kind, honeypot, payload, markdown: buildAppMarkdown(payload) };
  }

  function completeSubmissionOk(form, resultBox, state) {
    lastSubmittedAt.set(form, Date.now());
    form.dataset.preserveResult = '1';
    form.reset();
    if (state.kind === 'bug') {
      applyBugPrefills();
    }
    form.hidden = true;
    lastResults[state.kind] = state;
    renderResult(resultBox, state);
    if (resultBox) resultBox.focus();
  }

  async function submitFeedbackForm(form) {
    if (form.hidden || form.dataset.submitting === '1') return;

    const kindForGuard = form.dataset.kind;
    const resultIdForGuard = kindForGuard === 'bug' ? 'bug-result' : kindForGuard === 'idea' ? 'idea-result' : 'app-result';
    const prevSubmit = lastSubmittedAt.get(form) || 0;
    if (prevSubmit && Date.now() - prevSubmit < SUBMIT_COOLDOWN_MS) {
      const resultBox = document.getElementById(resultIdForGuard);
      const state = { mode: 'too-fast', kind: kindForGuard };
      lastResults[kindForGuard] = state;
      renderResult(resultBox, state);
      if (resultBox) resultBox.focus();
      return;
    }

    if (form.id === 'app-form') {
      validatePlayInput(true, true);
    }

    // Native constraint validation; focus first invalid control on failure.
    if (!form.checkValidity()) {
      const firstInvalid = form.querySelector(':invalid');
      if (firstInvalid) {
        firstInvalid.focus();
      }
      return;
    }

    const { kind, honeypot, payload, markdown } = collectPayload(form);
    const resultId = kind === 'bug' ? 'bug-result' : kind === 'idea' ? 'idea-result' : 'app-result';
    const resultBox = document.getElementById(resultId);
    const elapsedMs = Date.now() - PAGE_LOADED_AT;

    // Silent honeypot drop: do not contact backend if hidden trap field was filled.
    if (honeypot) {
      const state = { mode: 'ok', kind, ref: null, issueUrl: null };
      completeSubmissionOk(form, resultBox, state);
      return;
    }

    // Load timestamp guard against instant bot submissions.
    if (elapsedMs < MIN_HUMAN_MS) {
      const state = { mode: 'too-fast', kind };
      lastResults[kind] = state;
      renderResult(resultBox, state);
      resultBox.focus();
      return;
    }

    form.dataset.submitting = '1';
    const submitBtn = form.querySelector('[data-submit-btn]');
    const submitLabel = submitBtn ? submitBtn.querySelector('span') : null;
    const originalKey = kind === 'bug' ? 'bugSubmit' : kind === 'idea' ? 'ideaSubmit' : 'appSubmit';
    if (submitBtn) submitBtn.disabled = true;
    if (submitLabel) submitLabel.textContent = t('sending');

    const endpoint = form.dataset.endpoint || form.getAttribute('action') || '/api/feedback';
    const controller = new AbortController();
    const timeoutId = setTimeout(() => controller.abort(), 8000);

    try {
      const response = await fetch(endpoint, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Accept: 'application/json'
        },
        body: JSON.stringify({
          ...payload,
          website: '',
          elapsedMs,
          submittedAt: new Date().toISOString()
        }),
        signal: controller.signal
      });

      const contentType = (response.headers.get('content-type') || '').toLowerCase();
      const isJson = contentType.includes('application/json');

      if (response.ok && isJson) {
        const body = await response.json().catch(() => ({}));
        const ref = body.id || body.ticket || body.reference || body.number || null;
        const issueUrl = body.issueUrl || body.url || null;
        const state = { mode: 'ok', kind, ref: ref ? String(ref) : null, issueUrl };
        completeSubmissionOk(form, resultBox, state);
      } else if (response.status === 404 || response.status === 405 || response.status === 501 || !isJson) {
        // Expected while backend relay is not yet deployed (including static 404/HTML rewrite).
        const state = { mode: 'fallback', kind, payload, markdown };
        lastResults[kind] = state;
        renderResult(resultBox, state);
        resultBox.focus();
      } else {
        const body = await response.json().catch(() => ({}));
        const serverMessage = typeof body.error === 'string' && body.error.trim() ? body.error.trim() : null;
        const state = { mode: 'server-error', kind, payload, markdown, serverMessage };
        lastResults[kind] = state;
        renderResult(resultBox, state);
        resultBox.focus();
      }
    } catch {
      const state = { mode: 'fallback', kind, payload, markdown };
      lastResults[kind] = state;
      renderResult(resultBox, state);
      resultBox.focus();
    } finally {
      clearTimeout(timeoutId);
      delete form.dataset.submitting;
      if (submitBtn) submitBtn.disabled = false;
      if (submitLabel) submitLabel.textContent = t(originalKey);
    }
  }

  for (const form of document.querySelectorAll('form[data-endpoint]')) {
    form.setAttribute('novalidate', '');
    form.addEventListener('submit', (event) => {
      event.preventDefault();
      submitFeedbackForm(form);
    });
  }

  /* -------------------------------------------------------------------------
   * Initial URL params (?lang=ru|en|uk|be|kk|uz, ?tab=bug|app|idea, ?ver=, ?device=)
   * ---------------------------------------------------------------------- */
  function normalizeLangParam(raw) {
    const clean = (raw || '').trim().toLowerCase();
    if (!clean) return 'ru';
    const primary = clean.split(/[-_]/)[0];
    if (primary === 'ru' || primary === 'uk' || primary === 'be' || primary === 'kk' || primary === 'uz') {
      return 'ru';
    }
    return 'en';
  }

  const initialLang = normalizeLangParam(initialParams.get('lang'));
  const rawTab = (initialParams.get('tab') || '').toLowerCase();
  const initialTab = rawTab === 'app' ? 'app' : rawTab === 'idea' ? 'idea' : 'bug';

  const verPrefill = (initialParams.get('ver') || '').trim().slice(0, 40);
  const devicePrefill = (initialParams.get('device') || '').trim().slice(0, 100);
  const bugVersionInput = document.getElementById('bug-version');
  const bugDeviceInput = document.getElementById('bug-device');

  function applyBugPrefills() {
    if (verPrefill && bugVersionInput && !bugVersionInput.value) {
      bugVersionInput.value = verPrefill;
    }
    if (devicePrefill && bugDeviceInput && !bugDeviceInput.value) {
      bugDeviceInput.value = devicePrefill;
    }
  }

  applyBugPrefills();

  /* -------------------------------------------------------------------------
   * Bot-protected click-to-reveal rights-holder contact in footer
   * ---------------------------------------------------------------------- */
  const contactRevealBtn = document.getElementById('fb-contact-reveal');
  const contactSlot = document.getElementById('fb-contact-slot');

  if (contactRevealBtn && contactSlot) {
    contactRevealBtn.addEventListener('click', () => {
      if (contactSlot.dataset.revealed === '1') return;
      const address = String.fromCharCode(...CONTACT_CODES.map((code) => code - CONTACT_SHIFT));
      const scheme = ['mai', 'lto:'].join('');

      contactSlot.textContent = '';
      contactSlot.setAttribute('data-nosnippet', '');
      contactSlot.dataset.revealed = '1';
      contactSlot.hidden = false;

      const link = document.createElement('a');
      link.href = scheme + address;
      link.textContent = address;
      contactSlot.appendChild(link);

      const copyBtn = document.createElement('button');
      copyBtn.type = 'button';
      copyBtn.className = 'fb-contact-copy';
      copyBtn.textContent = t('rightsholdersCopy');
      contactSlot.appendChild(copyBtn);

      const status = document.createElement('span');
      status.className = 'fb-contact-status';
      status.setAttribute('aria-live', 'polite');
      contactSlot.appendChild(status);

      copyBtn.addEventListener('click', async () => {
        const ok = await copyText(address);
        status.textContent = ok ? t('rightsholdersCopied') : t('rightsholdersCopyFail');
        announcePolite(status.textContent);
      });

      contactRevealBtn.setAttribute('aria-expanded', 'true');
      contactRevealBtn.hidden = true;
      link.focus();
    });
  }

  applyLanguage(initialLang, false);
  activateTab(initialTab, { syncUrl: false });
})();
