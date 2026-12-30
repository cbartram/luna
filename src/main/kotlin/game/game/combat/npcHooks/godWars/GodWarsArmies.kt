package game.combat.npcHooks.godWars

import api.combat.npc.dsl.NpcAttackCombatHookReceiver
import api.predef.*
import api.predef.ext.*
import io.luna.game.model.EntityState
import io.luna.game.model.item.Equipment
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Animation.AnimationPriority
import io.luna.game.model.mob.combat.AmmoType
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.attack.MagicCombatAttack
import io.luna.game.model.mob.combat.attack.PlayerMeleeCombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The armies of the God Wars Dungeon and of the Wilderness God Wars Dungeon: who serves which god, how each soldier
 * attacks, what it takes to hurt one and how the armies fight each other.
 *
 * @author cbartram
 */
object GodWarsArmies {

    /**
     * The gods whose armies fight.
     */
    enum class God(val title: String) {
        SARADOMIN("Saradomin"),
        ZAMORAK("Zamorak"),
        BANDOS("Bandos"),
        ARMADYL("Armadyl")
    }

    /**
     * How a soldier attacks.
     */
    private sealed interface Style {
        object Melee : Style

        /** A melee attack that is rolled against magic defence. */
        object MagicalMelee : Style
        class Ranged(val ammo: AmmoType) : Style
        class Magic(val spell: CombatSpell) : Style
    }

    private class Soldier(val god: God, val style: Style, val slayerLevel: Int = 1, val flying: Boolean = false)

    /**
     * How often the soldiers who have nothing to do look for an enemy, in ticks.
     */
    private const val SKIRMISH_TICKS = 5

    /**
     * How far a soldier looks for an enemy, in tiles.
     */
    private const val SKIRMISH_RANGE = 5

    /**
     * Every soldier by the Old School number of its NPC.
     */
    private val ROSTER: Map<Int, Soldier> = buildMap {
        fun add(soldier: Soldier, vararg ids: Int) = ids.forEach { put(it, soldier) }

        val melee = Style.Melee
        add(Soldier(God.SARADOMIN, melee), 2213, 2214)
        add(Soldier(God.SARADOMIN, Style.Magic(CombatSpell.SARADOMIN_STRIKE)), 2209)
        add(Soldier(God.SARADOMIN, melee, 68), 2210)
        add(Soldier(God.SARADOMIN, Style.Ranged(AmmoType.MITHRIL_ARROW), 63), 2211)
        add(Soldier(God.SARADOMIN, Style.Magic(CombatSpell.SARADOMIN_STRIKE), 83), 2212)

        add(Soldier(God.ZAMORAK, melee), 3133, 3134, 3135, 3136, 3137, 3141)
        add(Soldier(God.ZAMORAK, Style.MagicalMelee), 3138, 3139, 3140)
        add(Soldier(God.ZAMORAK, melee, 68), 3159)
        add(Soldier(God.ZAMORAK, Style.Ranged(AmmoType.STEEL_ARROW), 63), 3160)
        add(Soldier(God.ZAMORAK, Style.Magic(CombatSpell.FLAMES_OF_ZAMORAK), 83), 3161)

        add(Soldier(God.BANDOS, melee), 2233, 2234, 2235, 2236, 2237, 2238, 2239, 2240, 2241, 2245, 2246, 2247, 2248,
            2249)
        add(Soldier(God.BANDOS, Style.Ranged(AmmoType.STEEL_THROWNAXE), 63), 2242)
        add(Soldier(God.BANDOS, melee, 68), 2243)
        add(Soldier(God.BANDOS, Style.Magic(CombatSpell.WIND_WAVE), 83), 2244)

        add(Soldier(God.ARMADYL, Style.Ranged(AmmoType.STEEL_THROWNAXE), 68), 3166)
        add(Soldier(God.ARMADYL, Style.Ranged(AmmoType.BOLTS), 63), 3167)
        add(Soldier(God.ARMADYL, Style.Magic(CombatSpell.WIND_WAVE), 83), 3168)
        add(Soldier(God.ARMADYL, Style.Ranged(AmmoType.STEEL_JAVELIN), flying = true), *(3169..3183).toList().toIntArray())
    }

