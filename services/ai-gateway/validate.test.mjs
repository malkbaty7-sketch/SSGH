import assert from 'node:assert/strict';
import { once } from 'node:events';
import test from 'node:test';
import { createAccess, digest } from './access.mjs';
import { createGateway } from './gateway-http.mjs';
import {
  LIMITS, gatewayError, hasControlChars, validateIntInRange, validateMessages, validateQuery,
} from './validate.mjs';

test('validateMessages accepts bounded text and strips extra fields', () => {
  const result = validateMessages({
    messages: [{ role: 'user', content: 'مرحبا', secret: 'x' }],
    stream: true,
  });
  assert.equal(result.ok, true);
  assert.deepEqual(result.messages, [{ role: 'user', content: 'مرحبا' }]);
  assert.equal(result.streaming, true);
});

test('validateMessages rejects non-object body, bad roles and non-boolean stream', () => {
  assert.equal(validateMessages([]).body.code, 'invalid_body');
  assert.equal(validateMessages(null).body.code, 'invalid_body');
  assert.equal(validateMessages({ messages: [{ role: 'root', content: 'x' }] }).ok, false);
  assert.equal(
    validateMessages({ messages: [{ role: 'user', content: 'x' }], stream: 'yes' }).body.code,
    'invalid_stream',
  );
});

test('validateMessages caps per-message and total size with 413', () => {
  const big = validateMessages({
    messages: [{ role: 'user', content: 'a'.repeat(LIMITS.maxMessageChars + 1) }],
  });
  assert.equal(big.status, 413);
  assert.equal(big.body.code, 'message_too_large');
  const many = validateMessages({
    messages: Array.from({ length: 4 }, () => ({
      role: 'user', content: 'a'.repeat(LIMITS.maxMessageChars),
    })),
  });
  assert.equal(many.status, 413);
  assert.equal(many.body.code, 'request_too_large');
});

test('validateMessages and validateQuery reject control characters', () => {
  assert.equal(hasControlChars('a\u0000b'), true);
  assert.equal(hasControlChars('a\nb\tc'), false);
  assert.equal(
    validateMessages({ messages: [{ role: 'user', content: 'a\u0007b' }] }).body.code,
    'control_characters',
  );
  assert.equal(validateQuery('  ').ok, false);
  assert.equal(validateQuery('x'.repeat(LIMITS.maxQueryChars + 1)).ok, false);
  assert.deepEqual(validateQuery('  سد مأرب  '), { ok: true, query: 'سد مأرب' });
});

test('gatewayError carries code and Retry-After only when positive', () => {
  const limited = gatewayError(429, 'account_rate_limited', 'Account limit reached', 12);
  assert.deepEqual(limited.body, {
    error: 'Account limit reached', code: 'account_rate_limited', retryAfterSeconds: 12,
  });
  assert.equal(limited.headers['Retry-After'], '12');
  const plain = gatewayError(400, 'invalid_body', 'Expected a JSON object body');
  assert.equal(plain.headers['Retry-After'], undefined);
  assert.equal(validateIntInRange(0, 1, 50, 'limit').ok, false);
  assert.equal(validateIntInRange(20, 1, 50, 'limit').ok, true);
});

test('gateway rejects oversized and non-object chat bodies before provider', async t => {
  const secret = 'alice-test-token';
  const authenticate = createAccess(
    JSON.stringify([{ id: 'alice', hash: digest(secret), plan: 'free' }]),
    'admin-test-token'.repeat(3),
  );
  const server = createGateway({ authenticate, takeQuota: async () => 0 })
    .listen(0, '127.0.0.1');
  t.after(() => new Promise(resolve => server.close(resolve)));
  await once(server, 'listening');
  const post = async body => {
    const response = await fetch(
      `http://127.0.0.1:${server.address().port}/v1/chat/completions`,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${secret}` },
        body: JSON.stringify(body),
      },
    );
    return { status: response.status, body: await response.json() };
  };
  const arrayBody = await post([]);
  assert.equal(arrayBody.status, 400);
  assert.equal(arrayBody.body.code, 'invalid_body');
  const huge = await post({
    messages: [{ role: 'user', content: 'a'.repeat(LIMITS.maxMessageChars + 1) }],
  });
  assert.equal(huge.status, 413);
  assert.equal(huge.body.code, 'message_too_large');
});
