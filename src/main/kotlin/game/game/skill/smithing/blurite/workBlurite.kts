package game.skill.smithing.blurite

import api.predef.*
import game.skill.smithing.Smithing
import game.skill.smithing.limbs.Limbs
import game.skill.smithing.limbs.SmithLimbsAction

for (furnace in Smithing.FURNACE_OBJECTS) {
    useItem(Blurite.ORE).onObject(furnace) { plr.submitAction(SmeltBluriteAction(plr, gameObject, 28)) }
}
for (anvil in Smithing.ANVIL_OBJECTS) {
    useItem(Blurite.BAR).onObject(anvil) { SmithLimbsAction.open(plr, Limbs.BLURITE, gameObject) }
}
