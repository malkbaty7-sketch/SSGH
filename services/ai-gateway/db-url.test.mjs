import assert from 'node:assert/strict';
import test from 'node:test';
import { assertSafeDatabaseUrl } from './db-url.mjs';

test('database URL guard rejects NUL bytes raw or encoded', () => {
  assert.equal(
    assertSafeDatabaseUrl('postgres://user:pass@db.internal:5432/forgeprom'),
    'postgres://user:pass@db.internal:5432/forgeprom'
  );
  assert.throws(() => assertSafeDatabaseUrl('postgres://u:p@h/db\0search_path=evil'));
  assert.throws(() => assertSafeDatabaseUrl('postgres://u:p@h/db%00search_path=evil'));
  assert.throws(() => assertSafeDatabaseUrl(''));
  assert.throws(() => assertSafeDatabaseUrl(undefined));
});
