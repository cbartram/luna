package io.luna.net.client;

import io.luna.net.msg.login.LoginKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks that the server only starts with a private login key, and that a wrong file never reaches the log.
 *
 * @author cbartram
 */
final class LoginKeyTest {

    private static final BigInteger MODULUS = BigInteger.ONE.shiftLeft(1023).add(BigInteger.valueOf(12345));
    private static final BigInteger EXPONENT = BigInteger.ONE.shiftLeft(1022).add(BigInteger.valueOf(6789));

    @TempDir
    private Path directory;

    @Test
    void readsTheFormatOfTheGenerator() throws IOException {
        LoginKey key = LoginKey.load(write(MODULUS.toString(), EXPONENT.toString()));

        assertEquals(MODULUS, key.modulus());
        assertEquals(EXPONENT, key.exponent());
        assertFalse(key.toString().contains(EXPONENT.toString()));
        assertFalse(key.toString().contains(MODULUS.toString()));
    }

    @Test
    void namesTheCommandWhenTheKeyIsMissing() {
        var failure = assertThrows(IllegalStateException.class,
                () -> LoginKey.load(directory.resolve("rsapriv.json")));

        assertTrue(failure.getMessage().contains("rsakeygen"));
    }

    @Test
    void refusesThePublicHalf() throws IOException {
        assertRefused(write(MODULUS.toString(), "65537"));
    }

    @Test
    void refusesIncompleteFiles() throws IOException {
        assertRefused(Files.writeString(directory.resolve("empty.json"), ""));
        assertRefused(Files.writeString(directory.resolve("object.json"), "{}"));
        assertRefused(write("0", EXPONENT.toString()));
        assertRefused(write(EXPONENT.toString(), MODULUS.toString()));
        assertRefused(write(MODULUS.toString(), EXPONENT.negate().toString()));
    }

    @Test
    void doesNotRepeatAMalformedKey() throws IOException {
        assertRefused(write(MODULUS.toString(), EXPONENT + "x"));
    }

    private static void assertRefused(Path path) {
        var failure = assertThrows(IllegalStateException.class, () -> LoginKey.load(path));

        assertFalse(failure.getMessage().contains(EXPONENT.toString()));
        assertNull(failure.getCause());
    }

    private Path write(String modulus, String exponent) throws IOException {
        return Files.writeString(directory.resolve("key.json"), """
                {
                  "modulus": "%s",
                  "exponent": "%s"
                }
                """.formatted(modulus, exponent));
    }
}
