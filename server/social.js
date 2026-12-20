import { randomUUID } from 'node:crypto'
import { day, requireThat } from './storage.js'

function text(value, limit, optional = false) {
  if (value === undefined && optional) return ''
  requireThat(typeof value === 'string' && !value.includes('\x00'), 'Invalid text.')
  const trimmed = value.trim()
  requireThat(optional || trimmed, 'Please enter some text.')
  requireThat(trimmed.length <= limit, 'Text must be at most ' + limit + ' characters.')
  return trimmed
}

export function social({ sql, transaction, collect }) {
  function visible(me, user) {
    return !!sql(`SELECT 1 FROM users WHERE id=? AND active=1 AND NOT EXISTS (
        SELECT 1 FROM blocks WHERE (blocker=? AND target=?) OR (blocker=? AND target=?)
      )`).get(user, me, user, user, me)
  }
  function postFor(me, id, now) {
    const post = sql('SELECT * FROM posts WHERE id=?').get(id)
    requireThat(post && (post.kind !== 'story' || post.created > now - day) &&
      visible(me, post.author), 'This post is no longer available.', 404)
    return post
  }

  function download(me, url, now) {
    const item = sql('SELECT * FROM media WHERE url=?').get(url)
    requireThat(item && visible(me, item.owner), 'Media unavailable.', 404)
    const dm = sql('SELECT sender,recipient,created FROM attachments JOIN messages ON message=id WHERE url=?').get(url)
    if (dm) {
      requireThat((dm.sender === me || (dm.recipient === me && dm.created <= now)) &&
        visible(me, dm.recipient), 'Media unavailable.', 404)
    } else if (item.post) postFor(me, item.post, now)
    else if (item.owner !== me) {
      requireThat(sql('SELECT 1 FROM users WHERE avatar=?').get(url), 'Media unavailable.', 404)
    }
    return item
  }
  function ownedMedia(user, url) {
    requireThat(typeof url === 'string')
    const row = sql('SELECT * FROM media WHERE url=? AND owner=? AND post IS NULL AND url NOT IN (SELECT url FROM attachments)').get(url, user)
    requireThat(row, 'Upload this media again.', 400)
    return row
  }

  function state(me, now) {
    const blocked = sql('SELECT target FROM blocks WHERE blocker=?').all(me).map(r => r.target)
    const hidden = new Set(sql('SELECT blocker FROM blocks WHERE target=?').all(me).map(r => r.blocker))
    const users = new Map()
    const blockedUsers = []
    for (const { id, name, bio, city, zone, avatar } of sql('SELECT id,name,bio,city,zone,avatar FROM users WHERE active=1').all()) {
      if (blocked.includes(id)) {
        blockedUsers.push({ id, name, bio: '', city: '', zone: 'UTC', avatar: '', following: [] })
      } else if (!hidden.has(id)) users.set(id, { id, name, bio, city, zone, avatar, following: [] })
    }
    for (const { follower, target } of sql('SELECT * FROM follows').all()) {
      if (users.has(target)) users.get(follower)?.following.push(target)
    }

    const posts = new Map()
    for (const p of sql("SELECT * FROM posts WHERE kind!='story' OR created>? ORDER BY created DESC,rowid DESC").all(now - day)) {
      if (users.has(p.author)) posts.set(p.id, { ...p, likes: [], comments: [], media: [] })
    }
    for (const { post, url, mime } of sql('SELECT post,url,mime FROM media WHERE post IS NOT NULL ORDER BY position').all()) {
      posts.get(post)?.media.push({ url, video: mime.startsWith('video/') })
    }
    for (const { user, post } of sql('SELECT * FROM likes').all()) {
      if (users.has(user)) posts.get(post)?.likes.push(user)
    }
    for (const { post, ...comment } of sql('SELECT * FROM comments ORDER BY created,rowid').all()) {
      if (users.has(comment.author)) posts.get(post)?.comments.push(comment)
    }
    const saved = sql('SELECT post FROM saves WHERE user=? ORDER BY rowid DESC').all(me)
      .map(r => r.post).filter(id => posts.has(id))
    const messages = []
    for (const m of sql(`SELECT messages.*, a.url, media.mime FROM messages
        LEFT JOIN attachments a ON messages.id=a.message LEFT JOIN media ON a.url=media.url
        WHERE sender=? OR (recipient=? AND messages.created<=?) ORDER BY messages.created,messages.rowid`).all(me, me, now)) {
      if (!users.has(m.sender) || !users.has(m.recipient)) continue
      const postId = posts.has(m.post) ? m.post : ''
      if (postId || m.text || m.url) messages.push({
        media: m.url ? [{ url: m.url, video: m.mime.startsWith('video/') }] : [],
        id: m.id, from: m.sender, to: m.recipient, text: m.text,
        postId, created: m.created, read: Boolean(m.read) })
    }
    return { me, users: [...users.values(), ...blockedUsers], posts: [...posts.values()], saved, blocked, messages }
  }

  function perform(me, input, now) {
    const { op, id, on } = input
    if (op !== 'profile' && op !== 'publish') requireThat(typeof id === 'string')
    if (['like', 'save', 'follow', 'block'].includes(op)) requireThat(typeof on === 'boolean')
    if (['follow', 'message', 'read', 'block'].includes(op)) {
      requireThat(id !== me && (op === 'block' ? sql('SELECT id FROM users WHERE id=?').get(id) :
        visible(me, id)), 'This colleague is unavailable.', 404)
    }

    switch (op) {
      case 'profile': {
        const name = text(input.name, 80)
        const zone = text(input.zone, 80)
        requireThat(!/[\r\n]/.test(name) && !/^[+-]/.test(zone), 'Check your name and time zone.')
        try { new Intl.DateTimeFormat('en', { timeZone: zone }) }
        catch { requireThat(false, 'Choose a valid time zone.') }
        const avatar = text(input.avatar, 80, true)
        if (avatar) requireThat(ownedMedia(me, avatar).mime.startsWith('image/'), 'Choose a photo.')
        const old = sql('SELECT avatar FROM users WHERE id=?').get(me).avatar
        sql('UPDATE users SET name=?,bio=?,city=?,zone=?,avatar=? WHERE id=?')
          .run(name, text(input.bio, 240, true), text(input.city, 80, true), zone, avatar, me)
        if (old && old !== avatar) sql('DELETE FROM media WHERE url=?').run(old)
        return
      }
      case 'publish': {
        const { kind, media = [] } = input
        const caption = text(input.text, 2200, true)
        requireThat(['post', 'story', 'clip'].includes(kind) && Array.isArray(media))
        requireThat(media.length <= (kind === 'post' ? 10 : 1), 'Too many attachments.')
        requireThat(caption || media.length, 'Add text or attach a photo or video.')
        if (kind === 'clip') requireThat(media.length === 1, 'Choose one video.')
        const post = randomUUID()
        sql('INSERT INTO posts VALUES(?,?,?,?,?)').run(post, me, kind, caption, now)
        const { avatar } = sql('SELECT avatar FROM users WHERE id=?').get(me)
        media.forEach((m, index) => {
          const item = ownedMedia(me, m?.url)
          const video = item.mime.startsWith('video/')
          requireThat(item.url !== avatar && (m.video ?? false) === video, 'Please upload this file again.')
          requireThat(kind !== 'clip' || video, 'Choose one video.')
          sql('UPDATE media SET post=?,position=? WHERE url=?').run(post, index, item.url)
        })
        return post
      }
      case 'follow':
        sql(on ? 'INSERT OR IGNORE INTO follows VALUES(?,?)' :
          'DELETE FROM follows WHERE follower=? AND target=?').run(me, id)
        return
      case 'block':
        if (on) {
          sql('DELETE FROM messages WHERE created>? AND ((sender=? AND recipient=?) OR (sender=? AND recipient=?))')
            .run(now, me, id, id, me)
          sql('INSERT OR IGNORE INTO blocks VALUES(?,?)').run(me, id)
          sql('DELETE FROM follows WHERE (follower=? AND target=?) OR (follower=? AND target=?)').run(me, id, id, me)
        } else sql('DELETE FROM blocks WHERE blocker=? AND target=?').run(me, id)
        return
      case 'message': {
        const body = text(input.text, 2000, true)
        const post = text(input.postId, 80, true)
        if (post) {
          postFor(me, post, now)
          postFor(id, post, now)
        }
        const { media = [], sendAt = 0 } = input
        requireThat(Array.isArray(media) && media.length <= 1 && !(media.length && post))
        const item = media.length ? ownedMedia(me, media[0]?.url) : null
        if (item) requireThat(item.url !== sql('SELECT avatar FROM users WHERE id=?').get(me).avatar)
        requireThat(body || post || item, 'Add a message or share a post.')
        requireThat(sendAt === 0 || (Number.isSafeInteger(sendAt) && sendAt > now && sendAt <= now + 7 * day && !post),
          'Choose a future time within seven days.')
        const message = randomUUID()
        sql('INSERT INTO messages(id,sender,recipient,text,post,created) VALUES(?,?,?,?,?,?)')
          .run(message, me, id, body, post || null, sendAt || now)
        if (item) sql('INSERT INTO attachments VALUES(?,?)').run(message, item.url)
        return message
      }
      case 'cancel':
        requireThat(sql('DELETE FROM messages WHERE id=? AND sender=? AND created>?').run(id, me, now).changes,
          'This message has already been sent.', 409)
        return
      case 'read':
        sql('UPDATE messages SET read=1 WHERE recipient=? AND sender=? AND created<=?').run(me, id, now)
        return
    }

    const post = postFor(me, id, now)
    switch (op) {
      case 'edit':
        requireThat(me === post.author, 'Only the author can edit this post.', 403)
        sql('UPDATE posts SET text=? WHERE id=?').run(text(input.text, 2200,
          !!sql('SELECT 1 FROM media WHERE post=?').get(id)), id)
        break
      case 'delete':
        requireThat(me === post.author, 'Only the author can delete this post.', 403)
        sql('DELETE FROM posts WHERE id=?').run(id)
        break
      case 'like':
        sql(on ? 'INSERT OR IGNORE INTO likes VALUES(?,?)' :
          'DELETE FROM likes WHERE user=? AND post=?').run(me, id)
        break
      case 'save':
        sql(on ? 'INSERT OR IGNORE INTO saves VALUES(?,?)' :
          'DELETE FROM saves WHERE user=? AND post=?').run(me, id)
        break
      case 'comment': {
        const comment = randomUUID()
        sql('INSERT INTO comments VALUES(?,?,?,?,?)').run(comment, id, me, text(input.text, 1000), now)
        return comment
      }
      case 'deleteComment':
        requireThat(typeof input.commentId === 'string')
        requireThat(sql('DELETE FROM comments WHERE post=? AND id=? AND (author=? OR ?=?)')
          .run(id, input.commentId, me, me, post.author).changes, 'You cannot delete this comment.', 403)
        break
      case 'report':
        sql('INSERT OR REPLACE INTO reports VALUES(?,?,?,?)').run(me, id, text(input.text, 1000), now)
        break
      default: requireThat(false, 'Unknown action.')
    }
  }

  function action(me, input, now) {
    const id = transaction(() => perform(me, input, now))
    collect()
    return { ok: true, id }
  }
  return { state, action, download }
}
