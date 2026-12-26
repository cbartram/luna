package engine.combat.hitsplats

import api.predef.*
import io.luna.game.model.mob.block.Hit

/**
 * The client says after login that it draws tinted and max hit splats.
 *
 * @author cbartram
 */
button(Hit.CLIENT_BUTTON) { plr.setDrawsViewerHitsplats() }
