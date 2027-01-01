import { createHash, createHmac, randomBytes, randomInt } from 'node:crypto'

const LIVES = 600, TRIES = 5, KEYS = 5
const sha = s => createHash('sha256').update(String(s)).digest('hex')
const word = n => randomBytes(n).toString('base64url')
const clean = s => String(s ?? '').replace(/[\p{C}\p{Z}]+/gu, ' ').trim().slice(0, 48)

/** @param env GOOGLE_ID and GOOGLE_SECRET, GITHUB_ID and GITHUB_SECRET. Only what has both is offered. */
export const platforms = (env, get = fetch) => {
  const ask = async (name, url, o = {}) => {
    const r = await get(url, { ...o, headers: { accept: 'application/json', 'user-agent': 'AkeHook', ...o.headers }, signal: AbortSignal.timeout(8000) })
    const said = await r.json().catch(() => null)
    // The answer may hold a token: only the name and the number go into the log.
    if (!r.ok || !said || said.error) throw new Error(`${name}: ${r.status}`)
    return said
  }
  const form = o => ({ method: 'POST', headers: { 'content-type': 'application/x-www-form-urlencoded' }, body: new URLSearchParams(o).toString() })
  const all = {}
  if (env.GOOGLE_ID && env.GOOGLE_SECRET) all.google = {
    url: q => `https://accounts.google.com/o/oauth2/v2/auth?${new URLSearchParams({ client_id: env.GOOGLE_ID, response_type: 'code', scope: 'openid profile', prompt: 'select_account', ...q })}`,
    async who({ code, redirect_uri, code_verifier }) {
      const t = await ask('google', 'https://oauth2.googleapis.com/token', form({ client_id: env.GOOGLE_ID, client_secret: env.GOOGLE_SECRET, grant_type: 'authorization_code', code, redirect_uri, code_verifier }))
      // It comes straight from Google over HTTPS; that it is meant for this site is still looked at.
      const me = JSON.parse(Buffer.from(String(t.id_token).split('.')[1] ?? '', 'base64url').toString())
      if (me.aud !== env.GOOGLE_ID || !['https://accounts.google.com', 'accounts.google.com'].includes(me.iss) || !me.sub) throw new Error('google: not for this site')
      return { sub: String(me.sub), name: clean(me.name) }
    },
  }
  if (env.GITHUB_ID && env.GITHUB_SECRET) all.github = {
    url: q => `https://github.com/login/oauth/authorize?${new URLSearchParams({ client_id: env.GITHUB_ID, allow_signup: 'true', ...q })}`,
    async who({ code, redirect_uri, code_verifier }) {
      const t = await ask('github', 'https://github.com/login/oauth/access_token', form({ client_id: env.GITHUB_ID, client_secret: env.GITHUB_SECRET, code, redirect_uri, code_verifier }))
      const me = await ask('github', 'https://api.github.com/user', { headers: { authorization: `Bearer ${t.access_token}` } })
      if (!Number.isInteger(me.id)) throw new Error('github: nobody')
      return { sub: String(me.id), name: clean(me.login) }
    },
  }
  return all
}

/**
 * Signing in with a platform. The app starts and gets a secret which never leaves it; the platform says who it is; a code goes back to the phone on which that was confirmed.
 * Both are needed at the end, so a link sent to somebody else signs nobody in. In the store: login:<id> for ten minutes, link:<platform>:<number there> (whose it is).
 */
