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
      appRequiredNote: 'Укажите название приложения, ссылку на Google Play или package name — достаточно любого одного поля.',
      bugTitleLabel: 'Коротко о проблеме',
      bugTitlePlaceholder: 'Например: не скачивается обновление банка',
      bugTitleError: 'Укажите короткий заголовок проблемы (минимум 4 символа).',
      bugDetailsLabel: 'Описание и шаги воспроизведения',
      bugDetailsPlaceholder: 'Что вы сделали, что ожидали и что произошло...',
      bugDetailsError: 'Опишите проблему подробнее (минимум 10 символов).',
      bugVersionLabel: 'Версия Wy Store',
      bugDeviceLabel: 'Android и модель',
      bugPackageLabel: 'Package name приложения',
      bugPackageHint: 'Необязательно. Например: ru.sberbankmobile или com.example.app.',
      bugPackageError: 'Введите корректный package name латиницей с точкой, например com.example.app.',
      bugDiagnosticsLabel: 'Диагностика или текст ошибки',
      bugDiagnosticsPathHint: 'При желании скопируйте отчёт в приложении: Настройки → О Wy Store → Диагностика.',
      bugSubmit: 'Отправить отчёт',
      appInputLabel: 'Ссылка на Google Play или package name',
      appInputHint: 'Необязательно, если указано название. Можно вставить play.google.com/store/apps/details?id=... или package name com.example.app.',
      appInputError: 'Вставьте ссылку на Google Play с параметром ?id=... или корректный package name (например, com.example.app).',
      appAtLeastOneError: 'Укажите название приложения или вставьте ссылку на Google Play / package name.',
      pkgDetectedLabel: 'Распознан package name',
      pkgOpenPlay: 'Google Play',
      appNameLabel: 'Название приложения',
      appNameHint: 'Можно указать только название, если ссылки на Google Play нет под рукой.',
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
      appRequiredNote: 'Enter the app name, a Google Play link, or a package name — any one field is enough.',
      bugTitleLabel: 'Short summary',
      bugTitlePlaceholder: 'e.g. bank app update fails to download',
      bugTitleError: 'Enter a short summary of the problem (at least 4 characters).',
      bugDetailsLabel: 'Details and steps to reproduce',
      bugDetailsPlaceholder: 'What you did, what you expected, and what happened...',
      bugDetailsError: 'Describe the issue in more detail (at least 10 characters).',
      bugVersionLabel: 'Wy Store version',
      bugDeviceLabel: 'Android & model',
      bugPackageLabel: 'App package name',
      bugPackageHint: 'Optional. For example: ru.sberbankmobile or com.example.app.',
      bugPackageError: 'Enter a valid Android package name using Latin letters and dots, e.g. com.example.app.',
      bugDiagnosticsLabel: 'Diagnostics or error text',
      bugDiagnosticsPathHint: 'You can optionally copy a diagnostics report in the app: Settings → About Wy Store → Diagnostics.',
      bugSubmit: 'Send bug report',
      appInputLabel: 'Google Play link or package name',
      appInputHint: 'Optional if you entered an app name. Paste a play.google.com/store/apps/details?id=... link or a package name like com.example.app.',
      appInputError: 'Paste a Google Play link with ?id=... or a valid Android package name (e.g. com.example.app).',
      appAtLeastOneError: 'Enter an app name or paste a Google Play link / package name.',
      pkgDetectedLabel: 'Detected package name',
      pkgOpenPlay: 'Google Play',
      appNameLabel: 'App name',
      appNameHint: 'You can enter just the app name if you do not have a Google Play link handy.',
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
   * Telegram WebApp initialization, ?theme= / ?accent= & colorScheme sync
   * ---------------------------------------------------------------------- */
  const urlParams = new URLSearchParams(window.location.search);
  const rawUrlTheme = (urlParams.get('theme') || '').toLowerCase();
  const urlThemeOverride = rawUrlTheme === 'light' || rawUrlTheme === 'dark' ? rawUrlTheme : null;
  const rawUrlAccent = (urlParams.get('accent') || '').trim().replace(/^#/, '');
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
    const accentSoft = `rgba(${r}, ${g}, ${b}, ${isDark ? 0.15 : 0.10})`;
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
    st.setProperty('--accent-btn', hex);
    st.setProperty('--accent-btn-hover', accentHover);
    st.setProperty('--accent-btn-ink', accentInk);
    st.setProperty('--accent-text', accentText);
    st.setProperty('--accent-wash', accentSoft);
    st.setProperty('--glow-a', accentGlow);
    st.setProperty('--glow-b', accentGlowB);
  }

  function syncTheme() {
    let scheme = 'dark';
    if (urlThemeOverride) {
      scheme = urlThemeOverride;
    } else if (tg && (tg.colorScheme === 'light' || tg.colorScheme === 'dark')) {
      scheme = tg.colorScheme;
    } else if (window.matchMedia && window.matchMedia('(prefers-color-scheme: light)').matches) {
      scheme = 'light';
    }
    document.documentElement.setAttribute('data-theme', scheme);
    const metaColorScheme = document.querySelector('meta[name="color-scheme"]');
    if (metaColorScheme) metaColorScheme.content = scheme;
    if (customAccentHex) {
      applyCustomAccent(customAccentHex, scheme === 'dark');
    }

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

  function normalizeLangCode(raw) {
    const clean = String(raw || '').trim().toLowerCase();
    if (!clean) return null;
    const primary = clean.split(/[-_]/)[0];
    if (primary === 'ru' || primary === 'uk' || primary === 'be' || primary === 'kk' || primary === 'uz') {
      return 'ru';
    }
    return 'en';
  }

  function detectInitialLang() {
    const fromParam = normalizeLangCode(urlParams.get('lang'));
    if (fromParam) return fromParam;
    const fromTg = normalizeLangCode(tg?.initDataUnsafe?.user?.language_code);
    if (fromTg) return fromTg;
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

  const appNameInput = document.getElementById('app-name');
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
      clearFieldError(appNameInput, 'app-name-error');
    } else {
      appPreview.hidden = true;
      if (!appInput.value.trim()) {
        clearFieldError(appInput, 'app-input-error');
      }
    }
    return pkg;
  }

  appInput.addEventListener('input', updateAppPreview);
  appNameInput.addEventListener('input', () => {
    if (appNameInput.value.trim()) {
      clearFieldError(appNameInput, 'app-name-error');
    }
  });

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

    const rawAppInput = appInput.value.trim();
    const pkg = rawAppInput ? updateAppPreview() : '';
    const appName = appNameInput.value.trim();

    if (rawAppInput && !pkg) {
      setFieldError(appInput, 'app-input-error', t('appInputError'));
      clearFieldError(appNameInput, 'app-name-error');
      appInput.focus();
      return;
    }
    clearFieldError(appInput, 'app-input-error');

    if (!pkg && !appName) {
      setFieldError(appNameInput, 'app-name-error', t('appAtLeastOneError'));
      appNameInput.focus();
      return;
    }
    clearFieldError(appNameInput, 'app-name-error');

    const data = new FormData(form);
    const payload = {
      kind: 'app_request',
      lang: currentLang,
      packageName: pkg || '',
      appName,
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
   * Initial language, tab & prefill from query or Telegram start_param
   * ---------------------------------------------------------------------- */
  const queryTab = (urlParams.get('tab') || '').toLowerCase();
  const startParam = String(tg?.initDataUnsafe?.start_param || '').toLowerCase();
  const initialTab = queryTab === 'app' || startParam === 'app'
    ? 'app'
    : queryTab === 'idea' || startParam === 'idea'
      ? 'idea'
      : 'bug';

  const verPrefill = (urlParams.get('ver') || '').trim().slice(0, 40);
  const devicePrefill = (urlParams.get('device') || '').trim().slice(0, 120);
  const bugVersionInput = document.getElementById('bug-version');
  const bugDeviceInput = document.getElementById('bug-device');
  if (verPrefill && bugVersionInput && !bugVersionInput.value) {
    bugVersionInput.value = verPrefill;
  }
  if (devicePrefill && bugDeviceInput && !bugDeviceInput.value) {
    bugDeviceInput.value = devicePrefill;
  }

  applyLanguage(detectInitialLang());
  activateTab(initialTab);
})();
