import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { mkdtemp, readFile, rm } from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';

import {
  MAX_TELEGRAM_HTML_CHARS,
  createRateLimiter,
  createServerHandler,
  extractPackageName,
  formatTelegramHtml,
  generateFeedbackId,
  validatePayload,
} from './server.mjs';

async function withServer(options, fn) {
  const tmpDir = await mkdtemp(path.join(os.tmpdir(), 'wystore-feedback-test-'));
  const handler = createServerHandler({ dataDir: tmpDir, ...options });
  const server = http.createServer((req, res) => {
    handler(req, res);
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const { port } = server.address();
  const baseUrl = `http://127.0.0.1:${port}`;
  try {
    return await fn({ baseUrl, tmpDir });
  } finally {
    await new Promise((resolve) => server.close(resolve));
    await rm(tmpDir, { recursive: true, force: true });
  }
}

test('extractPackageName parses raw packages, Play URLs, and market links', () => {
  assert.deepEqual(extractPackageName('ru.sberbankmobile'), {
    valid: true,
    empty: false,
    packageName: 'ru.sberbankmobile',
    playUrl: 'https://play.google.com/store/apps/details?id=ru.sberbankmobile',
  });

  const fromHttps = extractPackageName('https://play.google.com/store/apps/details?id=com.example.app&hl=ru');
  assert.equal(fromHttps.valid, true);
  assert.equal(fromHttps.packageName, 'com.example.app');

  const fromNoScheme = extractPackageName('play.google.com/store/apps/details?id=org.test.demo');
  assert.equal(fromNoScheme.valid, true);
  assert.equal(fromNoScheme.packageName, 'org.test.demo');

  const fromMarket = extractPackageName('market://details?id=com.market.app');
  assert.equal(fromMarket.valid, true);
  assert.equal(fromMarket.packageName, 'com.market.app');

  assert.equal(extractPackageName('not a package').valid, false);
  assert.equal(extractPackageName('https://example.com/?id=com.example.app').valid, false);
});

test('validatePayload validates bug, app_request, and idea payloads strictly', () => {
  const validBug = validatePayload({
    kind: 'bug',
    lang: 'ru',
    title: 'Download stalls on Wi-Fi',
    details: '1. Open Updates\n2. Tap Update\n3. Progress freezes at 0%',
    appVersion: '0.7.0',
    device: 'Android 15, Pixel 8',
    packageName: 'ru.sberbankmobile',
    diagnostics: 'HTTP 504 timeout',
  });
  assert.equal(validBug.ok, true);
  assert.equal(validBug.data.packageName, 'ru.sberbankmobile');
  assert.equal(validBug.data.playUrl, 'https://play.google.com/store/apps/details?id=ru.sberbankmobile');

  const validBugPlayUrl = validatePayload({
    kind: 'bug',
    title: 'Cannot install app',
    details: 'Detailed repro steps here',
    packageName: 'https://play.google.com/store/apps/details?id=com.example.app&hl=ru',
  });
  assert.equal(validBugPlayUrl.ok, true);
  assert.equal(validBugPlayUrl.data.packageName, 'com.example.app');
  assert.equal(validBugPlayUrl.data.playUrl, 'https://play.google.com/store/apps/details?id=com.example.app');

  const validBugPlainApp = validatePayload({
    kind: 'bug',
    title: 'Cannot install app',
    details: 'Detailed repro steps here',
    packageName: 'Почта России',
  });
  assert.equal(validBugPlainApp.ok, true);
  assert.equal(validBugPlainApp.data.appRef, 'Почта России');
  assert.equal(validBugPlainApp.data.packageName, undefined);

  assert.equal(validatePayload({ kind: 'bug', title: 'Bad', details: 'Too short title' }).ok, false);
  assert.equal(validatePayload({ kind: 'bug', title: 'Valid title', details: 'short' }).ok, false);
  assert.equal(
    validatePayload({
      kind: 'bug',
      title: 'Valid title',
      details: 'Detailed repro steps here',
      packageName: 'a'.repeat(161),
    }).ok,
    false,
  );

  const validAppByName = validatePayload({ kind: 'app_request', appName: 'Notion', note: 'Need ARM64' });
  assert.equal(validAppByName.ok, true);
  assert.equal(validAppByName.data.appName, 'Notion');

  const validAppByUrl = validatePayload({
    kind: 'app_request',
    rawInput: 'https://play.google.com/store/apps/details?id=com.spotify.music',
  });
  assert.equal(validAppByUrl.ok, true);
  assert.equal(validAppByUrl.data.packageName, 'com.spotify.music');

  assert.equal(validatePayload({ kind: 'app_request', appName: '', rawInput: '' }).ok, false);
  assert.equal(validatePayload({ kind: 'app_request', appName: 'Spotify', rawInput: 'invalid-link' }).ok, false);

  const validIdeaRu = validatePayload({
    kind: 'idea',
    title: 'Wi-Fi only checks',
    details: 'Add a toggle to run background update checks only on Wi-Fi.',
    area: 'Уведомления',
  });
  assert.equal(validIdeaRu.ok, true);
  assert.equal(validIdeaRu.data.area, 'Notifications');

  assert.equal(
    validatePayload({
      kind: 'idea',
      title: 'Wi-Fi only checks',
      details: 'Add a toggle to run background update checks only on Wi-Fi.',
      area: 'UnknownArea',
    }).ok,
    false,
  );
});

test('generateFeedbackId matches W-YYYYMMDD-XXXX format', () => {
  const id = generateFeedbackId(new Date('2026-12-24T10:00:00Z'), 'a1b2');
  assert.equal(id, 'W-20261224-A1B2');
  assert.match(generateFeedbackId(), /^W-\d{8}-[0-9A-F]{4}$/);
});

test('formatTelegramHtml escapes HTML and caps output at 3900 chars', () => {
  const html = formatTelegramHtml({
    id: 'W-20261224-ABCD',
    kind: 'bug',
    title: 'Crash on <script> & "quotes"',
    details: 'Details with <b>tag</b> & more '.repeat(120),
    diagnostics: 'Line <err> & trace\n'.repeat(400),
  });
  assert.ok(html.length <= MAX_TELEGRAM_HTML_CHARS);
  assert.ok(html.includes('&lt;script&gt; &amp; &quot;quotes&quot;'));
  assert.ok(!html.includes('<script>'));

  const htmlPlainApp = formatTelegramHtml({
    id: 'W-20261224-1111',
    kind: 'bug',
    title: 'Update fails',
    details: 'Could not download update.',
    appRef: 'Почта России & <Test>',
  });
  assert.ok(htmlPlainApp.includes('<b>Приложение:</b> Почта России &amp; &lt;Test&gt;'));

  const htmlPkgApp = formatTelegramHtml({
    id: 'W-20261224-2222',
    kind: 'bug',
    title: 'Update fails',
    details: 'Could not download update.',
    packageName: 'ru.sberbankmobile',
    playUrl: 'https://play.google.com/store/apps/details?id=ru.sberbankmobile',
  });
  assert.ok(
    htmlPkgApp.includes(
      '<b>Приложение:</b> <code>ru.sberbankmobile</code> (<a href="https://play.google.com/store/apps/details?id=ru.sberbankmobile">Google Play</a>)',
    ),
  );
});

test('createRateLimiter caps map size and prunes stale entries', () => {
  const limiter = createRateLimiter({ maxRequests: 2, windowMs: 1000, maxIps: 3 });
  assert.equal(limiter.checkAndRecord('1.1.1.1', 0).allowed, true);
  assert.equal(limiter.checkAndRecord('1.1.1.1', 100).allowed, true);
  assert.equal(limiter.checkAndRecord('1.1.1.1', 200).allowed, false);
  assert.equal(limiter.checkAndRecord('1.1.1.1', 1200).allowed, true);

  limiter.checkAndRecord('2.2.2.2', 1200);
  limiter.checkAndRecord('3.3.3.3', 1200);
  limiter.checkAndRecord('4.4.4.4', 1200);
  assert.ok(limiter.size() <= 3);
});

test('HTTP routes: healthz, 404, 405, invalid JSON, and 413 payload limit', async () => {
  await withServer({}, async ({ baseUrl }) => {
    const health = await fetch(`${baseUrl}/healthz`);
    assert.equal(health.status, 200);
    assert.deepEqual(await health.json(), { ok: true });

    const notFound = await fetch(`${baseUrl}/other`);
    assert.equal(notFound.status, 404);
    assert.deepEqual(await notFound.json(), { error: 'Not found' });

    const methodNotAllowed = await fetch(`${baseUrl}/api/feedback`, { method: 'GET' });
    assert.equal(methodNotAllowed.status, 405);
    assert.deepEqual(await methodNotAllowed.json(), { error: 'Method not allowed' });

    const badJson = await fetch(`${baseUrl}/api/feedback`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: '{invalid',
    });
    assert.equal(badJson.status, 400);

    const oversized = await fetch(`${baseUrl}/api/feedback`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ kind: 'idea', title: 'Large payload', details: 'x'.repeat(33000) }),
    });
    assert.equal(oversized.status, 413);
  });
});

