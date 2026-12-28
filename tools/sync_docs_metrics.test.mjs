import test from 'node:test';
import assert from 'node:assert/strict';
import { resolve } from 'node:path';
import {
  readSourceMetrics,
  syncAllDocs,
  syncFaqHtml,
  syncGitHubCountInText,
  syncHomepageHtml,
  syncReadme,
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

test('readSourceMetrics reads live app/build.gradle.kts and GitHubCatalog.kt', async () => {
  const metrics = await readSourceMetrics(root);
  assert.match(metrics.versionName, /^\d+\.\d+\.\d+/);
  assert.ok(metrics.versionCode > 0);
  assert.ok(metrics.curatedGitHubCount >= 100);
});
