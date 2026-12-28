#!/usr/bin/env node
// Synchronizes dynamic app version, versionCode, and curated GitHub catalog
// counts from app/build.gradle.kts and GitHubCatalog.kt into repository docs
// and site HTML pages. Optionally refreshes generated catalog pages and AI
// feeds from wyrtensi/wystore-library (--with-discovery [--remote | --library-dir]).
//
// Zero external dependencies; runs on Node 24+.

import { readFile, writeFile } from 'node:fs/promises';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  generateDiscoveryPages,
  parseGitHubCatalog,
  readGradleVersionInfo
} from './generate_discovery_pages.mjs';

export const HOMEPAGE_FILES = [
  'docs/index.html',
  'docs/en/index.html',
  'docs/uk/index.html',
  'docs/be/index.html',
  'docs/kk/index.html',
  'docs/lv/index.html',
  'docs/uz/index.html',
  'docs/zh/index.html'
];

export const FAQ_FILES = [
  'docs/faq/index.html',
  'docs/en/faq/index.html'
];

export const ANDROID_TV_FILES = [
  'docs/android-tv/index.html',
  'docs/en/android-tv/index.html'
];

export const FEEDBACK_FILE = 'docs/feedback/index.html';
export const SITEMAP_FILE = 'docs/sitemap.xml';

export const README_FILES = [
  'README.md',
  'README.en.md',
  'README.uk.md',
  'README.be.md',
  'README.kk.md',
  'README.lv.md',
  'README.sr.md',
  'README.uz.md',
  'README.zh.md'
];

export const STORE_LISTING_FILE = 'docs/store-listing.md';

// Updates curated GitHub app count expressions ONLY on lines referencing GitHub,
// leaving Android 12+, 9.0+, SHA-256, and unrelated numbers untouched.
export function syncGitHubCountInText(content, curatedCount) {
  const count = String(curatedCount);
  return String(content)
    .split(/\r?\n/)
    .map((line) => {
      if (!/GitHub/i.test(line)) return line;
      let updated = line;
      // "122+" (universal across all localized HTML/Markdown GitHub lines)
      updated = updated.replace(/(?<![\d.])\d+\+/g, `${count}+`);
      // Localized "more than N" forms used in README*.md & store-listing.md
      // (avoid ASCII-only \b because these phrases include Cyrillic/diacritics).
      updated = updated.replace(
        /(?<![\p{L}\p{N}_])(Более|более|Больш за|Понад|Преко|Vairāk nekā)\s+\d+(?![\p{L}\p{N}_])/gu,
        `$1 ${count}`
      );
      updated = updated.replace(/(?<![\p{L}\p{N}_])\d+(-ден астам)(?![\p{L}\p{N}_])/gu, `${count}$1`);
      updated = updated.replace(/(?<![\p{L}\p{N}_])\d+(\s+dan ortiq)(?![\p{L}\p{N}_])/gu, `${count}$1`);
      return updated;
    })
    .join(content.includes('\r\n') ? '\r\n' : '\n');
}

export function syncHomepageHtml(html, { versionName, curatedGitHubCount }) {
  let updated = html.replace(/("softwareVersion":\s*)"[^"]*"/, `$1"${versionName}"`);
  updated = syncGitHubCountInText(updated, curatedGitHubCount);
  return updated;
}

export function syncFaqHtml(html, { curatedGitHubCount }) {
  return syncGitHubCountInText(html, curatedGitHubCount);
}

export function syncAndroidTvHtml(html, { versionName, curatedGitHubCount } = {}) {
  let updated = String(html);
  if (versionName) {
    updated = updated.replace(/("softwareVersion":\s*)"[^"]*"/g, `$1"${versionName}"`);
    updated = updated.replace(/((?:версия|version)\s+)\d+\.\d+\.\d+/gi, `$1${versionName}`);
    updated = updated.replace(/(<strong>v)\d+\.\d+\.\d+(<\/strong>)/g, `$1${versionName}$2`);
    updated = updated.replace(/(wystore\.apk\s*\()\d+\.\d+\.\d+(\))/gi, `$1${versionName}$2`);
    updated = updated.replace(/(универсальный APK\s+)\d+\.\d+\.\d+/gi, `$1${versionName}`);
    updated = updated.replace(/(universal\s+)\d+\.\d+\.\d+(\s+APK)/gi, `$1${versionName}$2`);
    updated = updated.replace(
      /(Wy(?:\s|&nbsp;)Store\s+)\d+\.\d+\.\d+(?=\s*(?:\(APK\)|<))/g,
      `$1${versionName}`
    );
  }
  if (curatedGitHubCount) {
    updated = updated.replace(
      /(<span\s+class="pg-source-tag">)\d+\+([^<]*<\/span>\s*<h3>GitHub Releases<\/h3>)/gi,
      `$1${curatedGitHubCount}+$2`
    );
    updated = syncGitHubCountInText(updated, curatedGitHubCount);
  }
  return updated;
}

