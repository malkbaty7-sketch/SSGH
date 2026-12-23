import { createServer } from 'node:http';
import { randomUUID } from 'node:crypto';
import { generate, generateStream } from './provider.mjs';
import { BillingError } from './billing.mjs';
import { webQuery } from './web-search.mjs';
import { meteredGeneration, tokenCounts } from './usage.mjs';
import { gatewayError, isPlainObject, validateMessages, validateQuery } from './validate.mjs';

const REQUEST_ID = /^[A-Za-z0-9._-]{1,128}$/;

export function createGateway({
  authenticate, takeQuota, jobs, usage, story, storyModule, billing, webSearch, openAiModel,
  readiness = [], logger = console, clock = Date.now,
  authFailureLimit = 30, authWindowMs = 5 * 60_000, readLimitPerMinute = 120
}) {
  let active = 0;
  // حد محاولات مصادقة فاشلة لكل IP وحد قراءة لكل حساب: نوافذ ثابتة بسيطة
  // بذاكرة محدودة (تُقلم الخرائط عند تجاوز سقفها).
  const authFailures = new Map();
  const readCounts = new Map();
  function windowHit(map, key, limit, windowMs) {
    const now = clock();
    if (map.size > 10_000) {
      for (const [k, v] of map) if (now - v.start >= windowMs) map.delete(k);
    }
    let entry = map.get(key);
    if (!entry || now - entry.start >= windowMs) {
      entry = { start: now, count: 0 };
      map.set(key, entry);
    }
    entry.count++;
    return entry.count > limit
      ? Math.max(1, Math.ceil((entry.start + windowMs - now) / 1000))
      : 0;
  }
  const metrics = { accepted: 0, upstreamFailures: 0, completed: 0, upstreamLatencyMs: 0 };

  function log(event) {
    try { logger?.info?.(JSON.stringify(event)); } catch { /* logging must never fail a request */ }
  }

  function send(res, status, payload, headers = {}) {
    res.writeHead(status, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store', ...headers });
    res.end(JSON.stringify(payload));
  }
  // خطأ موحد { error, code } — code إضافي لا يكسر عميلًا يقرأ error فقط.
  function sendError(res, status, code, message, retryAfterSeconds = null) {
    const err = gatewayError(status, code, message, retryAfterSeconds);
    return send(res, err.status, err.body, err.headers);
  }

  const server = createServer(async (req, res) => {
    const incoming = req.headers['x-request-id'];
    const requestId = typeof incoming === 'string' && REQUEST_ID.test(incoming) ? incoming : randomUUID();
    res.setHeader('X-Request-Id', requestId);
    const started = clock();
    let accountKey = null;
    res.on('finish', () => log({
      level: 'info', event: 'request', requestId, method: req.method,
      path: String(req.url ?? '').split('?')[0], status: res.statusCode,
      durationMs: clock() - started, account: accountKey
    }));

    if (req.method === 'GET' && req.url === '/health') return send(res, 200, { ok: true });
    if (req.method === 'GET' && req.url === '/readyz') {
      const checks = {};
      let ready = true;
      await Promise.all((Array.isArray(readiness) ? readiness : []).map(async probe => {
        let ok = false;
        try { ok = (await probe.check()) === true; } catch { ok = false; }
        checks[probe.name] = ok ? 'ok' : 'failed';
        if (!ok) ready = false;
      }));
      return send(res, ready ? 200 : 503, { ready, checks });
    }
    const account = authenticate(req.headers.authorization);
    if (!account) {
      const retryAfter = windowHit(
        authFailures, req.socket?.remoteAddress ?? 'unknown', authFailureLimit, authWindowMs
      );
      if (retryAfter) {
        return sendError(res, 429, 'auth_rate_limited',
          'Too many failed authentication attempts', retryAfter);
      }
      return send(res, 401, { error: 'Unauthorized' });
    }
    accountKey = account.key;
    if (req.method === 'GET') {
      const retryAfter = windowHit(readCounts, account.key, readLimitPerMinute, 60_000);
      if (retryAfter) {
        return sendError(res, 429, 'read_rate_limited', 'Read limit reached', retryAfter);
      }
    }
    if (req.method === 'GET' && req.url === '/metrics') {
      return account.admin ? send(res, 200, { ...metrics, active }) : send(res, 403, { error: 'Forbidden' });
    }
    if (req.method === 'GET' && req.url === '/v1/account') {
      return send(res, 200, {
        id: account.id,
        plan: account.plan,
        requestsPerMinute: account.limit,
        admin: account.admin,
        services: {
          generation: true,
          usage: Boolean(usage),
          jobs: Boolean(jobs),
          storyIndex: Boolean(story),
          billing: Boolean(billing),
          webSearch: Boolean(webSearch)
        }
      });
    }
    if (usage && req.method === 'GET' && req.url === '/v1/usage') {
      try { return send(res, 200, { days: await usage.recent(account.key) }); }
      catch { return send(res, 503, { error: 'Usage service unavailable' }); }
    }
    if (req.url === '/v1/web/search') {
      if (!webSearch || req.method !== 'POST') return send(res, 404, { error: 'Not found' });
      if (active >= 4) return sendError(res, 429, 'gateway_busy', 'Gateway busy', 2);
      active++;
      try {
        const retryAfter = await takeQuota(account);
        if (retryAfter) return sendError(res, 429, 'account_rate_limited', 'Account limit reached', retryAfter);
        const chunks = [];
        let length = 0;
        for await (const chunk of req.iterator({ destroyOnReturn: false })) {
          length += chunk.length;
          if (length > 4096) return send(res, 413, { error: 'Body too large' }, { Connection: 'close' });
          chunks.push(chunk);
        }
        let query;
        try { query = webQuery(JSON.parse(Buffer.concat(chunks).toString('utf8'))); }
        catch { return send(res, 400, { error: 'Invalid JSON' }); }
        if (!query) return send(res, 400, { error: 'Expected a query up to 300 UTF-16 units without control characters' });
        return send(res, 200, { results: await webSearch(query) });
      } catch {
        return send(res, 503, { error: 'Web search unavailable' });
      } finally { active--; }
    }
    if (billing && req.url === '/v1/billing/invoices' && ['GET', 'POST'].includes(req.method)) {
      if (req.method === 'POST' && !account.admin) return send(res, 403, { error: 'Forbidden' });
      if (active >= 4) return sendError(res, 429, 'gateway_busy', 'Gateway busy', 2);
      active++;
      try {
        const retryAfter = await takeQuota(account);
        if (retryAfter) return sendError(res, 429, 'account_rate_limited', 'Account limit reached', retryAfter);
        if (req.method === 'GET') return send(res, 200, { invoices: await billing.list(account.key) });
        const chunks = [];
        let length = 0;
        for await (const chunk of req.iterator({ destroyOnReturn: false })) {
          length += chunk.length;
          if (length > 8192) return send(res, 413, { error: 'Body too large' }, { Connection: 'close' });
          chunks.push(chunk);
        }
        let input;
        try { input = JSON.parse(Buffer.concat(chunks).toString('utf8')); }
        catch { return send(res, 400, { error: 'Invalid JSON' }); }
        return send(res, 200, await billing.issue(input));
      } catch (error) {
        if (error instanceof BillingError) return send(res, error.status, { error: error.message });
        return send(res, 503, { error: 'Billing unavailable; retry issuance with the same reference' });
      } finally { active--; }
    }
    if (jobs && req.method === 'GET' && req.url.startsWith('/v1/jobs')) {
      let url;
      try { url = new URL(req.url, 'http://gateway.invalid'); }
      catch { return send(res, 400, { error: 'Invalid URL' }); }
      if (url.pathname === '/v1/jobs') {
        if ([...url.searchParams.keys()].some(key => key !== 'limit') || url.searchParams.getAll('limit').length > 1) {
          return send(res, 400, { error: 'Expected optional limit only' });
        }
        const rawLimit = url.searchParams.get('limit');
        const limit = rawLimit === null ? 20 : Number(rawLimit);
        if (!Number.isInteger(limit) || limit < 1 || limit > 50) return send(res, 400, { error: 'Limit must be an integer from 1 to 50' });
        try { return send(res, 200, { jobs: await jobs.recent(account.key, limit) }); }
        catch { return send(res, 503, { error: 'Job service unavailable' }); }
      }
    }
    const jobId = /^\/v1\/jobs\/([a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12})$/.exec(req.url)?.[1];
    if (jobs && req.method === 'GET' && jobId) {
      try {
        const job = await jobs.status(account.key, jobId);
        return job ? send(res, 200, job) : send(res, 404, { error: 'Not found' });
      } catch { return send(res, 503, { error: 'Job service unavailable' }); }
    }
    const book = story && /^\/v1\/story\/([a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12})(?:\/(chapters|search|begin|commit|abort|status))?$/.exec(req.url);
    const storyAction = book && ({
      'POST:chapters': 'index', 'POST:search': 'search', 'DELETE:': 'remove',
      'POST:begin': 'begin', 'POST:commit': 'commit', 'POST:abort': 'abort',
      'GET:status': 'status'
    })[`${req.method}:${book[2] ?? ''}`];
    const enqueue = jobs && req.url === '/v1/jobs';
    if (!storyAction && (req.method !== 'POST' || (!enqueue && req.url !== '/v1/chat/completions'))) return send(res, 404, { error: 'Not found' });
    if (active >= 4) return sendError(res, 429, 'gateway_busy', 'Gateway busy', 2);
    active++;
    try {
      let retryAfter;
      try { retryAfter = await takeQuota(account); }
      catch { return send(res, 503, { error: 'Quota service unavailable' }); }
      if (retryAfter) return sendError(res, 429, 'account_rate_limited', 'Account limit reached', retryAfter);
      if (storyAction === 'remove') {
        try { await story.remove(account.key, book[1]); return send(res, 200, { deleted: true }); }
        catch { return send(res, 503, { error: 'Story index unavailable' }); }
      }
      if (storyAction === 'status') {
        try { return send(res, 200, await story.status(account.key, book[1])); }
        catch { return send(res, 503, { error: 'Story index unavailable' }); }
      }
      let length = 0;
      const chunks = [];
      for await (const chunk of req.iterator({ destroyOnReturn: false })) {
        length += chunk.length;
        if (length > 64 * 1024) {
          send(res, 413, { error: 'Body too large' }, { Connection: 'close' });
          return;
        }
        chunks.push(chunk);
      }
      let body;
      try { body = JSON.parse(Buffer.concat(chunks).toString('utf8')); }
      catch { return sendError(res, 400, 'invalid_json', 'Invalid JSON'); }
      if (!isPlainObject(body)) {
        return sendError(res, 400, 'invalid_body', 'Expected a JSON object body');
      }
      if (storyAction) {
        try {
          if (storyAction === 'begin') {
            const totalChapters = body?.totalChapters;
            if (!Number.isInteger(totalChapters) || totalChapters < 1 || totalChapters > 1000) {
              return send(res, 400, { error: 'Expected totalChapters 1–1000' });
            }
            return send(res, 200, await story.begin(account.key, book[1], totalChapters));
          }
          if (storyAction === 'commit' || storyAction === 'abort') {
            const generation = body?.generation;
            if (!Number.isInteger(generation) || generation < 1) {
              return send(res, 400, { error: 'Expected a staging generation' });
            }
            if (storyAction === 'abort') {
              return send(res, 200, await story.abort(account.key, book[1], generation));
            }
            const totalChapters = body?.totalChapters;
            if (totalChapters !== undefined &&
                (!Number.isInteger(totalChapters) || totalChapters < 1 || totalChapters > 1000)) {
              return send(res, 400, { error: 'Expected totalChapters 1–1000' });
            }
            return send(res, 200, await story.commit(account.key, book[1], generation, totalChapters));
          }
          if (storyAction === 'index') {
            const chapter = body?.chapter;
            const generation = body?.generation;
            const chunks = typeof body?.text === 'string' ? storyModule.splitChapter(body.text) : [];
            if (!Number.isInteger(chapter) || chapter < 1 || chapter > 1000 || !chunks.length ||
                (generation !== undefined && (!Number.isInteger(generation) || generation < 1))) {
              return send(res, 400, { error: 'Expected chapter 1–1000 and text up to 12000 characters' });
            }
            const result = await story.index(account.key, book[1], chapter, chunks, generation ?? null);
            return send(res, 200, { chunks: chunks.length, generation: result?.generation ?? generation ?? 0 });
          }
          const validatedQuery = validateQuery(body?.query);
          if (!validatedQuery.ok) {
            return send(res, validatedQuery.status, validatedQuery.body, validatedQuery.headers);
          }
          return send(res, 200, { passages: await story.search(account.key, book[1], validatedQuery.query) });
        } catch { return send(res, 503, { error: 'Story index or embedding provider unavailable' }); }
      }
      const validated = validateMessages(body);
      if (!validated.ok) return send(res, validated.status, validated.body, validated.headers);
      const messages = validated.messages;
      const streaming = validated.streaming;
      if (streaming && enqueue) {
        return send(res, 400, { error: 'Streaming cannot be queued' });
      }
      if (enqueue) {
        try {
          const id = await jobs.enqueue(account.key, messages);
          return send(res, 202, { id, status: 'queued' }, { Location: `/v1/jobs/${id}` });
        } catch { return send(res, 503, { error: 'Job service unavailable' }); }
      }
      metrics.accepted++;
      const start = Date.now();
      if (streaming) {
        // SSE is forwarded only after authentication and quota checks. The
        // gateway never logs content and never buffers the full response.
        res.writeHead(200, {
          'Content-Type': 'text/event-stream; charset=utf-8',
          'Cache-Control': 'no-store',
          Connection: 'keep-alive',
          'X-Accel-Buffering': 'no'
        });
        let usageFrame = null;
        try {
          await generateStream(messages, async text => {
            if (res.destroyed) return;
            res.write(`data: ${JSON.stringify({ choices: [{ delta: { content: text } }] })}\n\n`);
          }, process.env, frame => { usageFrame = frame; });
          if (!res.destroyed) res.write('data: [DONE]\n\n');
          metrics.completed++;
          res.end();
          // Stream usage is recorded after the client got the full answer; a
          // missing/invalid usage frame must never break the response.
          if (usage && tokenCounts(usageFrame)) {
            try { await usage.record(account.key, openAiModel, usageFrame); }
            catch { console.error('Could not record streaming usage'); }
          }
        } catch {
          metrics.upstreamFailures++;
          log({ level: 'warn', event: 'upstream_failure', requestId });
          if (!res.destroyed) {
            res.write(`data: ${JSON.stringify({ error: 'Generation provider unavailable' })}\n\n`);
            res.end();
          }
        } finally {
          metrics.upstreamLatencyMs += Date.now() - start;
        }
        return;
      }
      try {
        const response = usage
          ? await meteredGeneration(generate, usage, account.key, openAiModel, messages)
          : await generate(messages);
        metrics.completed++;
        send(res, 200, response);
      } catch {
        metrics.upstreamFailures++;
        log({ level: 'warn', event: 'upstream_failure', requestId });
        send(res, 502, { error: 'Generation provider unavailable' });
      } finally {
        metrics.upstreamLatencyMs += Date.now() - start;
      }
    } catch {
      if (!res.headersSent && !res.destroyed) send(res, 400, { error: "Incomplete request" });
    } finally { active--; }
  }).on('clientError', (_error, socket) => socket.destroy());

  // حدود زمنية صريحة: لا نترك اتصالاً بطيئاً يحتجز الخادم إلى ما لا نهاية.
  server.requestTimeout = 60_000;
  server.headersTimeout = 10_000;
  return server;
}
