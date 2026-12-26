package game.combat.npcHooks.iorwerthDungeon

import api.combat.npc.NpcCombatHandler.combat
import api.predef.*
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.game.model.mob.combat.CombatSpell

// Waterfiends throw water and ice in turns that nobody can foresee.
combat(IorwerthDungeonMonsters.WATERFIEND) {
    attack {
        if (rand().nextBoolean()) {
            IorwerthDungeonMonsters.cast(npc, other, CombatSpell.WATER_BLAST, IorwerthDungeonMonsters.WATERFIEND_RANGE)
        } else {
            IorwerthDungeonMonsters.ice(npc, other)
        }
    }
}

// The wiki names no spell for the level 84 moss giants and not how often they cast. An earth spell and every third attack
// are choices of our own.
combat(IorwerthDungeonMonsters.MOSS_GIANT) {
    attack {
        if (canReachMelee() && rand().nextInt(3) == 0) {
            IorwerthDungeonMonsters.cast(npc, other, CombatSpell.EARTH_BOLT, IorwerthDungeonMonsters.MOSS_GIANT_RANGE)
        } else {
            combat.setAttackBonusType(EquipmentBonus.CRUSH_ATTACK)
            melee()
        }
    }
}

// Polearms reach over a tile.
combat(*IorwerthDungeonMonsters.WARRIORS) {
    attack {
        combat.setAttackBonusType(EquipmentBonus.STAB_ATTACK)
        melee(range = 2)
    }
}
