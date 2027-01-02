package api.bot.boss

import api.bot.Suspendable.waitFor
import api.bot.action.CombatLoadout
import api.bot.action.PvmTactics
import api.bot.action.eating.CarriedFood
import api.bot.bank.Supply
import api.bot.zone.SubZone
import api.predef.*
import engine.bot.gear.BotCombatGearScore
import engine.bot.gear.BotGearPurpose
import engine.combat.prayer.CombatPrayer
import game.combat.npcHooks.WarnedTiles
import game.combat.npcHooks.revenants.RevenantWeapons
import game.combat.npcHooks.vetion.Calvarion
import game.combat.npcHooks.vetion.Vetion
import game.combat.npcHooks.vetion.VetionTiles
import game.player.item.consume.food.Food.Companion.canEat
import game.player.item.consume.potion.Potion
import io.luna.game.model.Position
import io.luna.game.model.def.CombatStyleDefinition
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.def.WeaponDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import kotlin.time.Duration.Companion.seconds

/**
 * How a bot fights Vet'ion in a party, or Calvar'ion alone. It steps off the tiles that lightning or his shield is about
 * to hit, and kills his hounds before it goes on with him, because nothing hurts him while they live. Only the hounds hit
 * in a way that a prayer stops, so it protects itself from melee all the time.
 *
 * He gives little time to react, so a [StrikeWatch] looks at the floor every tick, whatever the bot is doing. Bolts strike at every
 * player, so bots that stand close together would be hit by those of the others, and each goes to its own side of him.
 * Calvar'ion is fought alone, so there a bot has no place of its own and leaves him to a player who comes along.
 *
 * @property bot The bot in the fight.
 * @property group Whether other bots share the fight, which lowers what each of them needs.
 * @property target Which of the two it is.
 * @property players Gives the other players around the bot.
 * @property nearby Gives the NPCs around the bot that pass a test.
 * @author cbartram
 */
