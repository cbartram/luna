package io.luna.game;

import com.google.common.util.concurrent.MoreExecutors;
import io.luna.Luna;
import io.luna.LunaSettings;
import io.luna.game.GameSettings.PasswordStrength;
import io.luna.game.LogoutService.ReconnectTarget;
import io.luna.game.model.EntityState;
import io.luna.game.model.World;
import io.luna.game.model.mob.Player;
import io.luna.game.model.mob.PlayerRights;
import io.luna.game.persistence.PlayerData;
import io.luna.game.persistence.TokenStore;
import io.luna.net.client.LoginClient;
import io.luna.net.msg.login.LoginRequestMessage;
import io.luna.net.msg.login.LoginResponse;
import io.luna.net.msg.login.LoginSecret;
import io.luna.net.msg.login.LoginSecret.Use;
import io.netty.channel.Channel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mindrot.jbcrypt.BCrypt;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Logs in with secrets that take the place of the password, up to the point where the player would enter the world.
 *
 * @author cbartram
 */
final class SavedLoginTest {

    private static final String PASSWORD = "initial";

    private final byte[] secret = secret(1);

    @TempDir
    private Path folder;

    private MockedStatic<Luna> luna;
    private GameSettings settings;
    private World world;
    private LoginService service;
    private final Map<String, PlayerData> saves = new HashMap<>();
    private final Map<String, Player> online = new HashMap<>();
    private boolean loginSaved;

    @BeforeEach
    void setUp() {
        settings = mock(GameSettings.class);
        when(settings.passwordStrength()).thenReturn(PasswordStrength.LOW);
        var serverSettings = mock(LunaSettings.class);
        when(serverSettings.game()).thenReturn(settings);
        luna = mockStatic(Luna.class);
        luna.when(Luna::settings).thenReturn(serverSettings);
        world = mock(World.class, RETURNS_DEEP_STUBS);
        when(world.getPlayerMap()).thenReturn(online);
        when(world.getPersistenceService().loadSavedPlayer(anyString()))
                .thenAnswer(call -> saves.get(call.<String>getArgument(0)));
        service = service(savedLogins());
        account("christian", PASSWORD);
        account("somebody", PASSWORD);
    }

    @AfterEach
    void tearDown() {
        luna.close();
    }

    private SavedLogins savedLogins() {
        return new SavedLogins(new TokenStore(folder.resolve("saved_logins.json"), Clock.systemUTC(),
                Duration.ofDays(90), 10));
    }

    private LoginService service(SavedLogins savedLogins) {
        return new LoginService(world, MoreExecutors.newDirectExecutorService(),
                password -> BCrypt.hashpw(password, BCrypt.gensalt(4)), savedLogins);
    }

    private PlayerData account(String username, String password) {
        var data = new PlayerData(username);
        data.password = BCrypt.hashpw(password, BCrypt.gensalt(4));
        data.rights = PlayerRights.PLAYER;
        saves.put(username, data);
        return data;
    }

    private static byte[] secret(int value) {
        byte[] secret = new byte[TokenStore.SECRET_BYTES];
        Arrays.fill(secret, (byte) value);
        return secret;
    }

    private LoginResponse logIn(String username, String password, LoginSecret secret) {
        return logIn(username, password, secret, false);
    }

    /**
     * @return The response that kept the player out, or {@link LoginResponse#NORMAL} if none did. {@link #loginSaved}
     * then holds what the client is told about its secret.
     */
    private LoginResponse logIn(String username, String password, LoginSecret secret, boolean reconnecting) {
        var client = mock(LoginClient.class);
        when(client.getIpAddress()).thenReturn("198.51.100.1");
        when(client.getLoginResponse(nullable(PlayerData.class), anyString())).thenCallRealMethod();
        var channel = mock(Channel.class);
        when(channel.isActive()).thenReturn(true);
        when(client.getChannel()).thenReturn(channel);
        var refusal = new LoginResponse[]{LoginResponse.NORMAL};
        doAnswer(call -> refusal[0] = call.getArgument(1)).when(client).sendLoginResponse(any(), any());
        var player = mock(Player.class);
        when(player.getState()).thenReturn(EntityState.NEW);
        when(player.getUsername()).thenReturn(username);
        when(player.getPassword()).thenReturn(password);
        var message = new LoginRequestMessage(username, password, null, null, null, false, reconnecting, 0, secret);
        var request = new LoginService.LoginRequest(player, client, message);
        if (service.addRequest(username, request)) {
            assertTrue(service.canFinishRequest(username, request));
            when(client.sendFinalLoginResponse(any(), any(), any(), anyBoolean())).thenAnswer(call -> {
                loginSaved = call.getArgument(3);
                return false;
            });
            service.finishRequest(username, request);
        }
        return refusal[0];
    }

    private LoginResponse logInWithSecret(String username) {
        return logIn(username, "", new LoginSecret(Use.LOG_IN, secret));
    }

