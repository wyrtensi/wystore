import test from 'node:test';
import assert from 'node:assert/strict';
import { existsSync } from 'node:fs';
import { readFile } from 'node:fs/promises';
import { resolve } from 'node:path';
import {
  RU_SHOWCASE_EXCLUDED_PACKAGES,
  RU_SHOWCASE_TEXT_OVERRIDES,
  FORBIDDEN_RU_SHOWCASE_RE,
  buildShowcaseModel,
  readGradleVersionInfo,
  renderCatalogHtml,
  renderLlmsTxt,
  renderLlmsFullTxt
} from './generate_discovery_pages.mjs';

const root = resolve(import.meta.dirname, '..');
const libraryDir = resolve(root, '../wystore-library');
const hasLibraryCheckout = existsSync(libraryDir);
const skipWithoutLibrary = !hasLibraryCheckout
  ? 'local ../wystore-library checkout not present'
  : false;
const rawEmail = ['wyrtensi', 'gmail.com'].join('@');

function decodeHtmlEntities(text) {
  return String(text || '')
    .replace(/&amp;/g, '&')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/&nbsp;/g, ' ')
    .replace(/&#39;/g, "'");
}

function stripTagsAndNormalize(html) {
  return decodeHtmlEntities(String(html || '').replace(/<[^>]+>/g, ''))
    .replace(/\s+/g, ' ')
    .trim();
}

function assertStrictCspAndNoEmoji(label, html) {
  const inlineScripts = [...html.matchAll(/<script\b([^>]*)>([\s\S]*?)<\/script>/gi)].filter(
    (m) => !/type\s*=\s*"application\/ld\+json"/i.test(m[1]) && m[2].trim().length > 0
  );
  assert.equal(inlineScripts.length, 0, `${label} must have ZERO non-JSON-LD inline <script> tags`);
  assert.equal(/<style\b/i.test(html), false, `${label} must have ZERO <style> tags`);
  assert.equal(/\sstyle\s*=/i.test(html), false, `${label} must have ZERO inline style="..." attributes`);
  assert.equal(/\p{Emoji_Presentation}/u.test(html), false, `${label} must contain ZERO emoji`);
}

function extractTitleAndDescription(html) {
  const titleMatch = html.match(/<title>([^<]+)<\/title>/i);
  const descMatch = html.match(/<meta\s+name="description"\s+content="([^"]+)"/i);
  assert.ok(titleMatch, 'Missing <title>');
  assert.ok(descMatch, 'Missing <meta name="description">');
  return {
    title: decodeHtmlEntities(titleMatch[1]),
    description: decodeHtmlEntities(descMatch[1])
  };
}

async function loadRealInputs() {
  const [appsConfig, catalogJson, indexJson, githubSource, gradle] = await Promise.all([
    readFile(resolve(libraryDir, 'apps.json'), 'utf8').then(JSON.parse),
    readFile(resolve(libraryDir, 'library/catalog.json'), 'utf8').then(JSON.parse),
    readFile(resolve(libraryDir, 'library/index.json'), 'utf8').then(JSON.parse),
    readFile(resolve(root, 'app/src/main/java/dev/wystore/data/GitHubCatalog.kt'), 'utf8'),
    readFile(resolve(root, 'app/build.gradle.kts'), 'utf8')
  ]);
  const appVersion = gradle.match(/versionName\s*=\s*"([^"]+)"/)?.[1];
  return { appsConfig, catalogJson, indexJson, githubSource, appVersion };
}

