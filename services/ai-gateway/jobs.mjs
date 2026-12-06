import { randomUUID } from 'node:crypto';
import { Pool } from 'pg';

export class JobsQueueLimitError extends Error {
  constructor() { super('Account pending job limit reached'); this.status = 429; }
}

export function createJobs(connectionString, { pool, maxActivePerAccount = 10 } = {}) {
  if (!Number.isInteger(maxActivePerAccount) || maxActivePerAccount < 1 || maxActivePerAccount > 100) {
    throw new TypeError('maxActivePerAccount must be an integer from 1 to 100');
  }
  const db = pool ?? new Pool({ connectionString, max: 4, connectionTimeoutMillis: 2000, statement_timeout: 5000 });
  if (!pool) db.on('error', () => console.error('Job database connection failed'));
  return {
    async ready() { await db.query('SELECT 1 FROM gateway_jobs LIMIT 0'); return true; },
    async enqueue(account, messages) {
      const client = await db.connect();
      const id = randomUUID();
      try {
        await client.query('BEGIN');
        await client.query('SELECT pg_advisory_xact_lock(hashtextextended($1, 0))', [account]);
        await client.query('DELETE FROM gateway_jobs WHERE expires_at <= now()');
        const { rows } = await client.query(
          "SELECT count(*)::int AS active FROM gateway_jobs WHERE account_key=$1 AND status IN ('queued','running') AND expires_at>now()",
          [account]
        );
        if (Number(rows[0]?.active ?? 0) >= maxActivePerAccount) throw new JobsQueueLimitError();
        await client.query(
          'INSERT INTO gateway_jobs(id,account_key,messages) VALUES ($1,$2,$3::jsonb)',
          [id, account, JSON.stringify(messages)]
        );
        await client.query('COMMIT');
        return id;
      } catch (error) {
        await client.query('ROLLBACK').catch(() => {});
        throw error;
      } finally {
        client.release();
      }
    },
    async status(account, id) {
      const { rows } = await db.query('SELECT id,status,result FROM gateway_jobs WHERE id=$1 AND account_key=$2 AND expires_at>now()', [id, account]);
      return rows[0];
    },
    async recent(account, limit = 20) {
      const boundedLimit = Math.max(1, Math.min(50, Number.isInteger(limit) ? limit : 20));
      const { rows } = await db.query(`SELECT id,status,result,created_at FROM gateway_jobs
        WHERE account_key=$1 AND expires_at>now() ORDER BY created_at DESC LIMIT $2`, [account, boundedLimit]);
      return rows;
    },
    async runOne(generate) {
      await db.query("DELETE FROM gateway_jobs WHERE expires_at <= now()");
      // A lost lease fails rather than automatically rebilling the same generation.
      await db.query("UPDATE gateway_jobs SET status='failed',messages=NULL,lease_until=NULL WHERE status='running' AND lease_until<=now()");
      const { rows: [job] } = await db.query(`UPDATE gateway_jobs SET status='running', lease_until=now()+interval '2 minutes'
        WHERE id=(SELECT id FROM gateway_jobs WHERE status='queued' AND expires_at>now()
                  ORDER BY created_at LIMIT 1 FOR UPDATE SKIP LOCKED) RETURNING id,messages,account_key`);
      if (!job) return false;
      let result = null;
      try { result = await generate(job.messages, job.account_key); } catch { /* report failure without storing provider error */ }
      await db.query("UPDATE gateway_jobs SET status=$2,messages=NULL,result=$3::jsonb,lease_until=NULL WHERE id=$1 AND status='running'",
        [job.id, result === null ? 'failed' : 'done', JSON.stringify(result)]);
      return true;
    }
  };
}
