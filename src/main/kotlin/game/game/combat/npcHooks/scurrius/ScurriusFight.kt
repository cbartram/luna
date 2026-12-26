package game.combat.npcHooks.scurrius

import api.predef.*
import api.predef.ext.*
import engine.combat.status.StatusEffectType
import io.luna.game.action.impl.NpcRetreatAction.RetreatPolicy
import io.luna.game.model.EntityState
import io.luna.game.model.LocalGraphic
import io.luna.game.model.Position
import io.luna.game.model.chunk.ChunkUpdatableView
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Animation.AnimationPriority
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.game.model.path.route.RouteStrategy
import io.luna.util.parser.impl.ImportedNpcs

/**
 * What one life of [boss] keeps track of, such as his phase and his next attack. It lasts until he is back after his
 * death, or until everybody has left him.
 *
 * @author cbartram
 */
class ScurriusFight(val boss: Npc) {

    /**
     * What he is doing.
     */
    enum class Phase {
        BRAWLING, WALKING_TO_FOOD, EATING, WALKING_TO_MIDDLE, RAGING;

        val isWalking get() = this == WALKING_TO_FOOD || this == WALKING_TO_MIDDLE
        val isLast get() = this == WALKING_TO_MIDDLE || this == RAGING
    }

    companion object {

        /**
         * Ticks he fights before he goes back to eat, and before he calls rats again.
         */
        const val EAT_AGAIN = 200
        const val CALL_AGAIN = 200

        /**
         * Ticks he tries to get to a place, and without a step before he gives up.
         */
        const val WALK_TICKS = 25
        const val BLOCKED_TICKS = 4

        /**
         * Ticks from an attack to the next bite, and between bites while nobody can be attacked.
         */
        const val BITE_AFTER_ATTACK = 2
        const val BITE_TICKS = 4

        /**
         * Ticks after which he recovers in an empty lair.
         */
        const val EMPTY_TICKS = 10

        /**
         * Ticks he spends on his rage, and on coming back.
         */
        const val RAGE_TICKS = 4
        const val RISE_TICKS = 3

        val RISE = animation(10686)
        val BITE = listOf(animation(10688), animation(10689))
        val RAGE = animation(10704)

        private fun animation(id: Int) = Animation(ImportedNpcs.animation(id), AnimationPriority.HIGH)
    }

    /**
     * A rat that he called. It does not come back once it is dead.
     */
    class Rat(boss: Npc, position: Position) : Npc(boss.context, Scurrius.RAT, position) {
        init {
            respawnTicks = -1
        }
    }

    private val life = boss.spawnCount

    /**
     * How strong he is now.
     */
    var strength = Scurrius.Strength.ALONE
        private set

    /**
     * The style of his last attack that players can pray against.
     */
    var style = CombatDamageType.MELEE
        private set

    /**
     * The tiles of each stomp whose bricks have not landed yet.
     */
    private val falling = ArrayList<Set<Position>>()

    var phase = Phase.BRAWLING
        private set

    /**
     * The attack he makes once he can. He keeps it while he walks up to his target.
     */
    var next = ScurriusAttack.Kind.TAIL
        private set

    /**
     * The pile that he walks to or eats from.
     */
    var pile = Scurrius.FoodPile.EAST
        private set

    private var bites = 0
    private var walked = 0
    private var blocked = 0
    private var lastPlace = boss.position
    private var empty = 0
    private var rageCalls = 0
    private var untilEating = 0
    private var untilBite = 0
    private var untilCall = 0

    /**
     * Returns his next attack on [target].
     */
    fun attack(target: Mob) = ScurriusAttack(this, target, if (phase.isWalking) ScurriusAttack.Kind.FUR else next)

    /**
     * Moves the fight on by a tick.
     *
     * @return `false` once it is over.
     */
    fun process(): Boolean {
        if (boss.index == -1) {
            return false
        }
        if (isOver()) {
            rise()
            return false
        }
        if (!boss.isAlive || boss.state != EntityState.ACTIVE) {
            return true
        }
        val players = Scurrius.players().size
        empty = if (players == 0) empty + 1 else 0
        if (empty >= EMPTY_TICKS) {
            recover()
            return false
        }
        grow(players)
        if (untilEating > 0) untilEating--
        if (untilCall > 0) untilCall--

        val health = boss.health * 100
        if (health <= boss.totalHealth * Scurrius.RAGE_PERCENT && !phase.isLast) {
            start(Phase.WALKING_TO_MIDDLE)
        } else if (phase == Phase.BRAWLING && untilEating == 0 &&
            health <= boss.totalHealth * Scurrius.HUNGRY_PERCENT) {
            pile = Scurrius.nextPile(boss.position, rand())
            start(Phase.WALKING_TO_FOOD)
        }
        when (phase) {
            Phase.WALKING_TO_FOOD -> walk(pile.place)
            Phase.WALKING_TO_MIDDLE -> walk(Scurrius.MIDDLE)
            Phase.EATING -> if (--untilBite <= 0) bite()
            Phase.BRAWLING, Phase.RAGING -> {}
        }
        return true
    }

    /**
     * Makes him strong enough for [players] players. The damage that he has taken stays, so he can leave his rage again.
     */
    private fun grow(players: Int) {
        val wanted = Scurrius.Strength.of(players)
        if (wanted <= strength) {
            return
        }
        strength = wanted
        boss.setTotalHealth(wanted.hitpoints)
        val attack = boss.skill(Skill.ATTACK)
        attack.staticLevel = wanted.attack
        attack.level = wanted.attack
        if (phase.isLast && boss.health * 100 > boss.totalHealth * Scurrius.RAGE_PERCENT) {
            boss.navigator.cancel()
            boss.walking.clear()
            rageCalls = 0
            brawl()
        }
    }

