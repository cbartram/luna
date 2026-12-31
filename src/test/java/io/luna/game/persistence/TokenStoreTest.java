package io.luna.game.persistence;

import io.luna.game.persistence.TokenStore.Token;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks that tokens outlast a restart, expire when nobody uses them and never put a secret into their file.
 *
 * @author cbartram
 */
final class TokenStoreTest {

    private static final Duration LIFETIME = Duration.ofDays(30);

    @TempDir
    private Path folder;

    private Path file;

    private Instant now = Instant.parse("2026-12-31T12:00:00Z");

    private final Clock clock = new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Instant instant() {
            return now;
        }
    };

    private TokenStore store;

    @BeforeEach
    void setUp() {
        file = folder.resolve("net").resolve("tokens.json");
        store = open();
    }

    private TokenStore open() {
        return new TokenStore(file, clock, LIFETIME, 3);
    }

    private static byte[] secret(int value) {
        byte[] secret = new byte[TokenStore.SECRET_BYTES];
        Arrays.fill(secret, (byte) value);
        return secret;
    }

    @Test
    void tokenOutlastsARestartWithoutItsSecretInTheFile() throws IOException {
        Token token = store.add(secret(1), "christian", "credential");

        assertEquals(token, open().find(secret(1)).orElseThrow());
        assertTrue(open().find(secret(2)).isEmpty());
        String stored = Files.readString(file);
        assertFalse(stored.contains(Base64.getEncoder().withoutPadding().encodeToString(secret(1))));
        assertFalse(stored.contains(Base64.getUrlEncoder().withoutPadding().encodeToString(secret(1))));
    }

    @Test
    void unusedTokenExpires() {
        store.add(secret(1), "christian", "credential");
        now = now.plus(LIFETIME).minusMillis(1);
        assertTrue(store.find(secret(1)).isPresent());
        now = now.plusMillis(1);
        assertTrue(store.find(secret(1)).isEmpty());
        assertTrue(store.all().isEmpty());
    }

    @Test
    void usingATokenStartsItsLifetimeAgain() {
        store.add(secret(1), "christian", "credential");
        now = now.plus(LIFETIME).minusMillis(1);

        Token used = store.use(store.find(secret(1)).orElseThrow());

        assertEquals(now.plus(LIFETIME), store.expires(used));
        now = now.plus(LIFETIME).minusMillis(1);
        assertTrue(open().find(secret(1)).isPresent());
    }

    @Test
    void removedTokenDoesNotComeBackByUsingIt() {
        Token token = store.add(secret(1), "christian", "credential");
        assertEquals(1, store.removeIf(it -> "christian".equals(it.owner())));
        now = now.plus(Duration.ofDays(2));

        store.use(token);

        assertTrue(store.find(secret(1)).isEmpty());
        assertTrue(open().find(secret(1)).isEmpty());
        assertEquals(0, store.removeIf(it -> true));
    }

    @Test
    void longestUnusedTokenOfAnOwnerMakesWay() {
        for (int value = 1; value <= 3; value++) {
            store.add(secret(value), "christian", "credential");
            now = now.plus(Duration.ofDays(1));
        }
        store.add(secret(10), "somebody", "credential");
        store.use(store.find(secret(1)).orElseThrow());

        store.add(secret(4), "christian", "credential");

        assertTrue(store.find(secret(1)).isPresent());
        assertTrue(store.find(secret(2)).isEmpty());
        assertTrue(store.find(secret(3)).isPresent());
        assertTrue(store.find(secret(4)).isPresent());
        assertTrue(store.find(secret(10)).isPresent());
    }

    @Test
    void damagedFileCountsAsEmpty() throws IOException {
        Files.createDirectories(file.getParent());
        for (String damage : new String[]{"", "\0\0\0", "[null, {}]", "{\"a\": 1}", "[{\"hash\":"}) {
            Files.writeString(file, damage);
            assertTrue(open().all().isEmpty(), damage);
        }
        store.add(secret(1), null, "credential");
        assertTrue(open().find(secret(1)).isPresent());
    }

    @Test
    void secretOfAnotherLengthIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> store.add(new byte[8], "christian", "credential"));
    }

    @Test
    void fingerprintsDifferAndHideTheCredential() {
        assertEquals(TokenStore.fingerprint("one"), TokenStore.fingerprint("one"));
        assertNotEquals(TokenStore.fingerprint("one"), TokenStore.fingerprint("two"));
        assertFalse(TokenStore.fingerprint("one").contains("one"));
    }
}
