import test from 'node:test';
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { existsSync } from 'node:fs';
import { readFile, readdir } from 'node:fs/promises';
import { join, resolve } from 'node:path';
import { FORBIDDEN_RU_SHOWCASE_RE } from '../../tools/generate_discovery_pages.mjs';

const root = resolve(import.meta.dirname, '../..');
const dist = join(root, 'dist');
const rawEmail = ['wyrtensi', 'gmail.com'].join('@');

function decodeHtmlEntities(text) {
  return text
    .replace(/&nbsp;/g, ' ')
    .replace(/&amp;/g, '&')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'")
    .replace(/\s+/g, ' ')
    .trim();
}

function stripTags(html) {
  return decodeHtmlEntities(html.replace(/<[^>]+>/g, ' '));
}

test('site-build.mjs exits 0 and emits all 12 sitemap pages plus discovery assets into dist/', async () => {
  const stdout = execFileSync(process.execPath, [join(root, '.github/scripts/site-build.mjs')], {
    cwd: root,
    encoding: 'utf8'
  });
  assert.match(stdout, /Site OK: 12 pages in dist\//);

  const expectedPages = [
    'index.html',
    'en/index.html',
    'uk/index.html',
    'be/index.html',
    'kk/index.html',
    'uz/index.html',
    'lv/index.html',
    'zh/index.html',
    'catalog/index.html',
    'en/catalog/index.html',
    'faq/index.html',
    'en/faq/index.html'
  ];
  for (const rel of expectedPages) {
    assert.equal(existsSync(join(dist, rel)), true, `dist/${rel} should exist`);
  }

  for (const rel of ['llms.txt', 'llms-full.txt', 'robots.txt', 'site.webmanifest', 'logo.svg']) {
    assert.equal(existsSync(join(dist, rel)), true, `dist/${rel} should exist`);
  }
});

test('FAQ pages (RU & EN) have 19 details items, no headings inside summary, and 1:1 FAQPage JSON-LD parity', async () => {
  for (const rel of ['faq/index.html', 'en/faq/index.html']) {
    const html = await readFile(join(dist, rel), 'utf8');
    const detailsMatches = [...html.matchAll(/<details\s+class="pg-faq-item"[^>]*>([\s\S]*?)<\/details>/g)];
    assert.equal(detailsMatches.length, 19, `${rel} must contain exactly 19 pg-faq-item disclosures`);

    const visibleQuestions = [];
    for (const [, inner] of detailsMatches) {
      const summaryMatch = inner.match(/<summary[^>]*>([\s\S]*?)<\/summary>/);
      assert.ok(summaryMatch, `${rel} details must contain <summary>`);
      assert.equal(
        /<h[1-6]\b/i.test(summaryMatch[1]),
        false,
        `${rel} <summary> must not contain heading elements`
      );
      visibleQuestions.push(stripTags(summaryMatch[1]));
    }

    const ldMatches = [...html.matchAll(/<script type="application\/ld\+json">([\s\S]*?)<\/script>/g)];
    assert.ok(ldMatches.length >= 1, `${rel} must contain JSON-LD`);
    let faqNode = null;
    for (const [, raw] of ldMatches) {
      const parsed = JSON.parse(raw);
      const nodes = Array.isArray(parsed['@graph']) ? parsed['@graph'] : [parsed];
      faqNode = nodes.find((n) => n['@type'] === 'FAQPage') || faqNode;
    }
    assert.ok(faqNode, `${rel} must include FAQPage JSON-LD`);
    assert.equal(faqNode.mainEntity.length, 19, `${rel} FAQPage mainEntity must have 19 items`);

    for (let i = 0; i < 19; i++) {
      assert.equal(
        faqNode.mainEntity[i].name.replace(/\s+/g, ' ').trim(),
        visibleQuestions[i],
        `${rel} FAQ #${i + 1} JSON-LD name must match <summary> text 1:1`
      );
      assert.ok(
        faqNode.mainEntity[i].acceptedAnswer?.text?.trim().length > 20,
        `${rel} FAQ #${i + 1} must have non-empty acceptedAnswer text`
      );
    }
  }
});

test('site.webmanifest is valid JSON and all icon paths resolve in dist/', async () => {
  const raw = await readFile(join(dist, 'site.webmanifest'), 'utf8');
  const manifest = JSON.parse(raw);
  assert.ok(manifest.name);
  assert.ok(Array.isArray(manifest.icons) && manifest.icons.length >= 2);
  for (const icon of manifest.icons) {
    const iconRel = icon.src.replace(/^\//, '');
    assert.equal(existsSync(join(dist, iconRel)), true, `manifest icon ${icon.src} must exist in dist/`);
  }
});

test('dist/ outputs have zero raw email or forbidden .ru showcase leaks', async () => {
  const targets = [
    'index.html',
    'catalog/index.html',
    'en/catalog/index.html',
    'faq/index.html',
    'en/faq/index.html',
    'llms.txt',
    'llms-full.txt',
    'assets/pages.js'
  ];
  for (const rel of targets) {
    const content = await readFile(join(dist, rel), 'utf8');
    assert.equal(content.toLowerCase().includes(rawEmail), false, `dist/${rel} leaked raw email`);
    const bad = content.match(FORBIDDEN_RU_SHOWCASE_RE);
    assert.equal(bad, null, `dist/${rel} leaked forbidden term: ${bad?.[0]}`);
  }
});

test('dist/ contains zero *.test.* files', async () => {
  async function walk(dir) {
    const entries = await readdir(dir, { withFileTypes: true });
    const files = [];
    for (const entry of entries) {
      const full = join(dir, entry.name);
      if (entry.isDirectory()) {
        files.push(...(await walk(full)));
      } else {
        files.push(full);
      }
    }
    return files;
  }

  const allDistFiles = await walk(dist);
  const testFiles = allDistFiles.filter((f) => /\.test\.[^/\\]+$/i.test(f));
  assert.deepEqual(testFiles, [], `Test files must never be published into dist/: ${testFiles.join(', ')}`);
});
