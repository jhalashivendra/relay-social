import nodemailer from 'nodemailer'
import { createApi } from './api.js'

process.umask(0o077)
function env(key) {
  const value = process.env[key]
  if (!value) throw Error('Missing configuration: ' + key)
  return value
}
const port = Number(process.env.PORT ?? 8090)
const smtpPort = Number(process.env.SMTP_PORT ?? 587)
const from = env('SMTP_FROM')
const mail = nodemailer.createTransport({
  host: env('SMTP_HOST'),
  port: smtpPort,
  secure: smtpPort === 465,
  requireTLS: true,
  tls: { minVersion: 'TLSv1.2', rejectUnauthorized: true },
  auth: { user: env('SMTP_USER'), pass: env('SMTP_PASSWORD') },
  disableFileAccess: true,
  disableUrlAccess: true
})
const api = createApi({
  folder: env('DATA_DIR'),
  roster: env('EMPLOYEE_FILE'),
  secret: env('OTP_SECRET'),
  trustProxy: true,
  sendCode: (to, code) => mail.sendMail({
    to, from, subject: 'Relay sign-in code',
    text: 'Your Relay sign-in code is ' + code + '. It expires in 10 minutes. Never share this code. If you did not request it, ignore this message.'
  })
})
api.listen(port, '127.0.0.1', () => console.info('Relay listening on loopback port', port))
