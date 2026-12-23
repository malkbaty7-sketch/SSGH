import test from 'node:test';
import assert from 'node:assert/strict';
import { splitChapter, embeddingVectors } from './story.mjs';

test('chunks overlap without splitting Unicode code points', () => {
  const chunks = splitChapter('س'.repeat(849) + '🎬' + 'ت'.repeat(200));
  assert.deepEqual(chunks.map(chunk => [...chunk].length), [1000, 200]);
  assert.deepEqual([...chunks[0]].slice(850), [...chunks[1]].slice(0, 150));
});

test('validates embedding dimensions and rejects duplicate indices', () => {
  const embedding = Array(1536).fill(0.2);
  assert.equal(embeddingVectors([{ index: 0, embedding }], 1).length, 1);
  assert.throws(() => embeddingVectors([{ index: 0, embedding: [1] }], 1));
  assert.throws(() => embeddingVectors([{ index: 0, embedding }, { index: 0, embedding }], 2));
});

import { createStory } from './story.mjs';

// Fake pool/client recording queries; simulates meta + chapter counts.
function fakeStoryDb() {
  const state = {
    meta: null,
    stagedChapters: new Set(),
    queries: []
  };
  const client = {
    async query(sql, params = []) {
      state.queries.push({ sql, params });
      if (sql.includes('SELECT active_generation, staging_generation')) {
        return { rows: state.meta ? [state.meta] : [] };
      }
      if (sql.includes('SELECT active_generation FROM')) {
        return { rows: state.meta ? [{ active_generation: state.meta.active_generation }] : [] };
      }
      if (sql.includes('SELECT staging_generation FROM')) {
        return { rows: state.meta ? [{ staging_generation: state.meta.staging_generation }] : [] };
      }
      if (sql.includes('INSERT INTO gateway_story_books')) {
        state.meta = {
          active_generation: params[2],
          staging_generation: params[3],
          total_chapters: params[4]
        };
        state.stagedChapters = new Set();
        return { rows: [] };
      }
      if (sql.includes('INSERT INTO gateway_story_chunks')) {
        state.stagedChapters.add(params[2]);
        return { rows: [] };
      }
      if (sql.includes('COUNT(DISTINCT chapter)')) {
        return { rows: [{ chapters: state.stagedChapters.size }] };
      }
      if (sql.includes('SET active_generation=')) {
        state.meta.active_generation = params[2];
        state.meta.staging_generation = null;
        return { rows: [] };
      }
      return { rows: [] };
    },
    release() {}
  };
  const pool = {
    async connect() { return client; },
    async query(sql, params = []) { return client.query(sql, params); }
  };
  return { pool, state };
}

const fakeEmbeddings = async () => ({
  ok: true,
  async json() {
    return { data: [{ index: 0, embedding: Array(1536).fill(0.1) }] };
  }
});

test('atomic indexing stages, rejects incomplete commit, then swaps generation', async () => {
  const { pool, state } = fakeStoryDb();
  const story = createStory('postgres://unused', 'key', { pool, fetcher: fakeEmbeddings });
  const begun = await story.begin('acct', 'book', 2);
  assert.equal(begun.generation, 1);
  await story.index('acct', 'book', 1, ['chapter one'], 1);
  await assert.rejects(() => story.commit('acct', 'book', 1, 2), /incomplete/);
  assert.equal(state.meta.active_generation, 0);
  await story.index('acct', 'book', 2, ['chapter two'], 1);
  const committed = await story.commit('acct', 'book', 1, 2);
  assert.equal(committed.generation, 1);
  assert.equal(state.meta.active_generation, 1);
  assert.equal(state.meta.staging_generation, null);
  // Old generation rows are deleted in the same commit transaction.
  assert.ok(state.queries.some(q =>
    q.sql.includes('DELETE FROM gateway_story_chunks') && q.sql.includes('generation <>')));
});

test('indexing into a generation that is not open is rejected', async () => {
  const { pool } = fakeStoryDb();
  const story = createStory('postgres://unused', 'key', { pool, fetcher: fakeEmbeddings });
  await assert.rejects(
    () => story.index('acct', 'book', 1, ['text'], 7),
    /not open/
  );
});
