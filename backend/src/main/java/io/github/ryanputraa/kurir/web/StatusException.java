package io.github.ryanputraa.kurir.capture;

import org.springframework.http.HttpStatus;

/** A request to an inbox that can't be stored as it is, answered with a status that says why. */
public class RejectedCaptureException extends RuntimeException {

    private final HttpStatus status;

    public RejectedCaptureException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