internal class VetionBotFight(
    private val bot: Bot,
    private val group: Boolean,
    private val target: BossTarget = BossTarget.VETION,
    private val players: () -> Collection<Player> = {
        world.locator.findPlayers(bot.position, HOUND_DISTANCE) { it !== bot && it.isAlive }.toList()
    },
    private val nearby: ((Npc) -> Boolean) -> Collection<Npc> = { test ->
        world.locator.findNpcs(bot.position, HOUND_DISTANCE, true) { test(it) }
    }) : BossFight {

    companion object {

        /**
         * How far away a bot goes to a hound, in tiles, which is anywhere in the den.
         */
        private const val HOUND_DISTANCE = 15

        /**
         * The prayer potions for Calvar'ion, whose fight is long and in which boost prayers drain as fast as protection.
         */
        private const val CALVARION_POTIONS = 6

        /**
         * The share of its hitpoints below which a bot eats before anything else, except stepping aside. It is higher with
         * Vet'ion, where bolts also strike around the others of the party.
         */
        private const val HURT = 0.6
        private const val HURT_IN_PARTY = 0.8

        /**
         * Returns the tiles that bots fight a boss at [boss] from: the middle of each of his sides first, then the ends.
         */
        fun places(boss: Position): List<Position> = listOf(1, 0, 2).flatMap { along ->
            listOf(boss.translate(along, VetionTiles.SIZE), boss.translate(VetionTiles.SIZE, along),
                   boss.translate(along, -1), boss.translate(-1, along))
        }

        /**
         * Returns the place of the bot that comes after [before] others, or `null` if there are none.
         */
        fun placeOf(before: Int, places: List<Position>): Position? =
            if (places.isEmpty()) null else places[before % places.size]

        /**
         * Returns where a bot goes that has to walk back to him: to its [own] place, or if that is taken or about to be hit,
         * to the one of [places] that is the furthest from the [others]. Bolts strike around every player, so those of two who
         * stand together hit both. It never is a tile that somebody stands on.
         */
        fun wayBack(own: Position?, places: List<Position>, others: Collection<Position>, warned: Set<Position>): Position? {
            val free = places.filter { it !in warned && it !in others }
            fun room(place: Position) = others.minOfOrNull { it.computeLongestDistance(place) } ?: Int.MAX_VALUE
            if (own != null && own in free && room(own) > 1) return own
            return free.maxByOrNull(::room)
        }

        /**
         * The crush bonus of the weakest weapon that is good enough, which a rune warhammer has.
         */
        private const val LEAST_CRUSH = 50

        /**
         * How long the bot keeps looking at the floor while its script does something else, in ticks.
         */
        private const val WATCH_TICKS = 15

        /**
         * Whether a bot goes up to a foe that is [distance] tiles away. One that [reach]es him attacks at once, and another
         * one does not walk into a strike that is on its way.
         */
        fun mayApproach(distance: Int, reach: Int, strikes: Boolean): Boolean = distance in 1..reach || !strikes

        /**
         * The weapons that crush better than they cut or stab. Against those he has as much defence as armour of his level
         * gives, and against crushing none.
         */
        val WEAPONS: Set<Int> by lazy {
            EquipmentDefinition.ALL.filter { weapon ->
                val crush = weapon.getBonus(EquipmentBonus.CRUSH_ATTACK.index)
                weapon.index == Equipment.WEAPON && crush >= LEAST_CRUSH &&
                    crush > weapon.getBonus(EquipmentBonus.STAB_ATTACK.index) &&
                    crush > weapon.getBonus(EquipmentBonus.SLASH_ATTACK.index) && weapon.id() !in RevenantWeapons.UNCHARGED
            }.mapTo(HashSet()) { it.id() }
        }

        /**
         * Returns the best crushing style of [weapon] that [bot] may train with, or `null` if it has none. A mace also stabs,
         * and a bot goes on with the style that it used last, wherever that was.
         */
        fun crushingStyle(bot: Bot, weapon: Int): CombatStyleDefinition? {
            val styles = WeaponDefinition.ALL.get(weapon).orElse(null)?.typeDef?.styles ?: return null
            return BotCombatGearScore.bestStyle(bot, weapon, BotGearPurpose.MELEE,
                                                allowed = styles.filter { it.bonus == EquipmentBonus.CRUSH_ATTACK })
        }

        /**
         * Changes to a crushing style if the weapon of [bot] stabs or cuts.
         */
        fun takeCrushingStyle(bot: Bot) {
            val weapon = bot.combat.weapon
            if (weapon.styleDef.bonus == EquipmentBonus.CRUSH_ATTACK) return
            crushingStyle(bot, bot.equipment.weapon?.id ?: return)?.let { weapon.changeStyle(it.button) }
        }
    }

    private val stats = if (target == BossTarget.CALVARION) Calvarion.STATS else Vetion.STATS
    private val forms = setOf(stats.first, stats.second)
    private val hounds = setOf(stats.hounds, stats.greaterHounds)
    private val makeWay = LairMakeWay(bot, target, forms + hounds)

    private val watch = StrikeWatch(bot, { warned() }, { watches() }) { tiles ->
        val boss = boss()
        val reach = boss?.let { bot.combat.getDefaultAttack(it).interactionPolicy.distance } ?: 1
        // Bolts strike at every player and around, so the bot keeps away from the others if it can.
        refuge(tiles + others().flatMap { around(it.position) }, boss, reach) ?: refuge(tiles, boss, reach)
    }

    /**
     * Looks after food, prayers and special attacks.
     */
    private val tactics = PvmTactics(bot, boosts = { mayBoost }, stays = { true }, saves = { false })

    /**
     * The last tick on which the bot's script was in the fight.
     */
    private var reactedAt = 0L

    /**
     * Alone in the lair, the bot also fights back when something else attacks it.
     */
    override val onlyBoss: Boolean get() = target == BossTarget.VETION

    override val answersBoss: Boolean get() = true

    override val recoversAlone: Boolean get() = true

    override fun canHelp(loadout: CombatLoadout): Boolean = canContinue()

    override val restocks: Boolean get() = target == BossTarget.CALVARION

    override val mayBoost: Boolean
        get() = target != BossTarget.CALVARION || WildernessBossTrip.sparesDoses(bot, CALVARION_POTIONS)

    override fun canFightAgain(): Boolean =
        target != BossTarget.CALVARION || WildernessBossTrip.enoughForAnother(bot, target, CALVARION_POTIONS)

    override fun supplies(): List<Supply> = if (target != BossTarget.CALVARION) WildernessBossTrip.supplies
        else WildernessBossTrip.suppliesWith(CALVARION_POTIONS)

    override fun canContinue(): Boolean =
        BossFood.carriedHealing(bot, target, group) > BossFood.reserveHealing(target, group) &&
            WildernessBossTrip.canPray(bot)

    /**
     * Calvar'ion is no target while a hound of his lives, and his hounds are one.
     */
    override fun canAttack(npc: Npc, zone: SubZone?): Boolean = when {
        target == BossTarget.VETION -> npc.id in forms
        npc.id in hounds -> true
        else -> npc.id in forms && livingHounds().isEmpty()
    }

    /**
     * Whether the floor is still watched for the bot. A bot that a player is after, or that fights back, is left alone.
     */
    internal fun watches(): Boolean = bot.world.currentTick - reactedAt <= WATCH_TICKS && bot.isAlive &&
        bot.position in stats.area && !isHunted() && bot.combat.target !is Player

    override fun makesWay(): Boolean = target == BossTarget.CALVARION && makeWay.due()

    /**
     * The life and the form of his that the bot has taken its place for.
     */
    private var placedFor: Pair<Int, Int>? = null

    override fun answers(npc: Npc): Boolean =
        target == BossTarget.CALVARION && (npc.id in forms || npc.id in hounds)

    override fun coverRetreat() {
        if (target == BossTarget.CALVARION && boss()?.isAlive == true && bot.prayer.level > 0) {
            bot.combat.prayers.activateIfOff(CombatPrayer.PROTECT_FROM_MELEE)
        }
    }

    override fun coversLoot(): Boolean {
        if (target != BossTarget.CALVARION || boss()?.isAlive != true) return true
        coverRetreat()
        return !isHurt() && bot.position !in warned()
    }

    /**
     * Stays in the fight as long as it goes on. The general script would click on him in its own way, which takes seconds, so
     * food, prayers, potions and special attacks are looked after here. It gets its turn when he is dead, when the supplies
     * are used up, and when a player attacks the bot.
     */
    override suspend fun react(allowed: () -> Boolean): Boolean {
        while (allowed() && bot.position in stats.area && canContinue() && !isHunted()) {
            val tick = bot.world.currentTick
            reactedAt = tick
            watch.start()
            tactics.attend()
            if (target == BossTarget.CALVARION) makeWay.due()
            val boss = boss() ?: return false
            if (!boss.isAlive && boss.id == stats.second) return false
            takeCrushingStyle(bot)
            val hound = nearestHound()
            // Prayers go off between two targets, and the hounds bite all the time.
            if (hound != null && bot.prayer.level > 0) bot.combat.prayers.activateIfOff(CombatPrayer.PROTECT_FROM_MELEE)
            val foe = hound ?: boss.takeIf { it.isAlive }
            if (!watch.isInDanger() && !eatIfHurt()) {
                if (bot.combat.target != null && !tactics.check()) return false
                drink()
                if (foe != null && (foe === hound || !takePlace(boss, allowed))) attack(foe, allowed)
            }
            // Each round takes a tick at least, also if nothing could be done.
            if (bot.world.currentTick == tick) waitFor(1.seconds) { bot.world.currentTick > tick }
        }
        return false
    }

    /**
     * Drinks a prayer potion as soon as a whole dose fits. Other bots wait longer, but they also switch prayers off before they
     * would drink, and here the prayers decide the fight.
     */
    private fun drink() {
        val level = bot.prayer.staticLevel
        bot.actionHandler.potions.drink(fighting = true, dragons = false,
            prayerBelow = level - Potion.prayerRestore(level) + 1, respectStyle = true)
    }

    /**
     * Whether a player is after the bot, which its script has an answer to.
     */
    private fun isHunted(): Boolean = others().any { it.combat.target === bot }

    /**
     * Eats if the bot is hurt. Until it can take the next bite it does something else, because
     * a click waits for that.
     */
    private suspend fun eatIfHurt(): Boolean = isHurt() && CarriedFood.of(bot).any { bot.canEat(it.food) } &&
        BossFood.eat(bot, target, group)

    /**
     * Starts to attack [foe], unless the bot does already. It clicks on him right away, as players do who see him, and the
     * click walks the last tiles. A bot that had to step back waits there until the strike is over.
     */
    private suspend fun attack(foe: Npc, allowed: () -> Boolean): Boolean {
        if (BossClick.isAttacking(bot, foe)) return true
        val reach = bot.combat.getDefaultAttack(foe).interactionPolicy.distance
        val distance = foe.position.computeFootprintDistance(bot.position, foe.size(), 1)
        val strikes = warned().any { foe.position.computeFootprintDistance(it, foe.size(), 1) <= 1 }
        if (!allowed() || !mayApproach(distance, reach, strikes)) return false
        if (target == BossTarget.VETION && foe.id in forms && distance !in 1..reach && !walkBack(foe, allowed)) return false
        return BossClick.attack(bot, foe) { watch.isInDanger() }
    }

    /**
     * Walks back to [boss] after a step aside, to a side of him where nobody else stands.
     *
     * @return Whether the bot can attack from where it is now.
     */
    private suspend fun walkBack(boss: Npc, allowed: () -> Boolean): Boolean {
        val place = wayBack(ownPlace(boss), placesAround(boss), others().map { it.position }, warned()) ?: return true
        if (place == bot.position) return true
        bot.navigator.navigate(place, false)
        waitFor(3.seconds) { bot.position == place || watch.isInDanger() || !allowed() || bot.walking.isEmpty }
        return bot.position == place
    }

    private fun placesAround(boss: Npc): List<Position> {
        val floor = VetionTiles.floor(stats.area, boss.basePosition)
        return places(boss.position).filter { it in floor }
    }

    /**
     * The place around [boss] that is this bot's. All of them share out the places by their names.
     */
    private fun ownPlace(boss: Npc): Position? =
        placeOf(others().count { it.username < bot.username }, placesAround(boss))

    /**
     * Goes to the bot's own place around [boss] once, before it attacks a form of his for the first time. All of them share
     * out the places by their names, so that no two bots go to the same one.
     */
    private suspend fun takePlace(boss: Npc, allowed: () -> Boolean): Boolean {
        val form = boss.spawnCount to boss.id
        if (target == BossTarget.CALVARION || placedFor == form) return false
        placedFor = form
        val place = ownPlace(boss)
        if (place == null || place == bot.position || place in warned()) return false
        bot.combat.target = null
        bot.navigator.navigate(place, false)
        waitFor(3.seconds) { bot.position == place || isUrgent() || !allowed() || bot.walking.isEmpty }
        return true
    }

    private fun around(tile: Position): List<Position> =
        (-1..1).flatMap { x -> (-1..1).map { y -> tile.translate(x, y) } }

    private fun others(): Collection<Player> = players()

    private fun refuge(tiles: Set<Position>, boss: Npc?, reach: Int): Position? =
        BossDodge.refuge(bot.position, tiles, boss?.position, VetionTiles.SIZE, reach, BossDodge::isOpen)

    private fun isUrgent(): Boolean = watch.isInDanger() || isHurt()

    private fun isHurt(): Boolean = bot.health < bot.totalHealth * (if (target == BossTarget.VETION) HURT_IN_PARTY else HURT) &&
        BossFood.carriedHealing(bot, target, group) > 0

    private fun warned(): Set<Position> = WarnedTiles.near(bot.position, bot.world.currentTick)

    private fun livingHounds(): Collection<Npc> = nearby { it.id in hounds && it.isAlive }

    private fun nearestHound(): Npc? =
        livingHounds()
            .minWithOrNull(compareBy({ it.combat.target !== bot }, { it.position.computeLongestDistance(bot.position) }))

    /**
     * Returns him, also while he rises again, when lightning strikes around him.
     */
    private fun boss(): Npc? = nearby { it.id in forms }.firstOrNull()
}
