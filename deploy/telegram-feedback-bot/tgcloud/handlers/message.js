import { api, db } from 'sdk';
import { desc, eq } from 'sdk/db';
import { feedback } from '../schema.js';
import {
  LIMITS,
  RATE_LIMIT_MAX,
  buildPlayUrl,
  checkRateLimit,
  cleanText,
  clearPendingMode,
  createAndDeliverFeedback,
  doneReplyMarkup,
  escapeHtml,
  extractPackageFromText,
  formatFeedbackHtml,
  getPendingMode,
  isOwner,
  resolveLang,
  setOwnerChatId,
  welcomeReplyMarkup,
} from '../lib/feedback.js';

function parseCommand(text) {
  if (!text || !text.startsWith('/')) return null;
  const firstToken = text.trim().split(/\s+/)[0];
  return firstToken.split('@')[0].toLowerCase();
}

function buildWelcomeText(lang) {
  if (lang === 'en') {
    return [
      '<b>Wy Store Feedback</b>',
      '',
      'Report a bug in Wy Store, suggest an idea, or request an app from Google Play.',
      'Open the interactive form below or send your message right here in chat.',
    ].join('\n');
  }

  return [
    '<b>Обратная связь Wy Store</b>',
    '',
    'Сообщите об ошибке в Wy Store, предложите идею или запросите добавление приложения из Google Play.',
    'Откройте удобную форму по кнопке ниже или напишите прямо в этот чат.',
  ].join('\n');
}

async function handleStart(message, lang) {
  const chatId = message.chat.id;
  const user = message.from;

  if (user?.id) {
    await clearPendingMode(user.id);
  }

  let ownerPrefix = '';
  if (isOwner(user)) {
    await setOwnerChatId(chatId);
    const unreadCount = await db.$count(feedback, eq(feedback.status, 'new'));
    ownerPrefix = [
      `<b>Чат администратора привязан</b> (chat_id: <code>${escapeHtml(chatId)}</code>).`,
      `Непрочитанных обращений: <b>${unreadCount}</b>. Откройте список командой /inbox.`,
      '',
    ].join('\n');
  }

  await api.sendMessage({
    chat_id: chatId,
    text: ownerPrefix + buildWelcomeText(lang),
    parse_mode: 'HTML',
    reply_markup: welcomeReplyMarkup(),
  });
}

async function handleInbox(message) {
  const chatId = message.chat.id;
  if (!isOwner(message.from)) {
    await api.sendMessage({
      chat_id: chatId,
      text: 'Команда /inbox доступна только администратору бота.',
    });
    return;
  }

  const totalUnread = await db.$count(feedback, eq(feedback.status, 'new'));
  if (totalUnread === 0) {
    await api.sendMessage({
      chat_id: chatId,
      text: 'Новых обращений нет.',
    });
    return;
  }

  const allUnreadKinds = await db.select({ kind: feedback.kind })
    .from(feedback)
    .where(eq(feedback.status, 'new'))
    .all();

  const counts = { bug: 0, app_request: 0, idea: 0 };
  for (const row of allUnreadKinds) {
    if (row.kind === 'app_request') counts.app_request += 1;
    else if (row.kind === 'idea') counts.idea += 1;
    else counts.bug += 1;
  }

  const items = await db.select()
    .from(feedback)
    .where(eq(feedback.status, 'new'))
    .orderBy(desc(feedback.id))
    .limit(10)
    .all();

  await api.sendMessage({
    chat_id: chatId,
    text: [
      `Новых обращений: <b>${totalUnread}</b> (показано: ${items.length}).`,
      `Ошибки: ${counts.bug} · Приложения: ${counts.app_request} · Идеи: ${counts.idea}`,
    ].join('\n'),
    parse_mode: 'HTML',
  });

  for (const row of items) {
    await api.sendMessage({
      chat_id: chatId,
      text: formatFeedbackHtml(row),
      parse_mode: 'HTML',
      disable_web_page_preview: true,
      reply_markup: doneReplyMarkup(row.id),
    });
  }
}

