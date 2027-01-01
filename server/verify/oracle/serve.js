import http from 'node:http'
import handler from '../api/index.js'

// The site on a server of one's own. Only Caddy on the same machine talks to it, and Caddy brings HTTPS.
const port = Number(process.env.PORT || 8787)
const site = http.createServer((req, res) => {
  handler(req, res).catch(e => { console.error(String(e?.message)); if (!res.headersSent) res.statusCode = 500; res.end() })
})
site.requestTimeout = 15_000
site.listen(port, '127.0.0.1', () => {
  console.log(`listening on ${port}`)
  // The first request connects the bot; nobody should have to wait for it.
  http.get({ host: '127.0.0.1', port, path: '/' }, r => r.resume()).on('error', () => {})
})
for (const s of ['SIGTERM', 'SIGINT']) process.on(s, () => { site.close(() => process.exit(0)); site.closeIdleConnections(); setTimeout(() => process.exit(0), 3000).unref() })
