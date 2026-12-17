package io.github.ryanputraa.hermes.web;

import org.springframework.http.HttpStatus;

/** A request that can't be served as asked, answered with a status and a reason a person can act on. */
public class StatusException extends RuntimeException {

    private final HttpStatus status;

    public StatusException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
