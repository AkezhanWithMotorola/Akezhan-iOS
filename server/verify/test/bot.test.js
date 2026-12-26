import test from 'node:test'
import assert from 'node:assert/strict'
import { app } from '../lib/app.js'
import { telegram } from '../lib/bot.js'
import { memory } from '../lib/redis.js'

const KEY = 'a-very-long-owner-key-1234'

function world({ hook = '', key = KEY, store = memory() } = {}) {
  const w = { calls: [], blocked: new Set(), word: null, hook, n: 0 }
  const say = Object.assign(async (method, p = {}) => {
    if (w.down) throw new Error('telegram: down')
    if (w.blocked.has(p.chat_id)) throw Object.assign(new Error('telegram: blocked'), { status: 403 })
    w.calls.push({ method, ...p })
    if (method === 'getMe') return { username: 'test_bot' }
    if (method === 'getWebhookInfo') return { url: w.hook }
    if (method === 'setWebhook') { w.hook = p.url; w.word = p.secret_token }
    return true
  }, { id: 'one' })
  const go = app({ store, mail: async () => { throw new Error('no mail') }, say, secret: 'secret-of-the-test', ownerKey: key, ownerMail: 'o@example.com', site: 'https://site.example' })
  w.wake = go.wake
  w.ask = async (method, url, { body = {}, me, headers = {}, ip = `ip${w.n++}` } = {}) => { const r = await go({ method, url, headers: { 'content-type': 'application/json', ...(me && { authorization: `Bearer ${me.id}.${me.key}` }), ...headers }, body, ip }); return { status: r.status, ...JSON.parse(r.body) } }
  w.update = (body, word = w.word) => w.ask('POST', '/api/telegram', { body, headers: word ? { 'x-telegram-bot-api-secret-token': word } : {} })
  w.write = async (id, text, type = 'private') => { w.calls = []; await w.update({ message: { message_id: 7, chat: { id, type }, from: { id }, text } }); return w.calls }
  w.press = async (id, data, chat = id) => { w.calls = []; await w.update({ callback_query: { id: 'q', from: { id }, data, message: { message_id: 9, chat: { id: chat } } } }); return w.calls }
  w.wait = async name => { const u = await w.ask('POST', '/api/register', { body: { name } }); w.calls = []; return { ...u, asked: await w.ask('POST', '/api/request', { me: u }) } }
  w.me = u => w.ask('GET', '/api/me', { me: u })
  return w
}
const data = c => c.reply_markup.inline_keyboard.flat().map(b => b.callback_data ?? b.url)

test('the author comes in with the key, gets a request and gives a badge', async () => {
  const w = world(); await w.wake(); assert.equal(w.hook, 'https://site.example/api/telegram')
  assert.match((await w.write(1, '/start'))[0].text, /Пришли ключ автора/)
  assert.match((await w.write(1, 'не тот ключ'))[0].text, /не подходит/)
  const came = await w.write(1, KEY); assert.deepEqual([came[0].method, came[0].message_id], ['deleteMessage', 7]); assert.match(came[1].text, /Готово/)
  const u = await w.wait('Айгерим <b>'); assert.deepEqual([u.asked.told, u.asked.mailed], [true, false])
  const card = w.calls[0]; assert.equal(card.chat_id, 1); assert.match(card.text, /Айгерим <b>/); assert.equal(card.parse_mode, undefined)
  assert.ok(data(card).every(d => d.startsWith('https://site.example/review?') || Buffer.byteLength(d) <= 64)); assert.ok(data(card).includes(`q:check:${u.id}`))
  const done = await w.press(1, `q:check:${u.id}`); assert.equal(done[0].method, 'editMessageText'); assert.match(done[0].text, /Выдан бейдж: Галочка/)
  assert.deepEqual([(await w.me(u)).badge, (await w.me(u)).note], ['check', 'Верифицировано с помощью автора проекта'])
})

test('strangers can do nothing', async () => {
  const w = world(); await w.wake(); const u = await w.wait('Гость'); assert.equal(u.asked.told, false)
  assert.equal((await w.update({ message: {} }, 'x')).status, 403); assert.equal((await w.update({ message: {} }, null)).status, 403)
  assert.match((await w.press(2, `q:check:${u.id}`))[0].text, /только автор/); assert.equal((await w.me(u)).badge, null)
  assert.match((await w.write(2, '/requests'))[0].text, /Пришли ключ/)
  for (let i = 0; i < 5; i++) await w.write(2, 'guess' + i)
  assert.match((await w.write(2, KEY))[0].text, /Слишком много/)
  assert.deepEqual(await w.write(3, KEY, 'group'), [])
  await w.write(1, KEY); assert.match((await w.press(1, `q:check:${u.id}`, -5))[0].text, /только автор/)
})

