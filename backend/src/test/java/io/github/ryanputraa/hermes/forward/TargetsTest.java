package io.github.ryanputraa.hermes.forward;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TargetsTest {

    @Test
    void baseAlone() {
        assertThat(Targets.join("http://localhost:3000/hook", "", null)).isEqualTo("http://localhost:3000/hook");
    }

    @Test
    void appendsPathWithoutDoubleSlash() {
        assertThat(Targets.join("http://x/api/", "/github/push", null)).isEqualTo("http://x/api/github/push");
        assertThat(Targets.join("http://x/api", "/github", null)).isEqualTo("http://x/api/github");
    }

    @Test
    void mergesQueries() {
        assertThat(Targets.join("http://x/hook?token=1", "/a", "b=2")).isEqualTo("http://x/hook/a?token=1&b=2");
        assertThat(Targets.join("http://x/hook", "", "b=2")).isEqualTo("http://x/hook?b=2");
        assertThat(Targets.join("http://x/hook?token=1", null, "")).isEqualTo("http://x/hook?token=1");
    }
}
