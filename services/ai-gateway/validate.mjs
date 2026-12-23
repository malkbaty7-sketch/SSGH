// تحقق مدخلات البوابة وأخطاء موحدة (تعميق 2).
// كل خطأ يحمل { error, code } — حقل code إضافي لا يكسر عميلًا يقرأ error فقط.
// حدود صريحة تحمي الذاكرة والمزوّد من طلبات ضخمة أو محارف تحكم.

export const LIMITS = Object.freeze({
  maxMessages: 8,
  maxMessageChars: 20_000,
  maxTotalMessageChars: 60_000,
  maxQueryChars: 2_000,
});

const CONTROL = /[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]/;

export function hasControlChars(text) {
  return typeof text === 'string' && CONTROL.test(text);
}

export function isPlainObject(value) {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

/** خطأ موحد: رسالة بشرية + رمز ثابت للعميل + Retry-After عند الحاجة. */
export function gatewayError(status, code, message, retryAfterSeconds = null) {
  const body = { error: message, code };
  const headers = {};
  if (Number.isInteger(retryAfterSeconds) && retryAfterSeconds > 0) {
    body.retryAfterSeconds = retryAfterSeconds;
    headers['Retry-After'] = String(retryAfterSeconds);
  }
  return { status, body, headers };
}

/**
 * تحقق رسائل محادثة: عدد، أدوار، نص، سقف لكل رسالة وللمجموع،
 * ومحارف تحكم. يعيد { ok:true, messages } منقّاة أو { ok:false, ...خطأ }.
 */
export function validateMessages(body) {
  if (!isPlainObject(body)) {
    return { ok: false, ...gatewayError(400, 'invalid_body', 'Expected a JSON object body') };
  }
  const messages = body.messages;
  if (!Array.isArray(messages) || messages.length < 1 || messages.length > LIMITS.maxMessages) {
    return { ok: false, ...gatewayError(400, 'invalid_messages', 'Expected text messages') };
  }
  let total = 0;
  for (const message of messages) {
    if (!isPlainObject(message) ||
        !['system', 'user', 'assistant'].includes(message.role) ||
        typeof message.content !== 'string') {
      return { ok: false, ...gatewayError(400, 'invalid_messages', 'Expected text messages') };
    }
    if (message.content.length > LIMITS.maxMessageChars) {
      return {
        ok: false,
        ...gatewayError(413, 'message_too_large',
          `Message exceeds ${LIMITS.maxMessageChars} characters; shorten the context`),
      };
    }
    if (hasControlChars(message.content)) {
      return {
        ok: false,
        ...gatewayError(400, 'control_characters', 'Messages must not contain control characters'),
      };
    }
    total += message.content.length;
    if (total > LIMITS.maxTotalMessageChars) {
      return {
        ok: false,
        ...gatewayError(413, 'request_too_large',
          `Total message text exceeds ${LIMITS.maxTotalMessageChars} characters; shorten the context`),
      };
    }
  }
  if (body.stream !== undefined && typeof body.stream !== 'boolean') {
    return { ok: false, ...gatewayError(400, 'invalid_stream', 'stream must be a boolean') };
  }
  return {
    ok: true,
    messages: messages.map(({ role, content }) => ({ role, content })),
    streaming: body.stream === true,
    totalChars: total,
  };
}

/** تحقق استعلام بحث/قصة: نص غير فارغ ضمن سقف وبلا محارف تحكم. */
export function validateQuery(value, maxChars = LIMITS.maxQueryChars) {
  const query = typeof value === 'string' ? value.trim() : '';
  if (!query || query.length > maxChars || hasControlChars(query)) {
    return {
      ok: false,
      ...gatewayError(400, 'invalid_query', `Expected query up to ${maxChars} characters`),
    };
  }
  return { ok: true, query };
}

/** عدد صحيح ضمن نطاق، أو خطأ موحد. */
export function validateIntInRange(value, min, max, label) {
  if (!Number.isInteger(value) || value < min || value > max) {
    return {
      ok: false,
      ...gatewayError(400, 'invalid_number', `Expected ${label} ${min}–${max}`),
    };
  }
  return { ok: true, value };
}
