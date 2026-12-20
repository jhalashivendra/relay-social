import { randomUUID } from 'node:crypto'
import { createReadStream, unlinkSync } from 'node:fs'
import { open } from 'node:fs/promises'
import { pipeline } from 'node:stream/promises'
import { requireThat } from './storage.js'

const MiB = 1024 * 1024
const maxSize = 100 * MiB
const tooLarge = 'Choose a file up to 100 MiB.'

// Identify the format from the file itself. A stored path never contains a client filename.
function identify(head) {
  const magic = head.toString('hex')
  const tag = head.toString('latin1')
  if (magic.startsWith('ffd8ff')) return 'image/jpeg'
  if (magic.startsWith('89504e470d0a1a0a')) return 'image/png'
  if (/^GIF8[79]a/.test(tag)) return 'image/gif'
  if (tag.startsWith('RIFF') && tag.startsWith('WEBP', 8)) return 'image/webp'
  if (magic.startsWith('1a45dfa3') && tag.includes('webm')) return 'video/webm'
  if (!tag.startsWith('ftyp', 4)) return
  const brand = tag.slice(8, 12)
  if (/^(avif|avis)$/.test(brand)) return 'image/avif'
  if (/^(heic|heix|hevc|hevx|heim|heis)$/.test(brand)) return 'image/heic'
  if (/^(mif1|msf1)$/.test(brand)) return 'image/heif'
  if (brand === 'qt  ') return 'video/quicktime'
  if (/^3g[p2]/.test(brand)) return 'video/3gpp'
  if (/^(isom|iso[2-9]|mp4[12]|avc1|M4V |dash|MSNV)$/.test(brand)) return 'video/mp4'
}

export async function upload(req, store, owner, recheck) {
  requireThat(Number(req.headers['content-length'] ?? 0) <= maxSize, tooLarge, 413)
  const url = '/media/' + randomUUID()
  const file = store.pathFor(url)
  const handle = await open(file, 'wx', 0o600)
  try {
    let total = 0, head = Buffer.alloc(0)
    try {
      for await (const chunk of req.iterator({ destroyOnReturn: false })) {
        total += chunk.length
        requireThat(total <= maxSize, tooLarge, 413)
        if (head.length < 256) head = Buffer.concat([head, chunk.subarray(0, 256 - head.length)])
        await handle.writeFile(chunk)
      }
    } finally { await handle.close() }
    const mime = identify(head)
    requireThat(head.length >= 12 && mime, 'Choose a supported photo or video.', 415)
    const now = recheck()
    const { used } = store.sql('SELECT coalesce(sum(bytes),0) AS used FROM media WHERE owner=?').get(owner)
    requireThat(used + total <= 4 * 1024 * MiB, 'Your storage is full. Delete older posts to upload more.', 413)
    store.sql('INSERT INTO media(url,owner,mime,bytes,created) VALUES(?,?,?,?,?)').run(url, owner, mime, total, now)
    return { url, video: mime.startsWith('video/') }
  } catch (error) {
    unlinkSync(file)
    throw error
  }
}

export async function stream(req, res, path, { mime, bytes }) {
  let start = 0, end = bytes - 1
  const range = req.headers.range
  res.setHeader('Accept-Ranges', 'bytes')
  if (range !== undefined) {
    const parts = /^bytes=(\d*)-(\d*)$/.exec(range)
    if (parts?.[1]) {
      start = Number(parts[1])
      if (parts[2]) end = Math.min(end, Number(parts[2]))
    } else if (parts?.[2]) start = Math.max(0, bytes - Number(parts[2]))
    else start = bytes
    if (start > end) {
      res.setHeader('Content-Range', 'bytes */' + bytes)
      requireThat(false, 'Invalid byte range.', 416)
    }
    res.setHeader('Content-Range', 'bytes ' + start + '-' + end + '/' + bytes)
    res.statusCode = 206
  }
  res.setHeader('Content-Type', mime)
  res.setHeader('Content-Length', end - start + 1)
  if (req.method === 'HEAD') return res.end()
  await pipeline(createReadStream(path, { start, end }), res)
}
