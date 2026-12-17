# Changelog

All notable changes to Hermes are listed here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and versions follow [Semantic Versioning](https://semver.org/).

## [Unreleased]

### Changed

- Renamed the project from kurir to Hermes (settings `kurir.*` are now `hermes.*`, environment variables `KURIR_*` are now `HERMES_*`).
  The repository is now `ryanputraa/hermes`, the Java package `io.github.ryanputraa.hermes`, the jar
  `hermes-<version>.jar` and the image `ghcr.io/ryanputraa/hermes`; the admin token is set with `HERMES_ADMIN_TOKEN`.
  Forwarded requests carry `X-Hermes-Hops` and `X-Hermes-Request-Id`, the default H2 file is `./data/hermes.mv.db`,
  and the web UI keeps its token and theme under `hermes.token` and `hermes.theme`.

### Fixed

- A forward or replay to a URL longer than 4,096 characters (a long query string, say) is now logged. The database
  refused the try's record, so the delivery log stayed empty, retries stopped after the first try, and a request
  that wasn't forwarded (a loop or a cut body) got a 500 instead of the inbox's reply.
- The request list no longer skips requests when *Load older* is used after a live update for a request further
  down than the page shown, such as a re-forward of an old request opened from a link. The update put that request
  into the list out of turn, and older requests then loaded from below it.
- When the live feed reconnects after more than a page of requests arrived, the request list starts over from the
  newest instead of putting that page above the old list with the requests in between missing.

## [0.1.0] - 2026-12-16

First release.

### Added

- Inboxes at `/h/<slug>` that store every request, whatever the method or sub-path: headers in order, raw query,
  raw body (cut and marked past `hermes.max-body-size`), sender address and time.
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
- Forwarding marks each request with `X-Hermes-Hops` and stops after five hops, so an inbox that forwards to itself or
  to another inbox in a circle can't loop.
- The web UI and API send a strict Content-Security-Policy, `X-Frame-Options: DENY`, `nosniff` and
  `Referrer-Policy: no-referrer`. Stored bodies are only ever downloaded as attachments.

[Unreleased]: https://github.com/ryanputraa/hermes/compare/v0.1.0...HEAD
[0.1.0]: https://github.com/ryanputraa/hermes/releases/tag/v0.1.0