test(
  'buildShowcaseModel filters excluded packages, applies text overrides, and counts curated GitHub apps dynamically',
  { skip: skipWithoutLibrary },
  async () => {
  const inputs = await loadRealInputs();
  const model = buildShowcaseModel(inputs);

  const expectedTotalLibraryApps = inputs.appsConfig.apps.length;
  const excludedInConfig = inputs.appsConfig.apps.filter((a) =>
    RU_SHOWCASE_EXCLUDED_PACKAGES.includes(a.package)
  ).length;
  const expectedShowcaseApps = expectedTotalLibraryApps - excludedInConfig;
  const expectedCuratedGitHub = (inputs.githubSource.match(/\bcurated\s*=\s*true\b/g) || []).length;

  assert.equal(RU_SHOWCASE_EXCLUDED_PACKAGES.length, 7);
  assert.equal(model.totalLibraryApps, expectedTotalLibraryApps);
  assert.equal(model.apps.length, expectedShowcaseApps);
  assert.equal(model.curatedGitHubCount, expectedCuratedGitHub);
  assert.ok(model.totalVariants > 0);
  assert.ok(model.showcaseVariants > 0);
  assert.equal(model.appVersion, inputs.appVersion);

  const pkgSet = new Set(model.apps.map((a) => a.packageName));
  for (const excluded of RU_SHOWCASE_EXCLUDED_PACKAGES) {
    assert.equal(pkgSet.has(excluded), false, `${excluded} must be excluded from .ru showcase`);
  }

  for (const app of model.apps) {
    assert.ok(app.versionName, `${app.packageName} must have versionName from index.json`);
    assert.ok(app.variantCount > 0, `${app.packageName} must have variantCount > 0`);
  }

  const brave = model.apps.find((a) => a.packageName === 'com.brave.browser');
  assert.ok(brave);
  assert.equal(brave.enTitle, RU_SHOWCASE_TEXT_OVERRIDES['com.brave.browser'].enTitle);
  assert.equal(brave.enDesc, RU_SHOWCASE_TEXT_OVERRIDES['com.brave.browser'].enDesc);
  assert.equal(/vpn/i.test(brave.enTitle + ' ' + brave.enDesc), false);

  const norton = model.apps.find((a) => a.packageName === 'com.symantec.mobilesecurity');
  assert.ok(norton);
  assert.equal(norton.ruDesc, RU_SHOWCASE_TEXT_OVERRIDES['com.symantec.mobilesecurity'].ruDesc);
  assert.equal(norton.enDesc, RU_SHOWCASE_TEXT_OVERRIDES['com.symantec.mobilesecurity'].enDesc);
  assert.equal(/vpn/i.test(norton.ruDesc + ' ' + norton.enDesc), false);

  assert.ok(model.githubHighlights.length >= 12);
  for (const gh of model.githubHighlights) {
    for (const cat of gh.categories) {
      assert.equal(
        ['VPN', 'PROXY', 'UNBLOCK'].includes(cat),
        false,
        `GitHub highlight ${gh.title} must not belong to ${cat}`
      );
    }
  }
});

