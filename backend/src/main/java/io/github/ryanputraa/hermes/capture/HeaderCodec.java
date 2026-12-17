package io.github.ryanputraa.hermes.capture;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Locale;

/** Turns header lists into the JSON kept in the database and back. */
public final class HeaderCodec {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<List<Header>> LIST = new TypeReference<>() {};

    private HeaderCodec() {}

    public static String write(List<Header> headers) {
        try {
            return MAPPER.writeValueAsString(headers);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    public static List<Header> read(String json) {
        try {
            return MAPPER.readValue(json, LIST);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("stored headers aren't valid JSON", e);
        }
    }

    /** First value of a header, matched without regard to case. */
    public static String first(List<Header> headers, String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        for (Header h : headers) {
            if (h.name().toLowerCase(Locale.ROOT).equals(lower)) return h.value();
        }
        return null;
    }
}
