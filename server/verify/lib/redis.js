/** The Redis of Upstash (in Vercel: Storage, then "Upstash for Redis"), over HTTPS. Every call is one command: ("SET", key, value). */
export const redis = (url, token) => async (...command) => {
  if (!url || !token) throw new Error('no storage')
  const r = await fetch(url, { method: 'POST', headers: { authorization: `Bearer ${token}`, 'content-type': 'application/json' }, body: JSON.stringify(command), signal: AbortSignal.timeout(8000) })
  const said = await r.json()
  if (!r.ok || said.error) throw new Error(`storage: ${said.error || r.status}`)
  return said.result
}

/** The same in memory, for the tests and for [kept]. @param saved what an earlier one gave with dump() */
export const memory = (now = Date.now, saved = null) => {
  const all = new Map((saved?.all ?? []).map(([k, v]) => [k, Array.isArray(v) ? new Map(v) : v])), until = new Map(saved?.until ?? [])
  const live = k => { if (until.has(k) && until.get(k) <= now()) { all.delete(k); until.delete(k) } return all.get(k) }
  const does = {
    GET: k => live(k) ?? null,
    SET: (k, v, ...o) => { if (o.includes('NX') && live(k) !== undefined) return null; all.set(k, String(v)); until.delete(k); const ex = o.indexOf('EX'); if (ex >= 0) until.set(k, now() + o[ex + 1] * 1000); return 'OK' },
    DEL: k => (all.delete(k) ? 1 : 0),
    INCR: k => { const n = Number(live(k) ?? 0) + 1; all.set(k, String(n)); return n },
    EXPIRE: (k, s) => { until.set(k, now() + s * 1000); return 1 },
    ZADD: (k, s, m) => { const z = live(k) ?? new Map(); z.set(m, Number(s)); all.set(k, z); return 1 },
    ZREM: (k, m) => (live(k)?.delete(m) ? 1 : 0),
    ZRANK: (k, m) => { const i = sorted(live(k)).indexOf(m); return i < 0 ? null : i },
    ZCARD: k => live(k)?.size ?? 0,
    ZRANGE: (k, a, b) => sorted(live(k)).slice(a, b < 0 ? undefined : b + 1),
  }
  const sorted = z => (z ? [...z].sort((a, b) => a[1] - b[1] || (a[0] < b[0] ? -1 : 1)).map(x => x[0]) : [])
  const run = async (name, ...rest) => does[name](...rest)
  run.dump = () => { for (const k of [...until.keys()]) live(k); return { all: [...all].map(([k, v]) => [k, v instanceof Map ? [...v] : v]), until: [...until] } }
  return run
}
