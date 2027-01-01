import { mkdirSync, readFileSync } from 'node:fs'
import { open, rename } from 'node:fs/promises'
import { dirname } from 'node:path'
import { memory } from './redis.js'

const READS = new Set(['GET', 'ZRANK', 'ZCARD', 'ZRANGE'])

/** The store in one file, for a server of one's own. A command that changes something is answered only when it is on the disk. */
export const kept = (path, now = Date.now) => {
  mkdirSync(dirname(path), { recursive: true })
  let saved
  // A file that cannot be read must not be replaced by an empty one: everything but "there is none yet" stops the site.
  try { saved = JSON.parse(readFileSync(path, 'utf8')) } catch (e) { if (e.code !== 'ENOENT') throw new Error(`storage: ${path} cannot be read (${e.code ?? e.name})`) }
  const all = memory(now, saved)
  let writing = null, next = null
  const write = async () => {
    const f = await open(`${path}.new`, 'w', 0o600)
    try { await f.writeFile(JSON.stringify(all.dump())); await f.sync() } finally { await f.close() }
    await rename(`${path}.new`, path)
  }
  // Who comes while a file is being written waits for the one after it, all together.
  const save = () => (next ??= (async () => { await writing?.catch(() => {}); next = null; writing = write(); await writing })())
  return async (name, ...rest) => {
    const said = await all(name, ...rest)
    if (!READS.has(name)) await save()
    return said
  }
}
