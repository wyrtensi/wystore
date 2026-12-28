(() => {
  'use strict';

  const THEME_STORAGE_KEY = 'wystore-color-scheme';
  // Assembled in JS and injected only on explicit user click so the address stays hidden by default.
  const TON_ADDRESS_PARTS = [
    'UQBY1_1GdrP4',
    '9n7lrGti9jt3',
    'xT_pZmdule8C',
    'qu1miz564JtC'
  ];
  const COPY_FEEDBACK_MS = 2500;
  const ADDRESS_CHUNK_SIZE = 4;

  const I18N = {
    ru: {
      docTitle: 'Дать на пончик — Wy Store',
      brandAria: 'Wy Store — на главную',
      navAria: 'Навигация',
      ghAria: 'Исходный код на GitHub',
      langGroupAria: 'Язык интерфейса',
      themeSwitchToLight: 'Включить светлую тему',
      themeSwitchToDark: 'Включить тёмную тему',
      pageTitle: 'Дать на пончик',
      pageLead: 'Wy Store бесплатен, без рекламы и с открытым кодом. Если приложение экономит вам время, можно добровольно поддержать его разработку любой суммой.',
      trustAria: 'Принципы Wy Store',
      trustOpenSource: 'Открытый код',
      trustNoAds: 'Без рекламы',
      trustNoSubs: 'Без подписок',
      sbpBadge: 'СБП · Ozon Банк',
      sbpTitle: 'Российские карты / СБП',
      sbpDesc: 'Быстрый перевод на любую сумму через Систему быстрых платежей из любого российского банка или напрямую через Ozon Банк.',
      sbpBtn: 'Перевести через Ozon Банк / СБП',
      sbpQrAria: 'QR-код для оплаты через Ozon Банк / СБП',
      sbpQrCaption: 'Отсканируйте камерой или в приложении банка',
      tonBadge: 'Сеть TON',
      tonWarnTitle: 'Сеть TON — не TRC\u201120 и не ERC\u201120',
      tonWarnText: 'Переводите USDT или Gram только в сети TON (адрес кошелька начинается с UQ).',
      tonRevealBtn: 'Показать адрес кошелька',
      tonCopyHint: 'Нажмите, чтобы скопировать',
      tonCopied: 'Скопировано!',
      tonCopyFail: 'Не удалось скопировать автоматически — выделите адрес вручную',
      tonCopyAria: 'Скопировать TON-адрес кошелька',
      tonNoscript: 'Для показа и копирования адреса кошелька включите JavaScript.',
      privacyNotePrefix: 'Поддержка полностью добровольна и не даёт привилегий — все функции Wy\u00A0Store открыты для всех. Просмотры страниц считает наш собственный счётчик без сторонних сервисов и хранения IP-адресов: ',
      backHome: 'На главную Wy Store',
      footerFeedback: 'Обратная связь',
      footerPrivacy: 'Политика конфиденциальности',
      footerChat: 'Чат в Telegram'
    },
    en: {
      docTitle: 'Buy a donut — Wy Store',
      brandAria: 'Wy Store — home page',
      navAria: 'Navigation',
      ghAria: 'Source code on GitHub',
      langGroupAria: 'Interface language',
      themeSwitchToLight: 'Switch to light theme',
      themeSwitchToDark: 'Switch to dark theme',
      pageTitle: 'Buy a donut',
      pageLead: 'Wy Store is free, ad-free, and open source. If the app saves you time, you can voluntarily support its development with any amount.',
      trustAria: 'Wy Store principles',
      trustOpenSource: 'Open source',
      trustNoAds: 'No ads',
      trustNoSubs: 'No subscriptions',
      sbpBadge: 'SBP · Ozon Bank',
      sbpTitle: 'Russian cards / SBP',
      sbpDesc: 'Quick transfer of any amount via the Faster Payments System (SBP) from any Russian bank or directly through Ozon Bank.',
      sbpBtn: 'Pay via Ozon Bank / SBP',
      sbpQrAria: 'QR code for payment via Ozon Bank / SBP',
      sbpQrCaption: 'Scan with your camera or banking app',
      tonBadge: 'TON network',
      tonWarnTitle: 'TON network only — not TRC\u201120 or ERC\u201120',
      tonWarnText: 'Send USDT or Gram on the TON network only (wallet address starts with UQ).',
      tonRevealBtn: 'Show wallet address',
      tonCopyHint: 'Click to copy',
      tonCopied: 'Copied!',
      tonCopyFail: 'Could not copy automatically — select the address manually',
      tonCopyAria: 'Copy TON wallet address',
      tonNoscript: 'Enable JavaScript to reveal and copy the wallet address.',
      privacyNotePrefix: 'Support is completely voluntary and unlocks no extra perks — all Wy\u00A0Store features are open to everyone. Page views are counted by our own server without third-party services or stored IP addresses: ',
      backHome: 'Back to Wy Store home',
      footerFeedback: 'Feedback',
      footerPrivacy: 'Privacy Policy',
      footerChat: 'Telegram chat'
    }
  };

  let currentLang = 'ru';
  let copyState = 'idle'; // 'idle' | 'copied' | 'failed'
  let copyResetTimer = null;
  let lastAnnouncement = '';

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
    const accentGlow = `rgba(${r}, ${g}, ${b}, ${isDark ? 0.17 : 0.14})`;
    const accentGlowB = `rgba(${r}, ${g}, ${b}, 0.08)`;
    const st = document.documentElement.style;
    st.setProperty('--accent', hex);
    st.setProperty('--accent-hover', accentHover);
    st.setProperty('--accent-soft', accentSoft);
    st.setProperty('--accent-border', accentBorder);
    st.setProperty('--accent-glow', accentGlow);
    st.setProperty('--accent-ink', accentInk);
    st.setProperty('--dn-accent', hex);
    st.setProperty('--dn-accent-btn', hex);
    st.setProperty('--dn-accent-btn-hover', accentHover);
    st.setProperty('--dn-accent-btn-ink', accentInk);
    st.setProperty('--dn-accent-text', accentText);
    st.setProperty('--dn-accent-wash', accentSoft);
    st.setProperty('--dn-accent-border', accentBorder);
    st.setProperty('--dn-glow-a', accentGlow);
    st.setProperty('--dn-glow-b', accentGlowB);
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
  const footerFeedbackLink = document.getElementById('footer-feedback-link');
  const footerPrivacyLink = document.getElementById('footer-privacy-link');
  const langButtons = [...document.querySelectorAll('.dn-lang-btn')];
  const copyPill = document.getElementById('ton-copy-pill');
  const copyHint = document.getElementById('ton-copy-hint');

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

  function renderCopyHint() {
    if (!copyHint) return;
    if (copyState === 'copied') {
      copyHint.textContent = t('tonCopied');
      copyHint.classList.add('is-copied');
    } else if (copyState === 'failed') {
      copyHint.textContent = t('tonCopyFail');
      copyHint.classList.remove('is-copied');
    } else {
      copyHint.textContent = t('tonCopyHint');
      copyHint.classList.remove('is-copied');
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
      } else if (key === 'tonCopyHint') {
        renderCopyHint();
      } else {
        el.textContent = t(key);
      }
    }
    for (const el of document.querySelectorAll('[data-i18n-aria]')) {
      el.setAttribute('aria-label', t(el.dataset.i18nAria));
    }
    for (const el of document.querySelectorAll('[data-i18n-title]')) {
      el.setAttribute('title', t(el.dataset.i18nTitle));
    }
    if (copyPill) {
      copyPill.setAttribute('aria-label', t('tonCopyAria'));
    }

    const homeHref = currentLang === 'en' ? '../en/' : '../';
    const feedbackHref = currentLang === 'en' ? '../feedback/?lang=en' : '../feedback/';
    const privacyHref = currentLang === 'en' ? '../en/privacy/' : '../privacy/';
    if (brandLink) brandLink.setAttribute('href', homeHref);
    if (footerHomeLink) footerHomeLink.setAttribute('href', homeHref);
    if (footerFeedbackLink) footerFeedbackLink.setAttribute('href', feedbackHref);
    if (footerPrivacyLink) footerPrivacyLink.setAttribute('href', privacyHref);

    for (const btn of langButtons) {
      btn.setAttribute('aria-pressed', btn.dataset.lang === currentLang ? 'true' : 'false');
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
   * Reveal-then-copy TON wallet address
   * ---------------------------------------------------------------------- */
  const revealBtn = document.getElementById('ton-reveal-btn');
  const revealedBox = document.getElementById('ton-wallet-revealed');
  const addressCode = document.getElementById('ton-address');
  const announcer = document.getElementById('sr-announcer');

  function getTonAddress() {
    return TON_ADDRESS_PARTS.join('');
  }

  // Render readable 4-character visual groups with zero whitespace nodes so
  // textContent and manual selection remain the exact raw UQ... string.
  function renderChunkedAddress(container, address) {
    const frag = document.createDocumentFragment();
    const totalChunks = Math.ceil(address.length / ADDRESS_CHUNK_SIZE);
    for (let i = 0; i < totalChunks; i++) {
      const span = document.createElement('span');
      span.className = 'dn-addr-chunk';
      if (i === 0) span.classList.add('dn-addr-chunk--prefix');
      else if (i === totalChunks - 1) span.classList.add('dn-addr-chunk--suffix');
      span.textContent = address.slice(i * ADDRESS_CHUNK_SIZE, (i + 1) * ADDRESS_CHUNK_SIZE);
      frag.appendChild(span);
    }
    container.replaceChildren(frag);
  }

  function announcePolite(message) {
    if (!announcer) return;
    let nextMessage = message;
    if (nextMessage === lastAnnouncement) {
      nextMessage += '\u00A0';
    }
    lastAnnouncement = nextMessage;
    announcer.textContent = '';
    requestAnimationFrame(() => {
      announcer.textContent = nextMessage;
    });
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
    const previousFocus = document.activeElement;
    const helper = document.createElement('textarea');
    helper.value = text;
    helper.setAttribute('readonly', '');
    helper.style.position = 'fixed';
    helper.style.insetBlockStart = '0';
    helper.style.insetInlineStart = '-9999px';
    helper.style.opacity = '0';
    document.body.appendChild(helper);
    helper.select();
    let ok = false;
    try {
      ok = document.execCommand('copy');
    } catch {
      ok = false;
    } finally {
      helper.remove();
      if (previousFocus && typeof previousFocus.focus === 'function') {
        previousFocus.focus({ preventScroll: true });
      }
    }
    return ok;
  }

  if (revealBtn && revealedBox && addressCode && copyPill) {
    revealBtn.addEventListener('click', () => {
      renderChunkedAddress(addressCode, getTonAddress());
      revealBtn.hidden = true;
      revealedBox.hidden = false;
      revealedBox.classList.remove('is-entering');
      void revealedBox.offsetWidth;
      revealedBox.classList.add('is-entering');
      copyState = 'idle';
      renderCopyHint();
      copyPill.focus();
    });

    copyPill.addEventListener('click', async () => {
      const address = getTonAddress();
      const ok = await copyText(address);
      clearTimeout(copyResetTimer);
      copyPill.classList.remove('is-copied');
      copyPill.removeAttribute('data-copied');
      copyPill.removeAttribute('data-failed');
      if (ok) {
        window.getSelection?.()?.removeAllRanges();
        copyState = 'copied';
        void copyPill.offsetWidth;
        copyPill.classList.add('is-copied');
        copyPill.setAttribute('data-copied', '');
        renderCopyHint();
        announcePolite(t('tonCopied'));
        copyResetTimer = setTimeout(() => {
          copyState = 'idle';
          copyPill.classList.remove('is-copied');
          copyPill.removeAttribute('data-copied');
          renderCopyHint();
        }, COPY_FEEDBACK_MS);
      } else {
        copyState = 'failed';
        copyPill.setAttribute('data-failed', '');
        renderCopyHint();
        announcePolite(t('tonCopyFail'));
      }
    });
  }

  /* -------------------------------------------------------------------------
   * Initial URL params (?lang=ru|en|uk|be|kk|uz)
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

  applyLanguage(normalizeLangParam(initialParams.get('lang')), false);
})();
