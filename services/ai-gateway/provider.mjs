const MAX_LINE = 1024 * 1024;

/**
 * قراءة JSON من مزود بحد بايتات إجمالي، بدل response.json() غير المحدودة
 * التي قد تستنزف ذاكرة البوابة برد ضخم أو معطوب.
 */
export async function readBoundedJson(response, maxBytes = 2 * 1024 * 1024) {
  if (!response.body?.getReader) return response.json();
  const reader = response.body.getReader();
  const chunks = [];
  let total = 0;
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    total += value.byteLength;
    if (total > maxBytes) {
      await reader.cancel();
      throw new Error('Upstream response too large');
    }
    chunks.push(value);
  }
  return JSON.parse(Buffer.concat(chunks).toString('utf8'));
}

function upstreamRequest(messages, { OPENAI_API_KEY, OPENAI_MODEL } = process.env, stream = false) {
  return fetch('https://api.openai.com/v1/chat/completions', {
    method: 'POST', redirect: 'error', signal: AbortSignal.timeout(45_000),
    headers: { Authorization: `Bearer ${OPENAI_API_KEY}`, 'Content-Type': 'application/json', Accept: stream ? 'text/event-stream' : 'application/json' },
    body: JSON.stringify({
      model: OPENAI_MODEL,
      messages: messages.map(({ role, content }) => ({ role, content })),
      max_completion_tokens: 4096,
      ...(stream ? { stream: true, stream_options: { include_usage: true } } : {})
    })
  });
}

/**
 * تصغير رد المزود (مرحلة 6، SEC-13): لا يصل العميل إلا ما يحتاجه —
 * النص وسبب الإنهاء والاستهلاك — دون بصمات نظام أو حقول داخلية زائدة.
 */
export function minimizeProviderResponse(response) {
  const choices = Array.isArray(response?.choices) ? response.choices : [];
  return {
    ...(typeof response?.id === 'string' ? { id: response.id } : {}),
    ...(typeof response?.model === 'string' ? { model: response.model } : {}),
    choices: choices.slice(0, 4).map(choice => ({
      message: {
        role: typeof choice?.message?.role === 'string' ? choice.message.role : 'assistant',
        content: typeof choice?.message?.content === 'string' ? choice.message.content : ''
      },
      finish_reason: typeof choice?.finish_reason === 'string' ? choice.finish_reason : null
    })),
    ...(response?.usage && typeof response.usage === 'object'
      ? {
          usage: {
            prompt_tokens: response.usage.prompt_tokens,
            completion_tokens: response.usage.completion_tokens,
            total_tokens: response.usage.total_tokens
          }
        }
      : {})
  };
}

export async function generate(messages, env = process.env) {
  const upstream = await upstreamRequest(messages, env, false);
  if (!upstream.ok) { await upstream.body?.cancel(); throw new Error('Upstream error'); }
  return minimizeProviderResponse(await readBoundedJson(upstream));
}

/** Extract text deltas from an OpenAI-compatible SSE `data:` payload. */
export function streamDelta(data) {
  if (data.trim() === '[DONE]') return { done: true, text: '' };
  let parsed;
  try { parsed = JSON.parse(data); } catch { return { done: false, text: '' }; }
  const choice = Array.isArray(parsed?.choices) ? parsed.choices[0] : null;
  const content = choice?.delta?.content;
  if (typeof content === 'string') return { done: false, text: content };
  if (Array.isArray(content)) {
    return { done: false, text: content.map(part => typeof part?.text === 'string' ? part.text : '').join('') };
  }
  return { done: false, text: '' };
}

/**
 * Parse an SSE byte stream without buffering the whole response. The callback
 * receives provider text deltas; malformed/partial events are ignored safely.
 */
export async function consumeEventStream(body, onText, onUsage = () => {}) {
  const reader = body.getReader();
  const decoder = new TextDecoder();
  let buffered = '';
  let eventLines = [];
  let eventBytes = 0;
  async function flush() {
    const data = eventLines.join('\n');
    eventLines = [];
    eventBytes = 0;
    if (!data.startsWith('data:')) return false;
    const payload = data.slice(5).trim();
    if (payload !== '[DONE]') {
      try {
        const parsed = JSON.parse(payload);
        if (parsed && typeof parsed === 'object' && parsed.usage) onUsage(parsed);
      } catch { /* malformed usage frames are ignored */ }
    }
    const delta = streamDelta(payload);
    if (delta.text) await onText(delta.text);
    return delta.done;
  }
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    buffered += decoder.decode(value, { stream: true });
    if (buffered.length > MAX_LINE) throw new Error('Upstream event too large');
    let newline;
    while ((newline = buffered.indexOf('\n')) >= 0) {
      const line = buffered.slice(0, newline).replace(/\r$/, '');
      buffered = buffered.slice(newline + 1);
      if (line === '') {
        if (await flush()) { await reader.cancel(); return; }
      } else {
        eventBytes += line.length + 1;
        if (eventBytes > MAX_LINE) throw new Error('Upstream event too large');
        eventLines.push(line);
      }
    }
  }
  if (buffered) eventLines.push(buffered.replace(/\r$/, ''));
  await flush();
}

/** Stream a provider response as SSE-compatible deltas. */
export async function generateStream(messages, onText, env = process.env, onUsage = () => {}) {
  const upstream = await upstreamRequest(messages, env, true);
  if (!upstream.ok || !upstream.body) { await upstream.body?.cancel(); throw new Error('Upstream error'); }
  await consumeEventStream(upstream.body, onText, onUsage);
}
