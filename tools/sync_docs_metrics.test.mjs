import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdir, mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import {
  ANDROID_TV_FILES,
  FAQ_FILES,
  FEEDBACK_FILE,
  HOMEPAGE_FILES,
  README_FILES,
  SITEMAP_FILE,
  STORE_LISTING_FILE,
  docPathToSitemapRoute,
  readSourceMetrics,
  syncAllDocs,
  syncAndroidTvHtml,
  syncFaqHtml,
  syncFeedbackHtml,
  syncGitHubCountInText,
  syncHomepageHtml,
  syncReadme,
  syncSitemapLastmod,
  syncStoreListing
} from './sync_docs_metrics.mjs';

const root = resolve(import.meta.dirname, '..');

test('syncGitHubCountInText updates all localized GitHub counts without touching Android versions or hashes', () => {
  const sample = [
    'Android 9.0+ and Android 12+ stay untouched; SHA-256 stays intact.',
    '122+ curated GitHub Releases projects and F-Droid',
    '- **GitHub Releases.** Более 122 отобранных приложений с открытым кодом',
    '- **GitHub Releases.** Больш за 122 адабраных праграм',
    '- **GitHub Releases.** Понад 122 відібраних застосунків',
    '- **GitHub Releases.** Преко 122 одабраних апликација',
    '- **GitHub Releases.** Vairāk nekā 122 atlasītas lietotnes',
    '- **GitHub Releases.** Санаттар бойынша 122-ден астам іріктелген қолданба',
    '- **GitHub Releases.** Toifalar boʻyicha 122 dan ortiq saralangan ilova',
    '- **GitHub Releases。** 内置 122+ 款精选开源应用',
    '  <td class="is-wy">Да (122+ GitHub + F-Droid / IzzyOnDroid)</td>'
  ].join('\n');

  const out = syncGitHubCountInText(sample, 150);
  assert.ok(out.includes('Android 9.0+ and Android 12+ stay untouched; SHA-256 stays intact.'));
  assert.ok(out.includes('150+ curated GitHub Releases projects'));
  assert.ok(out.includes('Более 150 отобранных приложений'));
  assert.ok(out.includes('Больш за 150 адабраных праграм'));
  assert.ok(out.includes('Понад 150 відібраних застосунків'));
  assert.ok(out.includes('Преко 150 одабраних апликација'));
  assert.ok(out.includes('Vairāk nekā 150 atlasītas lietotnes'));
  assert.ok(out.includes('150-ден астам іріктелген'));
  assert.ok(out.includes('150 dan ortiq saralangan'));
  assert.ok(out.includes('内置 150+ 款精选开源应用'));
  assert.ok(out.includes('Да (150+ GitHub + F-Droid / IzzyOnDroid)'));
  assert.equal(/\b122\b/.test(out), false);
});

test('syncHomepageHtml updates softwareVersion and GitHub counts while preserving Android 12+', () => {
  const html = [
    '"softwareVersion": "0.8.2",',
    '"122+ отобранных проектов с GitHub Releases и добавление любого репозитория",',
    '<strong>GitHub Releases</strong> — 122+ отобранных открытых проектов',
    'на Android 12+ обновления приложений из Wy Store часто ставятся без лишних окон'
  ].join('\n');

  const out = syncHomepageHtml(html, { versionName: '0.9.0', curatedGitHubCount: 135 });
  assert.ok(out.includes('"softwareVersion": "0.9.0",'));
  assert.ok(out.includes('"135+ отобранных проектов с GitHub Releases'));
  assert.ok(out.includes('<strong>GitHub Releases</strong> — 135+ отобранных'));
  assert.ok(out.includes('на Android 12+ обновления'));
});

test('syncStoreListing updates version, versionCode, APK name, and GitHub count but preserves release notes headings', () => {
  const md = [
    'Готовые тексты и данные для карточки Wy Store 0.8.2. Копировать как есть.',
    '| Версия | 0.8.2 (versionCode 56) |',
    '• GitHub Releases: более 122 отобранных открытых приложений по категориям.',
    '## Что нового (0.8.2)',
    'APK: `wystore-0.8.2.apk` (и постоянная ссылка `wystore.apk`)',
    '| Version | 0.8.2 (versionCode 56) |',
    '• GitHub Releases: 122+ curated open-source apps across categories.',
    "## What's new (0.8.2)"
  ].join('\n');

  const out = syncStoreListing(md, { versionName: '0.9.1', versionCode: 60, curatedGitHubCount: 140 });
  assert.ok(out.includes('карточки Wy Store 0.9.1.'));
  assert.ok(out.includes('| Версия | 0.9.1 (versionCode 60) |'));
  assert.ok(out.includes('| Version | 0.9.1 (versionCode 60) |'));
  assert.ok(out.includes('APK: `wystore-0.9.1.apk`'));
  assert.ok(out.includes('• GitHub Releases: более 140 отобранных'));
  assert.ok(out.includes('• GitHub Releases: 140+ curated open-source'));
  assert.ok(out.includes('## Что нового (0.8.2)'));
  assert.ok(out.includes("## What's new (0.8.2)"));
});

