package io.luna.game;

import io.luna.game.persistence.TokenStore;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;

/**
 * The logins that players saved on their computers, which let them play without typing their password.
 * <p>
 * A login belongs to one account and to the password it was saved with, so changing the password ends all of them. The
 * methods read and write a file, so call them on a login worker.
 *
 * @author cbartram
 */
final class SavedLogins {

    private static final Path FILE = Path.of("data", "net", "saved_logins.json");

    /**
     * On how many computers an account can stay logged in.
     */
    private static final int PER_ACCOUNT = 10;

    private final TokenStore tokens;

    /**
     * @param tokens Where the logins are kept, or {@code null} to not save any.
     */
    SavedLogins(TokenStore tokens) {
        this.tokens = tokens;
    }

    /**
     * @param days How many days a login lasts without being used, or 0 to not save any.
     */
    static SavedLogins open(int days) {
        return new SavedLogins(days <= 0 ? null :
                new TokenStore(FILE, Clock.systemUTC(), Duration.ofDays(days), PER_ACCOUNT));
    }

    /**
     * Lets a secret log in to an account whose password was just entered.
     *
     * @param username The canonical account name.
     * @param passwordHash The account's stored password hash.
     * @param secret The secret that the client made up.
     * @return Whether the secret will work.
     */
    boolean save(String username, String passwordHash, byte[] secret) {
        if (tokens == null || passwordHash == null) {
            return false;
        }
        tokens.add(secret, username, TokenStore.fingerprint(passwordHash));
        return true;
    }

    /**
     * Checks a secret that takes the place of a password.
     *
     * @param username The canonical account name.
     * @param passwordHash The account's stored password hash.
     * @param secret The secret that the client sent.
     * @return Whether it was saved for this account and its current password.
     */
    boolean admits(String username, String passwordHash, byte[] secret) {
        if (tokens == null || passwordHash == null) {
            return false;
        }
        var token = tokens.find(secret).filter(it -> username.equals(it.owner()) &&
                TokenStore.fingerprint(passwordHash).equals(it.credential()));
        token.ifPresent(tokens::use);
        return token.isPresent();
    }

    /**
     * Ends every saved login of an account.
     *
     * @param username The canonical account name.
     * @return How many there were.
     */
    int forget(String username) {
        return tokens == null ? 0 : tokens.removeIf(it -> username.equals(it.owner()));
    }
}
