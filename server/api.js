import { createServer } from 'node:http'
import { isIP } from 'node:net'
import { auth } from './auth.js'
import { social } from './social.js'
import { stream, upload } from './media.js'
import { storage, minute, hour, requireThat, RequestError } from './storage.js'

function json(res, value, status = 200) {
  res.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8' })
  res.end(JSON.stringify(value))
}

async function read(req) {
  const chunks = []
  let size = 0
  for await (const chunk of req.iterator({ destroyOnReturn: false })) {
    size += chunk.length
    requireThat(size <= 32768, 'Request too large.', 413)
    chunks.push(chunk)
  }
  if (size === 0) return {}
  let input
  try { input = JSON.parse(Buffer.concat(chunks).toString('utf8')) } catch {}
  requireThat(input && typeof input === 'object' && !Array.isArray(input), 'Expected a JSON object.')
  return input
}

export function createApi(config) {
  const now = config.now ?? Date.now
  const store = storage(config.folder)
  const identity = auth(store, config)
  const app = social(store)
  const uploading = new Map()
  function maintenance() {
    identity.syncRoster(now())
    store.expire(now())
  }
  maintenance()
  const timer = setInterval(() => {
    try { maintenance() }
    catch { console.error('Maintenance failed. Check the roster and data directory.') }
  }, minute).unref()

  async function handle(req, res) {
    res.setHeader('Cache-Control', 'private, no-store')
    res.setHeader('X-Content-Type-Options', 'nosniff')
    res.setHeader('Content-Security-Policy', "default-src 'none'; sandbox")
    const url = req.url
    const route = req.method + ' ' + url
    const isUpload = route === 'POST /media'
    const ip = config.trustProxy ? req.headers['x-real-ip'] : req.socket.remoteAddress
    requireThat(isIP(ip), 'Missing proxy configuration.', 503)
    const input = req.method === 'POST' && !isUpload ? await read(req) : {}
    const time = now()
    identity.syncRoster(now())
    if (route === 'POST /auth/request') {
      identity.request(input, ip, time)
      return json(res, { ok: true })
    }
    if (route === 'POST /auth/verify') return json(res, identity.verify(input, ip, time))

    const { id, session } = identity.authenticate(req, time)
    if (route === 'POST /auth/logout') {
      identity.logout(session)
      return json(res, { ok: true })
    }
    if (route === 'GET /state') {
      identity.limit('state:' + id, 120, minute, time)
      return json(res, app.state(id, time))
    }
    if (route === 'POST /action') {
      identity.limit('actions:' + id, 150, minute, time)
      return json(res, app.action(id, input, time))
    }
    if (isUpload) {
      identity.limit('uploads:' + id, 100, hour, time)
      requireThat((uploading.get(id) ?? 0) < 10, 'Another upload is in progress.', 429)
      uploading.set(id, (uploading.get(id) ?? 0) + 1)
      try {
        const media = await upload(req, store, id, () => {
          identity.syncRoster(now())
          const time = now()
          requireThat(identity.authenticate(req, time).id === id, 'Please sign in again.', 401)
          return time
        })
        return json(res, media)
      } finally {
        const remaining = uploading.get(id) - 1
        if (remaining) uploading.set(id, remaining)
        else uploading.delete(id)
      }
    }
    if (['GET', 'HEAD'].includes(req.method) && url.startsWith('/media/')) {
      const item = app.download(id, url, time)
      return stream(req, res, store.pathFor(url), item)
    }
    throw new RequestError(404, 'Route not found.')
  }
  const server = createServer({ requestTimeout: 300_000 }, (req, res) => {
    handle(req, res).catch(error => {
      if (res.headersSent || res.destroyed) return res.destroy()
      if (!req.complete) {
        res.setHeader('Connection', 'close')
        req.resume()
      }
      if (error instanceof RequestError) return json(res, { error: error.message }, error.status)
      console.error('Unexpected request failure', error.code ?? error.name)
      json(res, { error: 'Could not complete the request.' }, 500)
    })
  })
  server.on('close', () => { clearInterval(timer); store.close() })
  return server
}
