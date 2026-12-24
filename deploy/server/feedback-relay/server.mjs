import http from 'node:http';
import { appendFile, mkdir } from 'node:fs/promises';
import path from 'node:path';
import crypto from 'node:crypto';

export const MAX_BODY_BYTES = 32768;
export const MIN_ELAPSED_MS = 1000;
export const RATE_LIMIT_MAX = 5;
export const RATE_LIMIT_WINDOW_MS = 3600 * 1000;
export const RATE_LIMIT_MAX_IPS = 5000;
export const MAX_TELEGRAM_HTML_CHARS = 3900;

export const PACKAGE_RE = /^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$/;

const AREA_MAP = new Map([
  ['interface', 'Interface'],
  ['интерфейс', 'Interface'],
  ['sources', 'Sources'],
  ['источники', 'Sources'],
  ['installation', 'Installation'],
  ['установка', 'Installation'],
  ['notifications', 'Notifications'],
  ['уведомления', 'Notifications'],
  ['other', 'Other'],
  ['другое', 'Other'],
]);

function stripControlChars(str, allowNewlines) {
  let out = '';
  for (let i = 0; i < str.length; i++) {
    const code = str.charCodeAt(i);
    if (allowNewlines && (code === 10 || code === 9)) {
      out += str[i];
    } else if (code >= 32 && code !== 127) {
      out += str[i];
    } else if (!allowNewlines && (code === 10 || code === 13 || code === 9)) {
      out += ' ';
    }
  }
  return out;
}

export function sanitizeSingleLine(value) {
  if (typeof value !== 'string') return '';
  return stripControlChars(value.replace(/\r\n?/g, ' '), false)
    .replace(/\s+/g, ' ')
    .trim();
}

export function sanitizeMultiline(value) {
  if (typeof value !== 'string') return '';
  return stripControlChars(value.replace(/\r\n?/g, '\n'), true).trim();
}

export function extractPackageName(raw) {
  const text = sanitizeSingleLine(raw);
  if (!text) return { valid: false, empty: true, packageName: null, playUrl: null };

  if (text.length <= 160 && PACKAGE_RE.test(text)) {
    return {
      valid: true,
      empty: false,
      packageName: text,
      playUrl: `https://play.google.com/store/apps/details?id=${encodeURIComponent(text)}`,
    };
  }

  let candidate = text;
  if (/^(?:www\.)?play\.google\.com\//i.test(candidate)) {
    candidate = `https://${candidate}`;
  }

  try {
    const parsed = new URL(candidate);
    const host = parsed.hostname.toLowerCase();
    const isPlayAppUrl = host === 'play.google.com' && /^\/store\/apps(?:\/|$)/i.test(parsed.pathname);
    const isMarketUrl = parsed.protocol === 'market:' && (host === 'details' || parsed.pathname === '//details');
    if (isPlayAppUrl || isMarketUrl) {
      const id = (parsed.searchParams.get('id') || '').trim();
      if (id.length <= 160 && PACKAGE_RE.test(id)) {
        return {
          valid: true,
          empty: false,
          packageName: id,
          playUrl: `https://play.google.com/store/apps/details?id=${encodeURIComponent(id)}`,
        };
      }
    }
  } catch {
    // Invalid URL format.
  }

  return { valid: false, empty: false, packageName: null, playUrl: null };
}

export function normalizeArea(raw) {
  const cleaned = sanitizeSingleLine(raw);
  if (!cleaned) return { ok: true, value: '' };
  const mapped = AREA_MAP.get(cleaned.toLowerCase());
  if (!mapped) return { ok: false, error: 'Invalid idea area.' };
  return { ok: true, value: mapped };
}

