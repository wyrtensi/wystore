import { api, db, kv, BotApiError } from 'sdk';
import { eq } from 'sdk/db';
import { settings, feedback } from '../schema.js';

export const OWNER_USERNAME = 'wyrtensi';
export const OWNER_CHAT_ID_KEY = 'owner_chat_id';
export const MINI_APP_URL = 'https://app9140427582.tgcloud.ai/';

export const RATE_LIMIT_MAX = 5;
export const RATE_LIMIT_WINDOW_SEC = 3600;
export const MODE_TTL_SEC = 1800;

const PACKAGE_RE = /^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$/;
const IDEA_AREA_LABELS = new Map([
  ['интерфейс', 'Интерфейс'],
  ['interface', 'Интерфейс'],
  ['ui', 'Интерфейс'],
  ['источники', 'Источники'],
  ['sources', 'Источники'],
  ['установка', 'Установка'],
  ['installation', 'Установка'],
  ['install', 'Установка'],
  ['уведомления', 'Уведомления'],
  ['notifications', 'Уведомления'],
  ['другое', 'Другое'],
  ['other', 'Другое'],
]);
const IGNORED_HOST_TOKENS = new Set([
  'play.google.com',
  'www.play.google.com',
  't.me',
  'telegram.me',
  'github.com',
  'wystore.ru',
  'rustore.ru',
]);

export const LIMITS = {
  titleMin: 4,
  titleMax: 140,
  bodyMin: 10,
  bodyMax: 3500,
  diagnosticsMax: 2500,
  noteMax: 2000,
  appNameMax: 120,
  sourceMax: 40,
  appVersionMax: 40,
  deviceInfoMax: 120,
  packageMax: 160,
  usernameMax: 64,
  firstNameMax: 128,
};

export function isOwner(user) {
  return Boolean(user && typeof user.username === 'string' && user.username.toLowerCase() === OWNER_USERNAME);
}

export function cleanText(value, maxLen, { multiline = false } = {}) {
  if (typeof value !== 'string') return '';
  // Strip ASCII control characters except newlines/tabs in multiline fields.
  let text = value.replace(/\r\n?/g, '\n');
  if (multiline) {
    text = text.replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]/g, '');
  } else {
    text = text.replace(/[\u0000-\u001F\u007F]/g, ' ').replace(/\s+/g, ' ');
  }
  text = text.trim();
  if (maxLen && text.length > maxLen) {
    text = text.slice(0, maxLen).trim();
  }
  return text;
}

