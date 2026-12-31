package io.luna.net.dashboard;

import java.util.Optional;
import java.util.function.BiPredicate;

/**
 * Remembers who is signed in to the dashboard. Safe to use from any thread.
 *
 * @author cbartram
 */
interface DashboardSessions {

    /**
     * Starts a session with a new random id.
     *
     * @param username The name of its owner's game account, or {@code null} if they signed in with the token.
     * @param credential The fingerprint of the password hash or token that they signed in with.
     */
    DashboardSession create(String username, String credential);

    /**
     * Finds a session that has not ended or expired, and lets it last longer because it is used.
     */
    Optional<DashboardSession> find(String id);

    /**
     * Ends a session. Does nothing if there is none with this id.
     */
    void end(String id);

    /**
     * Ends the sessions of everybody who could not sign in the same way again.
     *
     * @param valid Takes the username and the credential that {@link #create} got, and tells whether they still count.
     */
    void recheck(BiPredicate<String, String> valid);
}