export function validatePayload(body) {
  if (!body || typeof body !== 'object' || Array.isArray(body)) {
    return { ok: false, error: 'Payload must be a JSON object.' };
  }

  const kind = typeof body.kind === 'string' ? body.kind.trim() : '';
  const lang = typeof body.lang === 'string' && body.lang.trim().toLowerCase() === 'en' ? 'en' : 'ru';

  if (kind === 'bug') {
    const title = sanitizeSingleLine(body.title);
    if (title.length < 4 || title.length > 140) {
      return { ok: false, error: 'Bug title must be between 4 and 140 characters.' };
    }
    const details = sanitizeMultiline(body.details);
    if (details.length < 10 || details.length > 4000) {
      return { ok: false, error: 'Bug details must be between 10 and 4000 characters.' };
    }
    const appVersion = sanitizeSingleLine(body.appVersion);
    if (appVersion.length > 40) {
      return { ok: false, error: 'App version must be at most 40 characters.' };
    }
    const device = sanitizeSingleLine(body.device);
    if (device.length > 100) {
      return { ok: false, error: 'Device description must be at most 100 characters.' };
    }
    const rawApp = sanitizeSingleLine(body.packageName || body.appRef);
    let resolvedPkg = '';
    let resolvedPlayUrl = '';
    let resolvedAppRef = '';
    if (rawApp) {
      const parsedApp = rawApp.length <= 500 ? extractPackageName(rawApp) : { valid: false };
      if (parsedApp.valid) {
        resolvedPkg = parsedApp.packageName;
        resolvedPlayUrl = parsedApp.playUrl;
      } else if (rawApp.length > 160) {
        return { ok: false, error: 'Affected app must be at most 160 characters.' };
      } else {
        resolvedAppRef = rawApp;
      }
    }
    const diagnostics = sanitizeMultiline(body.diagnostics);
    if (diagnostics.length > 8000) {
      return { ok: false, error: 'Diagnostics must be at most 8000 characters.' };
    }
    return {
      ok: true,
      data: {
        kind: 'bug',
        lang,
        title,
        details,
        ...(appVersion ? { appVersion } : {}),
        ...(device ? { device } : {}),
        ...(resolvedPkg ? { packageName: resolvedPkg } : {}),
        ...(resolvedPlayUrl ? { playUrl: resolvedPlayUrl } : {}),
        ...(resolvedAppRef ? { appRef: resolvedAppRef } : {}),
        ...(diagnostics ? { diagnostics } : {}),
      },
    };
  }

  if (kind === 'app_request') {
    const appName = sanitizeSingleLine(body.appName);
    if (appName.length > 120) {
      return { ok: false, error: 'App name must be at most 120 characters.' };
    }

    const rawInput = sanitizeSingleLine(body.rawInput);
    const playUrlInput = sanitizeSingleLine(body.playUrl);
    const pkgInput = sanitizeSingleLine(body.packageName);
    if (rawInput.length > 500 || playUrlInput.length > 500 || pkgInput.length > 500) {
      return { ok: false, error: 'Package or Google Play input is too long.' };
    }

    let resolvedPkg = '';
    let resolvedPlayUrl = '';

    for (const candidate of [rawInput, pkgInput, playUrlInput]) {
      if (!candidate) continue;
      const parsed = extractPackageName(candidate);
      if (!parsed.valid) {
        return { ok: false, error: 'Invalid Google Play URL or Android package name.' };
      }
      if (resolvedPkg && resolvedPkg !== parsed.packageName) {
        return { ok: false, error: 'Conflicting package names in request.' };
      }
      resolvedPkg = parsed.packageName;
      resolvedPlayUrl = parsed.playUrl;
    }

    if (!appName && !resolvedPkg) {
      return { ok: false, error: 'Provide either an app name or a valid package name / Google Play link.' };
    }

    const note = sanitizeMultiline(body.note);
    if (note.length > 2000) {
      return { ok: false, error: 'Note must be at most 2000 characters.' };
    }

    return {
      ok: true,
      data: {
        kind: 'app_request',
        lang,
        ...(appName ? { appName } : {}),
        ...(resolvedPkg ? { packageName: resolvedPkg } : {}),
        ...(resolvedPlayUrl ? { playUrl: resolvedPlayUrl } : {}),
        ...(note ? { note } : {}),
      },
    };
  }

  if (kind === 'idea') {
    const title = sanitizeSingleLine(body.title);
    if (title.length < 4 || title.length > 140) {
      return { ok: false, error: 'Idea title must be between 4 and 140 characters.' };
    }
    const details = sanitizeMultiline(body.details);
    if (details.length < 10 || details.length > 4000) {
      return { ok: false, error: 'Idea details must be between 10 and 4000 characters.' };
    }
    const areaRes = normalizeArea(body.area);
    if (!areaRes.ok) {
      return { ok: false, error: areaRes.error };
    }
    return {
      ok: true,
      data: {
        kind: 'idea',
        lang,
        title,
        details,
        ...(areaRes.value ? { area: areaRes.value } : {}),
      },
    };
  }

  return { ok: false, error: 'Invalid feedback kind.' };
}

