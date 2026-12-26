import test from 'node:test'
import assert from 'node:assert/strict'
import net from 'node:net'
import { memory } from '../lib/redis.js'
import { parse, stored, wire } from '../lib/wire.js'

/** A small Redis for one test (REDIS_TEST names a real one instead). Its answers come in pieces, as they may on the net. */
const server = async (t, password) => {
  const store = memory(), lines = new Set()
  const say = v => (v === null ? '$-1\r\n' : typeof v === 'number' ? `:${v}\r\n` : Array.isArray(v) ? `*${v.length}\r\n${v.map(say).join('')}` : `$${Buffer.byteLength(v)}\r\n${v}\r\n`)
  const s = net.createServer(c => {
    lines.add(c); c.on('error', () => {}); c.on('close', () => lines.delete(c))
    let got = Buffer.alloc(0), open = !password, turn = Promise.resolve()
    const answer = async ([name, ...rest]) => {
      if (name === 'AUTH') { open = rest[1] === password; return open ? '+OK\r\n' : '-WRONGPASS no\r\n' }
      if (!open) return '-NOAUTH first\r\n'
      if (name === 'PING') return '+PONG\r\n'
      return say(await store(name, ...rest.map(x => (/^-?\d+$/.test(x) ? Number(x) : x))))
    }
    c.on('data', d => {
      got = Buffer.concat([got, d])
      for (let one; (one = parse(got)); ) {
        got = got.subarray(one[1])
        turn = turn.then(async () => { const b = Buffer.from(await answer(one[0])); c.write(b.subarray(0, 3)); await new Promise(r => setTimeout(r, 2)); c.write(b.subarray(3)) })
      }
    })
  })
  await new Promise(r => s.listen(0, '127.0.0.1', r))
  t.after(() => { for (const c of lines) c.destroy(); s.close() })
  return { port: s.address().port, cut: () => { for (const c of lines) c.destroy() } }
}

test('another Redis says what the store of the tests says', async t => {
  const ask = wire(process.env.REDIS_TEST || `redis://default:p%40ss@127.0.0.1:${(await server(t, 'p@ss')).port}`), same = memory()
  t.after(() => ask.close())
  const k = `t${Date.now()}:`
  for (const c of [['GET', 'a'], ['SET', 'a', 'Айгерим 👑\r\n'], ['GET', 'a'], ['SET', 'a', 'b', 'NX'], ['SET', 'c', '1', 'NX'], ['INCR', 'n'], ['INCR', 'n'], ['EXPIRE', 'n', 60],
    ['ZRANGE', 'q', 0, 49], ['ZADD', 'q', 1798297593476, 'x'], ['ZADD', 'q', 1798297593475, 'y'], ['ZRANK', 'q', 'x'], ['ZRANK', 'q', 'z'], ['ZCARD', 'q'], ['ZRANGE', 'q', 0, 49], ['ZREM', 'q', 'y'], ['ZRANGE', 'q', 0, 49],
    ['DEL', 'a'], ['DEL', 'a'], ['DEL', 'c'], ['DEL', 'n'], ['DEL', 'q']]) {
    const [name, key, ...rest] = c
    assert.deepEqual(await ask(name, k + key, ...rest), await same(name, k + key, ...rest), c.join(' '))
  }
  const many = await Promise.all(Array.from({ length: 20 }, () => ask('INCR', `${k}m`)))
  assert.deepEqual(many, Array.from({ length: 20 }, (_, i) => i + 1)); await ask('DEL', `${k}m`)
})

test('a line that died in its sleep is opened anew', async t => {
  const s = await server(t), ask = wire(`redis://127.0.0.1:${s.port}`, { sleep: -1 })
  t.after(() => ask.close())
  await ask('SET', 'a', 'b'); s.cut(); await new Promise(r => setTimeout(r, 30))
  assert.equal(await ask('GET', 'a'), 'b')
})

test('a wrong password and a missing server are errors, not silence', async t => {
  const s = await server(t, 'right')
  await assert.rejects(wire(`redis://default:wrong@127.0.0.1:${s.port}`)('GET', 'a'), /WRONGPASS/)
  await assert.rejects(wire('redis://127.0.0.1:1')('GET', 'a'), /storage: ECONNREFUSED/)
  await assert.rejects(stored({})('GET', 'a'), /no storage/)
})

test('the settings name the store', async t => {
  const s = await server(t), ask = stored({ VERIFYING_REDIS_URL: `redis://127.0.0.1:${s.port}`, OTHER_URL: 'https://x' })
  t.after(() => ask.close())
  assert.equal(await ask('SET', 'a', '1'), 'OK')
})

test('a mail that is refused says why, without the key', async t => {
  const { resend } = await import('../lib/mail.js')
  t.mock.method(globalThis, 'fetch', async () => new Response(JSON.stringify({ name: 'validation_error', message: 'only to me@example.com' }), { status: 401 }))
  await assert.rejects(resend('my-own-key', 'a')({}), e => /mail: 401 validation_error \(RESEND/.test(e.message) && !/my-own-key|example/.test(e.message))
  await assert.rejects(resend(`re_${'a'.repeat(30)}`, 'a')({}), e => e.message === 'mail: 401 validation_error')
})
