import { createHash, createHmac, randomBytes, timingSafeEqual } from 'node:crypto'
import { BADGES, NOTE, name as named, twin } from './words.js'
import { requestMail } from './mail.js'
import { page, message, goBack } from './page.js'
import { bot as robot } from './bot.js'
import { logins } from './login.js'

const DAY = 86400, LINK_DAYS = 7
const sha = s => createHash('sha256').update(String(s)).digest('hex')
const same = (a, b) => { const x = Buffer.from(sha(a)), y = Buffer.from(sha(b)); return timingSafeEqual(x, y) }
class No extends Error { constructor(status, code) { super(code); this.status = status; this.code = code } }

/**
 * Verification for AkeHook. A user is a name and a secret which the app has made up on the phone; there are no passwords and no addresses of users.
 * In the store: user:<id>, name:<name> (whose it is), queue (who waits, by time).
 */
export const app = ({ store, mail, secret, ownerKey, ownerMail, site, say, ways = {}, now = Date.now }) => {
  const read = async id => (/^[a-z0-9]{12}$/.test(id ?? '') ? JSON.parse((await store('GET', `user:${id}`)) ?? 'null') : null)
  const write = u => store('SET', `user:${u.id}`, JSON.stringify(u))
  const limit = async (what, who, most, seconds) => {
    const key = `limit:${what}:${sha(who).slice(0, 24)}`; const n = await store('INCR', key)
    if (n === 1) await store('EXPIRE', key, seconds)
    if (n > most) throw new No(429, 'slow_down')
  }
  /** One person's tries. Behind the other address of the site ([door]) everybody comes from one place, so its word is taken for who it is, and [all] of them are counted, too: anybody can claim to be the door. */
  const near = async (what, req, most, all) => {
    await limit(what, req.via ? `${req.via}|${req.ip}` : req.ip, most, DAY)
    if (req.via) await limit(`${what}:door`, req.via, all, DAY)
  }
  const sign = (id, until) => createHmac('sha256', secret).update(`review:${id}:${until}`).digest('base64url')
  const link = id => { const until = Math.floor(now() / 1000) + LINK_DAYS * DAY; return `${site}/review?u=${id}&e=${until}&s=${sign(id, until)}` }
  const signed = q => { const id = q.get('u'), until = Number(q.get('e')); return secret && id && until > now() / 1000 && same(q.get('s') ?? '', sign(id, until)) ? id : null }

  const who = async req => {
    const m = /^Bearer ([a-z0-9]{12})\.([\w-]{40,64})$/.exec(req.headers.authorization ?? ''); const u = m && (await read(m[1]))
    const key = m && sha(m[2])
    if (!u || ![u.key, ...(u.keys ?? [])].some(k => k && same(key, k))) throw new No(401, 'who_are_you')
    req.key = key; return u
  }
  const shown = async u => {
    const place = u.state === 'waiting' ? await store('ZRANK', 'queue', u.id) : null
    return { id: u.id, name: u.name, badge: u.badge ?? null, note: u.note ?? null, state: u.badge ? 'done' : u.state ?? 'none', asked: u.asked ?? null, place: place === null ? null : place + 1, waiting: place === null ? null : await store('ZCARD', 'queue') }
  }
  /** What only the user themselves sees: the platforms, and what comes back with them on another phone. */
  const own = async u => ({ ...(await shown(u)), links: Object.fromEntries(Object.entries(u.links ?? {}).map(([w, l]) => [w, l.name])), awards: u.awards ?? [], track: u.track ?? null })
  const line = (s, most) => String(s ?? '').replace(/[\p{C}\s]+/gu, ' ').trim().slice(0, most)
  const power = u => (u.badge === 'author' ? 'author' : u.badge === 'coauthor' ? 'coauthor' : null)

  /** @param by "author" or "coauthor". @param badge one of [BADGES], or "none": the request is refused, or the badge is taken away. */
  const decide = async (id, badge, by) => {
    const u = await read(id)
    if (!u) throw new No(404, 'no_such_user')
    if (u.badge === 'author') throw new No(403, 'not_yours')
    if (badge !== 'none' && !BADGES[badge]?.by.includes(by)) throw new No(403, 'not_yours')
    // What the author has given is out of reach for a coauthor, and somebody with a badge is not in the queue.
    if (by === 'coauthor' && (u.badge || u.state !== 'waiting')) throw new No(409, 'already_done')
    if (badge === 'none') { u.badge = null; u.note = null; u.state = 'refused'; u.refused = now() } else { u.badge = badge; u.note = NOTE[by]; u.state = 'done' }
    await write(u); await store('ZREM', 'queue', u.id)
    return u
  }

  const enter = async wish => {
    const name = named(wish); if (!name) throw new No(400, 'bad_name')
    const id = [...randomBytes(12)].map(b => 'abcdefghijkmnpqrstuvwxyz23456789'[b % 32]).join(''), key = randomBytes(32).toString('base64url')
    if (!(await store('SET', `name:${twin(name)}`, id, 'NX'))) throw new No(409, 'name_taken')
    const user = { id, name, key: sha(key), made: now(), state: 'none' }; await write(user)
    return { user, key }
  }
  const login = logins({ store, read, write, limit, near, No, same, secret, site, ways, say })
  const maybe = async req => (req.headers.authorization ? who(req) : null)

  const bot = say && robot({ login, say, store, read, decide, limit, link, ownerKey, same, secret, site })

  const doors = {
    async 'POST /api/register'(req) {
      if (!named(req.data.name)) throw new No(400, 'bad_name')
      await near('register', req, 5, 200)
      const { user, key } = await enter(req.data.name)
      return { ...(await own(user)), key }
    },
    async 'GET /api/ways'() { return { ways: login.offered() } },
    /** With the key of a user the platform is added to them, without one it signs in. */
    async 'POST /api/login'(req) { return login.start(req, await maybe(req)) },
    async 'POST /api/finish'(req) {
      if (req.data.name !== undefined && !named(req.data.name)) throw new No(400, 'bad_name')
      const r = await login.finish(req, await maybe(req), async name => { await near('register', req, 5, 200); return enter(name) })
      return r.user ? { ...(await own(r.user)), ...(r.key && { key: r.key }) } : r
    },
    async 'POST /api/unlink'(req) { const u = await who(req); await login.part(u, req.data.way); return own(u) },
    async 'POST /api/leave'(req) { const u = await who(req); await login.leave(u, req.key); return {} },
    async 'GET /api/me'(req) { return own(await who(req)) },
    async 'POST /api/name'(req) {
      const u = await who(req), name = named(req.data.name); if (!name) throw new No(400, 'bad_name')
      // The badge was given to a name which was looked at; only the author may be called as they like.
      if (u.badge && u.badge !== 'author' || u.state === 'waiting') throw new No(409, 'name_is_fixed')
      await limit('name', u.id, 5, DAY)
      if (twin(name) !== twin(u.name)) { if (!(await store('SET', `name:${twin(name)}`, u.id, 'NX'))) throw new No(409, 'name_taken'); await store('DEL', `name:${twin(u.name)}`) }
      u.name = name; await write(u); return own(u)
    },
    async 'POST /api/request'(req) {
      const u = await who(req)
      if (u.badge) throw new No(409, 'has_badge')
      if (u.state === 'waiting') return own(u)
      if (u.refused && now() - u.refused < DAY * 1000) throw new No(429, 'refused_today')
      await limit('request', u.id, 4, DAY); await near('requests', req, 8, 200)
      u.state = 'waiting'; u.asked = now(); await write(u); await store('ZADD', 'queue', u.asked, u.id)
      const out = await own(u)
      // The request stands also when neither the mail nor the message goes out: it is in the app of the author.
      const sure = async f => { try { return (await f()) !== false } catch (e) { console.error(String(e.message)); return false } }
      ;[out.mailed, out.told] = await Promise.all([sure(() => mail({ to: ownerMail, ...requestMail({ user: u, place: out.place, link: link(u.id) }) })), sure(async () => (bot ? bot.tell(u, out.place) : false))])
      return out
    },
    /** Achievements only grow; the favourite song of the profile is the last one, or none. */
    async 'POST /api/profile'(req) {
      const u = await who(req), { awards, track } = req.data; await limit('profile', u.id, 200, DAY)
      if (Array.isArray(awards)) u.awards = [...new Set([...(u.awards ?? []), ...awards.filter(n => Number.isInteger(n) && n > 0 && n < 1000)])].sort((a, b) => a - b).slice(0, 200)
      if (track === null) delete u.track
      else if (track && typeof track === 'object') {
        const t = { id: line(track.id, 80), title: line(track.title, 120), artist: line(track.artist, 120), art: /^https:\/\/[^\s"<>]{4,300}$/.test(track.art ?? '') ? track.art : null }
        if (!t.title) throw new No(400, 'bad_request')
        u.track = t
      }
      await write(u); return own(u)
    },
    async 'POST /api/withdraw'(req) {
      const u = await who(req); if (u.state === 'waiting') { u.state = 'none'; await write(u); await store('ZREM', 'queue', u.id) }
      return own(u)
    },
    async 'POST /api/author'(req) {
      const u = await who(req); await near('author', req, 5, 20)
      if (!ownerKey || ownerKey.length < 16 || !same(req.data.key ?? '', ownerKey)) throw new No(403, 'wrong_key')
      const before = await read(await store('GET', 'author'))
      if (before && before.id !== u.id) { before.badge = null; before.note = null; before.state = 'none'; await write(before) }
      u.badge = 'author'; u.note = null; u.state = 'done'; await write(u); await store('SET', 'author', u.id); await store('ZREM', 'queue', u.id)
      return own(u)
    },
    async 'GET /api/requests'(req) {
      const p = power(await who(req)); if (!p) throw new No(403, 'not_yours')
      const all = await Promise.all((await store('ZRANGE', 'queue', 0, 49)).map(read))
      return { may: ['none', ...Object.keys(BADGES).filter(b => BADGES[b].by.includes(p))], requests: all.filter(u => u?.state === 'waiting').map(u => ({ id: u.id, name: u.name, asked: u.asked })) }
    },
    async 'POST /api/decide'(req) {
      const me = await who(req), p = power(me); if (!p) throw new No(403, 'not_yours')
      await limit('decide', me.id, 200, DAY)
      return shown(await decide(req.data.id, req.data.badge, p))
    },
    /** For the author: somebody by name, to make them a coauthor without a request. */
    async 'GET /api/find'(req) {
      const me = await who(req); if (power(me) !== 'author') throw new No(403, 'not_yours')
      const n = named(req.query.get('name')); const u = n && (await read(await store('GET', `name:${twin(n)}`)))
      if (!u) throw new No(404, 'no_such_user')
      return shown(u)
    },
  }

  if (bot) doors['POST /api/telegram'] = async req => { if (!(await bot.hear(req.data, req.headers['x-telegram-bot-api-secret-token']))) throw new No(403, 'not_yours'); return {} }

  const came = async (way, req) => {
    let to = null; try { to = await login.came(way, req.query) } catch (e) { console.error(String(e.message)) }
    return to ? goBack(to) : message('Войти не получилось', 'Вернись в AkeHook и начни вход заново: ссылка живёт десять минут и подходит один раз.', 400)
  }
  const pages = {
    async 'GET /'() { return message('AkeHook', 'Здесь выдают бейджи. Заявку можно подать в приложении: Настройки → Верификация.') },
    async 'GET /auth/google'(req) { return came('google', req) },
    async 'GET /auth/github'(req) { return came('github', req) },
    // Mail programs open links to look at them: opening it changes nothing.
    async 'GET /review'(req) {
      const id = signed(req.query); if (!id) return message('Ссылка не подходит', 'Она устарела или скопирована не полностью. Заявка осталась в приложении автора.', 403)
      const u = await read(id); return u ? page(u, `${req.query}`) : message('Нет такого пользователя', '', 404)
    },
    async 'POST /review'(req) {
      const id = signed(req.query); if (!id) return message('Ссылка не подходит', '', 403)
      const badge = req.data.badge
      try { const u = await decide(id, badge, 'author'); return message(u.badge ? 'Готово' : 'Заявка отклонена', u.badge ? `${u.name}: ${BADGES[u.badge].title}. Метка уже на сервере, приложение покажет её само.` : `${u.name} сможет попросить снова через день.`) } catch (e) { if (e instanceof No) return message('Не получилось', 'Этому пользователю метку выдать нельзя.', e.status); throw e }
    },
  }

  const answer = async ({ method, url, headers, body, ip, via }) => {
    const at = new URL(url, 'https://x'), door = `${method} ${at.pathname.replace(/(.)\/$/, '$1')}`
    const json = (status, value) => ({ status, headers: { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' }, body: JSON.stringify(value) })
    try {
      let data = {}
      if (method === 'POST') {
        if (typeof body === 'string') { try { data = String(headers['content-type']).startsWith('application/x-www-form-urlencoded') ? Object.fromEntries(new URLSearchParams(body)) : JSON.parse(body || '{}') } catch { throw new No(400, 'bad_request') } } else data = body ?? {}
        if (typeof data !== 'object' || Array.isArray(data) || data === null) throw new No(400, 'bad_request')
      }
      const req = { headers, data, query: at.searchParams, ip: ip || 'nowhere', via }
      if (Object.hasOwn(pages, door)) return await pages[door](req)
      if (Object.hasOwn(doors, door)) return json(200, await doors[door](req))
      return json(404, { error: 'not_found' })
    } catch (e) {
      if (e instanceof No) return json(e.status, { error: e.code })
      console.error(String(e?.message)); return json(503, { error: 'not_ready' })
    }
  }
  return Object.assign(answer, { wake: async () => bot?.wake() })
}
