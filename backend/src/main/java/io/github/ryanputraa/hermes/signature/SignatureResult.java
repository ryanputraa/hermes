package io.github.ryanputraa.hermes.signature;

/** The outcome of a signature check, with a short reason a person can act on. */
public record SignatureResult(SignatureStatus status, String detail) {

    public static final SignatureResult UNCHECKED = new SignatureResult(SignatureStatus.UNCHECKED, null);

    static SignatureResult valid(String detail) {
        return new SignatureResult(SignatureStatus.VALID, detail);
    }

    static SignatureResult invalid(String detail) {
        return new SignatureResult(SignatureStatus.INVALID, detail);
    }

    static SignatureResult missing(String header) {
        return new SignatureResult(SignatureStatus.MISSING, "no " + header + " header");
    }
}