    /**
     * The soldiers by their number in the cache.
     */
    private val soldiers: Map<Int, Soldier> by lazy { ROSTER.mapKeys { ImportedNpcs.npc(it.key) } }

    /**
     * The numbers in the cache of all soldiers.
     */
    val npcIds: IntArray get() = soldiers.keys.toIntArray()

    /**
     * The god that the NPC with [id] serves, or `null` if it serves none.
     */
    fun godOf(id: Int): God? = soldiers[id]?.god

    /**
     * The attack that the soldier of [hook] makes next.
     */
    fun attack(hook: NpcAttackCombatHookReceiver): CombatAttack<Npc> =
        when (val style = soldiers.getValue(hook.npc.id).style) {
            Style.Melee -> hook.melee()
            Style.MagicalMelee -> hook.melee(magicDefence = true)
            is Style.Ranged -> hook.ranged(style.ammo)
            is Style.Magic -> spell(hook.npc, hook.other, style.spell)
        }

    /**
     * A spell with the soldier's own animation and maximum hit, without the side effects it has for players.
     */
    private fun spell(npc: Npc, victim: Mob, spell: CombatSpell): CombatAttack<Npc> {
        val def = spell.def
        val cast = Animation(npc.combatDef().attackAnimation, AnimationPriority.HIGH)
        return object : MagicCombatAttack<Npc>(npc, victim, cast, def.startGraphic, def.projectile, def.endGraphic,
                                               def.endSound, null, npc.combatDef().attackSpeed, 8) {
            override fun calculateDamage(other: Mob): CombatDamage =
                CombatDamageRequest.Builder(attacker, other, CombatDamageType.MAGIC)
                    .setBaseMaxHit(npc.combatDef().maximumHit)
                    .build().resolve()
        }
    }

    /**
     * Why [player] cannot hurt [npc] with [attack], or `null` if they can.
     */
    fun failureMessage(player: Player, npc: Npc, attack: CombatAttack<*>): String? {
        val soldier = soldiers[npc.id] ?: return null
        if (player.slayer.level < soldier.slayerLevel) {
            return "You need a Slayer level of ${soldier.slayerLevel} to fight this creature."
        }
        if (soldier.flying && attack is PlayerMeleeCombatAttack && !holdsHalberd(player)) {
            return "The aviansie is flying too high for you to attack with melee."
        }
        return null
    }

    private fun holdsHalberd(player: Player): Boolean {
        val weapon = player.equipment.computeIdForIndex(Equipment.WEAPON)
        return ItemDefinition.ALL.get(weapon).map { it.name.contains("halberd", ignoreCase = true) }.orElse(false)
    }

    /**
     * Starts the fighting between the armies. Only soldiers with players around take part.
     */
    fun start() {
        world.schedule(SKIRMISH_TICKS) { skirmish() }
    }

    private fun skirmish() {
        for (npc in world.npcs) {
            val soldier = soldiers[npc.id] ?: continue
            if (npc.state != EntityState.ACTIVE || !npc.isAlive || npc.isLocked ||
                !world.chunks.hasPlayersNearby(npc.chunk)) continue
            val target = npc.combat.target
            if (target == null) {
                findEnemy(npc, soldier.god)?.let { npc.combat.attack(it) }
            } else if (target is Npc) {
                // A player who joins in draws the soldier away from the other army.
                val player = npc.combat.lastAttackingPlayer
                if (player != null && player.isAlive && npc.combat.isWithinLeash(player) &&
                    player.isWithinDistance(npc, SKIRMISH_RANGE * 2)) {
                    npc.combat.attack(player)
                }
            }
        }
    }

    private fun findEnemy(npc: Npc, god: God): Npc? =
        world.locator.findNpcs(npc.position, SKIRMISH_RANGE) {
            val other = soldiers[it.id]
            other != null && other.god != god && it.isAlive && it.state == EntityState.ACTIVE &&
                npc.combat.isWithinLeash(it) && npc.combat.checkMultiCombat(it) &&
                world.collisionManager.raycast(npc.position, it.position)
        }.randomOrNull()
}
