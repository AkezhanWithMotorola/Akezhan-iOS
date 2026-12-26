import test from 'node:test'
import assert from 'node:assert/strict'
import { app } from '../lib/app.js'
import { memory } from '../lib/redis.js'

const KEY = 'a-very-long-owner-key-1234'
function world() {
  const w = { time: Date.parse('2026-12-26T12:00:00Z'), mails: [], broken: false }
  const go = app({ store: memory(() => w.time), mail: async m => { if (w.broken) throw new Error('down'); w.mails.push(m) }, secret: 'secret-of-the-test', ownerKey: KEY, ownerMail: 'owner@example.com', site: 'https://site.example', now: () => w.time })
  w.raw = (method, url, { body = '', me, type = 'application/json', ip = '1.1.1.1' } = {}) => go({ method, url, headers: { 'content-type': type, ...(me && { authorization: `Bearer ${me.id}.${me.key}` }) }, body: typeof body === 'string' ? body : JSON.stringify(body), ip })
  w.ask = async (method, url, o) => { const r = await w.raw(method, url, o); return { status: r.status, ...JSON.parse(r.body) } }
  w.user = async (name, ip = name) => { const u = await w.ask('POST', '/api/register', { body: { name }, ip }); assert.equal(u.status, 200, u.error); return u }
  w.author = async () => { const a = await w.user('Автор'); assert.equal((await w.ask('POST', '/api/author', { me: a, body: { key: KEY } })).badge, 'author'); return a }
  w.link = () => /href="([^"]+)"/.exec(w.mails.at(-1).html)[1].replaceAll('&#38;', '&').replace('https://site.example', '')
  w.click = (badge, link = w.link()) => w.raw('POST', link, { body: `badge=${badge}`, type: 'application/x-www-form-urlencoded' })
  return w
}

