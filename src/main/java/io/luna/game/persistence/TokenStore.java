package io.luna.game.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

import static org.apache.logging.log4j.util.Unbox.box;

/**
 * Remembers secrets that stand in for a password, so that they still work after a server restart.
 * <p>
 * A secret is 32 random bytes that only its holder has. Memory and the file hold its SHA-256, so nobody can sign in with
 * a copy of the file. Every token also names the credential it was given out for, as a fingerprint. Whoever accepts a
 * token compares that with the current credential, so that a changed password ends every token made with the old one.
 * <p>
 * A token expires when it was not used for the store's lifetime. When the file cannot be written, tokens keep working
 * until the server stops.
 *
 * @author cbartram
 */
public final class TokenStore {

    /**
     * How many random bytes make up a secret.
     */
    public static final int SECRET_BYTES = 32;

    /**
     * How old the last recorded use of a token gets before another use is written to the file.
     */
    private static final Duration USE_PRECISION = Duration.ofDays(1);

    private static final Logger logger = LogManager.getLogger();

    private static final Gson GSON = new Gson();

    /**
     * What is known about one secret.
     *
     * @param hash The SHA-256 of the secret.
     * @param owner The canonical name of the account it signs in, or {@code null} if it belongs to none.
     * @param credential The {@link #fingerprint} of the credential it was given out for.
     * @param used When it was last used, in epoch milliseconds and at most a day behind.
     */
    public record Token(String hash, String owner, String credential, long used) {
    }

    private final Path file;

    private final Clock clock;

    private final Duration lifetime;

    private final int perOwner;

    /**
     * The tokens by the hash of their secret, or {@code null} until they are first needed.
     */
    private Map<String, Token> tokens;

    /**
     * @param file Where the tokens are kept. It is read when they are first needed.
     * @param clock Tells when tokens expire.
     * @param lifetime How long an unused token lasts.
     * @param perOwner How many tokens one owner can have. The one that was not used for longest makes way for a new one.
     */
    public TokenStore(Path file, Clock clock, Duration lifetime, int perOwner) {
        this.file = file;
        this.clock = clock;
        this.lifetime = lifetime;
        this.perOwner = perOwner;
    }

    /**
     * @return A short text that differs for every credential and does not tell what the credential is.
     */
    public static String fingerprint(String credential) {
        return hash(credential.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Remembers a new secret.
     *
     * @param secret The secret, {@link #SECRET_BYTES} random bytes.
     * @param owner The canonical name of the account it signs in, or {@code null} if it belongs to none.
     * @param credential The {@link #fingerprint} of the credential its holder just proved to have.
     */
    public synchronized Token add(byte[] secret, String owner, String credential) {
        if (secret.length != SECRET_BYTES) {
            throw new IllegalArgumentException("A secret needs " + SECRET_BYTES + " bytes.");
        }
        Map<String, Token> all = tokens();
        all.values().removeIf(this::isExpired);
        List<Token> owned = all.values().stream().filter(it -> Objects.equals(it.owner, owner))
                .sorted(Comparator.comparingLong(Token::used)).toList();
        owned.stream().limit(Math.max(0, owned.size() - perOwner + 1)).forEach(it -> all.remove(it.hash));
        Token token = new Token(hash(secret), owner, credential, clock.millis());
        all.put(token.hash, token);
        write();
        return token;
    }

    /**
     * Finds the token of a secret, unless it expired. This does not count as a use.
     */
    public synchronized Optional<Token> find(byte[] secret) {
        return Optional.ofNullable(tokens().get(hash(secret))).filter(it -> !isExpired(it));
    }

    /**
     * Starts a token's lifetime again, because it was accepted.
     *
     * @return The token as it is now.
     */
    public synchronized Token use(Token token) {
        if (clock.millis() - token.used < USE_PRECISION.toMillis() || !tokens().containsKey(token.hash)) {
            return token;
        }
        Token renewed = new Token(token.hash, token.owner, token.credential, clock.millis());
        tokens().put(renewed.hash, renewed);
        write();
        return renewed;
    }

    /**
     * @return When a token expires if it is not used again.
     */
    public Instant expires(Token token) {
        return Instant.ofEpochMilli(token.used).plus(lifetime);
    }

    /**
     * @return Every token that has not expired.
     */
    public synchronized List<Token> all() {
        return tokens().values().stream().filter(it -> !isExpired(it)).toList();
    }

    /**
     * Forgets tokens, so that their secrets sign nobody in any more.
     *
     * @return How many there were.
     */
    public synchronized int removeIf(Predicate<Token> condition) {
        int before = tokens().size();
        if (tokens().values().removeIf(condition)) {
            write();
        }
        return before - tokens().size();
    }

    private boolean isExpired(Token token) {
        return !clock.instant().isBefore(expires(token));
    }

    private Map<String, Token> tokens() {
        if (tokens == null) {
            tokens = read();
        }
        return tokens;
    }

    /**
     * Reads the file. Without a readable one there are no tokens, and their holders have to enter a password again.
     */
    private Map<String, Token> read() {
        Map<String, Token> found = new HashMap<>();
        if (Files.notExists(file)) {
            return found;
        }
        try {
            Token[] stored = GSON.fromJson(Files.readString(file), Token[].class);
            for (Token token : stored == null ? new Token[0] : stored) {
                if (token != null && token.hash != null && token.credential != null) {
                    found.put(token.hash, token);
                }
            }
        } catch (IOException | JsonParseException e) {
            logger.error("{} cannot be read, so everybody in it has to sign in again.", file, e);
        }
        return found;
    }

    private void write() {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            JsonGameSerializer.writeAtomically(file.toAbsolutePath(), GSON.toJson(tokens.values()));
        } catch (IOException e) {
            logger.error("{} cannot be written, so its {} tokens last until the server stops.", file,
                    box(tokens.size()), e);
        }
    }

    private static String hash(byte[] secret) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(secret);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java runtime has SHA-256.", e);
        }
    }
}