test('syncFaqHtml and syncReadme are idempotent', () => {
  const faq = '<p>Wy Store unifies 122+ curated GitHub Releases.</p>\n<p>Android 12+ supported.</p>';
  const once = syncFaqHtml(faq, { curatedGitHubCount: 128 });
  assert.equal(syncFaqHtml(once, { curatedGitHubCount: 128 }), once);
  assert.ok(once.includes('128+ curated GitHub Releases'));
  assert.ok(once.includes('Android 12+ supported'));

  const readme = 'Unified store with 122+ curated GitHub Releases.\nAndroid 9.0+ required.';
  const rOnce = syncReadme(readme, { curatedGitHubCount: 128 });
  assert.equal(syncReadme(rOnce, { curatedGitHubCount: 128 }), rOnce);
  assert.ok(rOnce.includes('128+ curated GitHub Releases'));
  assert.ok(rOnce.includes('Android 9.0+ required'));
});

test('syncFeedbackHtml updates #bug-version placeholder without touching other fields', () => {
  const html = [
    '<input type="text" id="bug-title" placeholder="0.7.0">',
    '<input',
    '  type="text"',
    '  id="bug-version"',
    '  name="appVersion"',
    '  placeholder="0.7.0"',
    '>',
    '<input type="text" id="bug-device" placeholder="Samsung S24, Android 15">'
  ].join('\n');

  const out = syncFeedbackHtml(html, { versionName: '0.8.2' });
  assert.ok(out.includes('id="bug-title" placeholder="0.7.0"'));
  assert.ok(out.includes('id="bug-version"\n  name="appVersion"\n  placeholder="0.8.2"'));
  assert.ok(out.includes('id="bug-device" placeholder="Samsung S24, Android 15"'));
  assert.equal(syncFeedbackHtml(out, { versionName: '0.8.2' }), out);
});

test('syncAndroidTvHtml updates all RU/EN version strings and multi-line GitHub count while preserving Android versions and IPs', () => {
  const ruHtml = [
    '"softwareVersion": "0.8.2",',
    '"text": "Скачайте файл wystore.apk (версия 0.8.2, около 38 МБ) на телефон или компьютер."',
    '<li><strong>v0.8.2</strong> универсальный APK (~38 МБ)</li>',
    '<a class="pg-btn-primary" href="#">Скачать wystore.apk (0.8.2)</a>',
    '<article class="pg-source-card">',
    '  <span class="pg-source-tag">122+ проектов</span>',
    '  <h3>GitHub Releases</h3>',
    '</article>',
    '<pre><code>adb connect 192.168.1.50:5555</code></pre>',
    '<p>Работает на Android 9.0+ и Android 12+ (API 28+).</p>',
    '<p>Скачайте универсальный APK 0.8.2 или посмотрите полный список вопросов.</p>'
  ].join('\n');

  const ruOut = syncAndroidTvHtml(ruHtml, { versionName: '0.9.3', curatedGitHubCount: 145 });
  assert.ok(ruOut.includes('"softwareVersion": "0.9.3",'));
  assert.ok(ruOut.includes('(версия 0.9.3, около 38 МБ)'));
  assert.ok(ruOut.includes('<li><strong>v0.9.3</strong> универсальный APK (~38 МБ)</li>'));
  assert.ok(ruOut.includes('Скачать wystore.apk (0.9.3)'));
  assert.ok(ruOut.includes('<span class="pg-source-tag">145+ проектов</span>'));
  assert.ok(ruOut.includes('Скачайте универсальный APK 0.9.3'));
  assert.ok(ruOut.includes('adb connect 192.168.1.50:5555'));
  assert.ok(ruOut.includes('Android 9.0+ и Android 12+ (API 28+)'));
  assert.equal(ruOut.includes('0.8.2'), false);
  assert.equal(ruOut.includes('122+'), false);
  assert.equal(syncAndroidTvHtml(ruOut, { versionName: '0.9.3', curatedGitHubCount: 145 }), ruOut);

  const enHtml = [
    '"softwareVersion": "0.8.2",',
    '"text": "Download wystore.apk (version 0.8.2, ~38 MB) onto your phone or computer."',
    '<li><strong>v0.8.2</strong> single APK (~38 MB)</li>',
    '<a class="pg-btn-primary" href="#">Download wystore.apk (0.8.2)</a>',
    '<article class="pg-source-card">',
    '  <span class="pg-source-tag">122+ curated projects</span>',
    '  <h3>GitHub Releases</h3>',
    '</article>',
    '<p>Runs on Android 9.0+ and Android 12+.</p>',
    '<p>Download the universal 0.8.2 APK, or explore the full FAQ.</p>'
  ].join('\n');

  const enOut = syncAndroidTvHtml(enHtml, { versionName: '1.0.0', curatedGitHubCount: 160 });
  assert.ok(enOut.includes('"softwareVersion": "1.0.0",'));
  assert.ok(enOut.includes('(version 1.0.0, ~38 MB)'));
  assert.ok(enOut.includes('<li><strong>v1.0.0</strong> single APK (~38 MB)</li>'));
  assert.ok(enOut.includes('Download wystore.apk (1.0.0)'));
  assert.ok(enOut.includes('<span class="pg-source-tag">160+ curated projects</span>'));
  assert.ok(enOut.includes('Download the universal 1.0.0 APK'));
  assert.ok(enOut.includes('Android 9.0+ and Android 12+'));
  assert.equal(enOut.includes('0.8.2'), false);
  assert.equal(enOut.includes('122+'), false);
  assert.equal(syncAndroidTvHtml(enOut, { versionName: '1.0.0', curatedGitHubCount: 160 }), enOut);
});

