package io.luna.net.dashboard;

import io.luna.game.GameSettings.PasswordStrength;
import io.luna.game.model.mob.PlayerCredentials;
import io.luna.game.model.mob.PlayerRights;
import io.luna.game.persistence.PlayerData;
import io.luna.game.persistence.TokenStore;
import org.mindrot.jbcrypt.BCrypt;

import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Decides which game accounts may sign in to the dashboard: those whose save has administrator or developer rights.
 * <p>
 * Only the save counts. What an account would get by logging in to the game does not, so beta mode, the whitelist and
 * {@code game.developer_usernames} let nobody in by themselves.
 *
 * @author cbartram
 */
public final class AdminAccounts {

    /**
     * What a BCrypt hash looks like. Bots and accounts from a world without passwords are saved with something else.
     */
    private static final Pattern HASH = Pattern.compile("\\$2a\\$\\d\\d\\$[./A-Za-z0-9]{53}");

    private final Function<String, PlayerData> saves;

    private final Predicate<String> bots;

    private final boolean enabled;

    /**
     * A hash that no password has, for names that have none of their own.
     */
    private final String unknownHash;

    /**
     * @param saves Reads the save of an account by its canonical name, or gives {@code null} if there is none.
     * @param bots Tells whether a canonical name belongs to a bot.
     * @param passwordStrength How the game hashes passwords. With {@link PasswordStrength#NONE} it accepts any, so
     * nobody can sign in with an account.
     */
    public AdminAccounts(Function<String, PlayerData> saves, Predicate<String> bots, PasswordStrength passwordStrength) {
        this.saves = saves;
        this.bots = bots;
        enabled = passwordStrength != PasswordStrength.NONE;
        unknownHash = enabled ? "$2a$%02d$".formatted(passwordStrength.getRounds()) + ".".repeat(53) : null;
    }

    /**
     * @return Whether anybody can sign in with an account.
     */
    boolean enabled() {
        return enabled;
    }

    /**
     * Finds the one name that every spelling of an account's name stands for, as the game's login does.
     *
     * @param username The name as somebody typed it.
     * @return The canonical name, or empty if no account can have this name.
     */
    static Optional<String> canonicalName(String username) {
        return PlayerCredentials.canonicalUsername(username.toLowerCase(Locale.ROOT).trim());
    }

    /**
     * Checks a name and password. It reads the save and hashes the password, so it must not run on the game thread or
     * an event loop.
     *
     * @param name A name from {@link #canonicalName}.
     * @param password The password as somebody typed it.
     * @return The fingerprint of the password's hash if they are those of an account that may sign in, or empty.
     */
    Optional<String> admit(String name, String password) {
        if (!enabled) {
            return Optional.empty();
        }
        PlayerData save = bots.test(name) ? null : saves.apply(name);
        boolean hasPassword = save != null && save.password != null && HASH.matcher(save.password).matches();
        // Every name costs a hash, so that the time it takes does not tell which accounts exist.
        boolean correct = BCrypt.checkpw(PlayerCredentials.normalizePassword(password),
                hasPassword ? save.password : unknownHash);
        return correct && hasPassword && maySignIn(save) ? Optional.of(TokenStore.fingerprint(save.password))
                : Optional.empty();
    }

    /**
     * Checks somebody who signed in before. It reads the save, so it must not run on the game thread or an event loop.
     *
     * @param name The account's canonical name.
     * @param credential What {@link #admit} returned.
     * @return Whether the account may still sign in and has the same password.
     */
    boolean stillAdmits(String name, String credential) {
        PlayerData save = !enabled || bots.test(name) ? null : saves.apply(name);
        return save != null && save.password != null && maySignIn(save) &&
                TokenStore.fingerprint(save.password).equals(credential);
    }

    private static boolean maySignIn(PlayerData save) {
        return isAdmin(save.rights) && !save.isBanned() && !Boolean.TRUE.equals(save.isBot);
    }

    private static boolean isAdmin(PlayerRights rights) {
        return rights == PlayerRights.ADMINISTRATOR || rights == PlayerRights.DEVELOPER;
    }
}
