(() => {
  'use strict';

  const PACKAGE_RE = /^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$/;
  const tg = window.Telegram && window.Telegram.WebApp ? window.Telegram.WebApp : null;

  const I18N = {
    ru: {
      docTitle: 'Wy Store — Обратная связь',
      headerSub: 'Обратная связь',
      langGroupAria: 'Язык интерфейса',
      tablistAria: 'Тип обращения',
      envNotice: 'Эта форма работает внутри Telegram Mini App. Откройте её через @wystore_feedback_bot.',
      tabBug: 'Ошибка',
      tabApp: 'Приложение',
      tabIdea: 'Идея',
      requiredNote: 'Поля со звёздочкой * обязательны.',
      bugTitleLabel: 'Коротко о проблеме',
      bugTitlePlaceholder: 'Например: не скачивается обновление банка',
      bugTitleError: 'Укажите короткий заголовок проблемы (минимум 4 символа).',
      bugDetailsLabel: 'Описание и шаги воспроизведения',
      bugDetailsPlaceholder: 'Что вы сделали, что ожидали и что произошло...',
      bugDetailsError: 'Опишите проблему подробнее (минимум 10 символов).',
      bugSourceLegend: 'Источник',
      sourceOther: 'Другое',
      bugVersionLabel: 'Версия Wy Store',
      bugDeviceLabel: 'Android и модель',
      bugPackageLabel: 'Package name приложения',
      bugPackageHint: 'Необязательно. Например: ru.sberbankmobile или com.example.app.',
      bugPackageError: 'Введите корректный package name латиницей с точкой, например com.example.app.',
      bugDiagnosticsLabel: 'Диагностика или текст ошибки',
      bugSubmit: 'Отправить отчёт',
      appInputLabel: 'Ссылка на Google Play или package name',
      appInputHint: 'Вставьте ссылку play.google.com/store/apps/details?id=... или package name com.example.app.',
      appInputError: 'Вставьте ссылку на Google Play с параметром ?id=... или корректный package name (например, com.example.app).',
      pkgDetectedLabel: 'Распознан package name',
      pkgOpenPlay: 'Google Play',
      appNameLabel: 'Название приложения',
      appNameHint: 'Необязательно — помогает быстрее проверить заявку.',
      appNoteLabel: 'Комментарий или устройство',
      appNotePlaceholder: 'Например: нужна версия для Android TV...',
      appSubmit: 'Отправить запрос',
      ideaTitleLabel: 'Коротко об идее',
      ideaTitlePlaceholder: 'Например: переключение темы по расписанию',
      ideaTitleError: 'Укажите короткий заголовок идеи (минимум 4 символа).',
      ideaDetailsLabel: 'Описание предложения',
      ideaDetailsPlaceholder: 'Что стоит добавить или улучшить и какую задачу это решит...',
      ideaDetailsError: 'Опишите предложение подробнее (минимум 10 символов).',
      ideaAreaLegend: 'Область',
      ideaAreaHint: 'Необязательно. Повторное нажатие снимает выбор.',
      areaInterface: 'Интерфейс',
      areaSources: 'Источники',
      areaInstall: 'Установка',
      areaNotifications: 'Уведомления',
      areaOther: 'Другое',
      ideaSubmit: 'Отправить идею',
      sending: 'Отправка...',
      doneTitle: 'Обращение отправлено',
      doneTicket: 'Заявка #',
      doneBugText: 'Спасибо! Отчёт об ошибке сохранён и передан разработчику Wy Store.',
      doneAppText: 'Спасибо! Запрос на добавление приложения сохранён и передан разработчику Wy Store.',
      doneIdeaText: 'Спасибо! Ваше предложение сохранено и передано разработчику Wy Store.',
      sendAnother: 'Отправить ещё',
      closeApp: 'Закрыть',
      genericError: 'Не удалось отправить обращение. Попробуйте ещё раз.',
      outsideTelegramError: 'Отправка доступна только внутри Telegram Mini App (@wystore_feedback_bot).'
    },
    en: {
      docTitle: 'Wy Store — Feedback',
      headerSub: 'Feedback',
      langGroupAria: 'Interface language',
      tablistAria: 'Feedback type',
      envNotice: 'This form runs inside Telegram Mini App. Open it via @wystore_feedback_bot.',
      tabBug: 'Bug',
      tabApp: 'App',
      tabIdea: 'Idea',
      requiredNote: 'Fields marked with * are required.',
      bugTitleLabel: 'Short summary',
      bugTitlePlaceholder: 'e.g. bank app update fails to download',
      bugTitleError: 'Enter a short summary of the problem (at least 4 characters).',
      bugDetailsLabel: 'Details and steps to reproduce',
      bugDetailsPlaceholder: 'What you did, what you expected, and what happened...',
      bugDetailsError: 'Describe the issue in more detail (at least 10 characters).',
      bugSourceLegend: 'Source',
      sourceOther: 'Other',
      bugVersionLabel: 'Wy Store version',
      bugDeviceLabel: 'Android & model',
      bugPackageLabel: 'App package name',
      bugPackageHint: 'Optional. For example: ru.sberbankmobile or com.example.app.',
      bugPackageError: 'Enter a valid Android package name using Latin letters and dots, e.g. com.example.app.',
      bugDiagnosticsLabel: 'Diagnostics or error text',
      bugSubmit: 'Send bug report',
      appInputLabel: 'Google Play link or package name',
      appInputHint: 'Paste a play.google.com/store/apps/details?id=... link or a package name like com.example.app.',
      appInputError: 'Paste a Google Play link with ?id=... or a valid Android package name (e.g. com.example.app).',
      pkgDetectedLabel: 'Detected package name',
      pkgOpenPlay: 'Google Play',
      appNameLabel: 'App name',
      appNameHint: 'Optional — helps verify the request faster.',
      appNoteLabel: 'Comment or device note',
      appNotePlaceholder: 'e.g. Android TV build needed...',
      appSubmit: 'Send request',
      ideaTitleLabel: 'Short summary',
      ideaTitlePlaceholder: 'e.g. automatic theme scheduling',
      ideaTitleError: 'Enter a short summary of your idea (at least 4 characters).',
      ideaDetailsLabel: 'Details',
      ideaDetailsPlaceholder: 'What would you like to add or improve, and how would it help...',
      ideaDetailsError: 'Describe your idea in more detail (at least 10 characters).',
      ideaAreaLegend: 'Area',
      ideaAreaHint: 'Optional. Tap the selected option again to clear.',
      areaInterface: 'Interface',
      areaSources: 'Sources',
      areaInstall: 'Installation',
      areaNotifications: 'Notifications',
      areaOther: 'Other',
      ideaSubmit: 'Send idea',
      sending: 'Sending...',
      doneTitle: 'Submission sent',
      doneTicket: 'Ticket #',
      doneBugText: 'Thank you. Your bug report was saved and delivered to the Wy Store maintainer.',
      doneAppText: 'Thank you. Your app request was saved and delivered to the Wy Store maintainer.',
      doneIdeaText: 'Thank you. Your idea was saved and delivered to the Wy Store maintainer.',
      sendAnother: 'Submit another',
      closeApp: 'Close',
      genericError: 'Could not send your submission. Please try again.',
      outsideTelegramError: 'Submission is only available inside the Telegram Mini App (@wystore_feedback_bot).'
    }
  };

  let currentLang = 'ru';
  let activeTab = 'bug';
  let lastSubmission = null;

  const t = (key) => (I18N[currentLang] && I18N[currentLang][key]) || I18N.ru[key] || key;

  /* -------------------------------------------------------------------------
   * Telegram WebApp initialization & colorScheme sync
   * ---------------------------------------------------------------------- */
  function syncTheme() {
    let scheme = 'dark';
    if (tg && (tg.colorScheme === 'light' || tg.colorScheme === 'dark')) {
      scheme = tg.colorScheme;
    } else if (window.matchMedia && window.matchMedia('(prefers-color-scheme: light)').matches) {
      scheme = 'light';
    }
    document.documentElement.setAttribute('data-theme', scheme);

    if (tg) {
      const bgHex = scheme === 'light' ? '#f4f3ef' : '#15161a';
      try {
        if (typeof tg.setHeaderColor === 'function') tg.setHeaderColor(bgHex);
        if (typeof tg.setBackgroundColor === 'function') tg.setBackgroundColor(bgHex);
      } catch {
        // Older Telegram clients may not support hex header/bg colors.
      }
    }
  }

  if (tg) {
    try {
      tg.ready();
      tg.expand();
      if (typeof tg.onEvent === 'function') {
        tg.onEvent('themeChanged', syncTheme);
      }
    } catch {
      // Ignore initialization quirks outside official clients.
    }
  }
  syncTheme();

  const hasServerless = Boolean(tg && tg.Serverless && typeof tg.Serverless.call === 'function' && tg.initData);
  const envNotice = document.getElementById('env-notice');
  if (envNotice && !hasServerless) {
    envNotice.hidden = false;
  }

  /* -------------------------------------------------------------------------
   * Language toggle
   * ---------------------------------------------------------------------- */
  const langButtons = [...document.querySelectorAll('.lang-btn')];

  function detectInitialLang() {
    const params = new URLSearchParams(window.location.search);
    const explicit = (params.get('lang') || '').toLowerCase();
    if (explicit === 'en' || explicit === 'ru') return explicit;
    const tgLang = String(tg?.initDataUnsafe?.user?.language_code || '').toLowerCase();
    if (tgLang && !tgLang.startsWith('ru') && !tgLang.startsWith('uk') && !tgLang.startsWith('be') && !tgLang.startsWith('kk')) {
      return 'en';
    }
    return 'ru';
  }

  function applyLanguage(lang) {
    currentLang = lang === 'en' ? 'en' : 'ru';
    document.documentElement.lang = currentLang;
    document.title = t('docTitle');

    for (const el of document.querySelectorAll('[data-i18n]')) {
      el.textContent = t(el.dataset.i18n);
    }
    for (const el of document.querySelectorAll('[data-i18n-placeholder]')) {
      el.setAttribute('placeholder', t(el.dataset.i18nPlaceholder));
    }
    for (const el of document.querySelectorAll('[data-i18n-aria]')) {
      el.setAttribute('aria-label', t(el.dataset.i18nAria));
    }
    for (const btn of langButtons) {
      btn.setAttribute('aria-pressed', btn.dataset.lang === currentLang ? 'true' : 'false');
    }

    if (lastSubmission) {
      renderDoneCopy(lastSubmission);
    }
  }

  for (const btn of langButtons) {
    btn.addEventListener('click', () => {
      if (btn.dataset.lang !== currentLang) applyLanguage(btn.dataset.lang);
    });
  }

  /* -------------------------------------------------------------------------
   * Segmented tabs
   * ---------------------------------------------------------------------- */
  const tabsWrap = document.querySelector('.tabs');
  const tabs = [...document.querySelectorAll('[role="tab"]')];
  const panelBug = document.getElementById('panel-bug');
  const panelApp = document.getElementById('panel-app');
  const panelIdea = document.getElementById('panel-idea');
  const doneView = document.getElementById('done-view');

  function activateTab(name, { focus = false } = {}) {
    activeTab = name === 'app' ? 'app' : name === 'idea' ? 'idea' : 'bug';
    for (const tab of tabs) {
      const selected = tab.dataset.tab === activeTab;
      tab.setAttribute('aria-selected', selected ? 'true' : 'false');
      tab.tabIndex = selected ? 0 : -1;
      if (selected && focus) tab.focus();
    }
    if (doneView.hidden) {
      panelBug.hidden = activeTab !== 'bug';
      panelApp.hidden = activeTab !== 'app';
      panelIdea.hidden = activeTab !== 'idea';
    }
  }

  for (const tab of tabs) {
    tab.addEventListener('click', () => activateTab(tab.dataset.tab));
    tab.addEventListener('keydown', (event) => {
      const idx = tabs.indexOf(tab);
      let nextIdx = null;
      if (event.key === 'ArrowRight') nextIdx = (idx + 1) % tabs.length;
      else if (event.key === 'ArrowLeft') nextIdx = (idx - 1 + tabs.length) % tabs.length;
      else if (event.key === 'Home') nextIdx = 0;
      else if (event.key === 'End') nextIdx = tabs.length - 1;
      if (nextIdx === null) return;
      event.preventDefault();
      activateTab(tabs[nextIdx].dataset.tab, { focus: true });
    });
  }

  for (const radio of document.querySelectorAll('input[type="radio"][data-optional-radio]')) {
    let wasChecked = false;
    const wrapper = radio.closest('.pill') || radio;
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
   * Package name extraction & live preview
   * ---------------------------------------------------------------------- */
  function extractPackageName(raw) {
    const text = (raw || '').trim();
    if (!text) return null;
    if (PACKAGE_RE.test(text)) return text;

    let candidate = text;
    if (/^(?:www\.)?play\.google\.com\//i.test(candidate)) {
      candidate = `https://${candidate}`;
    }

    try {
      const parsed = new URL(candidate);
      const host = parsed.hostname.toLowerCase();
      const isPlay = (host === 'play.google.com' || host === 'www.play.google.com') &&
        /^\/store\/apps(?:\/|$)/i.test(parsed.pathname);
      const isMarket = parsed.protocol === 'market:' &&
        (host === 'details' || parsed.pathname === '//details');
      if (isPlay || isMarket) {
        const id = (parsed.searchParams.get('id') || '').trim();
        if (PACKAGE_RE.test(id)) return id;
      }
    } catch {
      return null;
    }
    return null;
  }

  const appInput = document.getElementById('app-input');
  const appPreview = document.getElementById('app-preview');
  const appPreviewPkg = document.getElementById('app-preview-pkg');
  const appPreviewLink = document.getElementById('app-preview-link');

  function updateAppPreview() {
    const pkg = extractPackageName(appInput.value);
    if (pkg) {
      appPreviewPkg.textContent = pkg;
      appPreviewLink.href = `https://play.google.com/store/apps/details?id=${encodeURIComponent(pkg)}`;
      appPreview.hidden = false;
      clearFieldError(appInput, 'app-input-error');
    } else {
      appPreview.hidden = true;
    }
    return pkg;
  }

  appInput.addEventListener('input', updateAppPreview);

  /* -------------------------------------------------------------------------
   * Inline validation helpers
   * ---------------------------------------------------------------------- */
  function setFieldError(input, errorId, message) {
    const errEl = document.getElementById(errorId);
    input.classList.add('is-invalid');
    if (errEl) {
      errEl.textContent = message;
      errEl.hidden = false;
    }
  }

  function clearFieldError(input, errorId) {
    const errEl = document.getElementById(errorId);
    input.classList.remove('is-invalid');
    if (errEl) {
      errEl.textContent = '';
      errEl.hidden = true;
    }
  }

  function showFormError(boxId, message) {
    const box = document.getElementById(boxId);
    if (!box) return;
    box.textContent = message;
    box.hidden = !message;
  }

  const bugTitle = document.getElementById('bug-title');
  const bugBody = document.getElementById('bug-body');
  const bugPackage = document.getElementById('bug-package');
  const ideaTitle = document.getElementById('idea-title');
  const ideaBody = document.getElementById('idea-body');

  bugTitle.addEventListener('input', () => {
    if (bugTitle.value.trim().length >= 4) clearFieldError(bugTitle, 'bug-title-error');
  });
  bugBody.addEventListener('input', () => {
    if (bugBody.value.trim().length >= 10) clearFieldError(bugBody, 'bug-body-error');
  });
  bugPackage.addEventListener('input', () => {
    if (!bugPackage.value.trim() || extractPackageName(bugPackage.value)) {
      clearFieldError(bugPackage, 'bug-package-error');
    }
  });
  ideaTitle.addEventListener('input', () => {
    if (ideaTitle.value.trim().length >= 4) clearFieldError(ideaTitle, 'idea-title-error');
  });
  ideaBody.addEventListener('input', () => {
    if (ideaBody.value.trim().length >= 10) clearFieldError(ideaBody, 'idea-body-error');
  });

  /* -------------------------------------------------------------------------
   * Submission via Telegram.WebApp.Serverless.call
   * ---------------------------------------------------------------------- */
  function callServerless(endpoint, payload) {
    return new Promise((resolve, reject) => {
      if (!tg || !tg.Serverless || typeof tg.Serverless.call !== 'function') {
        reject({ type: 'NO_SDK', message: t('outsideTelegramError') });
        return;
      }
      tg.Serverless.call(endpoint, payload, (err, result) => {
        if (err) reject(err);
        else resolve(result);
      });
    });
  }

  function renderDoneCopy(info) {
    const ticketEl = document.getElementById('done-ticket');
    const textEl = document.getElementById('done-text');
    ticketEl.textContent = `${t('doneTicket')}${info.id}`;
    textEl.textContent = info.kind === 'app_request'
      ? t('doneAppText')
      : info.kind === 'idea'
        ? t('doneIdeaText')
        : t('doneBugText');
  }

  function showDoneView(info) {
    lastSubmission = info;
    renderDoneCopy(info);
    tabsWrap.hidden = true;
    panelBug.hidden = true;
    panelApp.hidden = true;
    panelIdea.hidden = true;
    doneView.hidden = false;
    if (tg?.HapticFeedback?.notificationOccurred) {
      try {
        tg.HapticFeedback.notificationOccurred('success');
      } catch {
        // Ignore haptic errors.
      }
    }
  }

  function resetToForm() {
    lastSubmission = null;
    doneView.hidden = true;
    tabsWrap.hidden = false;
    panelBug.hidden = activeTab !== 'bug';
    panelApp.hidden = activeTab !== 'app';
    panelIdea.hidden = activeTab !== 'idea';
  }

  document.getElementById('btn-another').addEventListener('click', () => {
    document.getElementById('bug-form').reset();
    document.getElementById('app-form').reset();
    document.getElementById('idea-form').reset();
    appPreview.hidden = true;
    showFormError('bug-form-error', '');
    showFormError('app-form-error', '');
    showFormError('idea-form-error', '');
    resetToForm();
  });

  document.getElementById('btn-close').addEventListener('click', () => {
    if (tg && typeof tg.close === 'function') {
      tg.close();
    } else {
      resetToForm();
    }
  });

  async function handleBugSubmit(event) {
    event.preventDefault();
    const form = event.currentTarget;
    showFormError('bug-form-error', '');

    let valid = true;
    const title = bugTitle.value.trim();
    const body = bugBody.value.trim();
    const rawPkg = bugPackage.value.trim();
    const pkg = rawPkg ? extractPackageName(rawPkg) : '';

    if (title.length < 4) {
      setFieldError(bugTitle, 'bug-title-error', t('bugTitleError'));
      valid = false;
    } else {
      clearFieldError(bugTitle, 'bug-title-error');
    }

    if (body.length < 10) {
      setFieldError(bugBody, 'bug-body-error', t('bugDetailsError'));
      valid = false;
    } else {
      clearFieldError(bugBody, 'bug-body-error');
    }

    if (rawPkg && !pkg) {
      setFieldError(bugPackage, 'bug-package-error', t('bugPackageError'));
      valid = false;
    } else {
      clearFieldError(bugPackage, 'bug-package-error');
    }

    if (!valid) return;

    const data = new FormData(form);
    const payload = {
      kind: 'bug',
      lang: currentLang,
      title,
      body,
      source: String(data.get('source') || 'Wy Store').trim(),
      appVersion: String(data.get('appVersion') || '').trim(),
      deviceInfo: String(data.get('deviceInfo') || '').trim(),
      packageName: pkg,
      diagnostics: String(data.get('diagnostics') || '').trim()
    };

    const submitBtn = form.querySelector('[data-submit-btn]');
    const labelSpan = submitBtn.querySelector('span');
    submitBtn.disabled = true;
    labelSpan.textContent = t('sending');

    try {
      const result = await callServerless('submitFeedback', payload);
      form.reset();
      showDoneView({ id: result?.id ?? '?', kind: 'bug' });
    } catch (err) {
      const msg = (err && (err.type === 'ENDPOINT_ERROR' || err.type === 'NO_SDK') && err.message)
        ? err.message
        : t('genericError');
      showFormError('bug-form-error', msg);
      if (tg?.HapticFeedback?.notificationOccurred) {
        try {
          tg.HapticFeedback.notificationOccurred('error');
        } catch {}
      }
    } finally {
      submitBtn.disabled = false;
      labelSpan.textContent = t('bugSubmit');
    }
  }

  async function handleAppSubmit(event) {
    event.preventDefault();
    const form = event.currentTarget;
    showFormError('app-form-error', '');

    const pkg = updateAppPreview();
    if (!pkg) {
      setFieldError(appInput, 'app-input-error', t('appInputError'));
      appInput.focus();
      return;
    }
    clearFieldError(appInput, 'app-input-error');

    const data = new FormData(form);
    const payload = {
      kind: 'app_request',
      lang: currentLang,
      packageName: pkg,
      appName: String(data.get('appName') || '').trim(),
      note: String(data.get('note') || '').trim()
    };

    const submitBtn = form.querySelector('[data-submit-btn]');
    const labelSpan = submitBtn.querySelector('span');
    submitBtn.disabled = true;
    labelSpan.textContent = t('sending');

    try {
      const result = await callServerless('submitFeedback', payload);
      form.reset();
      appPreview.hidden = true;
      showDoneView({ id: result?.id ?? '?', kind: 'app_request' });
    } catch (err) {
      const msg = (err && (err.type === 'ENDPOINT_ERROR' || err.type === 'NO_SDK') && err.message)
        ? err.message
        : t('genericError');
      showFormError('app-form-error', msg);
      if (tg?.HapticFeedback?.notificationOccurred) {
        try {
          tg.HapticFeedback.notificationOccurred('error');
        } catch {}
      }
    } finally {
      submitBtn.disabled = false;
      labelSpan.textContent = t('appSubmit');
    }
  }

  async function handleIdeaSubmit(event) {
    event.preventDefault();
    const form = event.currentTarget;
    showFormError('idea-form-error', '');

    let valid = true;
    const title = ideaTitle.value.trim();
    const body = ideaBody.value.trim();

    if (title.length < 4) {
      setFieldError(ideaTitle, 'idea-title-error', t('ideaTitleError'));
      valid = false;
    } else {
      clearFieldError(ideaTitle, 'idea-title-error');
    }

    if (body.length < 10) {
      setFieldError(ideaBody, 'idea-body-error', t('ideaDetailsError'));
      valid = false;
    } else {
      clearFieldError(ideaBody, 'idea-body-error');
    }

    if (!valid) return;

    const data = new FormData(form);
    const payload = {
      kind: 'idea',
      lang: currentLang,
      title,
      body,
      area: String(data.get('area') || '').trim()
    };

    const submitBtn = form.querySelector('[data-submit-btn]');
    const labelSpan = submitBtn.querySelector('span');
    submitBtn.disabled = true;
    labelSpan.textContent = t('sending');

    try {
      const result = await callServerless('submitFeedback', payload);
      form.reset();
      showDoneView({ id: result?.id ?? '?', kind: 'idea' });
    } catch (err) {
      const msg = (err && (err.type === 'ENDPOINT_ERROR' || err.type === 'NO_SDK') && err.message)
        ? err.message
        : t('genericError');
      showFormError('idea-form-error', msg);
      if (tg?.HapticFeedback?.notificationOccurred) {
        try {
          tg.HapticFeedback.notificationOccurred('error');
        } catch {}
      }
    } finally {
      submitBtn.disabled = false;
      labelSpan.textContent = t('ideaSubmit');
    }
  }

  document.getElementById('bug-form').addEventListener('submit', handleBugSubmit);
  document.getElementById('app-form').addEventListener('submit', handleAppSubmit);
  document.getElementById('idea-form').addEventListener('submit', handleIdeaSubmit);

  /* -------------------------------------------------------------------------
   * Initial language & tab from query or Telegram start_param
   * ---------------------------------------------------------------------- */
  const params = new URLSearchParams(window.location.search);
  const queryTab = (params.get('tab') || '').toLowerCase();
  const startParam = String(tg?.initDataUnsafe?.start_param || '').toLowerCase();
  const initialTab = queryTab === 'app' || startParam === 'app'
    ? 'app'
    : queryTab === 'idea' || startParam === 'idea'
      ? 'idea'
      : 'bug';

  applyLanguage(detectInitialLang());
  activateTab(initialTab);
})();
