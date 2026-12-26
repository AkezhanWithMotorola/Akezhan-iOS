import test from 'node:test'
import assert from 'node:assert/strict'
import { mkdtempSync, readFileSync, rmSync, statSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { kept } from '../lib/file.js'

const place = t => { const d = mkdtempSync(join(tmpdir(), 'akehook-')); t.after(() => rmSync(d, { recursive: true })); return join(d, 'in', 'store.json') }

test('everything is there again after a restart', async t => {
  const path = place(t); let time = 1000
  const one = kept(path, () => time)
  await one('SET', 'user:a', '{"name":"Айгерим"}'); await one('ZADD', 'queue', 2, 'b'); await one('ZADD', 'queue', 1, 'a'); await one('INCR', 'limit'); await one('EXPIRE', 'limit', 10)
  assert.equal(statSync(path).mode & 0o777, 0o600)
  const two = kept(path, () => time)
  assert.equal(await two('GET', 'user:a'), '{"name":"Айгерим"}'); assert.deepEqual(await two('ZRANGE', 'queue', 0, 49), ['a', 'b']); assert.equal(await two('ZRANK', 'queue', 'b'), 1)
  assert.equal(await two('INCR', 'limit'), 2); time += 11_000; assert.equal(await two('INCR', 'limit'), 1)
})

test('many changes at once are all on the disk when they are answered', async t => {
  const path = place(t), one = kept(path)
  await Promise.all(Array.from({ length: 200 }, (_, i) => one('SET', `k${i}`, `${i}`).then(() => assert.ok(readFileSync(path, 'utf8').includes(`"k${i}"`)))))
  const two = kept(path); for (let i = 0; i < 200; i++) assert.equal(await two('GET', `k${i}`), `${i}`)
})

test('a broken file stops the site and is not written over', async t => {
  const path = place(t); await kept(path)('SET', 'a', 'b'); writeFileSync(path, '{"a')
  assert.throws(() => kept(path), /cannot be read/); assert.equal(readFileSync(path, 'utf8'), '{"a')
})
