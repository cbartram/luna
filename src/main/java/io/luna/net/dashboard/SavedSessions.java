package io.luna.net.dashboard;

import io.luna.game.persistence.TokenStore;
import io.luna.game.persistence.TokenStore.Token;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;

/**
 * Keeps dashboard sessions in a file, so that a server restart signs nobody out.
 *
 * @author cbartram
 */
final class SavedSessions implements DashboardSessions {

    /**
     * How many sessions one account can have, and how many the token can have.
     */
    static final int PER_OWNER = 20;

    private final SecureRandom random = new SecureRandom();

    private final TokenStore tokens;

    /**
     * @param tokens Where the sessions are kept. It also decides how long they last.
     */
    SavedSessions(TokenStore tokens) {
        this.tokens = tokens;
    }

    @Override
    public DashboardSession create(String username, String credential) {
        byte[] secret = new byte[TokenStore.SECRET_BYTES];
        random.nextBytes(secret);
        Token token = tokens.add(secret, username, credential);
        return session(Base64.getUrlEncoder().withoutPadding().encodeToString(secret), token);
    }

    @Override
    public Optional<DashboardSession> find(String id) {
        return secret(id).flatMap(tokens::find).map(tokens::use).map(token -> session(id, token));
    }

    @Override
    public void end(String id) {
        secret(id).flatMap(tokens::find).ifPresent(token -> tokens.removeIf(it -> it.hash().equals(token.hash())));
    }

    @Override
    public void recheck(BiPredicate<String, String> valid) {
        Set<String> ended = tokens.all().stream().filter(it -> !valid.test(it.owner(), it.credential()))
                .map(Token::hash).collect(Collectors.toSet());
        if (!ended.isEmpty()) {
            tokens.removeIf(it -> ended.contains(it.hash()));
        }
    }

    private DashboardSession session(String id, Token token) {
        SignInMethod method = token.owner() == null ? SignInMethod.TOKEN : SignInMethod.ACCOUNT;
        return new DashboardSession(id, method, token.owner(), tokens.expires(token));
    }

    /**
     * @return The bytes that an id stands for, or empty if it is none of ours.
     */
    private static Optional<byte[]> secret(String id) {
        try {
            return Optional.of(Base64.getUrlDecoder().decode(id));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
