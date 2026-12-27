import test from 'node:test'
import assert from 'node:assert/strict'
import { createHash } from 'node:crypto'
import { app } from '../lib/app.js'
import { platforms } from '../lib/login.js'
import { memory } from '../lib/redis.js'

const ENV = { GOOGLE_ID: 'g-id', GOOGLE_SECRET: 'g-secret', GITHUB_ID: 'h-id', GITHUB_SECRET: 'h-secret' }
const jwt = o => `x.${Buffer.from(JSON.stringify(o)).toString('base64url')}.y`
function world() {
  const w = { time: Date.parse('2026-12-26T12:00:00Z'), sent: [], n: 0, google: { aud: 'g-id', iss: 'https://accounts.google.com', sub: '77', name: 'Айгерим' }, asked: [] }
  const get = async (url, o) => {
    w.asked.push([url, o]); const json = v => ({ ok: true, status: 200, json: async () => v })
    if (url.includes('oauth2.googleapis')) return json({ id_token: jwt(w.google) })
    if (url.includes('access_token')) return json(w.bad ? { error: 'bad_verification_code' } : { access_token: 'gho' })
    return json({ id: 5, login: 'octo' })
  }
  let hook = '', word = ''
  const say = Object.assign(async (method, p = {}) => { if (method === 'getMe') return { username: 'test_bot' }; if (method === 'getWebhookInfo') return { url: hook }; if (method === 'setWebhook') { hook = p.url; word = p.secret_token } if (method === 'sendMessage') w.sent.push(p); return true }, { id: 'one' })
  const go = app({ store: memory(() => w.time), mail: async () => {}, say, ways: platforms(ENV, get), secret: 'secret-of-the-test', ownerKey: 'a-very-long-owner-key-1234', site: 'https://site.example', now: () => w.time })
  w.wake = go.wake
  w.raw = (method, url, { body = {}, me, headers = {} } = {}) => go({ method, url, headers: { 'content-type': 'application/json', ...(me && { authorization: `Bearer ${me.id}.${me.key}` }), ...headers }, body, ip: `ip${w.n++}` })
  w.ask = async (...a) => { const r = await w.raw(...a); return { status: r.status, ...JSON.parse(r.body) } }
  w.start = (way, me) => w.ask('POST', '/api/login', { body: { way }, me })
  w.bot = async (login, id = 9, first_name = 'Акежан') => { w.sent = []; await w.ask('POST', '/api/telegram', { headers: { 'x-telegram-bot-api-secret-token': word }, body: { message: { message_id: 1, chat: { id, type: 'private' }, from: { id, first_name }, text: `/start login_${login}` } } }); return /AkeHook: (\d{6})/.exec(w.sent[0]?.text)?.[1] }
  w.web = async (way, login) => { const r = await w.raw('GET', `/auth/${way}?state=${login}&code=abc`); return /href="akehook:\/\/auth\?login=[\w-]+&(?:amp|#38);code=([\w-]+)"/.exec(r.body)?.[1] }
  w.finish = (l, code, more = {}, me) => w.ask('POST', '/api/finish', { body: { login: l.login, secret: l.secret, code, ...more }, me })
  return w
}

