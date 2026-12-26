import { app } from '../lib/app.js'
import { stored } from '../lib/wire.js'
import { resend } from '../lib/mail.js'

// Copied values often bring a space, a line end or quotation marks along.
const env = Object.fromEntries(Object.entries(process.env).map(([k, v]) => [k, v.trim().replace(/^(['"])(.*)\1$/, '$2')]))
const answer = app({
  store: stored(env),
  mail: resend(env.RESEND_API_KEY, env.MAIL_FROM),
  secret: env.SITE_SECRET, ownerKey: env.OWNER_KEY, ownerMail: env.OWNER_EMAIL,
  // The address in the mails is ours and never what a request says about itself.
  site: env.SITE_URL || (env.VERCEL_PROJECT_PRODUCTION_URL ? `https://${env.VERCEL_PROJECT_PRODUCTION_URL}` : ''),
})

export default async function handler(req, res) {
  const chunks = []; let size = 0
  // Vercel has read the body already when it was JSON or a form.
  let body = req.body
  if (body === undefined) { for await (const c of req) { size += c.length; if (size > 8192) { res.statusCode = 413; return res.end() } chunks.push(c) } body = Buffer.concat(chunks).toString() }
  const out = await answer({ method: req.method, url: req.url, headers: req.headers, body, ip: String(req.headers['x-real-ip'] || req.headers['x-forwarded-for'] || '').split(',')[0].trim() })
  res.statusCode = out.status
  for (const [k, v] of Object.entries(out.headers)) res.setHeader(k, v)
  res.end(out.body)
}