    @Test
    void savedLoginTakesThePlaceOfThePassword() {
        assertEquals(LoginResponse.INVALID_CREDENTIALS, logInWithSecret("christian"));
        assertEquals(LoginResponse.NORMAL, logIn("christian", PASSWORD, null));
        assertFalse(loginSaved);
        assertEquals(LoginResponse.NORMAL, logIn("christian", PASSWORD, new LoginSecret(Use.SAVE, secret)));
        assertTrue(loginSaved);

        assertEquals(LoginResponse.NORMAL, logInWithSecret("christian"));
        assertTrue(loginSaved);
        assertEquals(LoginResponse.NORMAL, logInWithSecret("christian"));
        assertEquals(LoginResponse.INVALID_CREDENTIALS, logIn("christian", "", new LoginSecret(Use.LOG_IN, secret(2))));
    }

    @Test
    void wrongPasswordSavesNothing() {
        assertEquals(LoginResponse.INVALID_CREDENTIALS,
                logIn("christian", "wrong", new LoginSecret(Use.SAVE, secret)));
        assertEquals(LoginResponse.INVALID_CREDENTIALS, logInWithSecret("christian"));
    }

    @Test
    void savedLoginOnlyOpensItsOwnAccount() {
        logIn("christian", PASSWORD, new LoginSecret(Use.SAVE, secret));
        assertEquals(LoginResponse.INVALID_CREDENTIALS, logInWithSecret("somebody"));
    }

    @Test
    void savedLoginNeverCreatesAnAccount() {
        logIn("christian", PASSWORD, new LoginSecret(Use.SAVE, secret));
        assertEquals(LoginResponse.INVALID_CREDENTIALS, logInWithSecret("newcomer"));
    }

    @Test
    void newAccountCanSaveItsFirstLogin() {
        assertEquals(LoginResponse.NORMAL, logIn("newcomer", PASSWORD, new LoginSecret(Use.SAVE, secret)));
    }

    @Test
    void changedPasswordEndsSavedLogins() {
        logIn("christian", PASSWORD, new LoginSecret(Use.SAVE, secret));
        account("christian", "changed");
        assertEquals(LoginResponse.INVALID_CREDENTIALS, logInWithSecret("christian"));
    }

    @Test
    void bannedAccountStaysOut() {
        logIn("christian", PASSWORD, new LoginSecret(Use.SAVE, secret));
        saves.get("christian").unbanInstant = Instant.now().plus(1, ChronoUnit.DAYS);
        assertEquals(LoginResponse.ACCOUNT_BANNED, logInWithSecret("christian"));
    }

    @Test
    void forgettingEndsSavedLoginsOfOneAccount() {
        logIn("christian", PASSWORD, new LoginSecret(Use.SAVE, secret));
        logIn("somebody", PASSWORD, new LoginSecret(Use.SAVE, secret(2)));

        assertEquals(1, service.forgetSavedLogins("christian").join());

        assertEquals(LoginResponse.INVALID_CREDENTIALS, logInWithSecret("christian"));
        assertEquals(LoginResponse.NORMAL, logIn("somebody", "", new LoginSecret(Use.LOG_IN, secret(2))));
        assertEquals(0, service.forgetSavedLogins("christian").join());
    }

    @Test
    void savedLoginOutlastsARestart() {
        logIn("christian", PASSWORD, new LoginSecret(Use.SAVE, secret));
        service = service(savedLogins());
        assertEquals(LoginResponse.NORMAL, logInWithSecret("christian"));
    }

    @Test
    void worldThatTakesAnyPasswordSavesNoLogin() {
        when(settings.passwordStrength()).thenReturn(PasswordStrength.NONE);
        assertEquals(LoginResponse.NORMAL, logIn("christian", "wrong", new LoginSecret(Use.SAVE, secret)));
        assertFalse(loginSaved);

        when(settings.passwordStrength()).thenReturn(PasswordStrength.LOW);
        assertEquals(LoginResponse.INVALID_CREDENTIALS, logInWithSecret("christian"));
    }

    @Test
    void savingCanBeTurnedOff() {
        logIn("christian", PASSWORD, new LoginSecret(Use.SAVE, secret));
        var off = SavedLogins.open(0);
        assertFalse(off.save("christian", "hash", secret));
        assertFalse(off.admits("christian", saves.get("christian").password, secret));
        assertEquals(0, off.forget("christian"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void lostConnectionComesBackWithTheSavedLogin() {
        logIn("christian", PASSWORD, new LoginSecret(Use.SAVE, secret));
        Player player = mock(Player.class);
        online.put("christian", player);
        var target = new ReconnectTarget(player, null, null, saves.get("christian").password, 0, null);
        when(world.getContext().getGame().sync(any(Supplier.class)))
                .thenReturn(CompletableFuture.completedFuture(target));

        assertEquals(LoginResponse.NORMAL, logIn("christian", "", new LoginSecret(Use.LOG_IN, secret), true));
        assertEquals(LoginResponse.INVALID_CREDENTIALS,
                logIn("christian", "", new LoginSecret(Use.LOG_IN, secret(2)), true));
    }

    @Test
    void secretStaysOutOfLogs() {
        assertEquals("LoginSecret[use=SAVE]", new LoginSecret(Use.SAVE, secret).toString());
    }
}