test('Telegram: a new user, and the same one on another phone with the badge', async () => {
  const w = world(); await w.wake(); assert.deepEqual((await w.ask('GET', '/api/ways')).ways, ['telegram', 'google', 'github'])
  const l = await w.start('telegram'); assert.equal(l.url, `https://t.me/test_bot?start=login_${l.login}`); assert.ok(l.url.split('=')[1].length <= 64)
  assert.equal((await w.finish(l, '1')).error, 'not_yet')
  const code = await w.bot(l.login); assert.match(code, /^\d{6}$/); assert.equal(await w.bot(l.login, 10), undefined, 'one person for one link')
  assert.deepEqual(await w.finish(l, code), { status: 200, fresh: true, name: 'Акежан' })
  assert.equal((await w.finish(l, code, { name: '!' })).error, 'bad_name')
  const u = await w.finish(l, code, { name: 'Акежан' }); assert.ok(u.key); assert.deepEqual(u.links, { telegram: 'Акежан' }); assert.equal((await w.finish(l, code)).error, 'login_is_over')
  assert.equal((await w.ask('POST', '/api/author', { me: u, body: { key: 'a-very-long-owner-key-1234' } })).badge, 'author')
  const l2 = await w.start('telegram'), v = await w.finish(l2, await w.bot(l2.login)); assert.deepEqual([v.id, v.badge], [u.id, 'author']); assert.notEqual(v.key, u.key)
  for (const me of [u, v]) assert.equal((await w.ask('GET', '/api/me', { me })).name, 'Акежан')
  // One phone leaves, the other stays.
  assert.equal((await w.ask('POST', '/api/leave', { me: v })).status, 200); assert.equal((await w.ask('GET', '/api/me', { me: v })).status, 401); assert.equal((await w.ask('GET', '/api/me', { me: u })).status, 200)
})
test('a code alone, a secret alone and guessing lead nowhere', async () => {
  const w = world(); await w.wake(); const l = await w.start('telegram'), code = await w.bot(l.login), wrong = code === '000000' ? '111111' : '000000'
  assert.equal((await w.finish({ ...l, secret: 'x' }, code)).error, 'login_is_over')
  for (let i = 0; i < 5; i++) assert.equal((await w.finish(l, wrong)).error, 'wrong_code')
  assert.equal((await w.finish(l, code)).error, 'login_is_over')
  const late = await w.start('telegram'), c = await w.bot(late.login); w.time += 601e3; assert.equal((await w.finish(late, c)).error, 'login_is_over'); assert.equal(await w.bot(late.login), undefined)
})
test('Google and GitHub: added to a user, back with either, never to two', async () => {
  const w = world(), u = await w.ask('POST', '/api/register', { body: { name: 'Айгерим' } })
  assert.equal((await w.ask('POST', '/api/leave', { me: u })).error, 'no_way_back')
  const l = await w.start('google', u), q = new URL(l.url).searchParams; assert.deepEqual([q.get('redirect_uri'), q.get('state'), q.get('scope')], ['https://site.example/auth/google', l.login, 'openid profile'])
  const code = await w.web('google', l.login); assert.ok(code)
  const sent = new URLSearchParams(w.asked[0][1].body); assert.equal(createHash('sha256').update(sent.get('code_verifier')).digest('base64url'), q.get('code_challenge'))
  assert.equal(await w.web('google', l.login), undefined, 'once only')
  assert.equal((await w.finish(l, code)).error, 'who_are_you'); assert.deepEqual((await w.finish(l, code, {}, u)).links, { google: 'Айгерим' })
  const h = await w.start('github', u); assert.deepEqual((await w.finish(h, await w.web('github', h.login), {}, u)).links, { google: 'Айгерим', github: 'octo' })
  const b = await w.start('github'); assert.equal((await w.finish(b, await w.web('github', b.login))).id, u.id)
  const o = await w.ask('POST', '/api/register', { body: { name: 'Другой' } }), t = await w.start('google', o); assert.equal((await w.finish(t, await w.web('google', t.login), {}, o)).error, 'linked_elsewhere')
  assert.deepEqual((await w.ask('POST', '/api/unlink', { me: u, body: { way: 'google' } })).links, { github: 'octo' })
  const again = await w.start('google', o); assert.deepEqual((await w.finish(again, await w.web('google', again.login), {}, o)).links, { google: 'Айгерим' })
})
test('a token for another site and a refusal sign nobody in', async () => {
  const w = world(), say = console.error; console.error = () => {}
  try {
    w.google.aud = 'other'; const l = await w.start('google'); assert.equal((await w.raw('GET', `/auth/google?state=${l.login}&code=a`)).status, 400)
    w.bad = true; const h = await w.start('github'); assert.equal(await w.web('github', h.login), undefined); assert.equal(await w.web('google', h.login), undefined)
    assert.equal((await w.start('myspace')).error, 'no_such_way'); assert.deepEqual(Object.keys(platforms({ GOOGLE_ID: 'x' })), [])
  } finally { console.error = say }
})
test('an old phone goes when there are more than five new ones', async () => {
  const w = world(); await w.wake(); const l = await w.start('telegram'), first = await w.finish(l, await w.bot(l.login), { name: 'Много' }); const all = []
  for (let i = 0; i < 6; i++) { const x = await w.start('telegram'); all.push(await w.finish(x, await w.bot(x.login))) }
  const seen = await Promise.all([first, ...all].map(async me => (await w.ask('GET', '/api/me', { me })).status)); assert.deepEqual(seen, [200, 401, 200, 200, 200, 200, 200])
})
test('achievements grow, the song is the last one, and strangers see neither', async () => {
  const w = world(), u = await w.ask('POST', '/api/register', { body: { name: 'Меломан' } }), put = body => w.ask('POST', '/api/profile', { me: u, body })
  assert.deepEqual((await put({ awards: [3, 1, 3, -1, 'x', 5000] })).awards, [1, 3])
  const r = await put({ awards: [2], track: { id: 'yt_1', title: ' Песня\n1 ', artist: 'Кто-то', art: 'javascript:1' } }); assert.deepEqual([r.awards, r.track], [[1, 2, 3], { id: 'yt_1', title: 'Песня 1', artist: 'Кто-то', art: null }])
  assert.equal((await put({ track: {} })).error, 'bad_request'); assert.deepEqual((await w.ask('GET', '/api/me', { me: u })).awards, [1, 2, 3])
  const a = await w.ask('POST', '/api/register', { body: { name: 'Автор' } }); await w.ask('POST', '/api/author', { me: a, body: { key: 'a-very-long-owner-key-1234' } })
  const seen = await w.ask('GET', '/api/find?name=' + encodeURIComponent('Меломан'), { me: a }); assert.equal(seen.id, u.id); assert.ok(!('links' in seen) && !('track' in seen) && !('awards' in seen))
  assert.equal((await put({ track: null })).track, null)
})
