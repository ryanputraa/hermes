package io.github.ryanputraa.hermes.web;

import java.util.Map;

/** A request that passed bean validation but doesn't make sense as a whole. */
public class InvalidInputException extends RuntimeException {

    private final Map<String, String> fields;

    public InvalidInputException(Map<String, String> fields) {
        super("invalid input");
        this.fields = fields;
    }

    public Map<String, String> fields() {
        return fields;
    }
}
