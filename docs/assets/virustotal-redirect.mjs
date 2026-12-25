export function reportUrl(report) {
  if (typeof report?.sha256 !== 'string' || !/^[a-f0-9]{64}$/.test(report.sha256) || typeof report.report_url !== 'string') {
    throw new Error('Invalid report data');
  }
  const url = new URL(report.report_url);
  const expectedPath = `/gui/file/${report.sha256}`;
  if (url.origin !== 'https://www.virustotal.com' || url.username || url.password ||
      url.pathname !== expectedPath || url.search || url.hash ||
      report.report_url !== `https://www.virustotal.com${expectedPath}`) {
    throw new Error('Invalid VirusTotal report URL');
  }
  return url.href;
}

if (typeof document !== 'undefined') {
  const COPY = {
    ru: {
      title: 'VirusTotal — Wy Store',
      eyebrow: 'Проверка релиза · VirusTotal',
      headingLoading: 'Переход на VirusTotal',
      headingRedirecting: 'Открываем отчёт',
      headingError: 'Не удалось открыть отчёт',
      statusLoading: 'Проверяем хэш последнего релиза и готовим ссылку на отчёт…',
      statusRedirecting: 'Ссылка проверена, перенаправляем на www.virustotal.com…',
      statusError: 'Не удалось загрузить данные о последней проверке. Проверьте соединение и попробуйте ещё раз.',
      spinnerLabel: 'Загрузка отчёта VirusTotal',
      versionLabel: 'Релиз',
      retry: 'Попробовать снова',
      directLink: 'Открыть на VirusTotal',
      home: 'На главную',
      homeHref: '/',
      brandAria: 'Wy Store — на главную',
      ghAria: 'Исходный код на GitHub',
      themeAria: 'Переключить тему',
      notePrefix: 'Мы проверяем SHA-256 последнего опубликованного APK и перенаправляем только на официальный адрес ',
      noteSuffix: '. Отчёт VirusTotal не является одобрением Google Play Protect.',
    },
    en: {
      title: 'VirusTotal — Wy Store',
      eyebrow: 'Release scan · VirusTotal',
      headingLoading: 'Opening VirusTotal',
      headingRedirecting: 'Redirecting to report',
      headingError: 'Could not open the report',
      statusLoading: 'Verifying the latest release checksum and preparing the report link…',
      statusRedirecting: 'Link verified, redirecting to www.virustotal.com…',
      statusError: 'Could not load the latest scan metadata. Check your connection and try again.',
      spinnerLabel: 'Loading VirusTotal report',
      versionLabel: 'Release',
      retry: 'Try again',
      directLink: 'Open on VirusTotal',
      home: 'Home page',
      homeHref: '/en/',
      brandAria: 'Wy Store — home page',
      ghAria: 'Source code on GitHub',
      themeAria: 'Toggle theme',
      notePrefix: 'We verify the SHA-256 of the latest published APK and redirect only to the official ',
      noteSuffix: ' address. A VirusTotal report is not a Google Play Protect approval.',
    },
  };

  const card = document.getElementById('vt-card');
  const eyebrow = document.getElementById('vt-eyebrow');
  const titleEl = document.getElementById('vt-title');
  const statusEl = document.getElementById('status');
  const spinner = document.getElementById('vt-spinner');
  const metaBox = document.getElementById('vt-meta');
  const rowVersion = document.getElementById('vt-row-version');
  const labelVersion = document.getElementById('vt-label-version');
  const versionEl = document.getElementById('vt-version');
  const rowSha = document.getElementById('vt-row-sha');
  const shaEl = document.getElementById('vt-sha');
  const retry = document.getElementById('retry');
  const directLink = document.getElementById('direct-link');
  const homeLink = document.getElementById('home-link');
  const brandLink = document.getElementById('brand-link');
  const noteEl = document.getElementById('vt-note');
  const themeBtn = document.getElementById('theme-toggle');
  const langBtns = document.querySelectorAll('.vt-lang-btn');

  function detectLang() {
    const params = new URLSearchParams(window.location.search);
    const q = (params.get('lang') || '').toLowerCase();
    if (q === 'ru' || q === 'en') return q;
    try {
      const saved = localStorage.getItem('wystore-lang');
      if (saved === 'ru' || saved === 'en') return saved;
    } catch {
      // ignore storage errors
    }
    const navLangs = Array.isArray(navigator.languages) && navigator.languages.length
      ? navigator.languages
      : [navigator.language || 'ru'];
    for (const entry of navLangs) {
      const base = String(entry).toLowerCase().split('-')[0];
      if (base === 'ru' || base === 'be' || base === 'uk' || base === 'kk' || base === 'uz') return 'ru';
      if (base === 'en') return 'en';
    }
    return 'ru';
  }

  let lang = detectLang();
  let state = 'loading';

  function renderNote(t) {
    if (!noteEl) return;
    noteEl.textContent = '';
    noteEl.append(document.createTextNode(t.notePrefix));
    const host = document.createElement('span');
    host.className = 'vt-host';
    host.textContent = 'www.virustotal.com';
    noteEl.append(host);
    noteEl.append(document.createTextNode(t.noteSuffix));
  }

  function applyCopy() {
    const t = COPY[lang] || COPY.ru;
    document.documentElement.lang = lang;
    document.title = t.title;
    if (eyebrow) eyebrow.textContent = t.eyebrow;
    if (spinner) spinner.setAttribute('aria-label', t.spinnerLabel);
    if (labelVersion) labelVersion.textContent = t.versionLabel;
    if (retry) retry.textContent = t.retry;
    if (directLink) directLink.textContent = t.directLink;
    if (homeLink) {
      homeLink.textContent = t.home;
      homeLink.href = t.homeHref;
    }
    if (brandLink) {
      brandLink.href = t.homeHref;
      brandLink.setAttribute('aria-label', t.brandAria);
    }
    const ghLink = document.querySelector('.vt-gh');
    if (ghLink) {
      ghLink.setAttribute('aria-label', t.ghAria);
      ghLink.title = t.ghAria;
    }
    if (themeBtn) themeBtn.setAttribute('aria-label', t.themeAria);
    renderNote(t);

    for (const btn of langBtns) {
      btn.setAttribute('aria-pressed', btn.dataset.lang === lang ? 'true' : 'false');
    }

    if (state === 'loading') {
      if (titleEl) titleEl.textContent = t.headingLoading;
      if (statusEl) statusEl.textContent = t.statusLoading;
    } else if (state === 'redirecting') {
      if (titleEl) titleEl.textContent = t.headingRedirecting;
      if (statusEl) statusEl.textContent = t.statusRedirecting;
    } else if (state === 'error') {
      if (titleEl) titleEl.textContent = t.headingError;
      if (statusEl) statusEl.textContent = t.statusError;
    }
  }

  function setState(nextState) {
    state = nextState;
    if (card) {
      card.dataset.state = nextState;
      card.setAttribute('aria-busy', nextState === 'loading' || nextState === 'redirecting' ? 'true' : 'false');
    }
    if (retry) retry.hidden = nextState !== 'error';
    if (directLink && nextState !== 'redirecting') directLink.hidden = true;
    applyCopy();
  }

  function updateThemeColor() {
    const root = document.documentElement;
    const explicit = root.getAttribute('data-theme');
    const isDark = explicit
      ? explicit === 'dark'
      : Boolean(window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches);
    const tc = document.getElementById('theme-color-meta');
    if (tc) tc.content = isDark ? '#15161a' : '#f4f3ef';
  }

  if (window.matchMedia) {
    const mq = window.matchMedia('(prefers-color-scheme: dark)');
    if (typeof mq.addEventListener === 'function') {
      mq.addEventListener('change', updateThemeColor);
    }
  }

  if (themeBtn) {
    themeBtn.addEventListener('click', () => {
      const root = document.documentElement;
      const current = root.getAttribute('data-theme')
        || (window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light');
      const next = current === 'dark' ? 'light' : 'dark';
      root.setAttribute('data-theme', next);
      const cs = document.querySelector('meta[name="color-scheme"]');
      if (cs) cs.content = next;
      try {
        localStorage.setItem('wystore-color-scheme', next);
      } catch {
        // ignore storage errors
      }
      updateThemeColor();
    });
  }

  for (const btn of langBtns) {
    btn.addEventListener('click', () => {
      const next = btn.dataset.lang;
      if (next !== 'ru' && next !== 'en') return;
      lang = next;
      try {
        localStorage.setItem('wystore-lang', next);
      } catch {
        // ignore storage errors
      }
      applyCopy();
    });
  }

  function populateReportMeta(report, href) {
    if (!metaBox) return;
    let hasMeta = false;
    if (versionEl && rowVersion && typeof report?.version === 'string' && /^[A-Za-z0-9._-]+$/.test(report.version)) {
      const counts = (typeof report.malicious === 'number' && typeof report.suspicious === 'number' && typeof report.analysed === 'number' && report.analysed > 0)
        ? ` · ${report.malicious + report.suspicious}/${report.analysed}`
        : '';
      versionEl.textContent = `${report.version}${counts}`;
      rowVersion.hidden = false;
      hasMeta = true;
    }
    if (shaEl && rowSha && typeof report?.sha256 === 'string') {
      shaEl.textContent = `${report.sha256.slice(0, 16)}…${report.sha256.slice(-12)}`;
      rowSha.hidden = false;
      hasMeta = true;
    }
    metaBox.hidden = !hasMeta;
    if (directLink) {
      directLink.href = href;
      directLink.hidden = false;
    }
  }

  async function openReport() {
    if (metaBox) metaBox.hidden = true;
    if (rowVersion) rowVersion.hidden = true;
    if (rowSha) rowSha.hidden = true;
    setState('loading');
    try {
      const response = await fetch('https://raw.githubusercontent.com/wyrtensi/wystore/release-reports/virustotal-latest-report.json', { cache: 'no-cache' });
      if (!response.ok) throw new Error(`Report request failed: ${response.status}`);
      const report = await response.json();
      const href = reportUrl(report);
      populateReportMeta(report, href);
      setState('redirecting');
      window.location.replace(href);
    } catch (error) {
      console.error('Unable to open the VirusTotal report:', error);
      setState('error');
    }
  }

  if (retry) retry.addEventListener('click', openReport);
  openReport();
}
