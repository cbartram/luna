package game.skill.agility

import api.predef.*
import io.luna.game.model.`object`.GameObject

for (id in IsafdarForest.IDS) {
    object1(id, { _, forest -> IsafdarForest.policy(forest as GameObject) }) { IsafdarForest.enter(plr, gameObject) }
}
