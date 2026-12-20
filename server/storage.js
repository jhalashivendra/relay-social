import { DatabaseSync } from 'node:sqlite'
import { join } from 'node:path'
import { mkdirSync, readdirSync, unlinkSync } from 'node:fs'

export const minute = 60_000, hour = 60 * minute, day = 24 * hour
export class RequestError extends Error {
  constructor(status, message) {
    super(message)
    this.status = status
  }
}
export function requireThat(condition, message = 'Invalid request.', status = 400) {
  if (!condition) throw new RequestError(status, message)
}

export function storage(folder) {
  const files = join(folder, 'media')
  mkdirSync(files, { recursive: true, mode: 0o700 })
  const db = new DatabaseSync(join(folder, 'relay.sqlite'))
  db.exec(`
    PRAGMA journal_mode = WAL;
    PRAGMA foreign_keys = ON;
    PRAGMA busy_timeout = 2000;
    CREATE TABLE IF NOT EXISTS users (
      id TEXT PRIMARY KEY, email TEXT UNIQUE NOT NULL, active INTEGER DEFAULT 1,
      name TEXT, bio TEXT DEFAULT '', city TEXT DEFAULT '', zone TEXT DEFAULT 'UTC',
      avatar TEXT DEFAULT ''
    );
    CREATE TABLE IF NOT EXISTS codes (
      email TEXT PRIMARY KEY, digest BLOB, expires INTEGER, attempts INTEGER DEFAULT 0
    );
    CREATE TABLE IF NOT EXISTS sessions (
      digest BLOB PRIMARY KEY, user TEXT REFERENCES users, expires INTEGER
    );
    CREATE TABLE IF NOT EXISTS limits (key TEXT PRIMARY KEY, count INTEGER, expires INTEGER);
    CREATE TABLE IF NOT EXISTS follows (
      follower TEXT REFERENCES users, target TEXT REFERENCES users, PRIMARY KEY(follower,target)
    );
    CREATE TABLE IF NOT EXISTS blocks (
      blocker TEXT REFERENCES users, target TEXT REFERENCES users, PRIMARY KEY(blocker,target)
    );
    CREATE TABLE IF NOT EXISTS posts (
      id TEXT PRIMARY KEY, author TEXT REFERENCES users, kind TEXT, text TEXT, created INTEGER
    );
    CREATE TABLE IF NOT EXISTS media (
      url TEXT PRIMARY KEY, owner TEXT REFERENCES users, mime TEXT, bytes INTEGER, created INTEGER,
      post TEXT REFERENCES posts ON DELETE CASCADE, position INTEGER
    );
    CREATE TABLE IF NOT EXISTS garbage (url TEXT PRIMARY KEY);
    CREATE TRIGGER IF NOT EXISTS collect AFTER DELETE ON media BEGIN
      INSERT INTO garbage VALUES(OLD.url);
    END;
    CREATE TABLE IF NOT EXISTS likes (
      user TEXT REFERENCES users, post TEXT REFERENCES posts ON DELETE CASCADE, PRIMARY KEY(user,post)
    );
    CREATE TABLE IF NOT EXISTS saves (
      user TEXT REFERENCES users, post TEXT REFERENCES posts ON DELETE CASCADE, PRIMARY KEY(user,post)
    );
    CREATE TABLE IF NOT EXISTS comments (
      id TEXT PRIMARY KEY, post TEXT REFERENCES posts ON DELETE CASCADE,
      author TEXT REFERENCES users, text TEXT, created INTEGER
    );
    CREATE TABLE IF NOT EXISTS messages (
      id TEXT PRIMARY KEY, sender TEXT REFERENCES users, recipient TEXT REFERENCES users,
      text TEXT, post TEXT REFERENCES posts ON DELETE SET NULL, created INTEGER, read INTEGER DEFAULT 0
    );
    CREATE TABLE IF NOT EXISTS attachments (
      message TEXT PRIMARY KEY REFERENCES messages ON DELETE CASCADE,
      url TEXT UNIQUE REFERENCES media ON DELETE CASCADE
    );
    CREATE TRIGGER IF NOT EXISTS collect_attachment AFTER DELETE ON attachments BEGIN
      DELETE FROM media WHERE url=OLD.url;
    END;
    CREATE TABLE IF NOT EXISTS reports (
      reporter TEXT REFERENCES users, post TEXT, reason TEXT, created INTEGER, PRIMARY KEY(reporter,post)
    );
    CREATE INDEX IF NOT EXISTS media_post ON media(post, position);
    CREATE INDEX IF NOT EXISTS messages_sender ON messages(sender);
    CREATE INDEX IF NOT EXISTS messages_recipient ON messages(recipient);
  `)
  const statements = new Map()
  function sql(query) {
    if (!statements.has(query)) statements.set(query, db.prepare(query))
    return statements.get(query)
  }
  function transaction(work) {
    db.exec('BEGIN IMMEDIATE')
    try {
      const result = work()
      db.exec('COMMIT')
      return result
    } catch (error) {
      db.exec('ROLLBACK')
      throw error
    }
  }
  function pathFor(url) {
    requireThat(/^\/media\/[a-f0-9-]{36}$/.test(url))
    return join(files, url.substring(7))
  }
  // Clean incomplete uploads after an unclean shutdown. One process owns the data directory.
  for (const name of readdirSync(files)) {
    if (/^[a-f0-9-]{36}$/.test(name) && !sql('SELECT 1 FROM media WHERE url=?').get('/media/' + name)) {
      unlinkSync(join(files, name))
    }
  }
  function collect() {
    for (const { url } of sql('SELECT url FROM garbage').all()) {
      try { unlinkSync(pathFor(url)) } catch (e) {
        if (e.code !== 'ENOENT') {
          console.error('Unable to remove expired media. Check storage permissions.')
          continue
        }
      }
      sql('DELETE FROM garbage WHERE url=?').run(url)
    }
  }
  function expire(now) {
    transaction(() => {
      sql('DELETE FROM posts WHERE kind=\'story\' AND created<=?').run(now - day)
      sql('DELETE FROM media WHERE post IS NULL AND created<=? AND url NOT IN (SELECT avatar FROM users) AND url NOT IN (SELECT url FROM attachments)').run(now - day)
      sql('DELETE FROM messages WHERE post IS NULL AND id NOT IN (SELECT message FROM attachments) AND text=\'\'').run()
      sql('DELETE FROM codes WHERE expires<=?').run(now)
      sql('DELETE FROM sessions WHERE expires<=?').run(now)
      sql('DELETE FROM limits WHERE expires<=?').run(now)
    })
    collect()
  }
  return { sql, transaction, expire, collect, pathFor, close: () => db.close() }
}