test(
  'generated RU/EN catalog HTML and llms feeds pass clean .ru, JSON-LD, accessibility, and email-protection checks',
  { skip: skipWithoutLibrary },
  async () => {
  const inputs = await loadRealInputs();
  const model = buildShowcaseModel(inputs);

  const ruHtml = renderCatalogHtml(model, 'ru');
  const enHtml = renderCatalogHtml(model, 'en');
  const llmsTxt = renderLlmsTxt(model);
  const llmsFullTxt = renderLlmsFullTxt(model);

  for (const [label, content] of [
    ['catalog RU', ruHtml],
    ['catalog EN', enHtml],
    ['llms.txt', llmsTxt],
    ['llms-full.txt', llmsFullTxt]
  ]) {
    const forbidden = content.match(FORBIDDEN_RU_SHOWCASE_RE);
    assert.equal(forbidden, null, `${label} leaked forbidden term: ${forbidden?.[0]}`);
    assert.equal(content.toLowerCase().includes(rawEmail), false, `${label} leaked raw email`);
    assert.equal(content.toLowerCase().includes('@gmail.com'), false, `${label} leaked @gmail.com`);
  }

  for (const [lang, html, canonical, themeScript] of [
    ['ru', ruHtml, 'https://wystore.ru/catalog/', '../assets/theme-init.js'],
    ['en', enHtml, 'https://wystore.ru/en/catalog/', '../../assets/theme-init.js']
  ]) {
    assertStrictCspAndNoEmoji(`catalog ${lang}`, html);
    const { title, description } = extractTitleAndDescription(html);
    assert.ok(title.length <= 58, `${lang} catalog title too long (${title.length}): ${title}`);
    assert.ok(
      description.length >= 120 && description.length <= 146,
      `${lang} catalog description out of range 120-146 (${description.length}): ${description}`
    );

    assert.ok(html.includes(`<link rel="canonical" href="${canonical}">`), `${lang} self-canonical`);
    assert.ok(html.includes('hreflang="ru" href="https://wystore.ru/catalog/"'), `${lang} hreflang ru`);
    assert.ok(html.includes('hreflang="en" href="https://wystore.ru/en/catalog/"'), `${lang} hreflang en`);
    assert.ok(html.includes('hreflang="x-default" href="https://wystore.ru/catalog/"'), `${lang} hreflang x-default`);
    assert.ok(html.includes(`<script src="${themeScript}"></script>`), `${lang} external theme-init.js`);
    assert.ok(html.includes('manrope-500.woff2" as="font" type="font/woff2" crossorigin'), `${lang} manrope-500.woff2 preload`);
    assert.ok(html.includes('manrope-400.woff2" as="font" type="font/woff2" crossorigin'), `${lang} manrope-400.woff2 preload`);
    assert.ok(html.includes('href="../android-tv/"'), `${lang} Android TV nav link`);
    assert.ok(html.includes('href="../privacy/"'), `${lang} Privacy Policy footer link`);
    assert.ok(html.includes('<search'), `${lang} must include <search> landmark`);
    assert.ok(html.includes('data-contact-reveal'), `${lang} must include click-to-reveal contact`);
    assert.ok(html.includes('id="rightsholders"'), `${lang} must include #rightsholders anchor`);
    assert.ok(
      html.indexOf('class="pg-catalog-note"') > -1 &&
        html.indexOf('class="pg-catalog-note"') < html.indexOf('id="sources-heading"'),
      `${lang} abridged-catalog notice must appear near the top before sources`
    );

    const cardCount = (html.match(/data-app-card/g) || []).length;
    assert.equal(cardCount, model.apps.length, `${lang} visible card count must match showcase model`);

    const ldMatches = [...html.matchAll(/<script type="application\/ld\+json">([\s\S]*?)<\/script>/g)];
    assert.equal(ldMatches.length, 1, `${lang} should have 1 JSON-LD script`);
    const parsed = JSON.parse(ldMatches[0][1]);
    const graph = parsed['@graph'];
    assert.ok(Array.isArray(graph), `${lang} JSON-LD should have @graph`);
    const collection = graph.find((n) => n['@type'] === 'CollectionPage');
    const itemList = graph.find((n) => n['@type'] === 'ItemList');
    const breadcrumb = graph.find((n) => n['@type'] === 'BreadcrumbList');
    assert.ok(collection, `${lang} CollectionPage`);
    assert.ok(itemList, `${lang} ItemList`);
    assert.ok(breadcrumb, `${lang} BreadcrumbList`);
    assert.equal(itemList.numberOfItems, model.apps.length);
    assert.equal(itemList.itemListElement.length, model.apps.length);
  }

  for (const url of [
    'https://wystore.ru/android-tv/',
    'https://wystore.ru/en/android-tv/',
    'https://wystore.ru/privacy/',
    'https://wystore.ru/en/privacy/',
    'https://wystore.ru/feedback/'
  ]) {
    assert.ok(llmsTxt.includes(url), `llms.txt must include ${url}`);
    assert.ok(llmsFullTxt.includes(url), `llms-full.txt must include ${url}`);
  }

  assert.ok(llmsTxt.includes('33dcb50061a08190f68bbee2d743be38ad4f7307d98dc18dd7e76719c815a258'));
  assert.ok(llmsTxt.includes('https://wystore.ru/faq/#rightsholders'));
  assert.ok(llmsFullTxt.includes('https://wystore.ru/en/faq/#rightsholders'));
});

