import test from 'node:test';
import assert from 'node:assert/strict';
import { createPool, closePools } from './db.mjs';

test('createPool shares one pool per connection string and rejects NUL', async () => {
  const url = 'postgres://user:pass@127.0.0.1:1/db';
  const first = createPool(url);
  const second = createPool(url);
  assert.equal(first, second);
  assert.throws(() => createPool('postgres://user%00name@127.0.0.1/db'), /NUL/);
  await closePools();
});