export function syncFeedbackHtml(html, { versionName } = {}) {
  if (!versionName) return String(html);
  return String(html).replace(/<input\b[^>]*\bid="bug-version"[^>]*>/i, (tag) =>
    tag.replace(/(\bplaceholder=)"[^"]*"/i, `$1"${versionName}"`)
  );
}

function normalizeSitemapRoute(route) {
  let normalized = String(route || '').trim();
  if (!normalized) return '';
  normalized = normalized.replace(/^https?:\/\/wystore\.ru/i, '');
  if (!normalized.startsWith('/')) normalized = `/${normalized}`;
  if (normalized !== '/' && !normalized.endsWith('/')) normalized = `${normalized}/`;
  return normalized;
}

export function docPathToSitemapRoute(relPath) {
  const normalized = String(relPath || '').replace(/\\/g, '/');
  if (normalized === 'docs/index.html') return '/';
  const match = normalized.match(/^docs\/(.+)\/index\.html$/);
  return match ? `/${match[1]}/` : null;
}

export function syncSitemapLastmod(
  xml,
  changedRoutes,
  dateStr = new Date().toISOString().slice(0, 10)
) {
  const routeSet = new Set(
    Array.from(changedRoutes || [], normalizeSitemapRoute).filter(Boolean)
  );
  if (routeSet.size === 0) return String(xml);
  const source = String(xml);
  const eol = source.includes('\r\n') ? '\r\n' : '\n';
  return source.replace(/<url>([\s\S]*?)<\/url>/g, (block) => {
    const locMatch = block.match(/<loc>https:\/\/wystore\.ru(\/[^<]*)<\/loc>/);
    if (!locMatch) return block;
    const route = normalizeSitemapRoute(locMatch[1]);
    if (!routeSet.has(route)) return block;
    if (/<lastmod>[^<]*<\/lastmod>/.test(block)) {
      return block.replace(/<lastmod>[^<]*<\/lastmod>/, `<lastmod>${dateStr}</lastmod>`);
    }
    return block.replace(
      /(<loc>[^<]*<\/loc>)/,
      `$1${eol}    <lastmod>${dateStr}</lastmod>`
    );
  });
}

export function syncReadme(markdown, { curatedGitHubCount }) {
  return syncGitHubCountInText(markdown, curatedGitHubCount);
}