test('syncSitemapLastmod updates only changed routes and leaves untouched routes intact', () => {
  const xml = [
    '<?xml version="1.0" encoding="UTF-8"?>',
    '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">',
    '  <url>',
    '    <loc>https://wystore.ru/</loc>',
    '    <lastmod>2026-12-28</lastmod>',
    '  </url>',
    '  <url>',
    '    <loc>https://wystore.ru/android-tv/</loc>',
    '    <lastmod>2026-12-28</lastmod>',
    '  </url>',
    '  <url>',
    '    <loc>https://wystore.ru/en/android-tv/</loc>',
    '    <lastmod>2026-12-28</lastmod>',
    '  </url>',
    '  <url>',
    '    <loc>https://wystore.ru/feedback/</loc>',
    '    <lastmod>2026-12-28</lastmod>',
    '  </url>',
    '</urlset>'
  ].join('\n');

  const out = syncSitemapLastmod(xml, ['/android-tv/', '/feedback/'], '2027-01-15');
  assert.ok(out.includes('<loc>https://wystore.ru/</loc>\n    <lastmod>2026-12-28</lastmod>'));
  assert.ok(out.includes('<loc>https://wystore.ru/android-tv/</loc>\n    <lastmod>2027-01-15</lastmod>'));
  assert.ok(out.includes('<loc>https://wystore.ru/en/android-tv/</loc>\n    <lastmod>2026-12-28</lastmod>'));
  assert.ok(out.includes('<loc>https://wystore.ru/feedback/</loc>\n    <lastmod>2027-01-15</lastmod>'));
  assert.equal(syncSitemapLastmod(xml, [], '2027-01-15'), xml);
});

test('docPathToSitemapRoute maps site HTML paths to sitemap routes', () => {
  assert.equal(docPathToSitemapRoute('docs/index.html'), '/');
  assert.equal(docPathToSitemapRoute('docs/en/index.html'), '/en/');
  assert.equal(docPathToSitemapRoute('docs/android-tv/index.html'), '/android-tv/');
  assert.equal(docPathToSitemapRoute('docs/en/android-tv/index.html'), '/en/android-tv/');
  assert.equal(docPathToSitemapRoute('docs/feedback/index.html'), '/feedback/');
  assert.equal(docPathToSitemapRoute('README.md'), null);
  assert.equal(docPathToSitemapRoute('docs/store-listing.md'), null);
});

