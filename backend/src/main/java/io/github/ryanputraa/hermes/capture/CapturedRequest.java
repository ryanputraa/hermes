package io.github.ryanputraa.hermes.capture;

import io.github.ryanputraa.hermes.inbox.Inbox;
import io.github.ryanputraa.hermes.signature.SignatureStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
public class CapturedRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "inbox_id")
    private Inbox inbox;

    @Column(nullable = false, length = 16)
    private String method;

    /** What came after {@code /h/<slug>}, starting with a slash, or empty. */
    @Column(nullable = false, length = 2048)
    private String path;

    @Column(name = "query_string", length = 8192)
    private String query;

    /** The headers as a JSON list of {@code {name, value}}. */
    @Column(nullable = false, length = 65536)
    private String headers;

    @Column(length = 300)
    private String contentType;

    // VARBINARY in H2 and bytea in Postgres; without this Hibernate wants a BLOB for anything this big.
    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(length = 16777216)
    private byte[] body;

    /** The size the sender sent, which is more than {@code body.length} when the body was cut. */
    @Column(nullable = false)
    private long bodySize;

    @Column(nullable = false)
    private boolean truncated;

    @Column(length = 100)
    private String remoteAddr;

    @Column(nullable = false)
    private Instant receivedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SignatureStatus signatureStatus;

    @Column(length = 300)
    private String signatureDetail;

    protected CapturedRequest() {}

    public CapturedRequest(
            Inbox inbox,
            String method,
            String path,
            String query,
            String headers,
            String contentType,
            byte[] body,
            long bodySize,
            boolean truncated,
            String remoteAddr,
            Instant receivedAt) {
        this.inbox = inbox;
        this.method = method;
        this.path = path;
        this.query = query;
        this.headers = headers;
        this.contentType = contentType;
        this.body = body;
        this.bodySize = bodySize;
        this.truncated = truncated;
        this.remoteAddr = remoteAddr;
        this.receivedAt = receivedAt;
        this.signatureStatus = SignatureStatus.UNCHECKED;
    }

    public void setSignature(SignatureStatus status, String detail) {
        this.signatureStatus = status;
        this.signatureDetail = detail;
    }

    public Long getId() {
        return id;
    }

    public Inbox getInbox() {
        return inbox;
    }

    public String getMethod() {
        return method;
    }

    public String getPath() {
        return path;
    }

    public String getQuery() {
        return query;
    }

    public String getHeaders() {
        return headers;
    }

    public String getContentType() {
        return contentType;
    }

    public byte[] getBody() {
        return body == null ? new byte[0] : body;
    }

    public long getBodySize() {
        return bodySize;
    }

    public boolean isTruncated() {
        return truncated;
    }

    public String getRemoteAddr() {
        return remoteAddr;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public SignatureStatus getSignatureStatus() {
        return signatureStatus;
    }

    public String getSignatureDetail() {
        return signatureDetail;
    }
}
