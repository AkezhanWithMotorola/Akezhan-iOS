import test from 'node:test'
import assert from 'node:assert/strict'
import http from 'node:http'
import { door } from '../door/door.mjs'
import { app } from '../lib/app.js'
import { memory } from '../lib/redis.js'

const up = async (t, s) => { await new Promise(r => s.listen(0, '127.0.0.1', r)); t.after(() => { s.close(); s.closeAllConnections() }); return `http://127.0.0.1:${s.address().port}` }

test('the door passes on what the app needs and nothing else', async t => {
  const seen = []
  const site = await up(t, http.createServer(async (q, r) => { let b = ''; for await (const c of q) b += c; seen.push([q.method, q.url, q.headers, b]); r.writeHead(q.url === '/api/me' ? 401 : 200, { 'content-type': 'application/json', 'set-cookie': 'a=b' }); r.end('{"имя":1}') }))
  const at = await up(t, door(site))
  const r = await fetch(`${at}/api/register?x=1`, { method: 'POST', headers: { 'content-type': 'application/json', authorization: 'Bearer a.b', cookie: 'c=d', 'x-forwarded-for': '203.0.113.7, 10.0.0.1' }, body: '{"name":"Айгерим"}' })
  assert.equal(r.status, 200); assert.equal(await r.text(), '{"имя":1}'); assert.equal(r.headers.get('set-cookie'), null)
  const [method, url, headers, body] = seen[0]
  assert.deepEqual([method, url, body, headers.authorization, headers['x-akehook-for'], headers.cookie], ['POST', '/api/register?x=1', '{"name":"Айгерим"}', 'Bearer a.b', '203.0.113.7', undefined])
  assert.equal((await fetch(`${at}/api/me`)).status, 401)
  for (const p of ['/api/telegram', '/api/mail', '//example.com/api/me', '/api/me/../telegram']) assert.equal((await fetch(at + p)).status, 404, p)
  assert.equal((await fetch(`${at}/api/name`, { method: 'POST', body: 'x'.repeat(9000) })).status, 413); assert.equal(seen.length, 2)
})

test('people behind the door are counted one by one, and all of them together', async () => {
  const site = app({ store: memory(), mail: async () => {}, secret: 's'.repeat(32), ownerKey: 'k'.repeat(20), ownerMail: '', site: 'https://a.example' })
  let n = 0
  const come = async (ip, via) => (await site({ method: 'POST', url: '/api/register', headers: {}, body: JSON.stringify({ name: `Имя ${n++}` }), ip, via })).status
  for (let i = 0; i < 5; i++) assert.equal(await come('1.1.1.1', '9.9.9.9'), 200)
  assert.equal(await come('1.1.1.1', '9.9.9.9'), 429)
  assert.equal(await come('1.1.1.1'), 200, 'who names a foreign address does not use up its attempts')
  let good = 0; for (let i = 0; i < 260; i++) if (await come(`2.2.${i}.1`, '9.9.9.9') === 200) good++
  assert.ok(good > 150 && good < 200, `${good}`)
})
