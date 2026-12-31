package io.luna.net.msg.login;

import io.luna.game.persistence.TokenStore;
import io.netty.buffer.ByteBuf;

/**
 * The secret of a login that is saved on a player's computer. luna-client makes it up and puts it behind the password in
 * the RSA block. It is never sent the other way, because what the server sends is not encrypted.
 *
 * @param use What the client wants to do with the secret.
 * @param value The secret. Never log it.
 * @author cbartram
 */
public record LoginSecret(Use use, byte[] value) {

    /**
     * What a client can do with a secret.
     */
    public enum Use {

        /**
         * Log in with the password, and with only this secret from then on.
         */
        SAVE(1),

        /**
         * Log in with a secret that was saved before, without the password.
         */
        LOG_IN(2);

        private final int opcode;

        Use(int opcode) {
            this.opcode = opcode;
        }
    }

    /**
     * Reads the secret from what follows the password in the RSA block.
     *
     * @param in The decrypted block, read up to the end of the password.
     * @return The secret, or {@code null} if the client sent none.
     */
    static LoginSecret decode(ByteBuf in) {
        if (in.readableBytes() < 1 + TokenStore.SECRET_BYTES) {
            return null;
        }
        int opcode = in.readUnsignedByte();
        for (Use use : Use.values()) {
            if (use.opcode == opcode) {
                byte[] value = new byte[TokenStore.SECRET_BYTES];
                in.readBytes(value);
                return new LoginSecret(use, value);
            }
        }
        return null;
    }

    /**
     * @return Whether this takes the place of the password.
     */
    public boolean logsIn() {
        return use == Use.LOG_IN;
    }

    /**
     * Leaves the secret out, since whoever reads it in a log could log in with it.
     */
    @Override
    public String toString() {
        return "LoginSecret[use=" + use + "]";
    }
}