test('privacy, android-tv, and faq pages satisfy strict CSP, metadata, clean .ru, and JSON-LD parity invariants', async () => {
  const { versionName: expectedVersion } = readGradleVersionInfo(
    await readFile(resolve(root, 'app/build.gradle.kts'), 'utf8')
  );
  const pageSpecs = [
    {
      relPath: 'docs/faq/index.html',
      canonical: 'https://wystore.ru/faq/',
      ruHref: 'https://wystore.ru/faq/',
      enHref: 'https://wystore.ru/en/faq/',
      themeScript: '../assets/theme-init.js',
      titleMin: 20,
      titleMax: 58,
      descMin: 120,
      descMax: 146,
      requiredTypes: ['FAQPage', 'BreadcrumbList'],
      checkNavAndFooter: true,
      checkFaqParity: false
    },
    {
      relPath: 'docs/en/faq/index.html',
      canonical: 'https://wystore.ru/en/faq/',
      ruHref: 'https://wystore.ru/faq/',
      enHref: 'https://wystore.ru/en/faq/',
      themeScript: '../../assets/theme-init.js',
      titleMin: 20,
      titleMax: 58,
      descMin: 120,
      descMax: 146,
      requiredTypes: ['FAQPage', 'BreadcrumbList'],
      checkNavAndFooter: true,
      checkFaqParity: false
    },
    {
      relPath: 'docs/privacy/index.html',
      canonical: 'https://wystore.ru/privacy/',
      ruHref: 'https://wystore.ru/privacy/',
      enHref: 'https://wystore.ru/en/privacy/',
      themeScript: '../assets/theme-init.js',
      titleMin: 40,
      titleMax: 55,
      descMin: 120,
      descMax: 145,
      requiredTypes: ['WebPage', 'BreadcrumbList'],
      exactText:
        'Сайт не ставит cookie. Просмотры страниц считает наш собственный счётчик на нашем сервере, без сторонних сервисов; IP-адреса он не хранит. Для каждого просмотра сохраняются страница, время, источник перехода, страна, язык браузера, браузер и система — сводка открыта: stats.wyrtensi.ru.'
    },
    {
      relPath: 'docs/en/privacy/index.html',
      canonical: 'https://wystore.ru/en/privacy/',
      ruHref: 'https://wystore.ru/privacy/',
      enHref: 'https://wystore.ru/en/privacy/',
      themeScript: '../../assets/theme-init.js',
      titleMin: 40,
      titleMax: 55,
      descMin: 120,
      descMax: 145,
      requiredTypes: ['WebPage', 'BreadcrumbList'],
      exactText:
        'This site sets no cookies. Page views are counted by our own counter on our own server, with no third-party services; it does not store IP addresses. For each view it keeps the page, the time, the referrer, the country, the browser language, the browser and the system; the summary is public: stats.wyrtensi.ru.'
    },
    {
      relPath: 'docs/android-tv/index.html',
      canonical: 'https://wystore.ru/android-tv/',
      ruHref: 'https://wystore.ru/android-tv/',
      enHref: 'https://wystore.ru/en/android-tv/',
      themeScript: '../assets/theme-init.js',
      titleMin: 45,
      titleMax: 56,
      descMin: 125,
      descMax: 145,
      requiredTypes: ['SoftwareApplication', 'HowTo', 'FAQPage', 'BreadcrumbList'],
      checkFaqParity: true
    },
    {
      relPath: 'docs/en/android-tv/index.html',
      canonical: 'https://wystore.ru/en/android-tv/',
      ruHref: 'https://wystore.ru/android-tv/',
      enHref: 'https://wystore.ru/en/android-tv/',
      themeScript: '../../assets/theme-init.js',
      titleMin: 45,
      titleMax: 56,
      descMin: 125,
      descMax: 145,
      requiredTypes: ['SoftwareApplication', 'HowTo', 'FAQPage', 'BreadcrumbList'],
      checkFaqParity: true
    }
  ];

  for (const spec of pageSpecs) {
    const html = await readFile(resolve(root, spec.relPath), 'utf8');
    assertStrictCspAndNoEmoji(spec.relPath, html);

    const forbidden = html.match(FORBIDDEN_RU_SHOWCASE_RE);
    assert.equal(forbidden, null, `${spec.relPath} leaked forbidden term: ${forbidden?.[0]}`);
    assert.equal(html.toLowerCase().includes(rawEmail), false, `${spec.relPath} leaked raw email`);
    assert.equal(html.toLowerCase().includes('@gmail.com'), false, `${spec.relPath} leaked @gmail.com`);

    const { title, description } = extractTitleAndDescription(html);
    assert.ok(
      title.length >= spec.titleMin && title.length <= spec.titleMax,
      `${spec.relPath} title length ${title.length} outside [${spec.titleMin}, ${spec.titleMax}]: ${title}`
    );
    assert.ok(
      description.length >= spec.descMin && description.length <= spec.descMax,
      `${spec.relPath} description length ${description.length} outside [${spec.descMin}, ${spec.descMax}]: ${description}`
    );

    assert.ok(html.includes(`<link rel="canonical" href="${spec.canonical}">`), `${spec.relPath} canonical`);
    assert.ok(html.includes(`hreflang="ru" href="${spec.ruHref}"`), `${spec.relPath} hreflang ru`);
    assert.ok(html.includes(`hreflang="en" href="${spec.enHref}"`), `${spec.relPath} hreflang en`);
    assert.ok(html.includes(`hreflang="x-default" href="${spec.ruHref}"`), `${spec.relPath} hreflang x-default`);
    assert.ok(html.includes(`<script src="${spec.themeScript}"></script>`), `${spec.relPath} theme-init.js`);
    assert.ok(html.includes('manrope-500.woff2" as="font" type="font/woff2" crossorigin'), `${spec.relPath} woff2 500`);
    assert.ok(html.includes('manrope-400.woff2" as="font" type="font/woff2" crossorigin'), `${spec.relPath} woff2 400`);
    assert.ok(html.includes('assets/stats.js'), `${spec.relPath} stats.js`);
    assert.ok(html.includes('data-goatcounter="/stats/count"'), `${spec.relPath} count.js`);

    if (spec.checkNavAndFooter) {
      assert.ok(html.includes('href="../android-tv/"'), `${spec.relPath} Android TV nav link`);
      assert.ok(html.includes('href="../privacy/"'), `${spec.relPath} Privacy Policy footer link`);
    }

    const ldMatches = [...html.matchAll(/<script type="application\/ld\+json">([\s\S]*?)<\/script>/g)];
    assert.equal(ldMatches.length, 1, `${spec.relPath} should have 1 JSON-LD script`);
    const graph = JSON.parse(ldMatches[0][1])['@graph'];
    assert.ok(Array.isArray(graph), `${spec.relPath} JSON-LD @graph`);
    for (const type of spec.requiredTypes) {
      assert.ok(graph.some((n) => n['@type'] === type), `${spec.relPath} missing JSON-LD ${type}`);
    }

    if (spec.exactText) {
      assert.ok(
        stripTagsAndNormalize(html).includes(spec.exactText),
        `${spec.relPath} missing exact truthful privacy statement`
      );
      assert.ok(html.includes('data-contact-reveal'), `${spec.relPath} must include click-to-reveal contact`);
    }

    if (spec.checkFaqParity) {
      const appNode = graph.find((n) => n['@type'] === 'SoftwareApplication');
      assert.equal(appNode.softwareVersion, expectedVersion, `${spec.relPath} softwareVersion`);

      const faqNode = graph.find((n) => n['@type'] === 'FAQPage');
      const detailsBlocks = [
        ...html.matchAll(
          /<details class="pg-faq-item"[^>]*>\s*<summary>([\s\S]*?)<\/summary>\s*<div class="pg-faq-answer">([\s\S]*?)<\/div>\s*<\/details>/g
        )
      ];
      assert.equal(
        detailsBlocks.length,
        faqNode.mainEntity.length,
        `${spec.relPath} visible FAQ count must match JSON-LD`
      );
      detailsBlocks.forEach((m, i) => {
        assert.equal(/<h[1-6]\b/i.test(m[1]), false, `${spec.relPath} <summary> must not contain headings`);
        assert.equal(stripTagsAndNormalize(m[1]), faqNode.mainEntity[i].name, `${spec.relPath} FAQ #${i + 1} question parity`);
        assert.equal(
          stripTagsAndNormalize(m[2]),
          faqNode.mainEntity[i].acceptedAnswer.text,
          `${spec.relPath} FAQ #${i + 1} answer parity`
        );
      });
    }
  }
});

test('committed generated files on disk match generator output', { skip: skipWithoutLibrary }, async () => {
  const inputs = await loadRealInputs();
  const model = buildShowcaseModel(inputs);

  const pairs = [
    ['docs/catalog/index.html', renderCatalogHtml(model, 'ru')],
    ['docs/en/catalog/index.html', renderCatalogHtml(model, 'en')],
    ['docs/llms.txt', renderLlmsTxt(model)],
    ['docs/llms-full.txt', renderLlmsFullTxt(model)]
  ];

  for (const [relPath, expected] of pairs) {
    const actual = await readFile(resolve(root, relPath), 'utf8');
    assert.equal(actual, expected, `${relPath} is out of date; re-run tools/generate_discovery_pages.mjs`);
  }
});