// Updates version metadata, APK filename, and curated GitHub count in
// docs/store-listing.md without rewriting the human-authored "What's new"
// release-notes headings.
export function syncStoreListing(markdown, { versionName, versionCode, curatedGitHubCount }) {
  let updated = markdown;
  updated = updated.replace(
    /(карточки Wy Store )\d+\.\d+\.\d+(?=\.)/,
    `$1${versionName}`
  );
  updated = updated.replace(
    /(\|\s*(?:Версия|Version)\s*\|\s*)[^|]+?(\s*\(versionCode\s+)\d+(\)\s*\|)/g,
    `$1${versionName}$2${versionCode}$3`
  );
  updated = updated.replace(
    /(APK:\s*`wystore-)[^`]+(\.apk`)/g,
    `$1${versionName}$2`
  );
  updated = syncGitHubCountInText(updated, curatedGitHubCount);
  return updated;
}

export async function readSourceMetrics(root) {
  const [gradleSource, githubSource] = await Promise.all([
    readFile(resolve(root, 'app/build.gradle.kts'), 'utf8'),
    readFile(resolve(root, 'app/src/main/java/dev/wystore/data/GitHubCatalog.kt'), 'utf8')
  ]);
  const { versionName, versionCode } = readGradleVersionInfo(gradleSource);
  const { curatedCount: curatedGitHubCount } = parseGitHubCatalog(githubSource);
  if (!curatedGitHubCount || curatedGitHubCount <= 0) {
    throw new Error('Could not determine curated GitHub catalog count from GitHubCatalog.kt');
  }
  return { versionName, versionCode, curatedGitHubCount };
}

export async function syncAllDocs({
  root,
  checkOnly = false,
  withDiscovery = false,
  useRemote = false,
  libraryDir = resolve(root, '../wystore-library'),
  dateStr = new Date().toISOString().slice(0, 10),
  checkSitemapDates = false
}) {
  const metrics = await readSourceMetrics(root);
  const changed = [];

  const filePlans = [
    ...HOMEPAGE_FILES.map((rel) => [rel, (text) => syncHomepageHtml(text, metrics)]),
    ...FAQ_FILES.map((rel) => [rel, (text) => syncFaqHtml(text, metrics)]),
    ...ANDROID_TV_FILES.map((rel) => [rel, (text) => syncAndroidTvHtml(text, metrics)]),
    [FEEDBACK_FILE, (text) => syncFeedbackHtml(text, metrics)],
    ...README_FILES.map((rel) => [rel, (text) => syncReadme(text, metrics)]),
    [STORE_LISTING_FILE, (text) => syncStoreListing(text, metrics)]
  ];

  for (const [relPath, transform] of filePlans) {
    const absPath = resolve(root, relPath);
    const current = await readFile(absPath, 'utf8');
    const next = transform(current);
    if (next !== current) {
      changed.push(relPath);
      if (!checkOnly) {
        await writeFile(absPath, next, 'utf8');
      }
    }
  }

  let discoveryModel = null;
  if (withDiscovery && !checkOnly) {
    const result = await generateDiscoveryPages({ root, libraryDir, useRemote });
    discoveryModel = result.model;
    changed.push(...result.changed);
  }

  const changedRoutes = changed.map(docPathToSitemapRoute).filter(Boolean);
  if (changedRoutes.length > 0 && (!checkOnly || checkSitemapDates)) {
    const sitemapPath = resolve(root, SITEMAP_FILE);
    const currentSitemap = await readFile(sitemapPath, 'utf8');
    const nextSitemap = syncSitemapLastmod(currentSitemap, changedRoutes, dateStr);
    if (nextSitemap !== currentSitemap) {
      changed.push(SITEMAP_FILE);
      if (!checkOnly) {
        await writeFile(sitemapPath, nextSitemap, 'utf8');
      }
    }
  }

  return { metrics, changed, discoveryModel };
}

async function main() {
  const args = process.argv.slice(2);
  const checkOnly = args.includes('--check');
  const checkSitemapDates = args.includes('--check-sitemap-dates');
  const withDiscovery = args.includes('--with-discovery');
  const useRemote = args.includes('--remote');
  const libIdx = args.indexOf('--library-dir');
  const scriptDir = dirname(fileURLToPath(import.meta.url));
  const root = resolve(scriptDir, '..');
  const libraryDir = libIdx >= 0 && args[libIdx + 1]
    ? resolve(args[libIdx + 1])
    : resolve(root, '../wystore-library');

  const { metrics, changed, discoveryModel } = await syncAllDocs({
    root,
    checkOnly,
    checkSitemapDates,
    withDiscovery,
    useRemote,
    libraryDir
  });

  if (checkOnly) {
    if (changed.length > 0) {
      console.error(
        `Out-of-date docs metrics (expected v${metrics.versionName} / code ${metrics.versionCode} / ${metrics.curatedGitHubCount}+ GitHub apps):`
      );
      for (const rel of changed) console.error(`- ${rel}`);
      console.error('Run: node tools/sync_docs_metrics.mjs');
      process.exit(1);
    }
    console.log(
      `Docs metrics OK: v${metrics.versionName} (versionCode ${metrics.versionCode}), ${metrics.curatedGitHubCount}+ curated GitHub apps.`
    );
    return;
  }

  const discoveryNote = discoveryModel
    ? `, ${discoveryModel.apps.length} showcase apps (${discoveryModel.totalLibraryApps} total)`
    : '';
  console.log(
    `Synced docs metrics: v${metrics.versionName} (versionCode ${metrics.versionCode}), ${metrics.curatedGitHubCount}+ curated GitHub apps${discoveryNote}. Updated ${changed.length} file(s).`
  );
  for (const rel of changed) console.log(`- ${rel}`);
}

const isEntrypoint = process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url);
if (isEntrypoint) {
  main().catch((err) => {
    console.error(err);
    process.exit(1);
  });
}