test('honeypot drop, load-time guard, persistence without IP, and Telegram delivery', async () => {
  const sentMessages = [];
  const logs = [];
  const fakeLogger = {
    log: (msg) => logs.push(String(msg)),
    error: (msg) => logs.push(String(msg)),
  };
  const fakeFetch = async (url, init) => {
    sentMessages.push({ url, body: JSON.parse(init.body) });
    return { ok: true, status: 200 };
  };

  await withServer(
    { botToken: 'test-token-value', ownerChatId: '123456', fetchImpl: fakeFetch, logger: fakeLogger },
    async ({ baseUrl, tmpDir }) => {
      const hp = await fetch(`${baseUrl}/api/feedback`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-Real-IP': '203.0.113.10' },
        body: JSON.stringify({
          kind: 'idea',
          website: 'https://spam.example',
          elapsedMs: 5000,
          title: 'Spam title',
          details: 'Spam details long enough',
        }),
      });
      assert.equal(hp.status, 200);
      assert.deepEqual(await hp.json(), { ok: true, id: null });
      assert.equal(sentMessages.length, 0);

      const tooFast = await fetch(`${baseUrl}/api/feedback`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-Real-IP': '203.0.113.10' },
        body: JSON.stringify({
          kind: 'idea',
          elapsedMs: 400,
          title: 'Fast submit',
          details: 'Fast submit details text',
        }),
      });
      assert.equal(tooFast.status, 400);
      assert.deepEqual(await tooFast.json(), { error: 'Please wait a moment before submitting.' });

      const okRes = await fetch(`${baseUrl}/api/feedback`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-Real-IP': '203.0.113.10' },
        body: JSON.stringify({
          kind: 'idea',
          elapsedMs: 5000,
          title: 'Background Wi-Fi only',
          details: 'Only check for updates when connected to Wi-Fi.',
          area: 'Источники',
        }),
      });
      assert.equal(okRes.status, 200);
      const body = await okRes.json();
      assert.equal(body.ok, true);
      assert.match(body.id, /^W-\d{8}-[0-9A-F]{4}$/);

      const rawLog = await readFile(path.join(tmpDir, 'feedback.jsonl'), 'utf8');
      assert.ok(!rawLog.includes('203.0.113.10'));
      const lines = rawLog.trim().split('\n');
      assert.equal(lines.length, 1);
      const stored = JSON.parse(lines[0]);
      assert.equal(stored.id, body.id);
      assert.equal(stored.area, 'Sources');

      assert.equal(sentMessages.length, 1);
      assert.equal(sentMessages[0].body.chat_id, '123456');
      assert.equal(sentMessages[0].body.parse_mode, 'HTML');
      assert.ok(sentMessages[0].body.text.includes(body.id));
      assert.ok(logs.includes(`[feedback-relay] delivered ${body.id} to telegram`));
      assert.ok(logs.every((line) => !line.includes('test-token-value') && !line.includes('123456')));
    },
  );
});

