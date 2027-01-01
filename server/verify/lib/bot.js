import { createHash, createHmac } from 'node:crypto'
import { BADGES, name as named, twin } from './words.js'

const DAY = 86400
const sha = s => createHash('sha256').update(String(s)).digest('hex')

/** Calls of the Bot API. An error names the method and what Telegram said, never the address: the token is a part of it. */
export const telegram = token => Object.assign(async (method, params = {}) => {
  let r, said
  try {
    r = await fetch(`https://api.telegram.org/bot${token}/${method}`, { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(params), signal: AbortSignal.timeout(6000) })
    said = await r.json()
  } catch (e) { throw new Error(`telegram: ${method} ${e?.name ?? 'failed'}`) }
  if (said.ok) return said.result
  throw Object.assign(new Error(`telegram: ${method} ${r.status} ${said.description ?? ''}`), { status: r.status })
}, { id: sha(token).slice(0, 16) })

const when = t => new Date(t).toLocaleString('ru-RU', { timeZone: 'Asia/Almaty', day: 'numeric', month: 'long', hour: '2-digit', minute: '2-digit' })
const now = u => (u.badge ? BADGES[u.badge]?.title ?? 'Автор' : u.state === 'waiting' ? 'ждёт в очереди' : u.state === 'refused' ? 'заявка отклонена' : 'бейджа нет')

/**
 * The requests in Telegram, for the author. Who sends the key of the author once in a private chat gets every request with its buttons.
 * Messages are plain text, so a name cannot bring formatting or links of its own along.
 */
