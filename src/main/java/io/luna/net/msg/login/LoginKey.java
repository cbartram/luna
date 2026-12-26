package io.luna.net.msg.login;

import com.google.gson.JsonParseException;
import io.luna.util.GsonUtils;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * The server's private RSA key, which decrypts the username, password and cipher seeds that a client sends at login.
 * <p>
 * Every server needs a key of its own, so none is shipped. {@code ./gradlew rsakeygen} makes a pair, and the client
 * has to hold the public half of the same pair.
 *
 * @param modulus The modulus, which the public key shares.
 * @param exponent The private exponent.
 * @author cbartram
 */
public record LoginKey(BigInteger modulus, BigInteger exponent) {

    /**
     * Where the server reads its key from.
     */
    public static final Path PATH = Paths.get("data", "net", "rsa", "rsapriv.json");

    /**
     * Private exponents are about as long as the modulus. Anything this short is the exponent of a public key.
     */
    private static final int MAX_PUBLIC_EXPONENT_BITS = 32;

    /**
     * Reads a key written by {@code ./gradlew rsakeygen}. No error message or cause repeats what the file holds, since
     * startup failures are logged.
     *
     * @param path The path to the private key.
     * @return The key.
     * @throws IOException If the file exists but cannot be read.
     * @throws IllegalStateException If the file is missing or does not hold a private key.
     */
    public static LoginKey load(Path path) throws IOException {
        if (!Files.isRegularFile(path)) {
            throw new IllegalStateException("There is no login key at " + path.toAbsolutePath() + ". Create one with " +
                    "`./gradlew rsakeygen -PrsaOutputDir=data/net/rsa` and give the client its public half, or mount " +
                    "it into the container. See data/net/rsa/README.md.");
        }
        LoginKey key;
        try {
            key = GsonUtils.readAsType(path, LoginKey.class);
        } catch (JsonParseException e) {
            key = null;
        }
        if (key == null || key.modulus == null || key.exponent == null || key.modulus.signum() <= 0 ||
                key.exponent.signum() <= 0 || key.exponent.bitLength() <= MAX_PUBLIC_EXPONENT_BITS || key.exponent.compareTo(key.modulus) >= 0) {
            throw new IllegalStateException("The login key at " + path.toAbsolutePath() + " is not a private key. It " +
                    "has to be the rsapriv.json that `./gradlew rsakeygen` writes, not rsapub.json.");
        }
        return key;
    }

    /**
     * Decrypts a login block.
     *
     * @param encrypted The bytes the client encrypted with the public key.
     * @return The decrypted bytes.
     */
    byte[] decrypt(byte[] encrypted) {
        return new BigInteger(encrypted).modPow(exponent, modulus).toByteArray();
    }

    /**
     * Leaves out the values, so that the key cannot end up in a log.
     */
    @Override
    public String toString() {
        return "LoginKey[" + modulus.bitLength() + " bits]";
    }
}
