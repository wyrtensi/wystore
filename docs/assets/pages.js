(() => {
  'use strict';

  const THEME_STORAGE_KEY = 'wystore-color-scheme';
  const CONTACT_CODES = [126, 128, 121, 123, 108, 117, 122, 112, 71, 110, 116, 104, 112, 115, 53, 106, 118, 116];
  const CONTACT_SHIFT = 7;

  function decodeContactAddress() {
    return String.fromCharCode(...CONTACT_CODES.map((code) => code - CONTACT_SHIFT));
  }

  async function copyToClipboard(text) {
    if (navigator.clipboard && window.isSecureContext) {
      try {
        await navigator.clipboard.writeText(text);
        return true;
      } catch {
        // Fallback below.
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
   * Theme toggle (Light / Dark synced via localStorage "wystore-color-scheme")
   * ---------------------------------------------------------------------- */
  const metaColorScheme = document.querySelector('meta[name="color-scheme"]');
  const metaThemeColor = document.getElementById('theme-color-meta');
  const darkQuery = window.matchMedia('(prefers-color-scheme: dark)');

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
      // Storage unavailable; theme still applies to DOM.
    }
  }

  function getSystemTheme() {
    return darkQuery.matches ? 'dark' : 'light';
  }

  function applyTheme(active) {
    if (active === 'light' || active === 'dark') {
      if (metaColorScheme) metaColorScheme.content = active;
      document.documentElement.setAttribute('data-theme', active);
    } else {
      if (metaColorScheme) metaColorScheme.content = 'light dark';
      document.documentElement.removeAttribute('data-theme');
    }
    const resolved = active || getSystemTheme();
    if (metaThemeColor) {
      metaThemeColor.content = resolved === 'dark' ? '#15161a' : '#f4f3ef';
    }
  }

  applyTheme(readStoredTheme());

  const themeToggle = document.getElementById('theme-toggle');
  if (themeToggle) {
    themeToggle.addEventListener('click', () => {
      const current = readStoredTheme() || getSystemTheme();
      const target = current === 'dark' ? 'light' : 'dark';
      const nextStored = target === getSystemTheme() ? null : target;
      writeStoredTheme(nextStored);
      applyTheme(nextStored);
    });
  }

  darkQuery.addEventListener('change', () => {
    applyTheme(readStoredTheme());
  });

  window.addEventListener('storage', (event) => {
    if (event.key === THEME_STORAGE_KEY) {
      applyTheme(readStoredTheme());
    }
  });

  /* -------------------------------------------------------------------------
   * Bot-protected click-to-reveal rights-holder contact
   * ---------------------------------------------------------------------- */
  const isRu = (document.documentElement.lang || 'ru').toLowerCase().startsWith('ru');

  for (const btn of document.querySelectorAll('[data-contact-reveal]')) {
    btn.addEventListener('click', () => {
      const container = btn.closest('.pg-contact-row') || btn.parentElement;
      const slot = container ? container.querySelector('[data-contact-slot]') : null;
      if (!slot || slot.dataset.revealed === '1') return;

      const address = decodeContactAddress();
      const scheme = ['mai', 'lto:'].join('');
      const copyLabel = btn.dataset.copyLabel || (isRu ? 'Копировать' : 'Copy');
      const copiedLabel = btn.dataset.copiedLabel || (isRu ? 'Скопировано' : 'Copied');
      const copyFailLabel = btn.dataset.copyFailLabel || (isRu ? 'Скопируйте вручную' : 'Copy manually');

      slot.textContent = '';
      slot.classList.add('pg-contact-revealed');
      slot.setAttribute('data-nosnippet', '');
      slot.dataset.revealed = '1';
      slot.hidden = false;

      const link = document.createElement('a');
      link.href = scheme + address;
      link.textContent = address;
      slot.appendChild(link);

      const copyBtn = document.createElement('button');
      copyBtn.type = 'button';
      copyBtn.className = 'pg-contact-copy';
      copyBtn.textContent = copyLabel;
      slot.appendChild(copyBtn);

      const status = document.createElement('span');
      status.className = 'pg-contact-status';
      status.setAttribute('aria-live', 'polite');
      slot.appendChild(status);

      copyBtn.addEventListener('click', async () => {
        const ok = await copyToClipboard(address);
        status.textContent = ok ? copiedLabel : copyFailLabel;
      });

      btn.setAttribute('aria-expanded', 'true');
      btn.hidden = true;
      link.focus();
    });
  }

  /* -------------------------------------------------------------------------
   * Catalog live search & category filter pills
   * ---------------------------------------------------------------------- */
  const searchInput = document.getElementById('catalog-search');
  const categoryButtons = [...document.querySelectorAll('[data-cat-filter]')];
  const appCards = [...document.querySelectorAll('[data-app-card]')];
  const countEl = document.getElementById('catalog-count');
  const emptyEl = document.getElementById('catalog-empty');
  const resetFilterBtn = document.getElementById('catalog-reset');

  if (appCards.length > 0 && (searchInput || categoryButtons.length > 0)) {
    let activeCategory = 'all';

    function formatCount(visible, total) {
      const tpl = countEl ? countEl.dataset.template : '';
      if (tpl) {
        return tpl.replace('{visible}', String(visible)).replace('{total}', String(total));
      }
      return isRu
        ? `Показано ${visible} из ${total}`
        : `Showing ${visible} of ${total}`;
    }

    function applyCatalogFilter() {
      const query = searchInput ? searchInput.value.trim().toLowerCase() : '';
      let visible = 0;

      for (const card of appCards) {
        const matchesCat = activeCategory === 'all' || card.dataset.category === activeCategory;
        const haystack = card.dataset.search || '';
        const matchesQuery = !query || haystack.includes(query);
        const show = matchesCat && matchesQuery;
        card.hidden = !show;
        if (show) visible += 1;
      }

      if (countEl) {
        countEl.textContent = formatCount(visible, appCards.length);
      }
      if (emptyEl) {
        emptyEl.hidden = visible > 0;
      }
    }

    if (searchInput) {
      searchInput.addEventListener('input', applyCatalogFilter);
    }

    for (const pill of categoryButtons) {
      pill.addEventListener('click', () => {
        activeCategory = pill.dataset.catFilter || 'all';
        for (const other of categoryButtons) {
          other.setAttribute('aria-pressed', other === pill ? 'true' : 'false');
        }
        applyCatalogFilter();
      });
    }

    if (resetFilterBtn) {
      resetFilterBtn.addEventListener('click', () => {
        activeCategory = 'all';
        if (searchInput) searchInput.value = '';
        for (const pill of categoryButtons) {
          pill.setAttribute('aria-pressed', pill.dataset.catFilter === 'all' ? 'true' : 'false');
        }
        applyCatalogFilter();
        if (searchInput) searchInput.focus();
      });
    }
  }

  /* -------------------------------------------------------------------------
   * Catalog icon graceful CSS monogram fallback
   * ---------------------------------------------------------------------- */
  function markIconFallback(img) {
    const wrap = img.closest('.pg-app-icon-wrap');
    if (wrap) wrap.classList.add('is-fallback');
  }

  for (const img of document.querySelectorAll('[data-app-icon]')) {
    img.addEventListener('error', () => markIconFallback(img));
    if (img.complete && img.naturalWidth === 0) {
      markIconFallback(img);
    }
  }

  /* -------------------------------------------------------------------------
   * FAQ Expand / Collapse All accessible button
   * ---------------------------------------------------------------------- */
  const faqToggleBtn = document.querySelector('[data-faq-toggle-all]');
  const faqItems = [...document.querySelectorAll('details.pg-faq-item')];

  if (faqToggleBtn && faqItems.length > 0) {
    function syncFaqToggleLabel() {
      const allOpen = faqItems.every((item) => item.open);
      faqToggleBtn.setAttribute('aria-expanded', allOpen ? 'true' : 'false');
      const expandText = faqToggleBtn.dataset.labelExpand || (isRu ? 'Раскрыть все' : 'Expand all');
      const collapseText = faqToggleBtn.dataset.labelCollapse || (isRu ? 'Свернуть все' : 'Collapse all');
      faqToggleBtn.textContent = allOpen ? collapseText : expandText;
    }

    faqToggleBtn.addEventListener('click', () => {
      const shouldOpen = !faqItems.every((item) => item.open);
      for (const item of faqItems) {
        item.open = shouldOpen;
      }
      syncFaqToggleLabel();
    });

    for (const item of faqItems) {
      item.addEventListener('toggle', syncFaqToggleLabel);
    }

    syncFaqToggleLabel();
  }

  /* -------------------------------------------------------------------------
   * Mobile horizontal scroll edge fades & category strip expand toggle
   * ---------------------------------------------------------------------- */
  const scrollStrips = [...document.querySelectorAll('.pg-nav-links, .pg-sources-grid, .pg-pills, .pg-faq-jump')];

  function updateScrollStripHints(el) {
    if (!el) return;
    if (el.classList.contains('is-expanded')) {
      el.classList.remove('is-scroll-start', 'is-scroll-end');
      return;
    }
    const overflow = el.scrollWidth - el.clientWidth;
    const hasStart = overflow > 2 && el.scrollLeft > 4;
    const hasEnd = overflow > 2 && el.scrollLeft + el.clientWidth < el.scrollWidth - 4;
    el.classList.toggle('is-scroll-start', hasStart);
    el.classList.toggle('is-scroll-end', hasEnd);
  }

  function updateAllScrollStrips() {
    for (const el of scrollStrips) {
      updateScrollStripHints(el);
    }
  }

  for (const el of scrollStrips) {
    el.addEventListener('scroll', () => updateScrollStripHints(el), { passive: true });
  }

  function getOffsetInStrip(strip, child) {
    return child.offsetParent === strip
      ? child.offsetLeft
      : child.offsetLeft - strip.offsetLeft;
  }

  const navLinks = document.querySelector('.pg-nav-links');
  if (navLinks) {
    const activeLink = navLinks.querySelector('[aria-current="page"]');
    if (activeLink && navLinks.scrollWidth > navLinks.clientWidth) {
      const linkLeft = getOffsetInStrip(navLinks, activeLink);
      const linkRight = linkLeft + activeLink.offsetWidth;
      if (linkRight > navLinks.clientWidth) {
        navLinks.scrollLeft = Math.max(0, linkLeft - 12);
      }
    }
  }

  if (typeof ResizeObserver === 'function') {
    const ro = new ResizeObserver(updateAllScrollStrips);
    for (const el of scrollStrips) {
      ro.observe(el);
    }
  }
  window.addEventListener('resize', updateAllScrollStrips, { passive: true });
  updateAllScrollStrips();

  const pillsToggleBtn = document.querySelector('[data-pills-toggle]');
  const pillsGroup = pillsToggleBtn ? document.getElementById(pillsToggleBtn.getAttribute('aria-controls') || '') : null;

  if (pillsToggleBtn && pillsGroup) {
    function syncPillsToggle() {
      const expanded = pillsGroup.classList.contains('is-expanded');
      pillsToggleBtn.setAttribute('aria-expanded', expanded ? 'true' : 'false');
      const expandText = pillsToggleBtn.dataset.labelExpand || (isRu ? 'Все категории' : 'All categories');
      const collapseText = pillsToggleBtn.dataset.labelCollapse || (isRu ? 'В одну строку' : 'Single row');
      pillsToggleBtn.textContent = expanded ? collapseText : expandText;
      updateScrollStripHints(pillsGroup);
    }

    pillsToggleBtn.addEventListener('click', () => {
      const expanding = !pillsGroup.classList.contains('is-expanded');
      pillsGroup.classList.toggle('is-expanded', expanding);
      syncPillsToggle();
      if (!expanding) {
        const activePill = pillsGroup.querySelector('[aria-pressed="true"]');
        if (activePill) {
          const pillLeft = getOffsetInStrip(pillsGroup, activePill);
          pillsGroup.scrollLeft = Math.max(0, pillLeft - 12);
          updateScrollStripHints(pillsGroup);
        }
      }
    });

    syncPillsToggle();
  }
})();