export const logins = ({ store, read, write, limit, near, No, same, secret, site, ways, say }) => {
  const get = async id => (/^[\w-]{22}$/.test(id ?? '') ? JSON.parse((await store('GET', `login:${id}`)) ?? 'null') : null)
  const put = (id, l) => store('SET', `login:${id}`, JSON.stringify(l), 'EX', LIVES)
  const proof = id => createHmac('sha256', secret).update(`pkce:${id}`).digest('base64url')
  const back = way => `${site}/auth/${way}`
  let name = null
  const botName = async () => (name ??= (await say('getMe')).username)
  const offered = () => [...(say ? ['telegram'] : []), ...Object.keys(ways)]
  const linkOf = (way, sub) => `link:${way}:${sub}`

  return {
    offered,
    async start(req, me) {
      const way = req.data.way; if (!offered().includes(way)) throw new No(400, 'no_such_way')
      await near('login', req, 40, 1000)
      const id = word(16), own = word(32)
      const url = way === 'telegram' ? `https://t.me/${await botName()}?start=login_${id}`
        : ways[way].url({ redirect_uri: back(way), state: id, code_challenge: createHash('sha256').update(proof(id)).digest('base64url'), code_challenge_method: 'S256' })
      await put(id, { way, own: sha(own), me: me?.id ?? null })
      return { login: id, secret: own, url }
    },
    /** The platform has sent somebody back. @return the code for the app, or null when this is not (or no longer) a sign-in. */
    async came(way, query) {
      const id = query.get('state'), l = await get(id)
      if (!l || l.way !== way || l.who || !ways[way] || !query.get('code')) return null
      l.who = await ways[way].who({ code: query.get('code'), redirect_uri: back(way), code_verifier: proof(id) })
      const code = word(16); l.code = sha(code); await put(id, l)
      return `akehook://auth?login=${id}&code=${code}`
    },
    /** "/start login_…" in the bot. @return the six digits, or null. */
    async told(id, from) {
      const l = await get(id); if (!l || l.way !== 'telegram' || l.who) return null
      await limit('told', from.id, 20, 86400)
      const code = String(randomInt(1e6)).padStart(6, '0')
      l.who = { sub: String(from.id), name: clean([from.first_name, from.last_name].filter(Boolean).join(' ')) }; l.code = sha(code); await put(id, l)
      return code
    },
    /** @return the user with a key of their own for this phone, or { fresh, name } when a name is wanted first. */
    async finish(req, me, enter) {
      const { login: id, secret: own, code } = req.data, l = await get(id)
      if (!l || !same(sha(own), l.own)) throw new No(410, 'login_is_over')
      if (!l.who) throw new No(409, 'not_yet')
      const n = await store('INCR', `tries:${id}`); if (n === 1) await store('EXPIRE', `tries:${id}`, LIVES)
      if (n > TRIES + 5) { await store('DEL', `login:${id}`); throw new No(410, 'login_is_over') }
      if (!same(sha(String(code ?? '').trim()), l.code)) { if (n >= TRIES) await store('DEL', `login:${id}`); throw new No(403, 'wrong_code') }
      const at = linkOf(l.way, l.who.sub), whose = await read(await store('GET', at))
      if (l.me) {
        if (me?.id !== l.me) throw new No(401, 'who_are_you')
        if (whose && whose.id !== me.id) throw new No(409, 'linked_elsewhere')
        // One account of a platform for one user: the earlier one is let go.
        const had = me.links?.[l.way]; if (had && had.sub !== l.who.sub) await store('DEL', linkOf(l.way, had.sub))
        me.links = { ...me.links, [l.way]: l.who }; await store('SET', at, me.id); await write(me); await store('DEL', `login:${id}`)
        return { user: me }
      }
      if (whose) {
        const key = word(32); whose.keys = [...(whose.keys ?? []), sha(key)].slice(-KEYS)
        whose.links = { ...whose.links, [l.way]: l.who }; await write(whose); await store('DEL', `login:${id}`)
        return { user: whose, key }
      }
      if (req.data.name === undefined) return { fresh: true, name: l.who.name }
      const { user, key } = await enter(req.data.name); user.links = { [l.way]: l.who }
      await write(user); await store('SET', at, user.id); await store('DEL', `login:${id}`)
      return { user, key }
    },
    async part(me, way) { const l = me.links?.[way]; if (l) { await store('DEL', linkOf(way, l.sub)); delete me.links[way]; await write(me) } },
    /** This phone forgets who it is. Without a platform nobody could come back, so then it is refused. */
    async leave(me, key) {
      if (!Object.keys(me.links ?? {}).length) throw new No(409, 'no_way_back')
      if (me.key === key) me.key = ''; else me.keys = (me.keys ?? []).filter(k => k !== key)
      await write(me)
    },
  }
}
