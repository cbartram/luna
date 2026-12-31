package io.luna.net.msg.login;

import io.luna.net.codec.IsaacCipher;
import io.netty.channel.ChannelPipeline;

/**
 * An immutable model representing data that will be used to prepare the Player for gameplay.
 *
 * @author lare96
 */
public final class LoginRequestMessage {

    /**
     * The username.
     */
    private final String username;

    /**
     * The password.
     */
    private final String password;

    /**
     * The encryptor.
     */
    private final IsaacCipher encryptor;

    /**
     * The decryptor.
     */
    private final IsaacCipher decryptor;

    /**
     * The channel pipeline.
     */
    private final ChannelPipeline pipeline;

    /**
     * How many widgets the client's cache has.
     */
    private final int clientWidgets;

    /**
     * The secret of a login that is or gets saved on the player's computer, or {@code null}.
     */
    private final LoginSecret secret;

    private final boolean lowMemory;
    private final boolean reconnecting;

    /**
     * Creates a new {@link LoginRequestMessage}.
     *
     * @param username The username.
     * @param password The password.
     * @param encryptor The encryptor.
     * @param decryptor The decryptor.
     * @param pipeline The channel pipeline.
     */
    public LoginRequestMessage(String username, String password, IsaacCipher encryptor, IsaacCipher decryptor,
                               ChannelPipeline pipeline) {
        this(username, password, encryptor, decryptor, pipeline, false);
    }

    /**
     * Creates a login request retaining the client's memory mode for optional visual effects.
     */
    public LoginRequestMessage(String username, String password, IsaacCipher encryptor, IsaacCipher decryptor,
                               ChannelPipeline pipeline, boolean lowMemory) {
        this(username, password, encryptor, decryptor, pipeline, lowMemory, false);
    }

    /**
     * Creates a login request with the client's reconnect intent.
     */
    public LoginRequestMessage(String username, String password, IsaacCipher encryptor, IsaacCipher decryptor,
                               ChannelPipeline pipeline, boolean lowMemory, boolean reconnecting) {
        this(username, password, encryptor, decryptor, pipeline, lowMemory, reconnecting, 0);
    }

    /**
     * Creates a login request of a client that says how many widgets its cache has.
     */
    public LoginRequestMessage(String username, String password, IsaacCipher encryptor, IsaacCipher decryptor,
                               ChannelPipeline pipeline, boolean lowMemory, boolean reconnecting, int clientWidgets) {
        this(username, password, encryptor, decryptor, pipeline, lowMemory, reconnecting, clientWidgets, null);
    }

    /**
     * Creates a login request of a client that can save logins.
     */
    public LoginRequestMessage(String username, String password, IsaacCipher encryptor, IsaacCipher decryptor,
                               ChannelPipeline pipeline, boolean lowMemory, boolean reconnecting, int clientWidgets,
                               LoginSecret secret) {
        this.clientWidgets = clientWidgets;
        this.secret = secret;
        this.username = username;
        this.password = password;
        this.encryptor = encryptor;
        this.decryptor = decryptor;
        this.pipeline = pipeline;
        this.lowMemory = lowMemory;
        this.reconnecting = reconnecting;
    }

    /**
     * @return How many widgets the client's cache has, 0 if it does not say.
     */
    public int getClientWidgets() {
        return clientWidgets;
    }

    /**
     * @return The secret of a login that is or gets saved on the player's computer, or {@code null} if the client sent
     * none.
     */
    public LoginSecret getSecret() {
        return secret;
    }

    /**
     * @return Whether a saved login takes the place of the password.
     */
    public boolean isSavedLogin() {
        return secret != null && secret.logsIn();
    }

    public boolean isLowMemory() {
        return lowMemory;
    }

    /**
     * @return Whether the client used the reconnect login form.
     */
    public boolean isReconnecting() {
        return reconnecting;
    }

    /**
     * @return The username.
     */
    public String getUsername() {
        return username;
    }

    /**
     * @return The password.
     */
    public String getPassword() {
        return password;
    }

    /**
     * @return The encryptor.
     */
    public IsaacCipher getEncryptor() {
        return encryptor;
    }

    /**
     * @return The decryptor.
     */
    public IsaacCipher getDecryptor() {
        return decryptor;
    }

    /**
     * @return The channel pipeline.
     */
    public ChannelPipeline getPipeline() {
        return pipeline;
    }
}
