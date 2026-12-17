# Hermes

A self-hosted webhook inbox and relay. Point GitHub, Stripe or any other sender at a Hermes URL and watch each request
arrive live, with its signature checked. Hermes can also pass every request on to the app on your laptop, retry when
that fails, and send any request again later.

One jar, one port, no account anywhere.

![An inbox in Hermes: the live request list on the left, a GitHub push with a valid signature on the right](docs/inbox.png)

```
sender ──POST──▶ https://hermes.example.com/h/github-dev/push ──▶ stored, signature checked, shown live
                                                              └─▶ forwarded to http://localhost:3000/webhooks/push
```

## Features

- **Inboxes** at `/h/<slug>`. Any method to the inbox URL or anything below it is stored: method, sub-path, raw query,
  every header in order with repeats, the raw body, the sender's address and the time.
- **Signature checks** for GitHub, Stripe, [Standard Webhooks](https://www.standardwebhooks.com/) (Svix, Resend, Clerk
  and others) and plain HMAC-SHA256. Each request is marked *valid*, *invalid*, *missing* or *not checked*, with a
  reason you can act on, such as "the timestamp is more than 5 minutes off".
- **Forwarding** to your app with the sub-path and query added. Network errors, 408, 429 and 5xx are retried with
  doubling backoff. Every try is logged with its status, time and the start of the answer.
- **Replay** any stored request to the inbox's target or to any other URL.
- **A live web UI**: requests appear as they arrive, with headers, query, pretty JSON, raw text or a hex dump for binary
  bodies, the delivery log, and *copy as curl*. Light and dark, and it works on a phone.
- **Your own reply** per inbox (status, content type, body), to test how a sender handles errors.
- **Limits that hold**: each inbox keeps its newest N requests, a retention period removes old ones, large bodies are
  cut and marked, and forwarding loops stop after five hops.
- **H2** out of the box, **Postgres** with one setting.

