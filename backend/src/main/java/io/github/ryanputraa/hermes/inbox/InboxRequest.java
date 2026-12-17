package io.github.ryanputraa.hermes.inbox;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body of create and update calls. Fields left null keep their current value, or the default on create. */
public record InboxRequest(
        @NotBlank @Size(max = 120) String name,
        @Pattern(regexp = "[a-z0-9][a-z0-9-]{2,39}", message = "3 to 40 lowercase letters, digits or dashes")
                String slug,
        @Min(200) @Max(599) Integer responseStatus,
        @Size(max = 200) String responseContentType,
        @Size(max = 16384) String responseBody,
        @Size(max = 2048) String forwardUrl,
        Boolean forwardEnabled,
        @Min(1) @Max(10000) Integer maxRequests,
        SignatureScheme signatureScheme,
        @Size(max = 512) String signatureSecret,
        @Size(max = 200) String signatureHeader) {

    public static InboxRequest named(String name) {
        return new InboxRequest(name, null, null, null, null, null, null, null, null, null, null);
    }
}