export function generateFeedbackId(now = new Date(), randomHex) {
  const y = now.getUTCFullYear();
  const m = String(now.getUTCMonth() + 1).padStart(2, '0');
  const d = String(now.getUTCDate()).padStart(2, '0');
  const suffix = (randomHex || crypto.randomBytes(2).toString('hex')).toUpperCase();
  return `W-${y}${m}${d}-${suffix}`;
}

export function escapeHtml(text) {
  return String(text)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function truncateText(str, maxChars) {
  if (str.length <= maxChars) return str;
  const suffix = '... [truncated]';
  if (maxChars <= suffix.length) return str.slice(0, Math.max(0, maxChars));
  return str.slice(0, maxChars - suffix.length) + suffix;
}

function buildTelegramMessage(record, limits) {
  const kindLabel =
    record.kind === 'bug'
      ? 'Bug report'
      : record.kind === 'app_request'
        ? 'App request'
        : 'Idea';

  const lines = [`<b>[Wy Store Web] ${kindLabel}</b> <code>${escapeHtml(record.id)}</code>`];

  if (record.kind === 'bug') {
    lines.push(`<b>Title:</b> ${escapeHtml(truncateText(record.title, limits.title))}`);
    if (record.appVersion) lines.push(`<b>Version:</b> ${escapeHtml(record.appVersion)}`);
    if (record.device) lines.push(`<b>Device:</b> ${escapeHtml(record.device)}`);
    if (record.packageName) {
      const playUrl =
        record.playUrl || `https://play.google.com/store/apps/details?id=${encodeURIComponent(record.packageName)}`;
      lines.push(
        `<b>Приложение:</b> <code>${escapeHtml(record.packageName)}</code> (<a href="${escapeHtml(playUrl)}">Google Play</a>)`,
      );
    } else if (record.appRef) {
      lines.push(`<b>Приложение:</b> ${escapeHtml(record.appRef)}`);
    }
    lines.push('');
    lines.push(`<b>Details:</b>\n${escapeHtml(truncateText(record.details, limits.details))}`);
    if (record.diagnostics && limits.diagnostics > 0) {
      lines.push('');
      lines.push(`<b>Diagnostics:</b>\n<pre>${escapeHtml(truncateText(record.diagnostics, limits.diagnostics))}</pre>`);
    } else if (record.diagnostics) {
      lines.push('');
      lines.push('<b>Diagnostics:</b> [omitted due to message length]');
    }
  } else if (record.kind === 'app_request') {
    if (record.appName) lines.push(`<b>App:</b> ${escapeHtml(record.appName)}`);
    if (record.packageName) lines.push(`<b>Package:</b> <code>${escapeHtml(record.packageName)}</code>`);
    if (record.playUrl) lines.push(`<b>Google Play:</b> ${escapeHtml(record.playUrl)}`);
    if (record.note) {
      lines.push('');
      lines.push(`<b>Note:</b>\n${escapeHtml(truncateText(record.note, limits.note))}`);
    }
  } else {
    lines.push(`<b>Title:</b> ${escapeHtml(truncateText(record.title, limits.title))}`);
    if (record.area) lines.push(`<b>Area:</b> ${escapeHtml(record.area)}`);
    lines.push('');
    lines.push(`<b>Details:</b>\n${escapeHtml(truncateText(record.details, limits.details))}`);
  }

  return lines.join('\n');
}

export function formatTelegramHtml(record, maxChars = MAX_TELEGRAM_HTML_CHARS) {
  const limits = {
    title: 140,
    details: 4000,
    diagnostics: 8000,
    note: 2000,
  };

  let html = buildTelegramMessage(record, limits);
  if (html.length <= maxChars) return html;

  // Shrink variable-length fields progressively while preserving valid HTML tags and entities.
  if (record.diagnostics) {
    let lo = 0;
    let hi = Math.min(record.diagnostics.length, maxChars);
    while (lo < hi) {
      const mid = Math.ceil((lo + hi) / 2);
      if (buildTelegramMessage(record, { ...limits, diagnostics: mid }).length <= maxChars) {
        lo = mid;
      } else {
        hi = mid - 1;
      }
    }
    limits.diagnostics = lo;
    html = buildTelegramMessage(record, limits);
    if (html.length <= maxChars) return html;
  }

  const bodyField = record.kind === 'app_request' ? 'note' : 'details';
  if (record[bodyField]) {
    let lo = 0;
    let hi = Math.min(record[bodyField].length, maxChars);
    while (lo < hi) {
      const mid = Math.ceil((lo + hi) / 2);
      if (buildTelegramMessage(record, { ...limits, [bodyField]: mid }).length <= maxChars) {
        lo = mid;
      } else {
        hi = mid - 1;
      }
    }
    limits[bodyField] = lo;
    html = buildTelegramMessage(record, limits);
    if (html.length <= maxChars) return html;
  }

  return html.slice(0, maxChars);
}

export function extractClientIp(req) {
  const headers = req.headers || {};
  const realIp = typeof headers['x-real-ip'] === 'string' ? headers['x-real-ip'].trim() : '';
  if (realIp) return realIp;

  const forwarded = typeof headers['x-forwarded-for'] === 'string' ? headers['x-forwarded-for'] : '';
  if (forwarded) {
    const firstHop = forwarded.split(',')[0].trim();
    if (firstHop) return firstHop;
  }

  const remote = req.socket && typeof req.socket.remoteAddress === 'string' ? req.socket.remoteAddress.trim() : '';
  return remote || 'unknown';
}

export function createRateLimiter({
  maxRequests = RATE_LIMIT_MAX,
  windowMs = RATE_LIMIT_WINDOW_MS,
  maxIps = RATE_LIMIT_MAX_IPS,
} = {}) {
  const hitsByIp = new Map();

  function pruneAll(nowMs) {
    const cutoff = nowMs - windowMs;
    for (const [ip, timestamps] of hitsByIp.entries()) {
      const fresh = timestamps.filter((ts) => ts > cutoff);
      if (fresh.length === 0) {
        hitsByIp.delete(ip);
      } else {
        hitsByIp.set(ip, fresh);
      }
    }
  }

  function checkAndRecord(ip, nowMs = Date.now()) {
    const cutoff = nowMs - windowMs;
    const existing = hitsByIp.get(ip);
    const fresh = existing ? existing.filter((ts) => ts > cutoff) : [];

    if (fresh.length >= maxRequests) {
      hitsByIp.set(ip, fresh);
      return { allowed: false, remaining: 0 };
    }

    if (!hitsByIp.has(ip) && hitsByIp.size >= maxIps) {
      pruneAll(nowMs);
      while (hitsByIp.size >= maxIps) {
        const oldestKey = hitsByIp.keys().next().value;
        if (oldestKey === undefined) break;
        hitsByIp.delete(oldestKey);
      }
    }

    fresh.push(nowMs);
    hitsByIp.set(ip, fresh);
    return { allowed: true, remaining: maxRequests - fresh.length };
  }

  return {
    checkAndRecord,
    size: () => hitsByIp.size,
  };
}

function sendJson(res, statusCode, payload, extraHeaders = {}) {
  const body = JSON.stringify(payload);
  res.writeHead(statusCode, {
    'Content-Type': 'application/json; charset=utf-8',
    'Cache-Control': 'no-store',
    'X-Content-Type-Options': 'nosniff',
    'Content-Length': Buffer.byteLength(body),
    ...extraHeaders,
  });
  res.end(body);
}

function readJsonBody(req, maxBytes = MAX_BODY_BYTES) {
  return new Promise((resolve, reject) => {
    const contentLengthHeader = req.headers && req.headers['content-length'];
    if (contentLengthHeader !== undefined) {
      const declared = Number(contentLengthHeader);
      if (Number.isFinite(declared) && declared > maxBytes) {
        const err = new Error('Payload too large.');
        err.statusCode = 413;
        req.resume();
        reject(err);
        return;
      }
    }

    const chunks = [];
    let totalBytes = 0;
    let settled = false;

    req.on('data', (chunk) => {
      if (settled) return;
      totalBytes += chunk.length;
      if (totalBytes > maxBytes) {
        settled = true;
        const err = new Error('Payload too large.');
        err.statusCode = 413;
        reject(err);
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });

    req.on('end', () => {
      if (settled) return;
      settled = true;
      const raw = Buffer.concat(chunks).toString('utf8');
      if (!raw.trim()) {
        const err = new Error('Invalid JSON payload.');
        err.statusCode = 400;
        reject(err);
        return;
      }
      try {
        resolve(JSON.parse(raw));
      } catch {
        const err = new Error('Invalid JSON payload.');
        err.statusCode = 400;
        reject(err);
      }
    });

    req.on('error', () => {
      if (settled) return;
      settled = true;
      const err = new Error('Failed to read request body.');
      err.statusCode = 400;
      reject(err);
    });
  });
}

async function forwardToTelegram({ botToken, ownerChatId, record, fetchImpl, logger }) {
  if (!botToken || !ownerChatId) return;
  const html = formatTelegramHtml(record);
  const url = `https://api.telegram.org/bot${botToken}/sendMessage`;
  try {
    const response = await fetchImpl(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        chat_id: ownerChatId,
        text: html,
        parse_mode: 'HTML',
        disable_web_page_preview: true,
      }),
      signal: AbortSignal.timeout(6000),
    });
    if (response.ok) {
      logger.log(`[feedback-relay] delivered ${record.id} to telegram`);
    } else {
      let desc = '';
      try {
        if (typeof response.json === 'function') {
          const body = await response.json();
          if (body && typeof body.description === 'string') {
            let cleanDesc = sanitizeSingleLine(body.description).slice(0, 120);
            if (botToken && cleanDesc.includes(botToken)) cleanDesc = '';
            if (ownerChatId && cleanDesc.includes(ownerChatId)) {
              cleanDesc = cleanDesc.replaceAll(ownerChatId, '[redacted]');
            }
            if (cleanDesc) desc = ` (${cleanDesc})`;
          }
        }
      } catch {
        // Ignore non-JSON error responses.
      }
      logger.error(`[feedback-relay] telegram error ${response.status} for ${record.id}${desc}`);
    }
  } catch (err) {
    const name = err && err.name ? String(err.name) : 'Error';
    logger.error(`[feedback-relay] telegram error ${name} for ${record.id}`);
  }
}

