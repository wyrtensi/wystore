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

async function walkFiles(dir) {
  const entries = await readdir(dir, { withFileTypes: true });
  const files = [];
  for (const entry of entries) {
    const full = join(dir, entry.name);
    if (entry.isDirectory()) {
      files.push(...(await walkFiles(full)));
    } else {
      files.push(full);
    }
  }
  return files;
}

function collectNegatedHrefMatches(node, inNot = false, out = new Set()) {
  if (!node || typeof node !== 'object') return out;
  if (Array.isArray(node)) {
    for (const item of node) collectNegatedHrefMatches(item, inNot, out);
    return out;
  }
  if (inNot && node.href_matches !== undefined) {
    const patterns = Array.isArray(node.href_matches) ? node.href_matches : [node.href_matches];
    for (const pattern of patterns) {
      if (typeof pattern === 'string') out.add(pattern);
    }
  }
  for (const [key, val] of Object.entries(node)) {
    collectNegatedHrefMatches(val, key === 'not' ? !inNot : inNot, out);
  }
  return out;
}

test('site-build.mjs exits 0 and emits all 17 sitemap pages plus discovery assets into dist/', async () => {
  const stdout = execFileSync(process.execPath, [join(root, '.github/scripts/site-build.mjs')], {
    cwd: root,
    encoding: 'utf8'
  });
  assert.match(stdout, /Site OK: 17 pages in dist\//);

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
    'en/faq/index.html',
    'android-tv/index.html',
    'en/android-tv/index.html',
    'privacy/index.html',
    'en/privacy/index.html',
    'feedback/index.html'
  ];
  for (const rel of expectedPages) {
    assert.equal(existsSync(join(dist, rel)), true, `dist/${rel} should exist`);
  }

  for (const rel of [
    'llms.txt',
    'llms-full.txt',
    'robots.txt',
    'site.webmanifest',
    'speculation-rules.json',
    'logo.svg'
  ]) {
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

test('speculation-rules.json is valid JSON with prefetch rules excluding /stats/*, /api/*, and /virustotal/*', async () => {
  const raw = await readFile(join(dist, 'speculation-rules.json'), 'utf8');
  const parsed = JSON.parse(raw);
  assert.ok(Array.isArray(parsed.prefetch) && parsed.prefetch.length > 0, 'prefetch must be a non-empty array');
  for (const rule of parsed.prefetch) {
    if (rule?.source === 'list' || Array.isArray(rule?.urls)) continue;
    const negated = collectNegatedHrefMatches(rule);
    for (const excluded of ['/stats/*', '/api/*', '/virustotal/*']) {
      assert.equal(negated.has(excluded), true, `speculation-rules.json prefetch must exclude ${excluded}`);
    }
  }
});

test('all emitted HTML files in dist/ pass strict-CSP hygiene (no inline script/style/style attr)', async () => {
  const htmlFiles = (await walkFiles(dist)).filter((f) => /\.html$/i.test(f));
  assert.ok(htmlFiles.length >= 19, `expected at least 19 HTML files in dist/, got ${htmlFiles.length}`);

  for (const file of htmlFiles) {
    const html = await readFile(file, 'utf8');
    const withoutComments = html.replace(/<!--[\s\S]*?-->/g, '');
    const withoutJsonLd = withoutComments.replace(
      /<script\b([^>]*)>([\s\S]*?)<\/script>/gi,
      (match, attrs) => {
        const hasSrc = /\bsrc\s*=\s*(?:"[^"]+"|'[^']+'|[^\s>]+)/i.test(attrs);
        const isJsonLd = /\btype\s*=\s*(?:"application\/ld\+json"|'application\/ld\+json'|application\/ld\+json(?=\s|$))/i.test(attrs);
        assert.equal(
          hasSrc || isJsonLd,
          true,
          `${file} must not contain non-JSON-LD inline <script>`
        );
        return isJsonLd ? '' : match;
      }
    );
    assert.equal(/<style\b[^>]*>/i.test(withoutJsonLd), false, `${file} must not contain <style> tag`);
    for (const [tag] of withoutJsonLd.matchAll(/<[a-z][a-z0-9-]*\b(?:"[^"]*"|'[^']*'|[^>"'])*>/gi)) {
      assert.equal(
        /\sstyle\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+)/i.test(tag),
        false,
        `${file} must not contain inline style attribute on ${tag.slice(0, 60)}`
      );
    }
  }
});

test('site-build.mjs stamps ?v= hashes on local page CSS/JS for feedback and donate without stamping fonts', async () => {
  const feedbackHtml = await readFile(join(dist, 'feedback/index.html'), 'utf8');
  assert.match(feedbackHtml, /href="\.\/feedback\.css\?v=[0-9a-f]{10}"/);
  assert.match(feedbackHtml, /src="\.\/feedback\.js\?v=[0-9a-f]{10}"/);
  assert.doesNotMatch(feedbackHtml, /\.woff2\?v=/);

  const donateHtml = await readFile(join(dist, 'donate/index.html'), 'utf8');
  assert.match(donateHtml, /href="\.\/donate\.css\?v=[0-9a-f]{10}"/);
  assert.match(donateHtml, /src="\.\/donate\.js\?v=[0-9a-f]{10}"/);
  assert.doesNotMatch(donateHtml, /\.woff2\?v=/);
});

test('dist/ outputs have zero raw email or forbidden .ru showcase leaks', async () => {
  const targets = [
    'index.html',
    'catalog/index.html',
    'en/catalog/index.html',
    'faq/index.html',
    'en/faq/index.html',
    'android-tv/index.html',
    'en/android-tv/index.html',
    'privacy/index.html',
    'en/privacy/index.html',
    'feedback/index.html',
    'feedback/feedback.js',
    'donate/index.html',
    'donate/donate.js',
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
  const allDistFiles = await walkFiles(dist);
  const testFiles = allDistFiles.filter((f) => /\.test\.[^/\\]+$/i.test(f));
  assert.deepEqual(testFiles, [], `Test files must never be published into dist/: ${testFiles.join(', ')}`);
});
