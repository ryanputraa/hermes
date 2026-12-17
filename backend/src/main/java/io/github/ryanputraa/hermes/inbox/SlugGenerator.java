package io.github.ryanputraa.hermes.inbox;

import java.security.SecureRandom;
import java.util.random.RandomGenerator;

/** Makes inbox slugs that are hard to guess, since anyone with the URL can post to the inbox. */
public class SlugGenerator {

    private static final char[] ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789".toCharArray();

    private final RandomGenerator random;
    private final int length;

    public SlugGenerator() {
        this(new SecureRandom(), 12);
    }

    public SlugGenerator(RandomGenerator random, int length) {
        this.random = random;
        this.length = length;
    }

    public String next() {
        char[] out = new char[length];
        for (int i = 0; i < length; i++) {
            out[i] = ALPHABET[random.nextInt(ALPHABET.length)];
        }
        return new String(out);
    }
}
