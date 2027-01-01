import { kept } from './file.js'
import net from 'node:net'
import tls from 'node:tls'
import { redis } from './redis.js'

const END = '\r\n'

/** One answer in the protocol of Redis, read from [b] at [at]: [value, where the next one begins], or null while a part is missing. */
export const parse = (b, at = 0) => {
  const end = b.indexOf(END, at)
  if (end < 0) return null
  const kind = String.fromCharCode(b[at]), line = b.toString('utf8', at + 1, end), next = end + 2
  if (kind === '+') return [line, next]
  if (kind === '-') return [new Error(`storage: ${line}`), next]
  if (kind === ':') return [Number(line), next]
  const n = Number(line)
  if (kind === '$') {
    if (n < 0) return [null, next]
    return b.length < next + n + 2 ? null : [b.toString('utf8', next, next + n), next + n + 2]
  }
  if (kind !== '*') throw new Error('storage: not Redis')
  if (n < 0) return [null, next]
  const all = []
  let i = next
  while (all.length < n) {
    const one = parse(b, i)
    if (!one) return null
    all.push(one[0])
    i = one[1]
  }
  return [all, i]
}

const words = command => {
  const parts = [Buffer.from(`*${command.length}${END}`)]
  for (const w of command) {
    const v = Buffer.from(String(w))
    parts.push(Buffer.from(`$${v.length}${END}`), v, Buffer.from(END))
  }
  return Buffer.concat(parts)
}

/** Any Redis by its address, redis://user:password@host:port (in Vercel: Storage, then "Redis"). One line stays open between requests. */
export const wire = (address, { wait = 8000, sleep = 5000 } = {}) => {
  const at = new URL(address), host = at.hostname, port = Number(at.port || 6379)
  let line = null

  const open = () => {
    const socket = at.protocol === 'rediss:' ? tls.connect({ host, port, servername: host }) : net.connect({ host, port })
    const me = { socket, waits: [], used: Date.now() }
    let got = Buffer.alloc(0)
    me.over = e => {
      if (line === me) line = null
      socket.destroy()
      for (const w of me.waits.splice(0)) w.no(e)
    }
    socket.setNoDelay(true)
    socket.on('data', d => {
      got = Buffer.concat([got, d])
      try {
        while (me.waits.length) {
          const one = parse(got)
          if (!one) break
          got = got.subarray(one[1])
          const w = me.waits.shift()
          if (one[0] instanceof Error) w.no(one[0])
          else w.yes(one[0])
        }
      } catch (e) { me.over(e) }
    })
    socket.on('error', e => me.over(new Error(`storage: ${e.code || 'no line'}`)))
    socket.on('close', () => me.over(new Error('storage: closed')))
    me.say = command => new Promise((yes, no) => {
      const clock = setTimeout(() => me.over(new Error('storage: too slow')), wait)
      me.waits.push({ yes: v => { clearTimeout(clock); yes(v) }, no: e => { clearTimeout(clock); no(e) } })
      socket.write(words(command))
    })
    me.ready = (async () => {
      const db = at.pathname.slice(1)
      if (at.password) await me.say(['AUTH', decodeURIComponent(at.username) || 'default', decodeURIComponent(at.password)])
      if (db && db !== '0') await me.say(['SELECT', db])
    })()
    me.ready.catch(me.over)
    return me
  }

  const ask = async (...command) => {
    // A line that slept together with the function may be dead. It is tried before the command goes out, so that nothing is done twice.
    if (line && Date.now() - line.used > sleep) {
      const old = line
      try { await old.ready; await old.say(['PING']) } catch { if (line === old) line = null }
    }
    line ??= open()
    const now = line
    now.used = Date.now()
    await now.ready
    return now.say(command)
  }
  ask.close = () => line?.over(new Error('storage: closed'))
  return ask
}

/** The store named by the settings: Upstash when it is there, otherwise any Redis. Vercel puts a prefix of one's choice before REDIS_URL. */
export const stored = env => {
  if (env.STORE_FILE) return kept(env.STORE_FILE)
  const url = env.KV_REST_API_URL || env.UPSTASH_REDIS_REST_URL, token = env.KV_REST_API_TOKEN || env.UPSTASH_REDIS_REST_TOKEN
  if (url && token) return redis(url, token)
  const other = Object.keys(env).sort().find(k => /(^|_)REDIS_URL$/.test(k) && /^rediss?:/.test(env[k]))
  return other ? wire(env[other]) : redis()
}
