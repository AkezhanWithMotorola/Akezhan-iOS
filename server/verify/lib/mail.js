import { safe } from './words.js'

/** Mails go out through resend.com. */
export const resend = (key, from) => async ({ to, subject, html, text }) => {
  if (!key || !from) throw new Error('no mail service')
  const r = await fetch('https://api.resend.com/emails', { method: 'POST', headers: { authorization: `Bearer ${key}`, 'content-type': 'application/json' }, body: JSON.stringify({ from, to, subject, html, text }), signal: AbortSignal.timeout(8000) })
  if (r.ok) return
  // For the log of the site: what is wrong, but neither the key nor an address.
  const why = await r.json().catch(() => ({}))
  throw new Error(`mail: ${r.status} ${/^[a-z_]{1,40}$/.test(why?.name) ? why.name : ''}${/^re_\w{20,}$/.test(key) ? '' : ' (RESEND_API_KEY does not look like a key of Resend: re_…)'}`)
}

/** The request as a page. Mail programs know only old HTML: tables and styles in the tags. */
export const requestMail = ({ user, place, link }) => {
  const when = new Date(user.asked).toLocaleString('ru-RU', { timeZone: 'Asia/Almaty', day: 'numeric', month: 'long', hour: '2-digit', minute: '2-digit' })
  const row = (a, b) => `<tr><td style="padding:12px 0;border-top:1px solid #eceef3;color:#7b8190;font-size:14px">${a}</td><td align="right" style="padding:12px 0;border-top:1px solid #eceef3;color:#14161c;font-size:14px;font-weight:600">${b}</td></tr>`
  return {
    subject: `Заявка на верификацию: ${user.name}`,
    text: `${user.name} просит верификацию в AkeHook.\nНомер: ${user.id}\nКогда: ${when}\nВ очереди: ${place}\n\nПерейти: ${link}`,
    html: `<!doctype html><html lang="ru"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>Заявка</title></head>
<body style="margin:0;background:#eef1f7;font-family:-apple-system,'SF Pro Text',Roboto,'Segoe UI',Arial,sans-serif">
<table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="background:#eef1f7"><tr><td align="center" style="padding:32px 16px">
<table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="max-width:440px;background:#ffffff;border-radius:28px">
<tr><td align="center" style="padding:36px 28px 0"><div style="width:72px;height:72px;line-height:72px;border-radius:36px;background:#0a84ff;color:#ffffff;font-size:38px;text-align:center">&#10003;</div></td></tr>
<tr><td align="center" style="padding:20px 28px 0;color:#7b8190;font-size:14px">Заявка на верификацию</td></tr>
<tr><td align="center" style="padding:6px 28px 24px;color:#14161c;font-size:26px;line-height:32px;font-weight:700">${safe(user.name)}</td></tr>
<tr><td style="padding:0 28px"><table role="presentation" width="100%" cellpadding="0" cellspacing="0">${row('Номер', safe(user.id))}${row('Когда', safe(when))}${row('В очереди', safe(place))}</table></td></tr>
<tr><td align="center" style="padding:24px 28px 12px"><a href="${safe(link)}" style="display:block;background:#0a84ff;color:#ffffff;text-decoration:none;font-size:17px;font-weight:600;padding:16px;border-radius:28px">Перейти</a></td></tr>
<tr><td align="center" style="padding:0 28px 32px;color:#7b8190;font-size:12px;line-height:18px">Ссылка только для тебя и живёт 7 дней. Не пересылай это письмо: по ней можно выдать бейдж.</td></tr>
</table></td></tr></table></body></html>`,
  }
}