    /**
     * Returns the tiles that bricks are about to fall on.
     */
    fun shadows(): Set<Position> = falling.flatMapTo(HashSet()) { it }

    /**
     * Whether he has come back to another life since.
     */
    fun isOver() = boss.spawnCount != life

    /**
     * Shows how he comes back, during which he does not attack.
     */
    fun rise() {
        boss.setRouteStrategy(RouteStrategy.NORMAL)
        boss.animation(RISE)
        boss.combat.attackDelay = RISE_TICKS
    }

    /**
     * Starts [following]. Neither his rats nor the players around him hold him up on his way to a place.
     */
    private fun start(following: Phase) {
        phase = following
        boss.setRouteStrategy(if (phase.isWalking) RouteStrategy.THROUGH_MOBS else RouteStrategy.NORMAL)
        walked = 0
        blocked = 0
        choose()
    }

    /**
     * Walks to [place] without attacking.
     */
    private fun walk(place: Position) {
        if (boss.position == place) {
            arrive(true)
            return
        }
        blocked = if (boss.position == lastPlace) blocked + 1 else 0
        lastPlace = boss.position
        if (walked++ >= WALK_TICKS || blocked > BLOCKED_TICKS) {
            arrive(false)
            return
        }
        boss.interact(null)
        boss.combat.attackDelay = 2
        if (!boss.navigator.isActive && boss.walking.isEmpty) {
            boss.navigator.navigate(place, false)
        }
    }

    /**
     * Starts what he walked for. He cannot eat if something was in his way, but he can rage everywhere.
     */
    private fun arrive(there: Boolean) {
        boss.navigator.cancel()
        boss.walking.clear()
        when {
            phase == Phase.WALKING_TO_MIDDLE -> {
                boss.animation(RAGE)
                boss.combat.attackDelay = RAGE_TICKS
                untilCall = 0
                start(Phase.RAGING)
            }
            there -> {
                bites = 0
                untilBite = 0
                untilCall = 0
                start(Phase.EATING)
            }
            else -> brawl()
        }
    }

    private fun brawl() {
        style = CombatDamageType.MELEE
        untilEating = EAT_AGAIN
        start(Phase.BRAWLING)
    }

    private fun bite() {
        lookAtFood()
        boss.animation(BITE.random())
        untilBite = BITE_TICKS
        if (++bites % 2 == 0) {
            val healed = boss.health + Scurrius.heal(Scurrius.players().size, rand())
            boss.health = healed.coerceAtMost(boss.totalHealth)
        }
        if (bites == Scurrius.BITES) {
            brawl()
        }
    }

    /**
     * Turns him to the food, which he does not take his eyes off while he eats.
     */
    fun lookAtFood() {
        boss.interact(null)
        boss.face(pile.food)
    }

    /**
     * Called when he has made an attack of [kind].
     */
    fun onAttack(kind: ScurriusAttack.Kind) {
        kind.style?.let { style = it }
        if (phase == Phase.EATING) {
            untilBite = BITE_AFTER_ATTACK
        }
        choose()
    }

    private fun choose() {
        next = when {
            mayCall() -> ScurriusAttack.Kind.CALL
            else -> ScurriusAttack.Kind.choose(phase, rand())
        }
    }

    private fun mayCall(): Boolean {
        val hungry = boss.health * 100 <= boss.totalHealth * Scurrius.HUNGRY_PERCENT
        return hungry && untilCall == 0 &&
            Scurrius.ratPlaces().size <= (Scurrius.MOST_CALLS_ALIVE - 1) * strength.rats &&
            (!phase.isLast || rageCalls < Scurrius.RAGE_CALLS)
    }

    /**
     * Brings rats into the lair, each of which goes for one of the players.
     */
    fun callRats() {
        if (phase == Phase.RAGING) {
            rageCalls++
        }
        untilCall = CALL_AGAIN
        val players = Scurrius.players()
        for (tile in Scurrius.ratTiles(boss.position, Scurrius.ratPlaces(), strength.rats, rand())) {
            val rat = Rat(boss, tile)
            rat.combat.retreatPolicy = RetreatPolicy.NONE
            if (Scurrius.addRat(rat)) {
                players.randomOrNull()?.let { rat.combat.attack(it) }
            }
        }
    }

    /**
     * Lets bricks fall, whose shadows can be seen first. They hit the players who are on their tiles then.
     */
    fun dropBricks(attack: ScurriusAttack) {
        val tiles = Scurrius.brickTiles(Scurrius.players().map { it.position }, rand())
        for (tile in tiles) {
            LocalGraphic(boss.context, ScurriusAttack.BRICKS, 0, 0, tile, ChunkUpdatableView.globalView()).display()
        }
        falling += tiles
        boss.world.scheduleOnce(Scurrius.BRICK_TICKS) {
            falling.remove(tiles)
            if (isFighting()) {
                Scurrius.players().filter { it.position in tiles }.forEach { attack.hitWithBrick(it) }
            }
        }
    }

    /**
     * Whether he still lives the life that this fight is about.
     */
    fun isFighting() = boss.isAlive && boss.state == EntityState.ACTIVE && !isOver()

    /**
     * Makes him ready for the next visitors.
     */
    private fun recover() {
        boss.combat.target = null
        boss.combat.damageStack.clear()
        boss.status.remove(StatusEffectType.POISONED)
        boss.resetLevels()
        boss.setRouteStrategy(RouteStrategy.NORMAL)
        boss.navigator.navigate(boss.basePosition, false)
    }
}
