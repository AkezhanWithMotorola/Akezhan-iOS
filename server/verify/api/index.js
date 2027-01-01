import { app } from '../lib/app.js'
import { stored } from '../lib/wire.js'
import { resend } from '../lib/mail.js'
import { telegram } from '../lib/bot.js'
import { platforms } from '../lib/login.js'

// Copied values often bring a space, a line end or quotation marks along.
const env = Object.fromEntries(Object.entries(process.env).map(([k, v]) => [k, v.trim().replace(/^(['"])(.*)\1$/, '$2')]))
const answer = app({
  store: stored(env),
  mail: resend(env.RESEND_API_KEY, env.MAIL_FROM),
  say: env.BOT_TOKEN ? telegram(env.BOT_TOKEN) : null,
  ways: platforms(env),
  secret: env.SITE_SECRET, ownerKey: env.OWNER_KEY, ownerMail: env.OWNER_EMAIL,
  // The address in the mails is ours and never what a request says about itself.
  site: env.SITE_URL || (env.VERCEL_PROJECT_PRODUCTION_URL ? `https://${env.VERCEL_PROJECT_PRODUCTION_URL}` : ''),
})

if (!(env.OWNER_KEY?.length >= 16)) console.error('OWNER_KEY is missing or shorter than 16 characters: nobody can become the author')
else if (/^re_/.test(env.OWNER_KEY)) console.error('OWNER_KEY looks like a key of Resend')

// The bot is told once where to send its messages; when that fails, the next request in a minute or later tries again.
let awake = null, tried = 0
const wake = () => {
  if (awake || Date.now() - tried < 60_000) return awake
  tried = Date.now()
  return (awake = answer.wake().catch(e => { console.error(String(e?.message)); awake = null }))
}

export default async function handler(req, res) {
  await wake()
  const chunks = []; let size = 0
  // Vercel has read the body already when it was JSON or a form.
  let body = req.body
  if (body === undefined) { for await (const c of req) { size += c.length; if (size > 8192) { res.statusCode = 413; return res.end() } chunks.push(c) } body = Buffer.concat(chunks).toString() }
  const ip = String(req.headers['x-real-ip'] || req.headers['x-forwarded-for'] || '').split(',')[0].trim(), behind = req.headers['x-akehook-for']
  const out = await answer({ method: req.method, url: req.url, headers: req.headers, body, ...(behind ? { ip: String(behind).slice(0, 45), via: ip || 'nowhere' } : { ip }) })
  res.statusCode = out.status
  for (const [k, v] of Object.entries(out.headers)) res.setHeader(k, v)
  res.end(out.body)
}
