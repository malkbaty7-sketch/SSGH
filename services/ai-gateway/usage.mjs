import { Pool } from 'pg';

export function tokenCounts(response) {
  const usage = response?.usage;
  const values = [usage?.prompt_tokens, usage?.completion_tokens];
  return values.every(value => Number.isSafeInteger(value) && value >= 0) ? values : null;
}

export function createUsage(connectionString, { pool, retentionDays = 180 } = {}) {
  if (!Number.isInteger(retentionDays) || retentionDays < 30 || retentionDays > 3650) {
    throw new TypeError('retentionDays must be an integer from 30 to 3650');
  }
  const db = pool ?? new Pool({ connectionString, max: 3, connectionTimeoutMillis: 2000, statement_timeout: 3000 });
  if (!pool) db.on('error', () => console.error('Usage database connection failed'));
  return {
    async ready() { await db.query('SELECT 1 FROM gateway_usage LIMIT 0'); return true; },
    async record(account, model, response) {
      const counts = tokenCounts(response);
      const prompt = counts?.[0] ?? 0;
      const completion = counts?.[1] ?? 0;
      const incomplete = counts ? 0 : 1;
      await db.query(`INSERT INTO gateway_usage
          (account_key, usage_day, model, requests, prompt_tokens, completion_tokens, incomplete_requests)
        VALUES ($1, (now() AT TIME ZONE 'UTC')::date, $2, 1, $3, $4, $5)
        ON CONFLICT (account_key, usage_day, model) DO UPDATE SET
          requests = gateway_usage.requests + 1,
          prompt_tokens = gateway_usage.prompt_tokens + excluded.prompt_tokens,
          completion_tokens = gateway_usage.completion_tokens + excluded.completion_tokens,
          incomplete_requests = gateway_usage.incomplete_requests + excluded.incomplete_requests`,
      [account, model, prompt, completion, incomplete]);
    },

    async recent(account) {
      await db.query("DELETE FROM gateway_usage WHERE usage_day < (now() AT TIME ZONE 'UTC')::date - $1::integer", [retentionDays]);
      const { rows } = await db.query(`SELECT usage_day::text AS day, model, requests, prompt_tokens, completion_tokens, incomplete_requests
        FROM gateway_usage WHERE account_key = $1 AND usage_day >= (now() AT TIME ZONE 'UTC')::date - 29
        ORDER BY usage_day DESC, model`, [account]);
      return rows;
    }
  };
}

export async function meteredGeneration(generate, usage, account, model, messages) {
  const response = await generate(messages);
  try { await usage?.record(account, model, response); }
  catch { console.error('Could not record generation usage'); }
  return response;
}
