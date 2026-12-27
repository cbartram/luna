package engine.item

import api.predef.*
import io.luna.game.model.item.GroundItem

/**
 * The client says after login that it reads ground item amounts in full.
 *
 * @author cbartram
 */
button(GroundItem.CLIENT_BUTTON) { plr.setReadsFullGroundAmounts() }
