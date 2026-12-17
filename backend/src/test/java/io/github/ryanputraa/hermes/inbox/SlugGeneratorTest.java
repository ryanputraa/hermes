package io.github.ryanputraa.hermes.inbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SlugGeneratorTest {

    @Test
    void slugsUseOnlyUnambiguousCharacters() {
        SlugGenerator gen = new SlugGenerator(new Random(1), 12);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 500; i++) {
            String slug = gen.next();
            assertThat(slug).hasSize(12).matches("[a-hj-km-np-z2-9]+");
            seen.add(slug);
        }
        assertThat(seen).hasSize(500);
    }

    @Test
    void urlCheck() {
        assertThat(InboxService.isHttpUrl("https://example.com/hook")).isTrue();
        assertThat(InboxService.isHttpUrl("http://localhost:3000")).isTrue();
        assertThat(InboxService.isHttpUrl("ftp://example.com")).isFalse();
        assertThat(InboxService.isHttpUrl("not a url")).isFalse();
        assertThat(InboxService.isHttpUrl("https:///nohost")).isFalse();
    }
}
