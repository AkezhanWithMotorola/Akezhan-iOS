import http from 'node:http'

// A second address for the site of the badges, for networks which do not let its first one through. It keeps nothing and knows no secret.
const SITE = process.env.SITE || 'https://akehook-verify.vercel.app'
const TAKE = ['authorization', 'content-type'], GIVE = ['content-type', 'content-security-policy', 'cache-control', 'location', 'referrer-policy', 'x-content-type-options', 'x-robots-tag']

const read = async req => { const all = []; let size = 0; for await (const c of req) { size += c.length; if (size > 8192) return null; all.push(c) } return Buffer.concat(all) }
const say = (res, status, error) => { if (res.headersSent) return res.end(); res.writeHead(status, { 'content-type': 'application/json' }); res.end(JSON.stringify({ error })) }

export const door = site => http.createServer(async (req, res) => {
  try {
    if (!['GET', 'POST'].includes(req.method)) return say(res, 405, 'not_here')
    const at = new URL(req.url, site)
    // "//other.host/" must not lead anywhere else; Telegram and the buttons in the mails go to the site itself.
    if (at.origin !== new URL(site).origin || (at.pathname !== '/' && !/^\/api\/(me|name|register|request|withdraw|author|requests|decide|find|ways|login|finish|unlink|leave|profile)$/.test(at.pathname))) return say(res, 404, 'not_here')
    const body = req.method === 'POST' ? await read(req) : undefined
    if (body === null) return say(res, 413, 'too_long')
    const headers = Object.fromEntries(TAKE.filter(h => req.headers[h]).map(h => [h, req.headers[h]]))
    headers['x-akehook-for'] = String(req.headers['x-forwarded-for'] || req.socket.remoteAddress || '').split(',')[0].trim().slice(0, 45)
    const r = await fetch(at, { method: req.method, headers, body, redirect: 'manual', signal: AbortSignal.timeout(18_000) })
    const said = Buffer.from(await r.arrayBuffer())
    res.writeHead(r.status, Object.fromEntries(GIVE.filter(h => r.headers.has(h)).map(h => [h, r.headers.get(h)])))
    res.end(said)
  } catch (e) { console.error(`door: ${e?.name}`); say(res, 502, 'no_server') }
})

if (process.argv[1]?.endsWith('door.mjs')) door(SITE).listen(Number(process.env.PORT || 7860), () => console.log('open'))