| Dark mode, a Stripe event with a stale timestamp | On a phone |
|---|---|
| ![Dark mode, showing why a Stripe signature failed](docs/dark.png) | ![The request list and a request's delivery log on a phone](docs/mobile.png) |

| Binary bodies as a hex dump | Every forward try, with the answer |
|---|---|
| ![A multipart upload shown as a hex dump](docs/hex.png) | ![The delivery log of a request that got a 502, then a 200](docs/deliveries.png) |

| All inboxes | Inbox settings |
|---|---|
| ![The inbox list with each inbox's URL, signature check and forward target](docs/inboxes.png) | ![The settings form for a Stripe inbox](docs/settings.png) |

## Quick start

You need Java 21.

Take `hermes-0.1.0.jar` from the [latest release](https://github.com/ryanputraa/hermes/releases), or build it yourself,
which needs Node 22 as well:

```bash
git clone https://github.com/ryanputraa/hermes.git && cd hermes
(cd frontend && npm ci && npm run build)    # builds the web UI into the backend's static folder
(cd backend && ./gradlew bootJar)           # makes backend/build/libs/hermes-0.1.0.jar
```

Run it:

```bash
HERMES_ADMIN_TOKEN=change-me java -jar hermes-0.1.0.jar
```

Open <http://localhost:8080> and sign in with the token. Without `HERMES_ADMIN_TOKEN`, Hermes makes a new token at every
start and prints it in the log:

```
WARN ... AdminToken : No hermes.admin-token set. Generated one for this run: 737e0ced1358e5e9...
```

Data goes to `./data/hermes.mv.db` (H2), in the folder you start Hermes from.

Just want to look around? `java -jar hermes-0.1.0.jar --spring.profiles.active=demo` starts with four sample inboxes and
a dozen requests in an in-memory database. The token is `demo`.

### With Docker

```bash
docker build -t hermes .
docker run -p 8080:8080 -e HERMES_ADMIN_TOKEN=change-me -v hermes-data:/app/data hermes
```

Each release also publishes `ghcr.io/ryanputraa/hermes:<version>` and `:latest`.

## Send a test webhook

Make an inbox in the UI (*New inbox*), or with the API:

```bash
TOKEN=change-me
API=http://localhost:8080/api

curl -s -X POST $API/inboxes -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{
  "name": "GitHub app",
  "slug": "github-dev",
  "signatureScheme": "GITHUB",
  "signatureSecret": "my-webhook-secret",
  "forwardUrl": "http://localhost:3000/webhooks",
  "forwardEnabled": true
}'
```

Send it a webhook signed the way GitHub signs them:

```bash
BODY='{"zen":"Keep it logically awesome."}'
SIG="sha256=$(printf '%s' "$BODY" | openssl dgst -sha256 -hmac my-webhook-secret | cut -d' ' -f2)"
curl -i 'http://localhost:8080/h/github-dev/push?ref=main' \
  -H 'Content-Type: application/json' -H 'X-GitHub-Event: ping' -H "X-Hub-Signature-256: $SIG" -d "$BODY"
```

```
HTTP/1.1 200
X-Hermes-Request-Id: 1
Content-Type: application/json

{"ok":true}
```

It shows up in the UI at once, marked *Valid*. Your app on port 3000 gets `POST /webhooks/push?ref=main` with the same
headers and body, plus `X-Hermes-Request-Id` and `X-Hermes-Hops`. From the command line:

```bash
curl -s "$API/inboxes/1/requests" -H "Authorization: Bearer $TOKEN"   # newest first
curl -s "$API/requests/1" -H "Authorization: Bearer $TOKEN"           # headers, body, signature, deliveries
curl -N "$API/inboxes/1/stream?token=$TOKEN"                          # follow new requests live
```

## Signature setup

Pick the sender in the inbox settings and paste its secret. The secret is stored on the server and never shown again;
leave the field empty when editing to keep it.

**GitHub.** In the repository's or app's webhook settings, set the payload URL to the inbox URL, the content type to
`application/json`, and a secret. Hermes checks `X-Hub-Signature-256`.

**Stripe.** Add a webhook endpoint in the Stripe dashboard with the inbox URL, and use its signing secret, `whsec_...`.
Hermes checks `Stripe-Signature` and refuses timestamps more than five minutes off, as Stripe's own libraries do. To
try it by hand:

```bash
curl -s -X POST $API/inboxes -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"name":"Stripe","slug":"stripe-dev","signatureScheme":"STRIPE","signatureSecret":"whsec_test_123"}'
BODY='{"id":"evt_1","type":"invoice.paid"}'
TS=$(date +%s)
SIG=$(printf '%s.%s' "$TS" "$BODY" | openssl dgst -sha256 -hmac whsec_test_123 | cut -d' ' -f2)
curl -s http://localhost:8080/h/stripe-dev -H "Stripe-Signature: t=$TS,v1=$SIG" -d "$BODY"
```

**Standard Webhooks** (Svix, Resend, Clerk and others). Use the `whsec_...` secret the sender gives you. Hermes checks
`webhook-id`, `webhook-timestamp` and `webhook-signature`, with the same five-minute window. By hand:

```bash
SECRET=whsec_MfKQ9r8GKYqrTwjUPD8ILPZIo2LaLaSw
curl -s -X POST $API/inboxes -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d "{\"name\":\"Resend\",\"slug\":\"resend-dev\",\"signatureScheme\":\"STANDARD\",\"signatureSecret\":\"$SECRET\"}"
BODY='{"type":"email.delivered"}'
ID=msg_2Lh9KHUk9Fc5mG2n; TS=$(date +%s)
KEY=$(printf '%s' "${SECRET#whsec_}" | base64 -d | od -An -tx1 | tr -d ' \n')
SIG=$(printf '%s.%s.%s' "$ID" "$TS" "$BODY" | openssl dgst -sha256 -mac HMAC -macopt hexkey:$KEY -binary | base64)
curl -s http://localhost:8080/h/resend-dev -H "webhook-id: $ID" -H "webhook-timestamp: $TS" \
  -H "webhook-signature: v1,$SIG" -d "$BODY"
```

**Any other HMAC-SHA256 sender**, such as Shopify (`X-Shopify-Hmac-Sha256`) or your own services. Name the header that
carries the signature. Hermes takes the HMAC-SHA256 of the raw body as hex, base64 or base64url, with or without a
`sha256=` prefix:

```bash
curl -s -X POST $API/inboxes -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"name":"Shop","slug":"shop-dev","signatureScheme":"HMAC","signatureSecret":"s3cret","signatureHeader":"X-Shop-Signature"}'
BODY='{"order":42}'
SIG=$(printf '%s' "$BODY" | openssl dgst -sha256 -hmac s3cret | cut -d' ' -f2)
curl -s http://localhost:8080/h/shop-dev -H "X-Shop-Signature: sha256=$SIG" -d "$BODY"
```

A signature check never turns a request away: senders always get the inbox's reply, and the verdict is for you.

## Forwarding

Set *Forward to* on an inbox and tick *Forward each request as it arrives*. Whatever follows the inbox URL is added to
the target: `/h/github-dev/push?ref=main` goes to `http://localhost:3000/webhooks/push?ref=main`. Method, headers and
body are passed on as they arrived, except hop-by-hop headers such as `Host` and `Connection`.

- Each try has one deadline (`hermes.forward.timeout`) for connecting, sending and reading the answer. Only the first
  8 KB of the answer is read.
- Network errors, 408, 429 and 5xx are retried, `hermes.forward.attempts` tries in all, waiting `hermes.forward.backoff`
  and doubling. Other answers, such as a 400 or 401, are final.
- The request list shows where each forward stands: *Sending*, *Retrying (n)*, the status code, or *No answer*.
- A request whose body was cut at `hermes.max-body-size` is not forwarded, since the target would get something else.
- Hermes adds `X-Hermes-Hops` and stops at five, so two inboxes forwarding to each other can't loop forever.

Hermes has to be able to reach your app: run it on your laptop next to the app, or on a server that reaches it through
a tunnel or a private network.

## Replay

Open a request and press **Re-forward** to send it to the inbox's target again (this works even with automatic
forwarding off), or **Replay to...** to send it once to any URL, used exactly as written. **Copy as curl** gives you a
command that sends the same request from your own shell; binary bodies are piped through `base64 -d`.

```bash
curl -s -X POST $API/requests/1/replay -H "Authorization: Bearer $TOKEN"
curl -s -X POST $API/requests/1/replay -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"url":"http://localhost:3000/other"}'
```

Each call answers with the delivery it made, and every replay is added to the request's delivery log.

## Configuration

Set these as properties (`--hermes.retention=24h`) or environment variables (`HERMES_RETENTION=24h`).

| Property | Environment | Default | What it does |
|---|---|---|---|
| `hermes.admin-token` | `HERMES_ADMIN_TOKEN` | made at startup | Token for the UI and API |
| `hermes.max-body-size` | `HERMES_MAX_BODY_SIZE` | `1MB` | Bodies past this are cut and marked; at most `16MB` |
| `hermes.retention` | `HERMES_RETENTION` | `168h` | Requests older than this are deleted (checked every 10 minutes) |
| `hermes.forward.attempts` | `HERMES_FORWARD_ATTEMPTS` | `3` | Tries per forward, 1 to 20 |
| `hermes.forward.backoff` | `HERMES_FORWARD_BACKOFF` | `2s` | Wait before the second try, doubling after |
| `hermes.forward.timeout` | `HERMES_FORWARD_TIMEOUT` | `10s` | Deadline for one whole try |
| `server.port` | `SERVER_PORT` | `8080` | |
| `spring.profiles.active` | `SPRING_PROFILES_ACTIVE` | | `postgres` or `demo` |

Settings that can't work, such as zero attempts or a 100 MB body limit, stop Hermes at startup with a message saying
which one.

**Postgres.** Start with `SPRING_PROFILES_ACTIVE=postgres` and set `HERMES_DB_URL`
(default `jdbc:postgresql://localhost:5432/hermes`), `HERMES_DB_USER` and `HERMES_DB_PASSWORD` (both default to
`hermes`). The schema is created on first start.

**Behind a reverse proxy**, set `SERVER_FORWARD_HEADERS_STRATEGY=native` so Hermes records the sender's real address,
and turn off response buffering for `/api/inboxes/*/stream` (in nginx, `proxy_buffering off`) so the live feed isn't
held back.

## API

Everything under `/api` needs `Authorization: Bearer <token>`. The live stream also accepts `?token=`, because browsers
can't set headers on an `EventSource`; no other endpoint does.

| Method | Path | What it does |
|---|---|---|
| any | `/h/{slug}/**` | Capture a request (public). Answers with the inbox's reply and `X-Hermes-Request-Id` |
| GET | `/api/auth` | `{"ok":true}` if the token is right |
| GET, POST | `/api/inboxes` | List or create inboxes |
| GET, PUT, DELETE | `/api/inboxes/{id}` | Read, change or delete an inbox |
| DELETE | `/api/inboxes/{id}/requests` | Delete its requests, keep the inbox |
| GET | `/api/inboxes/{id}/requests?before={id}&limit=50` | Request summaries, newest first, up to 200 a page |
| GET | `/api/inboxes/{id}/stream` | Live feed (server-sent events) |
| GET, DELETE | `/api/requests/{id}` | A request with headers, body, signature verdict and deliveries |
| GET | `/api/requests/{id}/raw` | The body as it arrived, as a download |
| POST | `/api/requests/{id}/replay` | Send it again; optional body `{"url": "..."}` |

Inbox fields: `name` (required), `slug` (3 to 40 of `a-z`, `0-9`, `-`; random if left out; fixed after creation),
`signatureScheme` (`NONE`, `GITHUB`, `STRIPE`, `STANDARD`, `HMAC`), `signatureSecret` (write only; `""` clears it),
`signatureHeader` (for `HMAC`), `forwardUrl`, `forwardEnabled`, `maxRequests` (1 to 10,000, default 500),
`responseStatus` (200 to 599), `responseContentType`, `responseBody`. A `PUT` needs `name`; other fields left out keep
their value. Invalid input gets a 400 with a message per field: `{"error":"invalid input","fields":{"slug":"..."}}`.

Request bodies come back as `{"encoding":"utf8","content":"..."}`, or `"base64"` when they aren't valid UTF-8.
Summaries carry `forward`, where forwarding or a replay stands: `state` (`sending`, `ok` or `failed`), `kind`
(`FORWARD` or `REPLAY`), `tries`, `statusCode` and `error`; it is `null` if the request was never sent on.

The stream sends `ready` once connected, `request` for each new request, `update` when a request's forward state
changes, and `deleted` when the inbox is deleted. A comment line keeps the connection open every 25 seconds.

Capture answers that aren't the inbox's reply: `404` for an unknown slug, `414` for a path over 2,048 or a query over
8,192 characters, `431` for more than 64 KB of headers, `501` for a method name over 16 characters. Replay answers
`409` for a request whose body was cut.

## Security notes

- Anyone with an inbox URL can send to it. Generated slugs are 12 random characters; choose your own only when you
  don't mind it being guessed. Use signature checks to tell real senders from others.
- The admin token opens everything. Use a long random one, and put Hermes behind HTTPS when it's on the internet,
  since the token and webhook contents travel with every request. The UI keeps the token in the browser tab's session
  storage, which is cleared when the tab closes.
- Forward and replay targets can be any http or https URL, including ones on your private network. That is on purpose
  (it's how Hermes reaches `localhost:3000`), so treat the admin token like shell access to wherever Hermes runs.
- Signatures are compared in constant time. Captured bodies are never rendered as HTML: the UI shows them as text, and
  `/raw` serves them as downloads with `nosniff`. The UI and API send a strict Content-Security-Policy and refuse to be
  framed.
- Secrets are stored in the database as given, so that Hermes can check signatures. Protect the database like any
  other store of secrets.

## FAQ and limitations

**Does Hermes give me a public URL?** No. Run it somewhere senders can reach, or put a tunnel in front of it.

**What happens to retries when Hermes stops?** Forwards waiting for a retry are given up on shutdown: retries live in
memory, not in a queue. Requests themselves are always stored before Hermes answers the sender, so you can replay them.

**How big can a body be?** Up to `hermes.max-body-size`, at most 16 MB. Beyond that the start is kept and the request is
marked as cut; it can't be forwarded or replayed, and its signature can't be checked.

**Is there more than one user?** No. There is one admin token, and anyone who has it sees every inbox.

**Can I run several instances against one database?** Hermes is built to run as one instance. The live feed and retries
live in each instance's memory, so a browser would only see requests that arrived at the instance it is connected to.

**How does it compare?** Like [webhook.site](https://webhook.site) and [smee.io](https://smee.io), Hermes shows you
what senders send, and like [Hookdeck](https://hookdeck.com) it relays with retries; unlike them, it is one small jar
you run yourself, so webhook contents and secrets stay on your machines, without their hosting, scale or team
features.

## Development

```bash
cd backend && ./gradlew test        # backend tests; coverage report in build/reports/jacoco
cd frontend && npm test             # web UI tests
cd frontend && npm run typecheck
```

For working on the UI, run `./gradlew bootRun` in `backend` and `npm run dev` in `frontend`; Vite sends `/api` and
`/h` to port 8080. To run the backend tests against Postgres:

```bash
./gradlew test -PtestDbUrl=jdbc:postgresql://localhost:5432/hermes_test -PtestDbUser=hermes -PtestDbPassword=hermes
```

To release, bump `version` in `backend/build.gradle.kts`, add a section to `CHANGELOG.md`, and push a tag such as
`v0.1.0`. The release workflow builds the jar, attaches it to a GitHub release and publishes the image to ghcr.io.

## License

[MIT](LICENSE)
