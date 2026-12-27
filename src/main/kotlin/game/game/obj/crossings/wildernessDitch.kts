package game.obj.crossings

import api.predef.*

for (id in DitchJump.ids) {
    object1(id, { _, _ -> DitchJump.POLICY }) { DitchJump.use(plr, gameObject) }
}
