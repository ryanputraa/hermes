# kurir

A self-hosted webhook inbox and relay. Point GitHub, Stripe or any other sender at a kurir URL, see every request it
sends, check its signature, and pass it on to the app on your laptop or anywhere else, with retries and a log of every
try.

```
sender ──POST──▶ https://kurir.example.com/h/k7m2xq9p4rtv/github ──▶ stored, signature checked
                                                                 └─▶ forwarded to http://localhost:3000/github (3 tries)
```

## What it does

- **Inboxes** with hard-to-guess slugs. Any method to `/h/<slug>` or anything below it is stored: method, sub-path,
  raw query, every header (repeats and order kept), the raw body, the sender's address and the time.
- **Your own reply** per inbox: status, content type and body, so you can test how a sender handles errors.
- **Signature checks** on arrival, for GitHub (`X-Hub-Signature-256`), Stripe (`Stripe-Signature`, with the
  five-minute timestamp window), Standard Webhooks (`webhook-id`, `webhook-timestamp`, `webhook-signature`) and plain
  HMAC-SHA256 in a header you name (hex or base64, `sha256=` prefix optional). Each request is marked VALID, INVALID,
  MISSING or UNCHECKED, with a reason you can act on, such as "check the secret".
- **Forwarding** to a URL with the sub-path and query added. It retries network errors, 408, 429 and 5xx with
  doubling backoff, and does not retry other answers. Every try is logged with its status, time and the start of the
  response.
- **Replay** any stored request, to the inbox's forward URL or to a URL you give.
- **Live stream** of new requests over server-sent events.
- **Limits**: bodies past `max-body-size` are cut and marked; each inbox keeps its newest N requests; anything older
  than `retention` is deleted.
- H2 out of the box, Postgres with the `postgres` profile.

## Run it

```bash
cd backend
KURIR_ADMIN_TOKEN=change-me ./gradlew bootRun
```

Or with Docker:

```bash
docker build -t kurir .
docker run -p 8080:8080 -e KURIR_ADMIN_TOKEN=change-me -v kurir-data:/app/data kurir
```

Leave `KURIR_ADMIN_TOKEN` unset and kurir makes one at startup and prints it in the log.

## Use it

```bash
TOKEN=change-me
API=http://localhost:8080/api

# Make an inbox that checks GitHub signatures and forwards to your local app
curl -s -X POST $API/inboxes -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{
  "name": "GitHub app",
  "slug": "github-dev",
  "signatureScheme": "GITHUB",
  "signatureSecret": "my-webhook-secret",
  "forwardUrl": "http://localhost:3000/webhooks",
  "forwardEnabled": true
}'

# Send it something, as GitHub would
BODY='{"zen":"Keep it simple."}'
SIG="sha256=$(printf '%s' "$BODY" | openssl dgst -sha256 -hmac my-webhook-secret | cut -d' ' -f2)"
curl -s http://localhost:8080/h/github-dev/push -H "X-Hub-Signature-256: $SIG" -d "$BODY"

# See what arrived, then the full request with its signature result and delivery log
curl -s "$API/inboxes/1/requests" -H "Authorization: Bearer $TOKEN"
curl -s "$API/requests/1" -H "Authorization: Bearer $TOKEN"

# Replay it somewhere else
curl -s -X POST "$API/requests/1/replay" -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"url":"https://staging.example.com/webhooks"}'

# Follow new requests live
curl -N "$API/inboxes/1/stream?token=$TOKEN"
```

## API

All of `/api` needs `Authorization: Bearer <token>`. The live stream also takes `?token=`, because browsers can't set
headers on an `EventSource`.

| Method | Path | What it does |
|---|---|---|
| any | `/h/{slug}/**` | Capture a request (public) |
| GET, POST | `/api/inboxes` | List or create inboxes |
| GET, PUT, DELETE | `/api/inboxes/{id}` | Read, change or delete an inbox |
| DELETE | `/api/inboxes/{id}/requests` | Delete its requests, keep the inbox |
| GET | `/api/inboxes/{id}/requests?before=&limit=` | Requests, newest first |
| GET | `/api/inboxes/{id}/stream` | Server-sent events, one `request` event per capture |
| GET, DELETE | `/api/requests/{id}` | Full request with headers, body and deliveries |
| GET | `/api/requests/{id}/raw` | The body as it arrived |
| POST | `/api/requests/{id}/replay` | Send it again, optional `{"url": ...}` |

Bodies come back as `{"encoding":"utf8","content":...}`, or `base64` when they aren't valid UTF-8. The signing secret
is never returned; `signatureSecretSet` says whether one is stored. Send `""` to clear it.

## Settings

| Property | Env | Default |
|---|---|---|
| `kurir.admin-token` | `KURIR_ADMIN_TOKEN` | made at startup |
| `kurir.max-body-size` | `KURIR_MAX_BODY_SIZE` | `1MB` |
| `kurir.retention` | `KURIR_RETENTION` | `168h` |
| `kurir.forward.attempts` | | `3` |
| `kurir.forward.backoff` | | `2s`, doubling |
| `kurir.forward.timeout` | | `10s` |

For Postgres, run with `SPRING_PROFILES_ACTIVE=postgres` and set `KURIR_DB_URL`, `KURIR_DB_USER` and
`KURIR_DB_PASSWORD`. Behind a reverse proxy, set `server.forward-headers-strategy=native` so the sender's address is
the real one.

## Security notes

- Anyone with an inbox URL can post to it, so slugs are 12 random characters by default.
- Forward and replay targets are set by the admin, and kurir will call any http or https URL they name, including
  ones on your private network. Don't hand the admin token to anyone you wouldn't give that reach.

## Status

The API, capture, signature checks, forwarding and live stream are done and tested (53 tests, including a real Tomcat
run for raw multipart bodies and the live stream). A web UI is planned but not built yet; for now the API and
`curl -N` on the stream are the way in. The Postgres profile has its own migration but hasn't been run against a live
Postgres yet.

## Tests

```bash
cd backend && ./gradlew test
```

## License

MIT
