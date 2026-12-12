package io.github.ryanputraa.kurir.signature;

public enum SignatureStatus {
    /** The inbox doesn't check signatures. */
    UNCHECKED,
    VALID,
    INVALID,
    /** The inbox expects a signature and the request carried none. */
    MISSING
}
