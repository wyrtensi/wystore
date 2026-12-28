import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { resolve } from 'node:path';
import {
  RU_SHOWCASE_EXCLUDED_PACKAGES,
  RU_SHOWCASE_TEXT_OVERRIDES,
  FORBIDDEN_RU_SHOWCASE_RE,
  buildShowcaseModel,
  renderCatalogHtml,
  renderLlmsTxt,
  renderLlmsFullTxt
} from './generate_discovery_pages.mjs';

const root = resolve(import.meta.dirname, '..');
const libraryDir = resolve(root, '../wystore-library');
const rawEmail = ['wyrtensi', 'gmail.com'].join('@');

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

test('buildShowcaseModel filters excluded packages, applies text overrides, and counts curated GitHub apps dynamically', async () => {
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

test('generated RU/EN catalog HTML and llms feeds pass clean .ru, JSON-LD, accessibility, and email-protection checks', async () => {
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

  for (const [lang, html, canonical] of [
    ['ru', ruHtml, 'https://wystore.ru/catalog/'],
    ['en', enHtml, 'https://wystore.ru/en/catalog/']
  ]) {
    assert.ok(html.includes(`<link rel="canonical" href="${canonical}">`), `${lang} self-canonical`);
    assert.ok(html.includes('hreflang="ru" href="https://wystore.ru/catalog/"'), `${lang} hreflang ru`);
    assert.ok(html.includes('hreflang="en" href="https://wystore.ru/en/catalog/"'), `${lang} hreflang en`);
    assert.ok(html.includes('hreflang="x-default" href="https://wystore.ru/catalog/"'), `${lang} hreflang x-default`);
    assert.ok(html.includes('<search'), `${lang} must include <search> landmark`);
    assert.ok(html.includes('data-contact-reveal'), `${lang} must include click-to-reveal contact`);
    assert.ok(html.includes('id="rightsholders"'), `${lang} must include #rightsholders anchor`);
    assert.ok(html.includes('wystore-color-scheme'), `${lang} must include pre-paint theme init`);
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

  assert.ok(llmsTxt.includes('33dcb50061a08190f68bbee2d743be38ad4f7307d98dc18dd7e76719c815a258'));
  assert.ok(llmsTxt.includes('https://wystore.ru/faq/#rightsholders'));
  assert.ok(llmsFullTxt.includes('https://wystore.ru/en/faq/#rightsholders'));
});

test('committed generated files on disk match generator output', async () => {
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