async function handlePendingSubmission(message, pending, lang) {
  const chatId = message.chat.id;
  const user = message.from;
  const rawText = (message.text || message.caption || '').trim();
  const isEn = lang === 'en';

  if (!rawText) {
    await api.sendMessage({
      chat_id: chatId,
      text: isEn
        ? 'Please send a text message, or use /cancel to stop.'
        : 'Пожалуйста, отправьте текстовое сообщение или нажмите /cancel для отмены.',
    });
    return;
  }

  if (pending.kind === 'bug') {
    const cleanedBody = cleanText(rawText, LIMITS.bodyMax, { multiline: true });
    if (cleanedBody.length < LIMITS.bodyMin) {
      await api.sendMessage({
        chat_id: chatId,
        text: isEn
          ? 'Please describe the bug in a bit more detail (at least 10 characters), or send /cancel.'
          : 'Опишите проблему чуть подробнее (минимум 10 символов) или отправьте /cancel.',
      });
      return;
    }

    const rate = await checkRateLimit(user.id);
    if (!rate.allowed) {
      await clearPendingMode(user.id);
      await api.sendMessage({
        chat_id: chatId,
        text: isEn
          ? `Rate limit reached (${RATE_LIMIT_MAX} submissions per hour). Please try again later.`
          : `Достигнут лимит отправки (${RATE_LIMIT_MAX} обращений в час). Попробуйте позже.`,
      });
      return;
    }

    const firstLine = cleanedBody.split('\n').find((line) => line.trim()) || cleanedBody;
    const title = cleanText(firstLine, 120) || 'Bug report';
    const detectedPkg = extractPackageFromText(cleanedBody);

    const { id } = await createAndDeliverFeedback({
      user,
      data: {
        kind: 'bug',
        title,
        packageName: detectedPkg,
        source: 'Telegram chat',
        appVersion: null,
        deviceInfo: null,
        body: cleanedBody,
      },
    });

    await clearPendingMode(user.id);
    await api.sendMessage({
      chat_id: chatId,
      text: isEn
        ? `Thank you! Bug report <b>#${id}</b> has been saved.`
        : `Спасибо! Отчёт об ошибке <b>#${id}</b> сохранён и передан.`,
      parse_mode: 'HTML',
      reply_markup: welcomeReplyMarkup(),
    });
    return;
  }

  if (pending.kind === 'idea') {
    const cleanedBody = cleanText(rawText, LIMITS.bodyMax, { multiline: true });
    if (cleanedBody.length < LIMITS.bodyMin) {
      await api.sendMessage({
        chat_id: chatId,
        text: isEn
          ? 'Please describe your idea in a bit more detail (at least 10 characters), or send /cancel.'
          : 'Опишите идею чуть подробнее (минимум 10 символов) или отправьте /cancel.',
      });
      return;
    }

    const rate = await checkRateLimit(user.id);
    if (!rate.allowed) {
      await clearPendingMode(user.id);
      await api.sendMessage({
        chat_id: chatId,
        text: isEn
          ? `Rate limit reached (${RATE_LIMIT_MAX} submissions per hour). Please try again later.`
          : `Достигнут лимит отправки (${RATE_LIMIT_MAX} обращений в час). Попробуйте позже.`,
      });
      return;
    }

    const firstLine = cleanedBody.split('\n').find((line) => line.trim()) || cleanedBody;
    const title = cleanText(firstLine, 120) || 'Idea';

    const { id } = await createAndDeliverFeedback({
      user,
      data: {
        kind: 'idea',
        title,
        packageName: null,
        source: 'Telegram chat',
        appVersion: null,
        deviceInfo: null,
        body: cleanedBody,
      },
    });

    await clearPendingMode(user.id);
    await api.sendMessage({
      chat_id: chatId,
      text: isEn
        ? `Thank you! Idea <b>#${id}</b> has been saved.`
        : `Спасибо! Предложение <b>#${id}</b> сохранено и передано.`,
      parse_mode: 'HTML',
      reply_markup: welcomeReplyMarkup(),
    });
    return;
  }

  // pending.kind === 'app_request'
  const packageName = extractPackageFromText(rawText);
  const noteText = cleanText(rawText, LIMITS.noteMax, { multiline: true });
  const firstLine = noteText.split('\n').find((line) => line.trim()) || '';
  const appTitle = packageName ? null : (cleanText(firstLine, LIMITS.appNameMax) || null);

  if (!packageName && (!appTitle || appTitle.length < 2)) {
    await api.sendMessage({
      chat_id: chatId,
      text: isEn
        ? 'Please send the app name, a Google Play link (https://play.google.com/store/apps/details?id=com.example.app), or a package name, or /cancel.'
        : 'Пришлите название приложения, ссылку Google Play (https://play.google.com/store/apps/details?id=com.example.app) или package name, либо отправьте /cancel.',
      disable_web_page_preview: true,
    });
    return;
  }

  const rate = await checkRateLimit(user.id);
  if (!rate.allowed) {
    await clearPendingMode(user.id);
    await api.sendMessage({
      chat_id: chatId,
      text: isEn
        ? `Rate limit reached (${RATE_LIMIT_MAX} submissions per hour). Please try again later.`
        : `Достигнут лимит отправки (${RATE_LIMIT_MAX} обращений в час). Попробуйте позже.`,
    });
    return;
  }

  const isOnlyPkgOrUrl = packageName
    ? (noteText === packageName || noteText === buildPlayUrl(packageName))
    : (noteText === appTitle);

  const { id } = await createAndDeliverFeedback({
    user,
    data: {
      kind: 'app_request',
      title: appTitle,
      packageName,
      source: 'Google Play',
      appVersion: null,
      deviceInfo: null,
      body: isOnlyPkgOrUrl ? null : noteText,
    },
  });

  await clearPendingMode(user.id);
  const subjectHtml = packageName
    ? `<code>${escapeHtml(packageName)}</code>`
    : `<b>${escapeHtml(appTitle)}</b>`;
  await api.sendMessage({
    chat_id: chatId,
    text: isEn
      ? `Thank you! App request <b>#${id}</b> for ${subjectHtml} has been saved.`
      : `Спасибо! Запрос <b>#${id}</b> на добавление ${subjectHtml} сохранён и передан.`,
    parse_mode: 'HTML',
    reply_markup: welcomeReplyMarkup(),
  });
}

export default async function (message) {
  if (!message || !message.chat || !message.from) return;
  // Handle private chats only so adding the bot to a group does not spam.
  if (message.chat.type && message.chat.type !== 'private') return;

  const lang = resolveLang(null, message.from);
  const text = (message.text || '').trim();
  const command = parseCommand(text);

  if (command === '/start') {
    await handleStart(message, lang);
    return;
  }

  if (command === '/inbox') {
    await handleInbox(message);
    return;
  }

  if (command === '/cancel') {
    await clearPendingMode(message.from.id);
    await api.sendMessage({
      chat_id: message.chat.id,
      text: lang === 'en' ? 'Cancelled.' : 'Действие отменено.',
      reply_markup: welcomeReplyMarkup(),
    });
    return;
  }

  const pending = await getPendingMode(message.from.id);
  if (pending && (pending.kind === 'bug' || pending.kind === 'app_request' || pending.kind === 'idea')) {
    await handlePendingSubmission(message, pending, lang);
    return;
  }

  await api.sendMessage({
    chat_id: message.chat.id,
    text: buildWelcomeText(lang),
    parse_mode: 'HTML',
    reply_markup: welcomeReplyMarkup(),
  });
}