test('Telegram failure still returns 200 and never logs BOT_TOKEN', async () => {
  const logs = [];
  const fakeLogger = {
    log: (msg) => logs.push(String(msg)),
    error: (msg) => logs.push(String(msg)),
  };
  const failingFetch = async () => ({ ok: false, status: 502 });

  await withServer(
    {
      botToken: 'SECRET_TOKEN_SHOULD_NOT_APPEAR',
      ownerChatId: '999999',
      fetchImpl: failingFetch,
      logger: fakeLogger,
    },
    async ({ baseUrl, tmpDir }) => {
      const res = await fetch(`${baseUrl}/api/feedback`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          kind: 'app_request',
          elapsedMs: 3000,
          appName: 'Firefox',
          rawInput: 'org.mozilla.firefox',
        }),
      });
      assert.equal(res.status, 200);
      const json = await res.json();
      assert.equal(json.ok, true);
      assert.match(json.id, /^W-\d{8}-[0-9A-F]{4}$/);

      const persisted = await readFile(path.join(tmpDir, 'feedback.jsonl'), 'utf8');
      assert.ok(persisted.includes(json.id));
      assert.ok(logs.some((line) => line.includes('[feedback-relay] telegram error 502')));
      assert.ok(logs.every((line) => !line.includes('SECRET_TOKEN_SHOULD_NOT_APPEAR') && !line.includes('999999')));
    },
  );
});

test('IP rate limit blocks the 6th request with 429', async () => {
  let fakeNow = 1_700_000_000_000;
  await withServer({ now: () => fakeNow }, async ({ baseUrl }) => {
    for (let i = 0; i < 5; i++) {
      const res = await fetch(`${baseUrl}/api/feedback`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-Forwarded-For': '198.51.100.7, 10.0.0.1' },
        body: JSON.stringify({
          kind: 'idea',
          elapsedMs: 4000,
          title: `Idea number ${i + 1}`,
          details: 'Sufficiently long idea details text.',
        }),
      });
      assert.equal(res.status, 200);
    }

    const blocked = await fetch(`${baseUrl}/api/feedback`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-Forwarded-For': '198.51.100.7, 10.0.0.2' },
      body: JSON.stringify({
        kind: 'idea',
        elapsedMs: 4000,
        title: 'Sixth idea',
        details: 'Sufficiently long idea details text.',
      }),
    });
    assert.equal(blocked.status, 429);
    assert.deepEqual(await blocked.json(), { error: 'Too many submissions. Please try again later.' });

    // Different IP is still allowed.
    const otherIp = await fetch(`${baseUrl}/api/feedback`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-Real-IP': '198.51.100.8' },
      body: JSON.stringify({
        kind: 'idea',
        elapsedMs: 4000,
        title: 'Other IP idea',
        details: 'Sufficiently long idea details text.',
      }),
    });
    assert.equal(otherIp.status, 200);
  });
});
