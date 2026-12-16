# Changelog

All notable changes to kurir are listed here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and versions follow [Semantic Versioning](https://semver.org/).

## [0.1.0] - 2026-12-16

First release.

### Added

- Inboxes at `/h/<slug>` that store every request, whatever the method or sub-path: headers in order, raw query,
  raw body (cut and marked past `kurir.max-body-size`), sender address and time.
- A reply of your choosing per inbox: status, content type and body.
- Signature checks for GitHub, Stripe (with its five-minute timestamp window), Standard Webhooks (Svix, Resend, Clerk
  and others) and plain HMAC-SHA256 in a header you name, as hex, base64 or base64url. Each request is marked valid,
  invalid, missing or not checked, with a reason.
- Forwarding to a URL of your choosing, with the sub-path and query added, retries with doubling backoff on network
  errors, 408, 429 and 5xx, one deadline per try, and a log of every try with the start of the answer.
- Replay of any stored request to the inbox's forward URL or to any other URL.
- A live feed over server-sent events: new requests, forward progress and inbox deletion.
- Per-inbox limits on how many requests are kept, and a server-wide retention period.
- A web UI served from the same jar: sign in with the admin token, list, create, edit and delete inboxes, watch
  requests arrive live, read headers, query, pretty JSON, raw text or a hex dump of binary bodies, copy a request as
  a curl command, re-forward and replay. Light and dark themes, works on phones.
- A `demo` profile that fills an in-memory database with sample inboxes and requests.
- H2 by default, Postgres with the `postgres` profile.
- A Docker image and a jar on each GitHub release.

### Security

- The admin token is checked on the decoded request path, so encoded or parameterised paths such as `/%61pi/...` or
  `/api;x=1/...` can't get past it.
- Forwarding marks each request with `X-Kurir-Hops` and stops after five hops, so an inbox that forwards to itself or
  to another inbox in a circle can't loop.
- The web UI and API send a strict Content-Security-Policy, `X-Frame-Options: DENY`, `nosniff` and
  `Referrer-Policy: no-referrer`. Stored bodies are only ever downloaded as attachments.

[0.1.0]: https://github.com/ryanputraa/kurir/releases/tag/v0.1.0
