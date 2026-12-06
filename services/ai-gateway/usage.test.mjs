import test from 'node:test';
import assert from 'node:assert/strict';
import { createUsage, meteredGeneration, tokenCounts } from './usage.mjs';

test('accepts only valid provider token counts', () => {
  assert.deepEqual(tokenCounts({ usage: { prompt_tokens: 3, completion_tokens: 0 } }), [3, 0]);
  assert.equal(tokenCounts({ usage: { prompt_tokens: -1, completion_tokens: 2 } }), null);
  assert.equal(tokenCounts({}), null);
});

test('stores successful requests with missing provider usage as explicitly incomplete', async () => {
  const calls = [];
  const pool = { async query(sql, params) { calls.push({ sql, params }); return { rows: [] }; } };
  const usage = createUsage(null, { pool });
  await usage.record('user:a', 'model', { choices: [{ message: { content: 'ok' } }] });
  assert.match(calls[0].sql, /incomplete_requests = gateway_usage\.incomplete_requests \+ excluded\.incomplete_requests/);
  assert.deepEqual(calls[0].params, ['user:a', 'model', 0, 0, 1]);
});

test('usage history prunes data beyond configured retention before returning thirty days', async () => {
  const calls = [];
  const pool = { async query(sql, params) {
    calls.push({ sql, params });
    return { rows: [] };
  } };
  const usage = createUsage(null, { pool, retentionDays: 90 });
  await usage.recent('user:a');
  assert.match(calls[0].sql, /DELETE FROM gateway_usage WHERE usage_day/);
  assert.deepEqual(calls[0].params, [90]);
  assert.match(calls[1].sql, /usage_day >= .* - 29/);
  assert.throws(() => createUsage(null, { pool, retentionDays: 1 }), /retentionDays/);
});

test('records successful generation for its account without changing the response', async () => {
  const response = { usage: { prompt_tokens: 3, completion_tokens: 2 } };
  let calls = 0;
  const usage = { record: async (...args) => { calls++; assert.deepEqual(args, ['user:a', 'model', response]); } };
  assert.equal(await meteredGeneration(async () => response, usage, 'user:a', 'model', []), response);
  assert.equal(calls, 1);
});
