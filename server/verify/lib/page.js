import { BADGES, safe } from './words.js'

const MARK = {
  check: '<path fill="#0a84ff" d="M12 1.6l2.7 1.9 3.3 0 1 3.1 2.7 1.9-1 3.1 1 3.1-2.7 1.9-1 3.1-3.3 0L12 21.6l-2.7-1.9-3.3 0-1-3.1-2.7-1.9 1-3.1-1-3.1 2.7-1.9 1-3.1 3.3 0z"/><path fill="none" stroke="#fff" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" d="M8 11.9l2.8 2.8 5.2-5.6"/>',
  supporter: '<path fill="#ff375f" d="M12 21C5 16.4 2.5 12.8 2.5 8.9 2.5 5.9 4.8 3.7 7.500 3.700c1.800 0 3.400.9 4.500 2.500 1.100-1.600 2.700-2.500 4.500-2.500 2.700 0 5 2.200 5 5.200 0 3.900-2.500 7.500-9.500 12.100z"/>',
  beta: '<path fill="#30d158" d="M9 2.500h6v2h-1v4.700l5.400 9A2.300 2.300 0 0 1 17.400 21.700H6.600a2.300 2.300 0 0 1-2-3.500L10 9.200V4.500H9z"/><path fill="#fff" fill-opacity=".85" d="M8.900 14h6.200l2.300 3.900a.8.8 0 0 1-.7 1.200H7.300a.8.8 0 0 1-.7-1.200z"/>',
}
MARK.coauthor = MARK.check
export const mark = (b, size = 26) => `<svg width="${size}" height="${size}" viewBox="0 0 24 24" aria-hidden="true">${MARK[b] ?? ''}</svg>`

const STYLE = `:root{color-scheme:light dark;--page:#eef1f7;--card:#fff;--ink:#14161c;--soft:#6b7180;--line:#e4e7ee;--blue:#0a84ff;--red:#d70015}
@media(prefers-color-scheme:dark){:root{--page:#0b0c10;--card:#17191f;--ink:#f2f4f8;--soft:#9aa0ae;--line:#2a2d36;--red:#ff6961}}
*{box-sizing:border-box}body{margin:0;min-height:100dvh;display:grid;place-items:center;padding:24px 16px;background:var(--page);color:var(--ink);font:16px/1.45 -apple-system,"SF Pro Text",Roboto,"Segoe UI",sans-serif}
main{width:100%;max-width:440px;background:var(--card);border-radius:32px;padding:32px 24px 24px}h1{margin:0;font-size:28px;line-height:1.15;overflow-wrap:anywhere}p{margin:8px 0 0;color:var(--soft)}
form{margin:24px 0 0}fieldset{border:0;margin:0;padding:0}legend{padding:0 0 8px;font-weight:600}
label{display:grid;grid-template-columns:28px 1fr 22px;gap:12px;align-items:center;min-height:64px;padding:10px 0;border-top:1px solid var(--line);cursor:pointer}label b{display:block;font-weight:600}label small{display:block;color:var(--soft);font-size:13px;line-height:1.35}
input{width:22px;height:22px;margin:0;accent-color:var(--blue)}button{width:100%;min-height:52px;border:0;border-radius:26px;font:inherit;font-size:17px;font-weight:600;line-height:1;cursor:pointer}
.give{margin-top:20px;background:var(--blue);color:#fff}.no{margin-top:8px;background:none;color:var(--red)}button:focus-visible,input:focus-visible{outline:3px solid var(--blue);outline-offset:2px}.give:is(a){display:grid;place-items:center;min-height:52px;border-radius:26px;font-size:17px;font-weight:600;text-decoration:none}.note{font-size:13px;text-align:center}`
const html = (title, inside, status = 200) => ({ status, headers: { 'content-type': 'text/html; charset=utf-8', 'cache-control': 'no-store', 'referrer-policy': 'no-referrer', 'content-security-policy': "default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'" },
  body: `<!doctype html><html lang="ru"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>${safe(title)}</title><style>${STYLE}</style></head><body><main>${inside}</main></body></html>` })

export const message = (title, about, status) => html(title, `<h1>${safe(title)}</h1>${about ? `<p>${safe(about)}</p>` : ''}`, status)

/** The way back into the app. Some browsers do not go there by themselves, so there is a button. */
export const goBack = to => {
  const r = html('Вход в AkeHook', `<h1>Готово</h1><p>Осталось вернуться в приложение.</p><a class="give" href="${safe(to)}">Открыть AkeHook</a>`)
  return { ...r, body: r.body.replace('</head>', `<meta http-equiv="refresh" content="0;url=${safe(to)}"></head>`) }
}

export const page = (u, query) => {
  const has = u.badge ? `Сейчас: ${BADGES[u.badge]?.title ?? 'Автор'}` : u.state === 'waiting' ? 'Ждёт в очереди' : u.state === 'refused' ? 'Заявка была отклонена' : 'Заявку отозвали'
  if (u.badge === 'author') return message(u.name, 'Это автор проекта, его корону изменить нельзя.')
  return html(`Заявка: ${u.name}`, `<h1>${safe(u.name)}</h1><p>${has}. Номер ${safe(u.id)}</p>
<form method="post" action="/review?${safe(query)}"><fieldset><legend>Какой бейдж получит</legend>
${Object.entries(BADGES).map(([k, b]) => `<label>${mark(k)}<span><b>${b.title}</b><small>${b.about}</small></span><input type="radio" name="badge" value="${k}" required${(u.badge ?? 'check') === k ? ' checked' : ''}></label>`).join('')}
</fieldset><button class="give">Выдать бейдж</button></form>
<form method="post" action="/review?${safe(query)}" style="margin:0"><input type="hidden" name="badge" value="none"><button class="no">${u.badge ? 'Забрать бейдж' : 'Отклонить'}</button></form>
<p class="note">Снизу у пользователя будет: «Верифицировано с помощью автора проекта»</p>`)
}
