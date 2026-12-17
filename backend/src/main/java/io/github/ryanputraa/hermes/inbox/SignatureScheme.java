package io.github.ryanputraa.hermes.inbox;

/** Which signature format an inbox expects on incoming requests. */
public enum SignatureScheme {
    /** No check. */
    NONE,
    /** {@code X-Hub-Signature-256: sha256=<hex>} over the raw body. */
    GITHUB,
    /** {@code Stripe-Signature: t=<unix>,v1=<hex>} over {@code t + "." + body}, five minutes of tolerance. */
    STRIPE,
    /** Standard Webhooks: {@code webhook-id}, {@code webhook-timestamp}, {@code webhook-signature: v1,<base64>}. */
    STANDARD,
    /** HMAC-SHA256 of the body in a header you name, as hex or base64, with or without a {@code sha256=} prefix. */
    HMAC
}