export function escapeHtml(value) {
  return String(value ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function parseQueryParam(queryString, name) {
  const clean = queryString.split('#')[0];
  for (const part of clean.split('&')) {
    if (!part) continue;
    const eqIdx = part.indexOf('=');
    const key = eqIdx === -1 ? part : part.slice(0, eqIdx);
    if (key === name) {
      const rawVal = eqIdx === -1 ? '' : part.slice(eqIdx + 1);
      try {
        return decodeURIComponent(rawVal.replace(/\+/g, ' ')).trim();
      } catch {
        return rawVal.trim();
      }
    }
  }
  return '';
}

export function extractPackageName(raw) {
  const text = cleanText(raw, 500);
  if (!text) return null;

  if (text.length <= LIMITS.packageMax && PACKAGE_RE.test(text) && !IGNORED_HOST_TOKENS.has(text.toLowerCase())) {
    return text;
  }

  // Parse URLs without global URL constructor, which is absent in the serverless V8 isolate.
  const playMatch = text.match(/^(?:https?:\/\/)?(?:www\.)?play\.google\.com\/store\/apps(?:\/[^?#]*)?\?([^#]*)/i);
  if (playMatch) {
    const id = parseQueryParam(playMatch[1], 'id');
    if (id.length <= LIMITS.packageMax && PACKAGE_RE.test(id)) {
      return id;
    }
  }

  const marketMatch = text.match(/^market:\/\/details\/?\?([^#]*)/i);
  if (marketMatch) {
    const id = parseQueryParam(marketMatch[1], 'id');
    if (id.length <= LIMITS.packageMax && PACKAGE_RE.test(id)) {
      return id;
    }
  }

  return null;
}

export function extractPackageFromText(raw) {
  const direct = extractPackageName(raw);
  if (direct) return direct;

  const text = typeof raw === 'string' ? raw : '';
  if (!text) return null;

  // Look for a Google Play or market:// URL embedded anywhere in the message.
  const urlMatch = text.match(/(?:https?:\/\/)?(?:www\.)?play\.google\.com\/store\/apps\/details\?[^\s<>()]+/i)
    || text.match(/market:\/\/details\?[^\s<>()]+/i);
  if (urlMatch) {
    const cleaned = urlMatch[0].replace(/[.,;!?)]+$/, '');
    const fromUrl = extractPackageName(cleaned);
    if (fromUrl) return fromUrl;
  }

  // Fallback: look for a standalone Android package identifier in the text.
  const tokens = text.split(/[\s,()[\]<>]+/);
  for (const token of tokens) {
    const stripped = token.replace(/^[`'"«»]+|[`'"«».:;!?]+$/g, '');
    if (!stripped || stripped.length > LIMITS.packageMax) continue;
    if (IGNORED_HOST_TOKENS.has(stripped.toLowerCase())) continue;
    if (PACKAGE_RE.test(stripped)) {
      return stripped;
    }
  }

  return null;
}

export function buildPlayUrl(packageName) {
  return `https://play.google.com/store/apps/details?id=${encodeURIComponent(packageName)}`;
}

export function resolveLang(preferred, user) {
  if (typeof preferred === 'string' && preferred.trim()) {
    const p = preferred.trim().toLowerCase().split(/[-_]/)[0];
    return p === 'ru' || p === 'uk' || p === 'be' || p === 'kk' || p === 'uz' ? 'ru' : 'en';
  }
  const code = String(user?.language_code || '').toLowerCase();
  if (!code || code.startsWith('ru') || code.startsWith('uk') || code.startsWith('be') || code.startsWith('kk') || code.startsWith('uz')) {
    return 'ru';
  }
  return 'en';
}

export function normalizeIdeaArea(raw) {
  const cleaned = cleanText(raw, LIMITS.sourceMax);
  if (!cleaned) return { ok: true, value: null };
  const mapped = IDEA_AREA_LABELS.get(cleaned.toLowerCase());
  if (!mapped) return { ok: false, value: null };
  return { ok: true, value: mapped };
}

export function validateSubmissionInput(input, lang = 'ru') {
  const isEn = lang === 'en';
  if (!input || typeof input !== 'object') {
    return { ok: false, field: 'kind', message: isEn ? 'Invalid payload.' : 'Некорректные данные формы.' };
  }

  const kind = input.kind === 'app_request'
    ? 'app_request'
    : input.kind === 'idea'
      ? 'idea'
      : input.kind === 'bug'
        ? 'bug'
        : null;
  if (!kind) {
    return { ok: false, field: 'kind', message: isEn ? 'Unsupported feedback type.' : 'Неизвестный тип обращения.' };
  }

  if (kind === 'idea') {
    const title = cleanText(input.title, LIMITS.titleMax);
    if (title.length < LIMITS.titleMin) {
      return {
        ok: false,
        field: 'title',
        message: isEn
          ? 'Enter a short summary of your idea (at least 4 characters).'
          : 'Укажите короткий заголовок идеи (минимум 4 символа).',
      };
    }

    const body = cleanText(input.body ?? input.details, LIMITS.bodyMax, { multiline: true });
    if (body.length < LIMITS.bodyMin) {
      return {
        ok: false,
        field: 'body',
        message: isEn
          ? 'Describe your idea in more detail (at least 10 characters).'
          : 'Опишите предложение подробнее (минимум 10 символов).',
      };
    }

    const areaCheck = normalizeIdeaArea(input.area ?? input.source);
    if (!areaCheck.ok) {
      return {
        ok: false,
        field: 'area',
        message: isEn
          ? 'Choose a valid area (Interface, Sources, Installation, Notifications, Other).'
          : 'Выберите корректную область (Интерфейс, Источники, Установка, Уведомления, Другое).',
      };
    }

    const appVersion = cleanText(input.appVersion, LIMITS.appVersionMax) || null;
    const deviceInfo = cleanText(input.deviceInfo ?? input.device, LIMITS.deviceInfoMax) || null;

    return {
      ok: true,
      data: {
        kind: 'idea',
        title,
        packageName: null,
        source: areaCheck.value,
        appVersion,
        deviceInfo,
        body,
      },
    };
  }

  if (kind === 'bug') {
    const title = cleanText(input.title, LIMITS.titleMax);
    if (title.length < LIMITS.titleMin) {
      return {
        ok: false,
        field: 'title',
        message: isEn
          ? 'Enter a short summary (at least 4 characters).'
          : 'Укажите короткий заголовок проблемы (минимум 4 символа).',
      };
    }

    const details = cleanText(input.body ?? input.details, LIMITS.bodyMax, { multiline: true });
    if (details.length < LIMITS.bodyMin) {
      return {
        ok: false,
        field: 'body',
        message: isEn
          ? 'Describe the issue in more detail (at least 10 characters).'
          : 'Опишите проблему подробнее (минимум 10 символов).',
      };
    }

    const diagnostics = cleanText(input.diagnostics, LIMITS.diagnosticsMax, { multiline: true });
    let body = details;
    if (diagnostics) {
      const combined = `${details}\n\nDiagnostics:\n${diagnostics}`;
      body = combined.length > LIMITS.bodyMax ? combined.slice(0, LIMITS.bodyMax) : combined;
    }

    const rawPkg = cleanText(input.packageName, 500);
    let packageName = null;
    if (rawPkg) {
      packageName = extractPackageName(rawPkg);
      if (!packageName) {
        return {
          ok: false,
          field: 'packageName',
          message: isEn
            ? 'Enter a valid package name (e.g. com.example.app) or Google Play link.'
            : 'Введите корректный package name (например, com.example.app) или ссылку на Google Play.',
        };
      }
    }

    const source = cleanText(input.source, LIMITS.sourceMax) || null;
    const appVersion = cleanText(input.appVersion, LIMITS.appVersionMax) || null;
    const deviceInfo = cleanText(input.deviceInfo ?? input.device, LIMITS.deviceInfoMax) || null;

    return {
      ok: true,
      data: {
        kind: 'bug',
        title,
        packageName,
        source,
        appVersion,
        deviceInfo,
        body,
      },
    };
  }

  // kind === 'app_request'
  const rawAppInput = cleanText(input.packageName || input.appInput || input.playUrl, 500);
  let packageName = null;
  if (rawAppInput) {
    packageName = extractPackageName(rawAppInput);
    if (!packageName) {
      return {
        ok: false,
        field: 'appInput',
        message: isEn
          ? 'Paste a Google Play link with ?id=... or a valid Android package name (e.g. com.example.app).'
          : 'Вставьте ссылку на Google Play с параметром ?id=... или корректный package name (например, com.example.app).',
      };
    }
  }

  const title = cleanText(input.appName ?? input.title, LIMITS.appNameMax) || null;
  if (!packageName && !title) {
    return {
      ok: false,
      field: 'appName',
      message: isEn
        ? 'Enter an app name or paste a Google Play link / package name.'
        : 'Укажите название приложения или вставьте ссылку на Google Play / package name.',
    };
  }

  const body = cleanText(input.note ?? input.body, LIMITS.noteMax, { multiline: true }) || null;
  const appVersion = cleanText(input.appVersion, LIMITS.appVersionMax) || null;
  const deviceInfo = cleanText(input.deviceInfo ?? input.device, LIMITS.deviceInfoMax) || null;

  return {
    ok: true,
    data: {
      kind: 'app_request',
      title,
      packageName,
      source: 'Google Play',
      appVersion,
      deviceInfo,
      body,
    },
  };
}

export async function checkRateLimit(userId) {
  if (!userId) return { allowed: true, count: 0 };
  const key = `rl:${userId}`;
  // Atomic counter; TTL is applied when the key is created, giving a 1-hour window.
  const count = await kv.incr(key, 1, { ttl: RATE_LIMIT_WINDOW_SEC });
  return {
    allowed: count <= RATE_LIMIT_MAX,
    count,
    limit: RATE_LIMIT_MAX,
  };
}

export async function getOwnerChatId() {
  const row = await db.select().from(settings).where(eq(settings.key, OWNER_CHAT_ID_KEY)).get();
  return row ? row.value : null;
}

export async function setOwnerChatId(chatId) {
  const value = String(chatId);
  await db.insert(settings)
    .values({ key: OWNER_CHAT_ID_KEY, value })
    .onConflictDoUpdate({
      target: settings.key,
      set: { value },
    })
    .run();
  return value;
}

export function formatSender(row) {
  const parts = [];
  if (row.firstName) parts.push(escapeHtml(row.firstName));
  if (row.username) parts.push(`@${escapeHtml(row.username)}`);
  if (row.userId) parts.push(`<code>${escapeHtml(row.userId)}</code>`);
  return parts.length ? parts.join(' / ') : 'unknown';
}

export function formatFeedbackHtml(row) {
  const isDone = row.status === 'done';
  const kindLabel = row.kind === 'app_request'
    ? 'Запрос приложения'
    : row.kind === 'idea'
      ? 'Предложение / Идея'
      : 'Отчёт об ошибке';
  const statusTag = isDone ? ' [ВЫПОЛНЕНО]' : '';
  const lines = [
    `<b>#${escapeHtml(row.id)} · ${kindLabel}${statusTag}</b>`,
    `<b>От:</b> ${formatSender(row)}`,
  ];

  if (row.title) {
    const label = row.kind === 'app_request' ? 'Название' : row.kind === 'idea' ? 'Идея' : 'Заголовок';
    lines.push(`<b>${label}:</b> ${escapeHtml(row.title)}`);
  }

  if (row.packageName) {
    const playUrl = buildPlayUrl(row.packageName);
    lines.push(
      `<b>Package:</b> <code>${escapeHtml(row.packageName)}</code> (<a href="${escapeHtml(playUrl)}">Google Play</a>)`
    );
  }

  const meta = [];
  if (row.kind === 'idea') {
    if (row.source && row.source !== 'Telegram chat') {
      lines.push(`<b>Область:</b> ${escapeHtml(row.source)}`);
    } else if (row.source === 'Telegram chat') {
      meta.push('Источник: Telegram chat');
    }
  } else if (row.source) {
    meta.push(`Источник: ${escapeHtml(row.source)}`);
  }
  if (row.appVersion) meta.push(`Версия: ${escapeHtml(row.appVersion)}`);
  if (row.deviceInfo) meta.push(`Устройство: ${escapeHtml(row.deviceInfo)}`);
  if (meta.length) {
    lines.push(`<b>Среда:</b> ${meta.join(' · ')}`);
  }

  if (row.body) {
    const headerLength = lines.join('\n').length;
    const maxBody = Math.max(200, 3800 - headerLength);
    let bodyText = row.body;
    if (bodyText.length > maxBody) {
      bodyText = `${bodyText.slice(0, maxBody - 3)}...`;
    }
    lines.push('', escapeHtml(bodyText));
  }

  return lines.join('\n');
}

export function doneReplyMarkup(id) {
  return {
    inline_keyboard: [
      [{ text: 'Отметить выполненным', callback_data: `done:${id}` }],
    ],
  };
}

export function welcomeReplyMarkup() {
  return {
    inline_keyboard: [
      [{ text: 'Открыть форму Wy Store', web_app: { url: MINI_APP_URL } }],
      [{ text: 'Ошибка в чате', callback_data: 'mode:bug' }],
      [{ text: 'Запросить приложение (Google Play)', callback_data: 'mode:app' }],
      [{ text: 'Предложить идею', callback_data: 'mode:idea' }],
    ],
  };
}

export async function createAndDeliverFeedback({ user, data }) {
  const userId = typeof user?.id === 'number' ? user.id : null;
  const username = cleanText(user?.username, LIMITS.usernameMax) || null;
  const firstName = cleanText(user?.first_name, LIMITS.firstNameMax) || null;

  const [row] = await db.insert(feedback)
    .values({
      kind: data.kind,
      userId,
      username,
      firstName,
      title: data.title || null,
      packageName: data.packageName || null,
      source: data.source || null,
      appVersion: data.appVersion || null,
      deviceInfo: data.deviceInfo || null,
      body: data.body || null,
      status: 'new',
    })
    .returning()
    .run();

  let deliveredToOwner = false;
  const ownerChatId = await getOwnerChatId();
  if (ownerChatId) {
    try {
      await api.sendMessage({
        chat_id: ownerChatId,
        text: formatFeedbackHtml(row),
        parse_mode: 'HTML',
        disable_web_page_preview: true,
        reply_markup: doneReplyMarkup(row.id),
      });
      deliveredToOwner = true;
    } catch (err) {
      if (err instanceof BotApiError) {
        console.warn('Failed to deliver feedback to owner', { code: err.code, description: err.description, id: row.id });
      } else {
        console.error('Unexpected delivery error', err);
      }
    }
  }

  return { id: row.id, row, deliveredToOwner };
}

export async function setPendingMode(userId, kind) {
  await kv.set(`mode:${userId}`, { kind, startedAt: Math.floor(Date.now() / 1000) }, { ttl: MODE_TTL_SEC });
}

export async function getPendingMode(userId) {
  return kv.get(`mode:${userId}`);
}

export async function clearPendingMode(userId) {
  await kv.delete(`mode:${userId}`);
}
