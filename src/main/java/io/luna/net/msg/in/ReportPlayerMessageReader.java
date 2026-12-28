package io.luna.net.msg.in;

import api.bot.BotTypes;
import io.luna.game.event.impl.ReportPlayerEvent;
import io.luna.game.model.mob.Player;
import io.luna.net.msg.GameMessage;
import io.luna.net.msg.GameMessageReader;
import io.luna.util.StringUtils;

/**
 * A {@link GameMessageReader} implementation that intercepts data sent when the player reports another player.
 *
 * @author lare96
 */
public final class ReportPlayerMessageReader extends GameMessageReader<ReportPlayerEvent> {

    @Override
    public ReportPlayerEvent decode(Player player, GameMessage msg) {
        long name = msg.getPayload().getLong();
        int rule = msg.getPayload().get(false);
        boolean mute = msg.getPayload().get(false) == 1;
        return new ReportPlayerEvent(player, name, rule, mute);
    }

    @Override
    public boolean validate(Player player, ReportPlayerEvent event) {
        return !BotTypes.isRealBot(player) && event.getRule() >= 0 && event.getRule() < ReportPlayerEvent.RULES &&
                StringUtils.isValidBase37(event.getName());
    }
}
