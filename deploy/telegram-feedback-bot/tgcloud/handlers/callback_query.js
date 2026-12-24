import { api, db, BotApiError } from 'sdk';
import { eq } from 'sdk/db';
import { feedback } from '../schema.js';
import {
  formatFeedbackHtml,
  isOwner,
  resolveLang,
  setPendingMode,
} from '../lib/feedback.js';

async function safeAnswerCallback(callbackQueryId, params = {}) {
  try {
    await api.answerCallbackQuery({
      callback_query_id: callbackQueryId,
      ...params,
    });
  } catch (err) {
    if (!(err instanceof BotApiError)) throw err;
  }
}

export default async function (query) {
  if (!query || !query.id || !query.from) return;

  const data = typeof query.data === 'string' ? query.data : '';
  const chatId = query.message?.chat?.id ?? query.from.id;
  const lang = resolveLang(null, query.from);
  const isEn = lang === 'en';

  if (data === 'mode:bug') {
    await setPendingMode(query.from.id, 'bug');
    await safeAnswerCallback(query.id);
    await api.sendMessage({
      chat_id: chatId,
      text: isEn
        ? 'Send a message describing the bug (steps, Wy Store version, Android model). Send /cancel to abort.'
        : 'Опишите ошибку следующим сообщением: что произошло, версию Wy Store и модель устройства. Для отмены отправьте /cancel.',
    });
    return;
  }

  if (data === 'mode:app') {
    await setPendingMode(query.from.id, 'app_request');
    await safeAnswerCallback(query.id);
    await api.sendMessage({
      chat_id: chatId,
      text: isEn
        ? 'Send the app name, a Google Play link (https://play.google.com/store/apps/details?id=...), or package name (com.example.app), plus an optional note. Send /cancel to abort.'
        : 'Пришлите название приложения, ссылку на Google Play (https://play.google.com/store/apps/details?id=...) или package name (например, com.example.app) и при желании комментарий. Для отмены отправьте /cancel.',
      disable_web_page_preview: true,
    });
    return;
  }

  if (data === 'mode:idea') {
    await setPendingMode(query.from.id, 'idea');
    await safeAnswerCallback(query.id);
    await api.sendMessage({
      chat_id: chatId,
      text: isEn
        ? 'Send a message describing your idea or suggestion: what you would like to add or improve and why it helps. Send /cancel to abort.'
        : 'Опишите вашу идею или предложение следующим сообщением: что хотите добавить или улучшить и зачем это нужно. Для отмены отправьте /cancel.',
    });
    return;
  }

  if (data.startsWith('done:')) {
    if (!isOwner(query.from)) {
      await safeAnswerCallback(query.id, {
        text: 'Только для администратора.',
        show_alert: true,
      });
      return;
    }

    const id = Number.parseInt(data.slice(5), 10);
    if (!Number.isInteger(id) || id <= 0) {
      await safeAnswerCallback(query.id, { text: 'Некорректный ID.' });
      return;
    }

    const existing = await db.select().from(feedback).where(eq(feedback.id, id)).get();
    if (!existing) {
      await safeAnswerCallback(query.id, { text: `Обращение #${id} не найдено.` });
      return;
    }

    if (existing.status !== 'done') {
      await db.update(feedback)
        .set({ status: 'done' })
        .where(eq(feedback.id, id))
        .run();
    }

    const updated = { ...existing, status: 'done' };
    if (query.message?.chat?.id && query.message?.message_id) {
      try {
        await api.editMessageText({
          chat_id: query.message.chat.id,
          message_id: query.message.message_id,
          text: formatFeedbackHtml(updated),
          parse_mode: 'HTML',
          disable_web_page_preview: true,
          reply_markup: { inline_keyboard: [] },
        });
      } catch (err) {
        if (err instanceof BotApiError && err.code === 400) {
          // Message text might already match; clear keyboard best-effort.
          try {
            await api.editMessageReplyMarkup({
              chat_id: query.message.chat.id,
              message_id: query.message.message_id,
              reply_markup: { inline_keyboard: [] },
            });
          } catch {
            // Ignore secondary edit error.
          }
        } else {
          throw err;
        }
      }
    }

    await safeAnswerCallback(query.id, { text: `Обращение #${id} отмечено выполненным.` });
    return;
  }

  await safeAnswerCallback(query.id);
}