export function createServerHandler({
  dataDir = process.env.DATA_DIR || '/data',
  botToken = process.env.BOT_TOKEN || '',
  ownerChatId = process.env.OWNER_CHAT_ID || '',
  fetchImpl = globalThis.fetch,
  now = () => Date.now(),
  logger = console,
  rateLimiter = createRateLimiter(),
  maxBodyBytes = MAX_BODY_BYTES,
} = {}) {
  const cleanBotToken = String(botToken || '').trim();
  const cleanOwnerChatId = String(ownerChatId || '').trim();
  const feedbackFile = path.join(dataDir, 'feedback.jsonl');

  return async function handleRequest(req, res) {
    let pathname = '/';
    try {
      pathname = new URL(req.url || '/', 'http://localhost').pathname;
    } catch {
      sendJson(res, 400, { error: 'Invalid request URL.' });
      return;
    }

    if (pathname === '/healthz') {
      if (req.method !== 'GET') {
        sendJson(res, 405, { error: 'Method not allowed' }, { Allow: 'GET' });
        return;
      }
      sendJson(res, 200, { ok: true });
      return;
    }

    if (pathname !== '/api/feedback') {
      sendJson(res, 404, { error: 'Not found' });
      return;
    }

    if (req.method !== 'POST') {
      sendJson(res, 405, { error: 'Method not allowed' }, { Allow: 'POST' });
      return;
    }

    let body;
    try {
      body = await readJsonBody(req, maxBodyBytes);
    } catch (err) {
      sendJson(res, err.statusCode || 400, { error: err.message || 'Invalid JSON payload.' });
      return;
    }

    if (!body || typeof body !== 'object' || Array.isArray(body)) {
      sendJson(res, 400, { error: 'Invalid JSON payload.' });
      return;
    }

    if (typeof body.website === 'string' && body.website.trim()) {
      sendJson(res, 200, { ok: true, id: null });
      return;
    }

    if (typeof body.elapsedMs === 'number' && Number.isFinite(body.elapsedMs) && body.elapsedMs < MIN_ELAPSED_MS) {
      sendJson(res, 400, { error: 'Please wait a moment before submitting.' });
      return;
    }

    const clientIp = extractClientIp(req);
    const rate = rateLimiter.checkAndRecord(clientIp, now());
    if (!rate.allowed) {
      sendJson(res, 429, { error: 'Too many submissions. Please try again later.' });
      return;
    }

    const validated = validatePayload(body);
    if (!validated.ok) {
      sendJson(res, 400, { error: validated.error });
      return;
    }

    const receivedDate = new Date(now());
    const refId = generateFeedbackId(receivedDate);
    const record = {
      id: refId,
      receivedAt: receivedDate.toISOString(),
      ...validated.data,
    };

    try {
      await mkdir(dataDir, { recursive: true });
      await appendFile(feedbackFile, `${JSON.stringify(record)}\n`, 'utf8');
    } catch (err) {
      logger.error(`[feedback-relay] Failed to persist ${refId}: ${err && err.code ? err.code : 'write_error'}`);
      sendJson(res, 500, { error: 'Failed to store feedback.' });
      return;
    }

    await forwardToTelegram({
      botToken: cleanBotToken,
      ownerChatId: cleanOwnerChatId,
      record,
      fetchImpl,
      logger,
    });

    sendJson(res, 200, { ok: true, id: refId });
  };
}

export function startServer(options = {}) {
  const port = Number(options.port || process.env.PORT || 8080);
  const host = options.host || process.env.HOST || '0.0.0.0';
  const handler = createServerHandler(options);
  const server = http.createServer((req, res) => {
    handler(req, res).catch((err) => {
      const logger = options.logger || console;
      logger.error(`[feedback-relay] Unhandled error: ${err && err.name ? err.name : 'Error'}`);
      if (!res.headersSent) {
        sendJson(res, 500, { error: 'Internal server error.' });
      }
    });
  });
  server.listen(port, host, () => {
    const logger = options.logger || console;
    logger.log(`[feedback-relay] listening on ${host}:${port}`);
  });
  return server;
}

if (process.argv[1] && path.resolve(process.argv[1]) === import.meta.filename) {
  startServer();
}
