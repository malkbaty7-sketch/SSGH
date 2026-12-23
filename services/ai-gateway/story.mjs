import { createPool } from './db.mjs';
import { readBoundedJson } from './provider.mjs';

export function splitChapter(text) {
  const chars = [...text.trim()];
  if (!chars.length || chars.length > 12_000) return [];
  const chunks = [];
  for (let start = 0; start < chars.length; start += 850) {
    chunks.push(chars.slice(start, start + 1000).join(''));
    if (start + 1000 >= chars.length) break;
  }
  return chunks;
}

export function embeddingVectors(data, count) {
  if (!Array.isArray(data) || data.length !== count) throw new Error('Invalid embeddings');
  const vectors = Array(count).fill(null);
  for (const { index, embedding } of data) {
    if (!Number.isInteger(index) || index < 0 || index >= count || vectors[index] ||
        !Array.isArray(embedding) || embedding.length !== 1536 || !embedding.every(Number.isFinite) ||
        embedding.every(value => value === 0)) throw new Error('Invalid embedding');
    vectors[index] = JSON.stringify(embedding);
  }
  return vectors;
}

/**
 * فهرسة ذرية بالأجيال (مرحلة 5):
 * - begin يفتح جيلًا مرحليًا جديدًا دون مس الفهرس الفعّال.
 * - index مع generation يكتب في المرحلي فقط؛ بدونه (عميل قديم) يكتب
 *   في الجيل الفعّال كما كان، حفاظًا على التوافق.
 * - commit يتحقق من اكتمال الفصول ثم يبدل الجيل الفعّال ويحذف القديم
 *   في معاملة واحدة تحت قفل استشاري.
 * - status يعيد الفصول المرحلية المكتملة لاستئناف الرفع بعد انقطاع.
 * - search يقرأ الجيل الفعّال فقط؛ remove يحذف كل الأجيال والبيانات الوصفية.
 */
