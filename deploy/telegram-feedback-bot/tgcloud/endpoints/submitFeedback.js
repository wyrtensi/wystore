import { EndpointError } from 'sdk';
import {
  RATE_LIMIT_MAX,
  RATE_LIMIT_WINDOW_SEC,
  checkRateLimit,
  createAndDeliverFeedback,
  resolveLang,
  validateSubmissionInput,
} from '../lib/feedback.js';

export default async function (input, ctx) {
  const user = ctx?.initData?.user;
  if (!user || !user.id) {
    throw new EndpointError('Telegram user verification failed.', { code: 'UNAUTHORIZED' });
  }

  const lang = resolveLang(input?.lang, user);
  const validation = validateSubmissionInput(input, lang);
  if (!validation.ok) {
    throw new EndpointError(validation.message, {
      code: 'VALIDATION_ERROR',
      field: validation.field,
    });
  }

  const rate = await checkRateLimit(user.id);
  if (!rate.allowed) {
    const message = lang === 'en'
      ? `Rate limit reached (${RATE_LIMIT_MAX} submissions per hour). Please try again later.`
      : `Достигнут лимит отправки (${RATE_LIMIT_MAX} обращений в час). Попробуйте позже.`;
    throw new EndpointError(message, {
      code: 'RATE_LIMITED',
      limit: RATE_LIMIT_MAX,
      windowSeconds: RATE_LIMIT_WINDOW_SEC,
    });
  }

  // Accepts 'bug', 'app_request', and 'idea' via validateSubmissionInput.
  const { id, deliveredToOwner } = await createAndDeliverFeedback({
    user,
    data: validation.data,
  });

  return { id, kind: validation.data.kind, deliveredToOwner };
}
