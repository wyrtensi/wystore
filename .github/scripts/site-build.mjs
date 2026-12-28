// Assembles the public site from docs/ into dist/ and checks it before the
// deploy job may publish it. docs/ also holds repository material (plans,
// store listing, README screenshots) that must not end up on wystore.ru, so
// only the paths in PUBLIC are copied.
//
// Runs 100% offline: app version is stamped from app/build.gradle.kts,
// every JSON-LD block is parsed, hreflang reciprocity is checked per route
// group, and zero raw email / forbidden .ru showcase leaks are enforced.
import { cp, mkdir, readFile, readdir, rm, stat, writeFile } from 'node:fs/promises';
import { existsSync } from 'node:fs';
import { createHash } from 'node:crypto';
import { join, resolve } from 'node:path';
import { parseGitHubCatalog, readGradleVersionInfo } from '../../tools/generate_discovery_pages.mjs';
import { syncFaqHtml, syncGitHubCountInText, syncHomepageHtml } from '../../tools/sync_docs_metrics.mjs';

const root = resolve(import.meta.dirname, '../..');
const docs = join(root, 'docs');
const dist = join(root, 'dist');
const LANGS = ['en', 'uk', 'be', 'kk', 'uz', 'lv', 'zh'];
const PUBLIC = [
  'index.html',
  '404.html',
  ...LANGS,
  'catalog',
  'faq',
  'virustotal',
  'feedback',
  'donate',
  'assets',
  '.well-known',
  'favicon.ico',
  'logo.svg',
  'robots.txt',
  'sitemap.xml',
  'security.txt',
  'site.webmanifest',
  'llms.txt',
  'llms-full.txt'
];

const HREFLANG_GROUPS = [
  ['/', '/en/', '/uk/', '/be/', '/kk/', '/uz/', '/lv/', '/zh/'],
  ['/catalog/', '/en/catalog/'],
  ['/faq/', '/en/faq/']
];
const HOMEPAGES = new Set(HREFLANG_GROUPS[0]);
const FAQ_PAGES = new Set(HREFLANG_GROUPS[2]);
const EXPECTED_PAGES = HREFLANG_GROUPS.flat();

const RAW_EMAIL_PATTERN = ['wyrtensi', 'gmail\\.com'].join('@');
const MAILTO_PATTERN = ['mailto', 'wyrtensi'].join(':');
const GMAIL_PATTERN = ['@', 'gmail\\.com'].join('');
const FORBIDDEN_DIST_RE = new RegExp(
  `(?<![\\p{L}\\p{N}_])(?:vpn|впн|dpi|proxy|прокси|byedpi|byebyedpi|amnezia|v2ray|hiddify|sing-box|clashmeta|flclash|nekobox|wireguard|outline|instagram|facebook|whatsapp|meta\\s+ai|linkedin|twitter\\.com|x\\.com)(?![\\p{L}\\p{N}_])|${RAW_EMAIL_PATTERN}|${MAILTO_PATTERN}|${GMAIL_PATTERN}`,
  'iu'
);

await rm(dist, { recursive: true, force: true });
await mkdir(dist);
for (const entry of PUBLIC) {
  if (existsSync(join(docs, entry))) {
    await cp(join(docs, entry), join(dist, entry), {
      recursive: true,
      filter: (src) => !/\.test\.[^/\\]+$/i.test(src)
    });
  }
}
// Verification and IndexNow key files, and the images other sites already link to.
for (const name of await readdir(docs)) {
  if (/^(google[0-9a-f]+\.html|yandex_[0-9a-f]+\.html|[0-9a-f]{32}\.txt|logo[\w-]*\.png|app_icon\.png|banner[\w-]*\.png)$/.test(name)) {
    await cp(join(docs, name), join(dist, name));
  }
}

