// Local, restricted operator tool. Do not expose over HTTP.
import { DatabaseSync } from 'node:sqlite'
import { existsSync } from 'node:fs'
import { join } from 'node:path'

const [command, post] = process.argv.slice(2)
const file = join(process.env.DATA_DIR ?? '', 'relay.sqlite')
if (!process.env.DATA_DIR || !existsSync(file)) throw Error('Set DATA_DIR to the active Relay data folder.')
const db = new DatabaseSync(file)
db.exec('PRAGMA foreign_keys=ON; PRAGMA busy_timeout=2000;')

try {
  if (command === 'list') {
    const reports = db.prepare(`
      SELECT reports.post, reports.reason, reports.created, posts.author, posts.kind, posts.text
      FROM reports LEFT JOIN posts ON posts.id=reports.post ORDER BY reports.created DESC`).all()
    console.log(JSON.stringify(reports, null, 2))
  } else if (['dismiss', 'remove'].includes(command) && post) {
    db.exec('BEGIN IMMEDIATE')
    if (!db.prepare('SELECT 1 FROM reports WHERE post=?').get(post)) {
      throw Error('There are no open reports for this post.')
    }
    if (command === 'remove') db.prepare('DELETE FROM posts WHERE id=?').run(post)
    db.prepare('DELETE FROM reports WHERE post=?').run(post)
    db.exec('COMMIT')
    console.log(command === 'remove' ? 'Removed post and closed its reports.' : 'Closed all reports on this post.')
  } else {
    console.error('Use node moderate.js list | dismiss POST_ID | remove POST_ID')
    process.exitCode = 1
  }
} finally { db.close() }
