/** What a user can have. @property by who may give it. */
export const BADGES = {
  check: { title: 'Галочка', about: 'Синяя галочка: пользователь проверен', by: ['author', 'coauthor'] },
  coauthor: { title: 'Соавтор', about: 'Синяя галочка соавтора. Он тоже видит заявки в приложении и может давать галочки', by: ['author'] },
  supporter: { title: 'Поддержка', about: 'Сердце: помог проекту', by: ['author'] },
  beta: { title: 'Бета-тестер', about: 'Колба: проверяет новые версии', by: ['author'] },
}
export const NOTE = { author: 'Верифицировано с помощью автора проекта', coauthor: 'Верифицировано с помощью соавтора проекта' }

export const safe = s => String(s ?? '').replace(/[&<>"']/g, c => `&#${c.charCodeAt(0)};`)
/** A name people can read: no signs that turn or hide letters, no marks like those a badge is made of. */
export const name = s => {
  const n = String(s ?? '').normalize('NFKC').replace(/[\p{C}\p{Zl}\p{Zp}\u115F\u1160\u3164\uFFA0]/gu, '').replace(/\s+/gu, ' ').trim()
  return [...n].length >= 2 && [...n].length <= 32 && /[\p{L}\p{N}]/u.test(n) && !/[\p{So}✓✔☑]/u.test(n) ? n : null
}
/** What two names have in common when they look alike, so that nobody can take the name of another with a Latin "a". */
export const twin = n => n.toLowerCase().replace(/[аеорсухкмтвніј0]/g, c => ({ а: 'a', е: 'e', о: 'o', р: 'p', с: 'c', у: 'y', х: 'x', к: 'k', м: 'm', т: 't', в: 'b', н: 'h', і: 'i', ј: 'j', 0: 'o' })[c]).replace(/[^\p{L}\p{N}]/gu, '')
