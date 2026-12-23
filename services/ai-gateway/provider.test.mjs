import test from 'node:test';
import assert from 'node:assert/strict';
import { generate, minimizeProviderResponse } from './provider.mjs';

test('generate posts sanitized messages to OpenAI-compatible endpoint', async () => {
  const originalFetch = global.fetch;
  try {
    const calls = [];
    global.fetch = async (url, options) => {
      calls.push({ url, options });
      return {
        ok: true,
        async json() {
          return {
            id: 'chatcmpl-1', model: 'gpt-test', system_fingerprint: 'fp_secret',
            choices: [{ message: { role: 'assistant', content: 'hello' }, finish_reason: 'stop', logprobs: { x: 1 } }],
            usage: { prompt_tokens: 3, completion_tokens: 1, total_tokens: 4, internal: true }
          };
        }
      };
    };
    const response = await generate(
      [{ role: 'user', content: 'hi', extra: 'ignored' }],
      { OPENAI_API_KEY: 'sk-test', OPENAI_MODEL: 'gpt-test' }
    );
    assert.deepEqual(response, {
      id: 'chatcmpl-1', model: 'gpt-test',
      choices: [{ message: { role: 'assistant', content: 'hello' }, finish_reason: 'stop' }],
      usage: { prompt_tokens: 3, completion_tokens: 1, total_tokens: 4 }
    });
    assert.equal(calls.length, 1);
    assert.equal(calls[0].url, 'https://api.openai.com/v1/chat/completions');
    assert.equal(calls[0].options.method, 'POST');
    assert.equal(calls[0].options.redirect, 'error');
    assert.equal(calls[0].options.headers.Authorization, 'Bearer sk-test');
    const body = JSON.parse(calls[0].options.body);
    assert.equal(body.model, 'gpt-test');
    assert.deepEqual(body.messages, [{ role: 'user', content: 'hi' }]);
    assert.equal(body.max_completion_tokens, 4096);
  } finally {
    global.fetch = originalFetch;
  }
});

test('generate throws generic error on upstream failure', async () => {
  const originalFetch = global.fetch;
  try {
    global.fetch = async () => ({
      ok: false,
      status: 500,
      body: { async cancel() {} }
    });
    await assert.rejects(
      () => generate([{ role: 'user', content: 'hi' }], { OPENAI_API_KEY: 'k', OPENAI_MODEL: 'm' }),
      /Upstream error/
    );
  } finally {
    global.fetch = originalFetch;
  }
});

test('bounded upstream JSON rejects oversized bodies', async () => {
  const { readBoundedJson } = await import('./provider.mjs');
  const ok = new Response(JSON.stringify({ a: 1 }), { headers: { 'Content-Type': 'application/json' } });
  assert.deepEqual(await readBoundedJson(ok, 100), { a: 1 });
  const big = new Response(JSON.stringify({ a: 'x'.repeat(500) }), { headers: { 'Content-Type': 'application/json' } });
  await assert.rejects(() => readBoundedJson(big, 100), /too large/);
});

test('minimizeProviderResponse strips internal fields and bounds choices', () => {
  const minimized = minimizeProviderResponse({
    system_fingerprint: 'fp', object: 'chat.completion',
    choices: Array.from({ length: 9 }, () => ({ message: { content: 'x' } }))
  });
  assert.equal(minimized.choices.length, 4);
  assert.equal('system_fingerprint' in minimized, false);
  assert.deepEqual(minimizeProviderResponse(null), { choices: [] });
});
