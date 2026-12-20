import { test } from 'node:test'
import assert from 'node:assert/strict'
import { mkdtempSync, writeFileSync, rmSync, readdirSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { randomBytes } from 'node:crypto'
import { once } from 'node:events'
import { createApi } from './api.js'
import { day, minute } from './storage.js'

const ada = 'ada@nvidia.com', ben = 'ben@nvidia.com', chao = 'chao@nvidia.com'
const photo = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M/wHwAF/gL+3+J4WQAAAABJRU5ErkJggg==', 'base64')
const mp4Header = Buffer.from('\x00\x00\x00\x18ftypisom\x00\x00\x02\x00isomiso2')

async function setup(t, options = {}) {
  let time = Date.now()
  const folder = mkdtempSync(join(tmpdir(), 'relay-test-'))
  const roster = join(folder, 'roster')
  const members = (...emails) => writeFileSync(roster, emails.join('\n'))
  members(ada, ben, chao)
  const inbox = new Map()
  const server = createApi({
    secret: randomBytes(32), now: () => time, folder, roster,
    sendCode: (email, code) => inbox.set(email, code), ...options
  })
  t.after(async () => {
    await new Promise(resolve => server.close(resolve))
    rmSync(folder, { recursive: true, force: true })
  })
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  const origin = 'http://127.0.0.1:' + server.address().port
  async function request(path, token, body, status = 200, headers = {}) {
    const response = await fetch(origin + path, {
      method: body === undefined ? 'GET' : 'POST',
      headers: { ...(token && { authorization: 'Bearer ' + token }), ...headers },
      body: Buffer.isBuffer(body) ? body : JSON.stringify(body)
    })
    assert.equal(response.status, status, path + ' expected ' + status + ' got ' + response.status)
    if (path.startsWith('/media/') && response.ok) return response
    const json = await response.json()
    if (!response.ok) assert.equal(typeof json.error, 'string')
    return json
  }
  const send = (email, status) => request('/auth/request', null, { email }, status)
  const verify = (email, code, status) => request('/auth/verify', null, { email, code }, status)
  const state = (user, status) => request('/state', user, undefined, status)
  const action = (user, op, fields, status) => request('/action', user, { op, ...fields }, status)
  const upload = (user, bytes, status) => request('/media', user, bytes, status)
  async function login(email) {
    await send(email)
    const { token } = await verify(email, inbox.get(email))
    return { token, id: (await state(token)).me }
  }
  return { request, advance: ms => { time += ms }, state, action, upload, login, send, verify,
    members, inbox, files: () => readdirSync(join(folder, 'media')) }
}

test('mailbox proof, exact company domain, rate limits, single-use codes, expiration and revocation', async t => {
  const { send, verify, login, advance, state, members, request, inbox } = await setup(t)
  await state(null, 401)
  await send('someone@nvidia.com.example.net', 400)
  await send('ada@partner.nvidia.com', 400)
  await send('ada@nvidia.com\r\nbcc:ben@nvidia.com', 400)
  const unknown = await send('unknown@nvidia.com')
  assert.equal(inbox.size, 0)
  assert.deepEqual(unknown, await send('ADA@NVIDIA.COM'))
  const first = inbox.get(ada)
  assert.match(first, /^\d{6}$/)
  await send(ada, 429)
  for (let i = 0; i < 5; i++) await verify(ada, first === '111111' ? '000000' : '111111', 401)
  await verify(ada, first, 401)
  advance(minute)
  await send(ada)
  advance(10 * minute)
  await verify(ada, inbox.get(ada), 401)
  const a = await login(ada)
  await verify(ada, inbox.get(ada), 401)
  const b = await login(ben)
  const c = await login(chao)
  assert.equal((await state(a.token)).users.length, 3)
  await request('/auth/logout', b.token, {})
  await state(b.token, 401)
  members(ada, ben)
  await state(c.token, 401)
  assert.equal((await state(a.token)).users.length, 2)
  members(ada, ben, chao)
  await state(c.token, 401)
  members('not-an-email')
  await state(a.token, 503)
  members(ada)
  advance(7 * day)
  await state(a.token, 401)
})

test('profiles, social actions, direct-message privacy, ownership, block and unblock', async t => {
  const { login, state, action, request, upload } = await setup(t)
  const { token: a, id: alice } = await login(ada)
  const { token: b, id: bob } = await login(ben)
  const { token: c } = await login(chao)
  const { url: avatar } = await upload(a, photo)
  const profile = { name: 'Ada S', bio: 'Enjoys hiking', city: 'Pune', zone: 'Asia/Kolkata', avatar }
  await action(a, 'profile', { ...profile, zone: 'unknown' }, 400)
  await action(a, 'profile', profile)
  await action(b, 'profile', profile, 400)
  await request(avatar, b)
  await action(b, 'follow', { id: alice, on: true })
  let snapshot = await state(b)
  assert.equal(snapshot.users.find(u => u.id === alice).zone, 'Asia/Kolkata')
  assert.deepEqual(snapshot.users.find(u => u.id === bob).following, [alice])
  assert.equal(JSON.stringify(snapshot).includes(ada), false)
  const { id } = await action(a, 'publish', { kind: 'post', text: 'Friday' })
  await action(b, 'delete', { id }, 403)
  await action(b, 'edit', { id, text: 'Other' }, 403)
  await action(a, 'edit', { id, text: 'Tuesday' })
  await action(b, 'like', { id, on: true })
  await action(b, 'like', { id, on: true })
  await action(b, 'save', { id, on: true })
  const { id: commentId } = await action(b, 'comment', { id, text: 'Sounds good' })
  await action(c, 'deleteComment', { id, commentId }, 403)
  await action(b, 'report', { id, text: 'Review this' })
  await action(b, 'message', { id: alice, text: 'See you there', postId: id })
  assert.equal((await state(c)).messages.length, 0)
  assert.equal((await state(a)).messages[0].read, false)
  assert.deepEqual((await state(a)).saved, [])
  await action(a, 'read', { id: bob })
  snapshot = await state(b)
  assert.equal(snapshot.messages[0].read, true)
  assert.equal(snapshot.posts[0].text, 'Tuesday')
  assert.deepEqual(snapshot.posts[0].likes, [bob])
  assert.equal(snapshot.posts[0].comments[0].id, commentId)
  assert.deepEqual(snapshot.saved, [id])
  await action(a, 'deleteComment', { id, commentId })
  await action(b, 'block', { id: alice, on: true })
  assert.deepEqual((await state(b)).blocked, [alice])
  assert.equal((await state(b)).posts.length, 0)
  assert.equal((await state(a)).messages.length, 0)
  await action(a, 'message', { id: bob, text: 'test' }, 404)
  await action(c, 'message', { id: bob, text: '', postId: id }, 404)
  await request(avatar, b, undefined, 404)
  await action(b, 'block', { id: alice, on: false })
  assert.deepEqual((await state(b)).posts[0].comments, [])
  await action(a, 'delete', { id })
  assert.equal((await state(b)).messages[0].postId, '')
  assert.deepEqual((await state(b)).saved, [])
})

test('media stays private until attached, supports ranges and expires with stories', async t => {
  const { login, state, action, request, upload, files, advance, members } = await setup(t)
  const { token: a } = await login(ada)
  const { token: b } = await login(ben)
  await upload(null, photo, 401)
  await upload(a, Buffer.from('<html>content</html>'), 415)
  assert.deepEqual(files(), [])
  const first = await upload(a, photo)
  const second = await upload(a, mp4Header)
  await request(first.url, null, undefined, 401)
  await request(first.url, b, undefined, 404)
  const post = { kind: 'post', text: '', media: [second, first] }
  await action(b, 'publish', post, 400)
  await action(a, 'publish', { ...post, media: [first, first] }, 400)
  assert.deepEqual((await state(a)).posts, [])
  const { id } = await action(a, 'publish', post)
  assert.deepEqual((await state(b)).posts[0].media, post.media)
  const img = await request(first.url, b)
  assert.deepEqual(Buffer.from(await img.arrayBuffer()), photo)
  const clip = await request(second.url, b, undefined, 206, { range: 'bytes=4-7' })
  assert.equal(clip.headers.get('Content-Range'), 'bytes 4-7/' + mp4Header.length)
  assert.equal(await clip.text(), 'ftyp')
  await request(second.url, b, undefined, 416, { range: 'bytes=9999-' })
  await action(a, 'delete', { id })
  await request(first.url, b, undefined, 404)
  assert.deepEqual(files(), [])
  const storyMedia = await upload(a, photo)
  await action(a, 'publish', { kind: 'clip', media: [storyMedia] }, 400)
  await action(a, 'publish', { kind: 'clip', media: [await upload(a, mp4Header)] })
  await action(a, 'publish', { kind: 'story', media: [storyMedia] })
  assert.equal((await state(b)).posts.length, 2)
  advance(day)
  assert.deepEqual((await state(b)).posts.map(p => p.kind), ['clip'])
  await request(storyMedia.url, b, undefined, 404)
  members(ada)
  await request(storyMedia.url, b, undefined, 401)
})

test('the pilot entrypoint requires a proxy-supplied client IP', async t => {
  const { request } = await setup(t, { trustProxy: true })
  await request('/auth/request', null, { email: ada }, 503)
  await request('/auth/request', null, { email: ada }, 200, { 'X-Real-IP': '192.0.2.10' })
})

test('scheduled direct media stays private, cannot be repurposed, and can be cancelled before delivery', async t => {
  const { login, state, action, upload, request, advance, files } = await setup(t)
  const { token: a, id: alice } = await login(ada)
  const { token: b, id: bob } = await login(ben)
  const { token: c } = await login(chao)
  const media = [await upload(a, photo)]
  const sendAt = Date.now() + 2 * day
  const { id } = await action(a, 'message', { id: bob, media, sendAt })
  await action(a, 'publish', { kind: 'post', media }, 400)
  await action(a, 'message', { id: bob, media }, 400)
  await action(b, 'cancel', { id }, 409)
  assert.equal((await state(b)).messages.length, 0)
  await request(media[0].url, b, undefined, 404)
  await action(b, 'read', { id: alice })
  assert.equal((await state(a)).messages[0].read, false)
  const other = await upload(a, photo)
  const pending = await action(a, 'message', { id: bob, media: [other], sendAt })
  await action(a, 'cancel', { id: pending.id })
  assert.equal(files().length, 1)
  advance(2 * day + minute)
  await action(a, 'cancel', { id }, 409)
  assert.deepEqual((await state(b)).messages[0].media, media)
  await request(media[0].url, b)
  await request(media[0].url, c, undefined, 404)
  await action(a, 'message', { id: bob, text: 'Later', sendAt: sendAt + day })
  await action(b, 'block', { id: alice, on: true })
  await request(media[0].url, b, undefined, 404)
  await action(b, 'block', { id: alice, on: false })
  assert.equal((await state(a)).messages.length, 1)
})