export function createStory(connectionString, apiKey, { pool, fetcher = fetch } = {}) {
  const db = pool ?? createPool(connectionString);
  async function embed(input) {
    const response = await fetcher('https://api.openai.com/v1/embeddings', {
      method: 'POST', redirect: 'error', signal: AbortSignal.timeout(30_000),
      headers: { Authorization: `Bearer ${apiKey}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ model: 'text-embedding-3-small', dimensions: 1536, input })
    });
    if (!response.ok) { await response.body?.cancel(); throw new Error('Embedding provider unavailable'); }
    return embeddingVectors((await readBoundedJson(response, 16 * 1024 * 1024)).data, input.length);
  }

  async function withBookLock(account, book, work) {
    const client = await db.connect();
    try {
      await client.query('BEGIN');
      await client.query('SELECT pg_advisory_xact_lock(hashtextextended($1, 0))', [`${account}/${book}`]);
      const result = await work(client);
      await client.query('COMMIT');
      return result;
    } catch (error) {
      await client.query('ROLLBACK').catch(() => {});
      throw error;
    } finally {
      client.release();
    }
  }

  async function activeGeneration(client, account, book) {
    const { rows } = await client.query(
      'SELECT active_generation FROM gateway_story_books WHERE account_key=$1 AND book_id=$2',
      [account, book]
    );
    return rows[0]?.active_generation ?? 0;
  }

  return {
    async begin(account, book, totalChapters) {
      if (!Number.isInteger(totalChapters) || totalChapters < 1 || totalChapters > 1000) {
        throw new Error('Invalid total chapters');
      }
      return withBookLock(account, book, async client => {
        const active = await activeGeneration(client, account, book);
        const generation = active + 1;
        // أي مرحلي سابق غير مكتمل يُستبدل بجيل جديد نظيف.
        await client.query(
          'DELETE FROM gateway_story_chunks WHERE account_key=$1 AND book_id=$2 AND generation <> $3',
          [account, book, active]
        );
        await client.query(
          `INSERT INTO gateway_story_books(account_key, book_id, active_generation, staging_generation, total_chapters)
           VALUES ($1,$2,$3,$4,$5)
           ON CONFLICT (account_key, book_id) DO UPDATE
             SET staging_generation=excluded.staging_generation,
                 total_chapters=excluded.total_chapters, updated_at=now()`,
          [account, book, active, generation, totalChapters]
        );
        return { generation, totalChapters };
      });
    },

    async index(account, book, chapter, chunks, generation = null) {
      const vectors = await embed(chunks);
      return withBookLock(account, book, async client => {
        const active = await activeGeneration(client, account, book);
        const target = generation ?? active;
        if (generation !== null) {
          const { rows } = await client.query(
            'SELECT staging_generation FROM gateway_story_books WHERE account_key=$1 AND book_id=$2',
            [account, book]
          );
          if (rows[0]?.staging_generation !== generation) {
            throw new Error('Staging generation is not open');
          }
        }
        await client.query(
          'DELETE FROM gateway_story_chunks WHERE account_key=$1 AND book_id=$2 AND chapter=$3 AND generation=$4',
          [account, book, chapter, target]
        );
        await client.query(`INSERT INTO gateway_story_chunks
          SELECT $1, $2, $3, ordinality::integer, content, embedding::vector, $6
          FROM unnest($4::text[], $5::text[]) WITH ORDINALITY AS items(content, embedding, ordinality)`,
          [account, book, chapter, chunks, vectors, target]);
        return { chunks: chunks.length, generation: target };
      });
    },

    async commit(account, book, generation, totalChapters) {
      return withBookLock(account, book, async client => {
        const { rows } = await client.query(
          `SELECT active_generation, staging_generation, total_chapters
           FROM gateway_story_books WHERE account_key=$1 AND book_id=$2`,
          [account, book]
        );
        const meta = rows[0];
        if (!meta || meta.staging_generation !== generation) {
          throw new Error('Staging generation is not open');
        }
        const expected = totalChapters ?? meta.total_chapters;
        const { rows: countRows } = await client.query(
          `SELECT COUNT(DISTINCT chapter)::integer AS chapters
           FROM gateway_story_chunks
           WHERE account_key=$1 AND book_id=$2 AND generation=$3`,
          [account, book, generation]
        );
        if (countRows[0].chapters !== expected) {
          throw new Error('Staging index is incomplete');
        }
        await client.query(
          `UPDATE gateway_story_books
           SET active_generation=$3, staging_generation=NULL, updated_at=now()
           WHERE account_key=$1 AND book_id=$2`,
          [account, book, generation]
        );
        await client.query(
          'DELETE FROM gateway_story_chunks WHERE account_key=$1 AND book_id=$2 AND generation <> $3',
          [account, book, generation]
        );
        return { generation, chapters: expected };
      });
    },

    async abort(account, book, generation) {
      return withBookLock(account, book, async client => {
        const active = await activeGeneration(client, account, book);
        if (generation === active) throw new Error('Cannot abort the active generation');
        await client.query(
          'DELETE FROM gateway_story_chunks WHERE account_key=$1 AND book_id=$2 AND generation=$3',
          [account, book, generation]
        );
        await client.query(
          `UPDATE gateway_story_books SET staging_generation=NULL, updated_at=now()
           WHERE account_key=$1 AND book_id=$2 AND staging_generation=$3`,
          [account, book, generation]
        );
        return { aborted: generation };
      });
    },

    async status(account, book) {
      const { rows } = await db.query(
        `SELECT active_generation, staging_generation, total_chapters
         FROM gateway_story_books WHERE account_key=$1 AND book_id=$2`,
        [account, book]
      );
      const meta = rows[0];
      if (!meta) return { activeGeneration: 0, stagingGeneration: null, totalChapters: 0, stagedChapters: [] };
      let stagedChapters = [];
      if (meta.staging_generation !== null) {
        const { rows: chapterRows } = await db.query(
          `SELECT DISTINCT chapter FROM gateway_story_chunks
           WHERE account_key=$1 AND book_id=$2 AND generation=$3 ORDER BY chapter`,
          [account, book, meta.staging_generation]
        );
        stagedChapters = chapterRows.map(row => row.chapter);
      }
      return {
        activeGeneration: meta.active_generation,
        stagingGeneration: meta.staging_generation,
        totalChapters: meta.total_chapters ?? 0,
        stagedChapters
      };
    },

    async search(account, book, query) {
      const [vector] = await embed([query]);
      const { rows } = await db.query(`SELECT c.chapter, c.chunk, c.content
        FROM gateway_story_chunks c
        LEFT JOIN gateway_story_books b
          ON b.account_key=c.account_key AND b.book_id=c.book_id
        WHERE c.account_key=$1 AND c.book_id=$2
          AND c.generation = COALESCE(b.active_generation, 0)
        ORDER BY c.embedding <=> $3::vector, c.chapter, c.chunk LIMIT 5`, [account, book, vector]);
      return rows;
    },

    async remove(account, book) {
      return withBookLock(account, book, async client => {
        await client.query('DELETE FROM gateway_story_chunks WHERE account_key=$1 AND book_id=$2', [account, book]);
        await client.query('DELETE FROM gateway_story_books WHERE account_key=$1 AND book_id=$2', [account, book]);
        return { deleted: true };
      });
    }
  };
}