// Stamp content hashes onto /assets/ references (including ./assets/, ../assets/, ../../assets/).
// Fonts keep their plain URL because style.css references them without a query.
const ASSET_REF = /((?:src|href|data-src)=")((?:\/|(?:\.\.?\/)+)[^"#?]*assets\/[^"#?]+)"/g;

async function stampAssets(html, pageDir) {
  const hashes = new Map();
  for (const [, , ref] of html.matchAll(ASSET_REF)) {
    if (/\.woff2?$/.test(ref) || hashes.has(ref)) continue;
    const target = ref.startsWith('/') ? join(dist, ref) : resolve(pageDir, ref);
    // A missing file is the link check's to report.
    if (!existsSync(target)) continue;
    hashes.set(ref, createHash('sha256').update(await readFile(target)).digest('hex').slice(0, 10));
  }
  return html.replace(ASSET_REF, (match, attr, ref) => (hashes.has(ref) ? `${attr}${ref}?v=${hashes.get(ref)}"` : match));
}

async function checkRelativeLinks(html, baseDir, label, problems) {
  for (const [, ref] of html.matchAll(/(?:src|href)="((?:\.\.?\/)+[^"#?]*)/g)) {
    const target = resolve(baseDir, ref);
    const isDir = existsSync(target) && (await stat(target)).isDirectory();
    if (!existsSync(isDir ? join(target, 'index.html') : target)) {
      problems.push(`${label}: broken link ${ref}`);
    }
  }
}

function validateJsonLd(html, label, problems) {
  const blocks = [...html.matchAll(/<script\s+type="application\/ld\+json">([\s\S]*?)<\/script>/g)];
  if (blocks.length === 0) {
    problems.push(`${label}: missing JSON-LD script block`);
    return;
  }
  for (let i = 0; i < blocks.length; i += 1) {
    try {
      JSON.parse(blocks[i][1]);
    } catch (err) {
      problems.push(`${label}: invalid JSON-LD block #${i + 1}: ${err.message}`);
    }
  }
}

function checkCleanContent(text, label, problems) {
  const match = text.match(FORBIDDEN_DIST_RE);
  if (match) {
    problems.push(`${label}: forbidden .ru showcase or raw email token "${match[0]}"`);
  }
}

const problems = [];
let version = '';
let curatedGitHubCount = 0;
try {
  const gradle = await readFile(join(root, 'app', 'build.gradle.kts'), 'utf8');
  version = readGradleVersionInfo(gradle).versionName;
} catch (err) {
  problems.push(`app/build.gradle.kts: ${err.message}`);
}
try {
  const githubSource = await readFile(
    join(root, 'app', 'src', 'main', 'java', 'dev', 'wystore', 'data', 'GitHubCatalog.kt'),
    'utf8'
  );
  curatedGitHubCount = parseGitHubCatalog(githubSource).curatedCount;
  if (!curatedGitHubCount) problems.push('GitHubCatalog.kt: curated GitHub app count not found');
} catch (err) {
  problems.push(`GitHubCatalog.kt: ${err.message}`);
}

const sitemap = await readFile(join(dist, 'sitemap.xml'), 'utf8');
const pages = [...sitemap.matchAll(/<loc>https:\/\/wystore\.ru(\/[^<]*)<\/loc>/g)].map((match) => match[1]);
if (pages.length !== EXPECTED_PAGES.length) {
  problems.push(`sitemap lists ${pages.length} pages, expected ${EXPECTED_PAGES.length}`);
}
for (const expected of EXPECTED_PAGES) {
  if (!pages.includes(expected)) problems.push(`sitemap is missing ${expected}`);
}

const groupForPage = new Map();
for (const group of HREFLANG_GROUPS) {
  for (const route of group) groupForPage.set(route, group);
}

for (const page of pages) {
  const pageDir = join(dist, page);
  const file = join(pageDir, 'index.html');
  if (!existsSync(file)) {
    problems.push(`${page}: listed in the sitemap but dist has no index.html`);
    continue;
  }
  let html = await readFile(file, 'utf8');

  if (HOMEPAGES.has(page)) {
    const softwareVersion = /("softwareVersion":\s*)"[^"]*"/;
    if (!softwareVersion.test(html)) {
      problems.push(`${page}: no "softwareVersion" in its JSON-LD`);
    } else if (version && curatedGitHubCount) {
      html = syncHomepageHtml(html, { versionName: version, curatedGitHubCount });
    } else if (version) {
      html = html.replace(softwareVersion, `$1"${version}"`);
    }
  } else if (FAQ_PAGES.has(page) && curatedGitHubCount) {
    html = syncFaqHtml(html, { curatedGitHubCount });
  }

  validateJsonLd(html, page, problems);

  if (!html.includes(`<link rel="canonical" href="https://wystore.ru${page}">`)) {
    problems.push(`${page}: canonical does not point at itself`);
  }

  const peers = groupForPage.get(page) || [page];
  for (const other of peers) {
    if (!html.includes(`href="https://wystore.ru${other}"`)) {
      problems.push(`${page}: no hreflang link to ${other}`);
    }
  }

  await checkRelativeLinks(html, pageDir, page, problems);
  checkCleanContent(html, page, problems);

  await writeFile(file, await stampAssets(html, pageDir));
}

if (!existsSync(join(dist, '404.html'))) {
  problems.push('404.html is missing');
} else {
  const notFound = join(dist, '404.html');
  await writeFile(notFound, await stampAssets(await readFile(notFound, 'utf8'), dist));
}

const reportPage = join(dist, 'virustotal', 'index.html');
if (!existsSync(reportPage)) {
  problems.push('virustotal/index.html is missing');
} else {
  await writeFile(reportPage, await stampAssets(await readFile(reportPage, 'utf8'), join(dist, 'virustotal')));
}

for (const utilDir of ['feedback', 'donate']) {
  const utilFile = join(dist, utilDir, 'index.html');
  if (!existsSync(utilFile)) {
    problems.push(`${utilDir}/index.html is missing`);
  } else {
    const utilHtml = await readFile(utilFile, 'utf8');
    await checkRelativeLinks(utilHtml, join(dist, utilDir), `/${utilDir}/`, problems);
    checkCleanContent(utilHtml, `/${utilDir}/`, problems);
    await writeFile(utilFile, await stampAssets(utilHtml, join(dist, utilDir)));
  }
}

for (const requiredFile of ['llms.txt', 'llms-full.txt', 'robots.txt', 'site.webmanifest', 'logo.svg']) {
  const target = join(dist, requiredFile);
  if (!existsSync(target)) {
    problems.push(`${requiredFile} is missing from dist/`);
  } else if (requiredFile === 'llms.txt' || requiredFile === 'llms-full.txt') {
    let feed = await readFile(target, 'utf8');
    if (version) {
      feed = feed
        .replace(/(- Current version:\s*)\S+/, `$1${version}`)
        .replace(/(current version\s+)\d+\.\d+\.\d+/i, `$1${version}`);
    }
    if (curatedGitHubCount) {
      feed = syncGitHubCountInText(feed, curatedGitHubCount);
    }
    checkCleanContent(feed, `/${requiredFile}`, problems);
    await writeFile(target, feed);
  } else if (requiredFile === 'site.webmanifest') {
    try {
      JSON.parse(await readFile(target, 'utf8'));
    } catch (err) {
      problems.push(`site.webmanifest is not valid JSON: ${err.message}`);
    }
  }
}

for (const jsRel of ['assets/pages.js', 'feedback/feedback.js']) {
  const jsPath = join(dist, jsRel);
  if (existsSync(jsPath)) {
    checkCleanContent(await readFile(jsPath, 'utf8'), `/${jsRel}`, problems);
  }
}

if (problems.length > 0) {
  console.error('Site check failed:');
  for (const problem of problems) console.error(`- ${problem}`);
  process.exit(1);
}
console.log(`Site OK: ${pages.length} pages in dist/, app version ${version}, ${curatedGitHubCount}+ GitHub apps.`);