test('the whole way: request, mail, site, badge in the app', async () => {
  const w = world(), u = await w.user('Айгерим')
  const r = await w.ask('POST', '/api/request', { me: u }); assert.deepEqual([r.state, r.place, r.waiting, r.mailed], ['waiting', 1, 1, true])
  assert.equal(w.mails[0].to, 'owner@example.com'); assert.match(w.mails[0].html, /Айгерим/); assert.match(w.mails[0].html, />Перейти</)
  assert.match((await w.raw('GET', w.link())).body, /Какой бейдж получит/); assert.equal((await w.ask('GET', '/api/me', { me: u })).state, 'waiting')
  assert.equal((await w.click('check')).status, 200)
  const me = await w.ask('GET', '/api/me', { me: u }); assert.deepEqual([me.badge, me.note, me.state], ['check', 'Верифицировано с помощью автора проекта', 'done'])
  // Who has a badge cannot ask again, nor put another name under it.
  assert.equal((await w.ask('POST', '/api/request', { me: u })).error, 'has_badge'); assert.equal((await w.ask('POST', '/api/name', { me: u, body: { name: 'Другой' } })).error, 'name_is_fixed')
})
test('a link is good for its user and its week only', async () => {
  const w = world(), u = await w.user('Первый'), v = await w.user('Второй'); await w.ask('POST', '/api/request', { me: u }); const link = w.link()
  assert.equal((await w.click('check', link.replace(u.id, v.id))).status, 403); assert.equal((await w.click('check', link.replace(/s=.*/, 's=x'))).status, 403)
  w.time += 8 * 86400e3; assert.equal((await w.click('check', link)).status, 403); assert.equal((await w.ask('GET', '/api/me', { me: u })).badge, null)
})
test('a coauthor gives checks to those who wait, and nothing more', async () => {
  const w = world(), a = await w.author(), c = await w.user('Соавтор'), u = await w.user('Гость')
  assert.equal((await w.ask('GET', '/api/requests', { me: c })).status, 403)
  assert.equal((await w.ask('GET', '/api/find?name=' + encodeURIComponent('соавтор'), { me: a })).id, c.id)
  assert.equal((await w.ask('POST', '/api/decide', { me: a, body: { id: c.id, badge: 'coauthor' } })).badge, 'coauthor')
  assert.equal((await w.ask('POST', '/api/decide', { me: c, body: { id: u.id, badge: 'check' } })).error, 'already_done')
  await w.ask('POST', '/api/request', { me: u }); const list = await w.ask('GET', '/api/requests', { me: c }); assert.deepEqual([list.requests.map(r => r.name), list.may], [['Гость'], ['none', 'check']])
  assert.equal((await w.ask('POST', '/api/decide', { me: c, body: { id: u.id, badge: 'coauthor' } })).status, 403)
  assert.equal((await w.ask('POST', '/api/decide', { me: c, body: { id: a.id, badge: 'none' } })).status, 403)
  assert.equal((await w.ask('POST', '/api/decide', { me: c, body: { id: u.id, badge: 'check' } })).note, 'Верифицировано с помощью соавтора проекта')
  assert.equal((await w.ask('POST', '/api/decide', { me: c, body: { id: u.id, badge: 'none' } })).error, 'already_done')
  assert.equal((await w.ask('POST', '/api/decide', { me: u, body: { id: c.id, badge: 'none' } })).status, 403)
})
test('nobody becomes the author by guessing', async () => {
  const w = world(), u = await w.user('Хитрый')
  for (let i = 0; i < 5; i++) assert.equal((await w.ask('POST', '/api/author', { me: u, body: { key: 'guess' + i } })).error, 'wrong_key')
  assert.equal((await w.ask('POST', '/api/author', { me: u, body: { key: KEY } })).status, 429)
  assert.equal((await w.click('author', '/review?u=' + u.id)).status, 403)
})
test('names: no twins, no tricks', async () => {
  const w = world(); await w.user('Akezhan')
  for (const [name, error] of [['Аkezhаn', 'name_taken'], ['a k e z h a n', 'name_taken'], ['x', 'bad_name'], ['Вася ✓', 'bad_name'], ['👑 Автор', 'bad_name'], ['\u202Eabc\u200B', undefined]]) assert.equal((await w.ask('POST', '/api/register', { body: { name }, ip: name })).error, error, name)
  const u = await w.user('<b>&"x'); await w.ask('POST', '/api/request', { me: u }); assert.ok(!w.mails[0].html.includes('<b>&"')); assert.ok(!(await w.raw('GET', w.link())).body.includes('<b>&"'))
})
test('the queue: place, withdrawal, refusal, a mail which does not go out', async () => {
  const w = world(), a = await w.user('Один'), b = await w.user('Два'); await w.ask('POST', '/api/request', { me: a }); w.time += 1000; w.broken = true
  const r = await w.ask('POST', '/api/request', { me: b }); assert.deepEqual([r.place, r.waiting, r.mailed], [2, 2, false])
  await w.ask('POST', '/api/withdraw', { me: a }); assert.equal((await w.ask('GET', '/api/me', { me: b })).place, 1); assert.equal((await w.ask('GET', '/api/me', { me: a })).state, 'none')
  w.broken = false; await w.ask('POST', '/api/request', { me: a }); await w.click('none'); assert.equal((await w.ask('GET', '/api/me', { me: a })).state, 'refused'); assert.equal((await w.ask('POST', '/api/request', { me: a })).error, 'refused_today')
  w.time += 86401e3; assert.equal((await w.ask('POST', '/api/request', { me: a })).state, 'waiting')
})
test('strangers get nothing', async () => {
  const w = world(), u = await w.user('Свой')
  assert.equal((await w.ask('GET', '/api/me')).status, 401); assert.equal((await w.ask('GET', '/api/me', { me: { id: u.id, key: 'x'.repeat(43) } })).status, 401)
  assert.equal((await w.ask('POST', '/api/name', { me: u, body: '[]' })).status, 400); assert.equal((await w.ask('POST', '/api/name', { me: u, body: '{' })).status, 400); assert.equal((await w.ask('GET', '/api/__proto__')).status, 404)
  for (let i = 0; i < 5; i++) await w.ask('POST', '/api/register', { body: { name: 'Много ' + 'абвгд'[i] }, ip: '9.9.9.9' }); assert.equal((await w.ask('POST', '/api/register', { body: { name: 'Ещё один' }, ip: '9.9.9.9' })).status, 429)
})
