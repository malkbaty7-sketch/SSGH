import { Pool } from 'pg';
import { assertSafeDatabaseUrl } from './db-url.mjs';

/**
 * مجمع اتصالات واحد للبوابة كلها (مرحلة 6): الحصص والمهام والاستهلاك
 * وفهرس القصة والفوترة تتشارك Pool واحدًا بدل خمسة مجمعات منفصلة
 * تستهلك اتصالات PostgreSQL بلا داعٍ. الحدود صريحة ومحدودة.
 */
const pools = new Map();

export function createPool(connectionString, { max = 8 } = {}) {
  assertSafeDatabaseUrl(connectionString);
  const existing = pools.get(connectionString);
  if (existing) return existing;
  const pool = new Pool({
    connectionString,
    max,
    connectionTimeoutMillis: 2000,
    query_timeout: 5000,
    statement_timeout: 5000
  });
  pool.on('error', () => console.error('Gateway database connection failed'));
  pools.set(connectionString, pool);
  return pool;
}

/** للاختبارات والإغلاق اللطيف فقط. */
export async function closePools() {
  const all = [...pools.values()];
  pools.clear();
  await Promise.all(all.map(pool => pool.end().catch(() => {})));
}
