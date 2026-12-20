import { createHmac, timingSafeEqual, randomInt, randomUUID, randomBytes, createHash } from 'node:crypto'
import { readFileSync } from 'node:fs'
import { day, hour, minute, RequestError, requireThat } from './storage.js'

const emailPattern = /^(?!.*\.\.)[a-z0-9](?:[a-z0-9_.+-]{0,62}[a-z0-9_+-])?@nvidia\.com$/
const badSession = 'Please sign in again.'
const badCode = 'Invalid or expired code. Check your inbox or request another code.'
const hash = text => createHash('sha256').update(text).digest()
function normalize(value) {
  requireThat(typeof value === 'string' && /^[\x20-\x7e]+$/.test(value), 'Enter a valid company email.')
  const email = value.trim().toLowerCase()
  requireThat(emailPattern.test(email), 'Use an @nvidia.com email address.')
  return email
}

export function auth({ sql, transaction }, { roster, secret, sendCode }) {
  if (!roster || !secret || secret.length < 32 || typeof sendCode !== 'function') {
    throw Error('Configure an employee roster, a secret (at least 32 bytes), and mail delivery.')
  }
  const digest = (email, code) => createHmac('sha256', secret).update(email + ':' + code).digest()
  let previous, allowed
  // Treat the roster as administrator-owned input. Missing or malformed files fail closed.
  function syncRoster(now = Date.now()) {
    let input
    try { input = readFileSync(roster, 'utf8') } catch {}
    if (input === undefined) throw new RequestError(503, 'Employee directory unavailable.')
    if (input === previous) return
    const lines = input.split(/\r?\n/).map(s => s.trim()).filter(s => s && !s.startsWith('#'))
    let employees
    try { employees = new Set(lines.map(normalize)) }
    catch { throw new RequestError(503, 'Invalid employee directory configuration.') }
    transaction(() => {
      for (const { email, active } of sql('SELECT email,active FROM users').all()) {
        if (active !== Number(employees.has(email))) {
          sql('UPDATE users SET active=? WHERE email=?').run(Number(!active), email)
        }
      }
      sql(`DELETE FROM messages WHERE created>? AND (sender IN (SELECT id FROM users WHERE active=0)
          OR recipient IN (SELECT id FROM users WHERE active=0))`).run(now)
      sql('DELETE FROM sessions WHERE user IN (SELECT id FROM users WHERE active=0)').run()
      for (const { email } of sql('SELECT email FROM codes').all()) {
        if (!employees.has(email)) sql('DELETE FROM codes WHERE email=?').run(email)
      }
    })
    previous = input
    allowed = employees
  }
  syncRoster()

  function limit(key, n, interval, now) {
    const { count } = sql(`INSERT INTO limits VALUES (?,1,?) ON CONFLICT(key) DO UPDATE SET
      count=CASE WHEN expires<=? THEN 1 ELSE count+1 END,
      expires=CASE WHEN expires<=? THEN excluded.expires ELSE expires END RETURNING count`)
      .get(key, now + interval, now, now)
    requireThat(count <= n, 'Too many requests. Please try again later.', 429)
  }

  function request(input, ip, now) {
    limit('requests:' + ip, 80, hour, now)
    const email = normalize(input.email)
    limit('resend:' + email, 1, minute, now)
    limit('send:' + email, 5, hour, now)
    // Respond identically for all syntactically valid company addresses, even on SMTP failure.
    if (!allowed.has(email)) return
    const code = String(randomInt(1_000_000)).padStart(6, '0')
    const signed = digest(email, code)
    sql('INSERT OR REPLACE INTO codes (email,digest,expires) VALUES(?,?,?)').run(email, signed, now + 10 * minute)
    Promise.resolve().then(() => sendCode(email, code)).catch(() => {
      console.error('A sign-in email failed. Check the SMTP relay.')
      sql('DELETE FROM codes WHERE email=? AND digest=?').run(email, signed)
    })
  }
  function verify(input, ip, now) {
    limit('attempts:' + ip, 200, hour, now)
    const email = normalize(input.email)
    limit('verify:' + email, 20, hour, now)
    const entry = sql('SELECT * FROM codes WHERE email=?').get(email)
    const valid = typeof input.code === 'string' && /^\d{6}$/.test(input.code)
    if (!entry || !allowed.has(email) || now >= entry.expires || !valid ||
        !timingSafeEqual(digest(email, input.code), entry.digest)) {
      if (entry && entry.attempts >= 4) sql('DELETE FROM codes WHERE email=?').run(email)
      else sql('UPDATE codes SET attempts=attempts+1 WHERE email=?').run(email)
      throw new RequestError(401, badCode)
    }
    return transaction(() => {
      sql('DELETE FROM codes WHERE email=?').run(email)
      const name = email.split('@')[0].replace(/[._+-]/g, ' ').replace(/\b[a-z]/g, s => s.toUpperCase())
      sql('INSERT OR IGNORE INTO users(id,email,name) VALUES(?,?,?)').run(randomUUID(), email, name)
      const { id } = sql('SELECT id FROM users WHERE email=?').get(email)
      const token = randomBytes(32).toString('base64url')
      sql('INSERT INTO sessions VALUES(?,?,?)').run(hash(token), id, now + 7 * day)
      return { token }
    })
  }
  function authenticate(req, now) {
    const token = req.headers.authorization?.match(/^Bearer ([a-zA-Z0-9_-]{43})$/)?.[1]
    requireThat(token, badSession, 401)
    const session = hash(token)
    const user = sql(`SELECT user FROM sessions JOIN users ON user=users.id
      WHERE active=1 AND digest=? AND expires>?`).get(session, now)
    requireThat(user, badSession, 401)
    return { id: user.user, session }
  }
  return { syncRoster, request, verify, authenticate, limit,
    logout: session => sql('DELETE FROM sessions WHERE digest=?').run(session) }
}
