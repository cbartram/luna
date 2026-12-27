package game.player.login

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import io.luna.game.model.mob.Player

/**
 * If it's a player's first login.
 */
var Player.firstLogin by Attr.boolean { true }.persist("first_login")
/**
 * If the player has yet to be told where to start, which is after the character screen.
 */
var Player.firstLoginHelpDue by Attr.boolean { false }.persist("first_login_help_due")
