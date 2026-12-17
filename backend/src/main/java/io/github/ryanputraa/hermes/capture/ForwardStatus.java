package io.github.ryanputraa.hermes.capture;

import io.github.ryanputraa.hermes.forward.Delivery;

/**
 * Where sending a request on stands, for the request list.
 *
 * @param state {@code ok} once a try got a 2xx; {@code sending} while a try is on the wire or a retry is waiting;
 *     otherwise {@code failed}
 * @param kind whether the last try was the inbox's forwarding or a replay; null while the first try is under way
 * @param tries which try of its run the last one was
 * @param statusCode the target's answer to the last try, if it answered
 * @param error why the last try failed without an answer, if it did
 */
public record ForwardStatus(String state, Delivery.Kind kind, int tries, Integer statusCode, String error) {

    public static final String SENDING = "sending";
    public static final String OK = "ok";
    public static final String FAILED = "failed";

    static ForwardStatus of(Delivery last, boolean inFlight) {
        if (last == null) {
            return inFlight ? new ForwardStatus(SENDING, null, 0, null, null) : null;
        }
        // A run is still marked in flight for a moment after its last try is saved; a 2xx is final either way.
        String state = last.succeeded() ? OK : inFlight ? SENDING : FAILED;
        return new ForwardStatus(state, last.getKind(), last.getAttempt(), last.getStatusCode(), last.getError());
    }
}
