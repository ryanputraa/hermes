package io.github.ryanputraa.hermes.capture;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * A body as the API shows it: text when the bytes are valid UTF-8, base64 otherwise, so binary uploads survive the
 * trip through JSON.
 */
public record Body(String encoding, String content) {

    public static Body of(byte[] bytes) {
        try {
            String text = StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
            return new Body("utf8", text);
        } catch (CharacterCodingException e) {
            return new Body("base64", Base64.getEncoder().encodeToString(bytes));
        }
    }
}