test('an old card does not touch who was decided on elsewhere', async () => {
  const w = world(); await w.wake(); await w.write(1, KEY); const u = await w.wait('Первый')
  await w.press(1, `q:beta:${u.id}`); const again = await w.press(1, `q:none:${u.id}`)
  assert.match(again[0].text, /уже не ждёт/); assert.equal((await w.me(u)).badge, 'beta')
  const v = await w.wait('Второй'); await w.ask('POST', '/api/withdraw', { me: v }); await w.press(1, `q:check:${v.id}`); assert.equal((await w.me(v)).badge, null)
  assert.match((await w.press(1, `q:author:${u.id}`))[0].text, /уже не ждёт/); assert.match((await w.press(1, 'q:check:nobody'))[0].text, /нет/)
  await w.ask('POST', '/api/request', { me: v }); assert.match((await w.press(1, `q:author:${v.id}`))[0].text, /Не получилось/); assert.equal((await w.me(v)).badge, null)
})

test('the queue, finding somebody, taking a badge away, leaving', async () => {
  const w = world(); await w.wake(); await w.write(1, KEY); assert.match((await w.write(1, '/requests'))[0].text, /никто не ждёт/)
  const u = await w.wait('Один'); await w.wait('Два'); assert.deepEqual((await w.write(1, '/requests')).map(c => /В очереди: (\d)/.exec(c.text)[1]), ['1', '2'])
  const found = (await w.write(1, '/user один'))[0]; assert.match(found.text, /ждёт в очереди/); await w.press(1, `u:coauthor:${u.id}`); assert.equal((await w.me(u)).badge, 'coauthor')
  assert.ok(data((await w.write(1, '/user Один'))[0]).includes(`u:none:${u.id}`)); await w.press(1, `u:none:${u.id}`); assert.equal((await w.me(u)).badge, null)
  assert.match((await w.write(1, '/user Никто'))[0].text, /нет/); await w.write(1, '/stop'); assert.equal((await w.wait('Три')).asked.told, false)
})

test('a request stands when Telegram is down, and who blocked the bot is forgotten', async () => {
  const w = world(); await w.wake(); await w.write(1, KEY); await w.write(2, KEY); w.down = true
  assert.deepEqual([(await w.wait('Один')).asked.state], ['waiting']); w.down = false; w.blocked.add(1)
  assert.equal((await w.wait('Два')).asked.told, true); w.blocked.clear(); await w.wait('Три'); assert.deepEqual(w.calls.map(c => c.chat_id), [2])
})

test('the hook is set once, a bot of somebody else is left alone, a new key sends everybody out', async () => {
  const store = memory(), w = world({ store }); await Promise.all([w.wake(), w.wake()]); assert.equal(w.calls.filter(c => c.method === 'setWebhook').length, 1); await w.write(1, KEY); w.calls = []; await w.wake(); assert.deepEqual(w.calls, [])
  const other = world({ hook: 'https://else.example/x' }); await assert.rejects(other.wake(), /somebody else/); assert.equal(other.hook, 'https://else.example/x')
  const short = world({ key: 'short' }); await short.wake(); assert.match((await short.write(1, 'short'))[0].text, /короче 16/)
  const next = world({ store, key: 'another-long-owner-key-5678' }); next.word = w.word; assert.match((await next.write(1, '/requests'))[0].text, /Пришли ключ/)
})

test('an error of Telegram does not tell the token', async t => {
  const say = telegram('123:secret-token')
  t.mock.method(globalThis, 'fetch', async () => { throw new TypeError('fetch failed https://api.telegram.org/bot123:secret-token/x') })
  await assert.rejects(say('getMe'), e => !`${e.stack}${say.id}`.includes('secret-token'))
  t.mock.method(globalThis, 'fetch', async () => new Response(JSON.stringify({ ok: false, description: 'Unauthorized' }), { status: 401 }))
  await assert.rejects(say('getMe'), e => e.status === 401 && e.message === 'telegram: getMe 401 Unauthorized')
})