test('syncAllDocs updates feedback, android-tv, and sitemap lastmod, while --check ignores date-only churn', async () => {
  const tempRoot = await mkdtemp(join(tmpdir(), 'wystore-sync-test-'));
  try {
    const writeRel = async (rel, content) => {
      const full = join(tempRoot, rel);
      await mkdir(dirname(full), { recursive: true });
      await writeFile(full, content, 'utf8');
    };

    await writeRel('app/build.gradle.kts', 'versionCode = 61\nversionName = "0.9.5"\n');
    const catalogEntries = Array.from(
      { length: 130 },
      (_, i) => `GitHubCatalogEntry(repository = GitHubRepository("org${i}", "app${i}"), title = "App${i}", curated = true)`
    ).join('\n');
    await writeRel('app/src/main/java/dev/wystore/data/GitHubCatalog.kt', catalogEntries);

    for (const rel of HOMEPAGE_FILES) {
      await writeRel(rel, '"softwareVersion": "0.9.5"\nGitHub Releases: 130+ apps\n');
    }
    for (const rel of FAQ_FILES) {
      await writeRel(rel, '<p>GitHub Releases: 130+ apps</p>\n');
    }
    for (const rel of ANDROID_TV_FILES) {
      await writeRel(rel, '"softwareVersion": "0.8.2"\n<p>GitHub Releases: 122+ apps</p>\n');
    }
    await writeRel(FEEDBACK_FILE, '<input id="bug-version" placeholder="0.8.2">\n');
    for (const rel of README_FILES) {
      await writeRel(rel, '- **GitHub Releases.** 130+ apps\n');
    }
    await writeRel(
      STORE_LISTING_FILE,
      'карточки Wy Store 0.9.5.\n| Версия | 0.9.5 (versionCode 61) |\nAPK: `wystore-0.9.5.apk`\nGitHub: 130+\n'
    );
    await writeRel(
      SITEMAP_FILE,
      [
        '<?xml version="1.0" encoding="UTF-8"?>',
        '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">',
        '  <url><loc>https://wystore.ru/</loc><lastmod>2026-12-28</lastmod></url>',
        '  <url><loc>https://wystore.ru/android-tv/</loc><lastmod>2026-12-28</lastmod></url>',
        '  <url><loc>https://wystore.ru/en/android-tv/</loc><lastmod>2026-12-28</lastmod></url>',
        '  <url><loc>https://wystore.ru/feedback/</loc><lastmod>2026-12-28</lastmod></url>',
        '</urlset>'
      ].join('\n')
    );

    // checkOnly ignores sitemap date updates unless checkSitemapDates is true.
    const checkBefore = await syncAllDocs({ root: tempRoot, checkOnly: true, dateStr: '2027-01-20' });
    assert.deepEqual(checkBefore.changed, [
      'docs/android-tv/index.html',
      'docs/en/android-tv/index.html',
      'docs/feedback/index.html'
    ]);

    // Write run updates outdated HTML files and bumps sitemap <lastmod> for changed routes only.
    const writeRun = await syncAllDocs({ root: tempRoot, checkOnly: false, dateStr: '2027-01-20' });
    assert.deepEqual(writeRun.changed, [
      'docs/android-tv/index.html',
      'docs/en/android-tv/index.html',
      'docs/feedback/index.html',
      'docs/sitemap.xml'
    ]);

    const sitemapAfter = await readFile(join(tempRoot, SITEMAP_FILE), 'utf8');
    assert.ok(sitemapAfter.includes('<loc>https://wystore.ru/</loc><lastmod>2026-12-28</lastmod>'));
    assert.ok(sitemapAfter.includes('<loc>https://wystore.ru/android-tv/</loc><lastmod>2027-01-20</lastmod>'));
    assert.ok(sitemapAfter.includes('<loc>https://wystore.ru/en/android-tv/</loc><lastmod>2027-01-20</lastmod>'));
    assert.ok(sitemapAfter.includes('<loc>https://wystore.ru/feedback/</loc><lastmod>2027-01-20</lastmod>'));

    // Subsequent --check with a later date reports zero changes (no date-only churn).
    const checkAfter = await syncAllDocs({ root: tempRoot, checkOnly: true, dateStr: '2027-03-01' });
    assert.deepEqual(checkAfter.changed, []);
  } finally {
    await rm(tempRoot, { recursive: true, force: true });
  }
});

test('readSourceMetrics reads live app/build.gradle.kts and GitHubCatalog.kt', async () => {
  const metrics = await readSourceMetrics(root);
  assert.match(metrics.versionName, /^\d+\.\d+\.\d+/);
  assert.ok(metrics.versionCode > 0);
  assert.ok(metrics.curatedGitHubCount >= 100);
});
