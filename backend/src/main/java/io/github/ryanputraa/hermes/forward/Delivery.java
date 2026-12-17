package io.github.ryanputraa.hermes.forward;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;

/** One try at sending a captured request somewhere else. */
@Entity
public class Delivery {

    public enum Kind {
        /** Sent by the inbox's forwarding rule. */
        FORWARD,
        /** Sent by hand from the UI or API. */
        REPLAY
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "request_id", nullable = false)
    private long requestId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Kind kind;

    static final int MAX_TARGET = 4096;
    static final int MAX_ERROR = 500;

    @Column(nullable = false, length = MAX_TARGET)
    private String target;

    @Column(nullable = false)
    private int attempt;

    private Integer statusCode;

    @Column(length = MAX_ERROR)
    private String error;

    @Column(nullable = false)
    private long durationMs;

    @Column(length = 2000)
    private String responseSnippet;

    @Column(nullable = false)
    private Instant deliveredAt;

    protected Delivery() {}

    public Delivery(long requestId, Kind kind, String target, int attempt, Forwarder.Attempt result, Instant at) {
        this.requestId = requestId;
        this.kind = kind;
        // A forward URL, path and query can together be longer than the column, and a bad URL's error quotes it
        // whole. Both are only shown, so keep the start rather than lose the record of the try.
        this.target = cut(target, MAX_TARGET);
        this.attempt = attempt;
        this.statusCode = result.statusCode();
        this.error = cut(result.error(), MAX_ERROR);
        this.durationMs = result.durationMs();
        this.responseSnippet = result.snippet();
        this.deliveredAt = at;
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    public boolean succeeded() {
        return statusCode != null && statusCode >= 200 && statusCode < 300;
    }

    public Long getId() {
        return id;
    }

    public long getRequestId() {
        return requestId;
    }

    public Kind getKind() {
        return kind;
    }

    public String getTarget() {
        return target;
    }

    public int getAttempt() {
        return attempt;
    }

    public Integer getStatusCode() {
        return statusCode;
    }

    public String getError() {
        return error;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public String getResponseSnippet() {
        return responseSnippet;
    }

    public Instant getDeliveredAt() {
        return deliveredAt;
    }
}
