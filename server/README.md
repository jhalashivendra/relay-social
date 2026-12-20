# Relay pilot server

The Android app can connect to one private API origin. This server stores shared profiles, a feed, stories, clips, reactions, saved items, comments, direct conversations, blocks and reports. Its database starts empty. The Android demo stays on the phone.

## Local verification

With Node.js 24, run these commands in `server/`. The tests use disposable SQLite databases, a loopback HTTP port and simulated inboxes. They need neither SMTP credentials nor any real employee records.

```sh
node --test
```

The service entry point uses Nodemailer. Install its pinned dependency using pnpm before starting the service.

```sh
pnpm install --frozen-lockfile --ignore-scripts
```

## Configure a small internal pilot

1. Use a dedicated host account and a private, encrypted volume for the data directory. Run one process per directory. Keep mail credentials, the roster, data and backups outside the repository. Restrict the host and proxy to the approved internal network.
2. Configure a trusted operator or directory export to write an up-to-date UTF-8 roster file with one active employee's full `@nvidia.com` address per line. Blank lines and lines beginning with `#` are ignored. Give the server read-only access. Replace the file atomically. Never include groups, shared mailboxes, aliases, service users or recycled addresses. Accounts are keyed by email, so reassigning an address would grant the new owner access to the existing account.
3. Provision an approved SMTP account for one-time codes. Inject these variables through your service manager or secrets provider.

| Variable | Value |
|---|---|
| `DATA_DIR` | Absolute path to the server's private, writable storage |
| `EMPLOYEE_FILE` | Absolute path to the active employee roster |
| `OTP_SECRET` | Independent high-entropy secret, e.g. the output of `openssl rand -hex 32` |
| `SMTP_HOST` | Name on the SMTP relay's TLS certificate |
| `SMTP_PORT` | 587 by default for required STARTTLS, or 465 for implicit TLS |
| `SMTP_USER`, `SMTP_PASSWORD` | Relay credentials |
| `SMTP_FROM` | Authorized sender mailbox |
| `PORT` | Local service port, default 8090 |

4. Run `node main.js`. It binds only to `127.0.0.1`. Put a trusted HTTPS reverse proxy on the same host. Configure a certificate chain trusted by the phones and disable caching and sensitive logs. Overwrite `X-Real-IP` with the actual client IP, since this service uses it for rate limiting. The application rejects requests missing that header. Prevent untrusted users from directly accessing the loopback port.

Example location inside an existing internal TLS-enabled nginx virtual host

```nginx
location / {
    client_max_body_size 100m;
    client_body_timeout 300s;
    proxy_http_version 1.1;
    proxy_set_header X-Real-IP $remote_addr;
    proxy_request_buffering off;
    proxy_buffering off;
    proxy_cache off;
    proxy_pass http://127.0.0.1:8090;
}
```

5. From the Android project root, point a test build at the root of that origin. Substitute your actual approved host for the placeholder below.

```sh
./gradlew :app:assembleDebug -PapiBaseUrl=https://relay.example.invalid
```

6. Verify the flow with two authorized test identities. Sign in on two devices, publish a photo, confirm it appears on the other account, reply, exchange a message, then remove one address from the roster and confirm its next refresh and media requests fail. Check how the device handles stale or previously downloaded content before using sensitive material.

## Access and retention

The server checks the roster for every request. A missing or malformed file rejects traffic. An empty roster revokes everyone. A removal observed by the server revokes that account's codes and sessions and hides its profile and posts. Re-adding the same address restores its history. This implementation cannot independently check employment or detect a stale directory export. Alert on missed updates. A roster change cannot recall data already delivered or stop a stream already underway.

For syntactically valid addresses, code requests return the same acknowledgement even if the address is absent or delivery later fails. Monitor SMTP errors. The six-digit code expires in ten minutes, allows five attempts and is replaced on resend. A mailbox can request one per minute and five per hour. There are additional IP limits. Only an HMAC of each code and a digest of each bearer token are stored. Sessions last seven days and can be revoked via logout. Rotating the OTP secret invalidates pending codes. It leaves currently issued sessions intact.

Uploaded media is authenticated and owner-only until attached. Other active, unblocked pilot participants can then view it. There is no followers-only audience. Following is a feed filter. Direct messages are limited to the sender and recipient through the API. The operator can read server data. Blocking removes follows and hides content and conversations on both sides. Unblocking restores visibility of previous conversations.

The API caps each upload at 100 MiB and each account at 4 GiB. The server recognizes common JPEG, PNG, GIF, WebP, AVIF, HEIF, HEIC, MP4, 3GP, QuickTime and WebM signatures. Device codec support varies. The service preserves original bytes and metadata. Stories become unavailable after 24 hours. A minute-by-minute cleanup removes expired stories and uploads left unattached for 24 hours. Deleted media is queued for removal from disk. Other data persists until deleted. Backups, files already downloaded and SQLite free pages require separate retention controls.

## Review reports

Only a trusted operator with local database access should run these commands. Set `DATA_DIR` as above and run in `server/`. Listing shows report reasons and current post text. A deleted or expired post has no remaining preview. Avoid copying this output into public logs. Review the post in the pilot app if needed. Use the listed post ID for either decision.

```sh
node moderate.js list
node moderate.js dismiss POST_ID
node moderate.js remove POST_ID
```

Dismissal closes all reports on that post. Removal deletes the post and closes its reports. A running server cleans up the files on its next maintenance pass. There is no external moderation notification or immutable audit log.

## Scope and production work

Use synthetic or explicitly cleared pilot material. Each refresh returns a full visible snapshot of users, posts and conversations. The database and original media live on one host. This design suits a small pilot. Company-wide use would require workload testing, pagination, durable object storage, monitored backups and recovery testing. Confirm corporate identity requirements with IT, preferably adopting the company's approved SSO and lifecycle controls before a wider rollout. Email codes are a single factor. The pilot has no malware scanner, transcoding, metadata stripping, content classification or end-to-end message encryption. Review these gaps along with audit, moderation, legal hold and retention requirements before collecting sensitive content.

For implementation context, the [Nodemailer transport documentation](https://nodemailer.com/smtp) describes the TLS options in `main.js`. The [OWASP authentication guide](https://cheatsheetseries.owasp.org/cheatsheets/Authentication_Cheat_Sheet.html) discusses generic responses and login throttling.

### Message delivery

The API accepts an optional `sendAt` in Unix milliseconds on a direct message. Zero means immediate delivery. Pending messages must be within seven days and cannot reference a shared post. The sender can cancel with the `cancel` action and the message ID. The recipient sees the message and any attachment in the first refresh after its delivery time. The server checks the timestamp independently when serving the attachment. A block cancels pending messages in both directions, and an observed roster removal cancels messages to or from that account. A direct attachment remains private to the conversation and cannot be attached to a public post later.