export const bot = ({ login, say, store, read, decide, limit, link, ownerKey, same, secret, site }) => {
  const hook = `${site}/api/telegram`
  const word = createHmac('sha256', secret ?? '').update('telegram').digest('hex')

  // With another key of the author everybody has to come in again.
  const friends = async () => { const f = JSON.parse((await store('GET', 'bot:authors')) ?? 'null'); return f?.key === sha(ownerKey) ? f.ids : [] }
  const keep = ids => store('SET', 'bot:authors', JSON.stringify({ key: sha(ownerKey), ids }))

  const buttons = (u, kind) => {
    const give = Object.entries(BADGES).filter(([k]) => k !== u.badge).map(([k, b]) => ({ text: b.title, callback_data: `${kind}:${k}:${u.id}` }))
    const rows = []
    while (give.length) rows.push(give.splice(0, 2))
    if (kind === 'q') rows.push([{ text: 'Отклонить', callback_data: `q:none:${u.id}` }], [{ text: 'Открыть на сайте', url: link(u.id) }])
    else if (u.badge) rows.push([{ text: 'Забрать бейдж', callback_data: `u:none:${u.id}` }])
    return { inline_keyboard: rows }
  }
  const card = (u, place) => ({ text: `Заявка на верификацию\n\n${u.name}\nНомер: ${u.id}\nКогда: ${when(u.asked)}${place ? `\nВ очереди: ${place}` : ''}`, reply_markup: buttons(u, 'q') })
  const about = u => ({ text: `${u.name}\nНомер: ${u.id}\nСейчас: ${now(u)}`, ...(u.badge !== 'author' && { reply_markup: buttons(u, 'u') }) })

  const HELP = 'Сюда приходят заявки на верификацию AkeHook.\n\n/requests: кто ждёт сейчас\n/user Имя: найти пользователя, дать или забрать бейдж\n/stop: больше не присылать заявки'

  const message = async m => {
    const chat = m.chat.id, text = String(m.text ?? '').trim(), send = x => say('sendMessage', { chat_id: chat, ...(typeof x === 'string' ? { text: x } : x) })
    const signing = /^\/start login_([\w-]{22})$/.exec(text)
    if (signing) {
      let code = null; try { code = await login.told(signing[1], m.from) } catch (e) { if (!e.code) throw e; return send('Слишком много попыток. Попробуй завтра.') }
      return send(code ? `Код для входа в AkeHook: ${code}\n\nВведи его в приложении. Код живёт десять минут. Никому его не говори. Если ты сейчас не входишь в AkeHook, просто не отвечай.` : 'Эта ссылка уже не подходит. Начни вход в приложении заново.')
    }
    const all = await friends()
    if (!all.includes(chat)) {
      if (!text || text.startsWith('/')) return send('Это бот автора AkeHook. Пришли ключ автора одним сообщением, и заявки на верификацию будут приходить сюда. Сообщение с ключом я сразу удалю.')
      try { await limit('bot', chat, 5, DAY); await limit('bots', 'all', 100, DAY) } catch { return send('Слишком много попыток. Попробуй завтра.') }
      if (!(ownerKey?.length >= 16)) return send('В настройках сайта нет ключа автора или он короче 16 знаков. Задай OWNER_KEY в Vercel и перезапусти сайт.')
      if (!same(text, ownerKey)) return send('Ключ не подходит.')
      await say('deleteMessage', { chat_id: chat, message_id: m.message_id }).catch(() => {})
      await keep([...all, chat])
      return send(`Готово, ты автор.\n\n${HELP}`)
    }
    const [command, ...rest] = text.split(/\s+/), what = command.toLowerCase().replace(/@.*/, '')
    if (what === '/stop') { await keep(all.filter(x => x !== chat)); return send('Больше не присылаю заявки. Чтобы вернуться, пришли ключ автора.') }
    if (what === '/requests') {
      const wait = (await Promise.all((await store('ZRANGE', 'queue', 0, 9)).map(read))).filter(u => u?.state === 'waiting'), count = await store('ZCARD', 'queue')
      if (!wait.length) return send('Сейчас никто не ждёт.')
      for (const [i, u] of wait.entries()) await send(card(u, i + 1))
      return count > wait.length ? send(`Показаны первые ${wait.length} из ${count}.`) : undefined
    }
    if (what === '/user') {
      const n = named(rest.join(' ')), u = n && (await read(await store('GET', `name:${twin(n)}`)))
      return send(u ? about(u) : rest.length ? 'Такого пользователя нет.' : 'Напиши имя после команды: /user Айгерим')
    }
    return send(HELP)
  }

  const press = async q => {
    const chat = q.message?.chat?.id, done = text => say('answerCallbackQuery', { callback_query_id: q.id, ...(text && { text }) }).catch(() => {})
    if (!(await friends()).includes(q.from.id) || chat !== q.from.id) return done('Это может только автор.')
    const [, kind, badge, id] = /^([qu]):([a-z]+):([a-z0-9]{12})$/.exec(q.data ?? '') ?? []
    const show = x => say('editMessageText', { chat_id: chat, message_id: q.message.message_id, ...x }).catch(() => {})
    let u = id && (await read(id))
    if (!u) return done('Такого пользователя нет.')
    // An old card must not touch who has been decided on meanwhile, on the site or in the app.
    if (kind === 'q' && u.state !== 'waiting') { await show({ text: `${u.name}\nНомер: ${u.id}\n\nЗаявка уже не ждёт. Сейчас: ${now(u)}` }); return done('Заявка уже не ждёт.') }
    try { u = await decide(id, badge, 'author') } catch (e) { if (!e.code) throw e; return done('Не получилось: этому пользователю метку выдать нельзя.') }
    await show(kind === 'u' ? about(u) : { text: `${u.name}\nНомер: ${u.id}\n\n${u.badge ? `Выдан бейдж: ${BADGES[u.badge].title}` : 'Заявка отклонена. Попросить снова можно через сутки.'}` })
    return done(u.badge ? `Готово: ${BADGES[u.badge].title}` : 'Готово')
  }

  return {
    /** Tells Telegram where the messages go to, once for every token. A bot which already works for somebody else is left alone. */
    async wake() {
      const mine = sha(`2 ${say.id} ${hook} ${word}`)
      if ((await store('GET', 'bot:hook')) === mine) return
      // After a new version several requests come at once; one of them is enough.
      if (!(await store('SET', 'bot:waking', '1', 'NX', 'EX', 30))) return
      const { url } = await say('getWebhookInfo')
      if (url && url !== hook) throw new Error('telegram: this bot has a hook of somebody else')
      await say('setWebhook', { url: hook, secret_token: word, allowed_updates: ['message', 'callback_query'], max_connections: 5 })
      await say('setMyCommands', { commands: [{ command: 'requests', description: 'Кто ждёт верификации' }, { command: 'user', description: 'Найти пользователя по имени' }, { command: 'stop', description: 'Не присылать заявки' }] })
      await store('SET', 'bot:hook', mine)
      console.log(`telegram: @${(await say('getMe')).username} is connected`)
    },
    /** @return whether at least one author has got it. */
    async tell(u, place) {
      const all = await friends(), x = card(u, place)
      const gone = new Set()
      const got = await Promise.all(all.map(async chat => {
        try { await say('sendMessage', { chat_id: chat, ...x }); return true } catch (e) { console.error(e.message); if (e.status === 403) gone.add(chat); return false }
      }))
      if (gone.size) await keep((await friends()).filter(c => !gone.has(c)))
      return got.includes(true)
    },
    /** An update of Telegram, which proves itself with the word that only it and this site know. */
    async hear(update, proof) {
      if (!secret || !same(proof ?? '', word)) return false
      try {
        if (update.message?.chat?.type === 'private') await message(update.message)
        else if (update.callback_query) await press(update.callback_query)
      } catch (e) { console.error(String(e?.message)) }
      return true
    },
  }
}
