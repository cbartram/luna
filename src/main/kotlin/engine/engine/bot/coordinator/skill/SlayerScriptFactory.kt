package engine.bot.coordinator.skill

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.bot.action.BotCombatActionHandler
import engine.bot.economy.BotProductionMetrics
import engine.bot.economy.BotProductionMetrics.SlayerStage
import api.bot.action.CombatLoadout
import api.bot.action.BotSupplySources
import api.bot.action.food.BotFood
import api.bot.action.trading.BotCashBudget
import api.bot.boss.BossReadiness
import api.bot.boss.BossTarget
import api.bot.script.BotScript
import api.bot.script.BotScript.ActionSafety
import api.bot.script.findsDangerous
import api.bot.zone.SubZone
import api.predef.*
import com.google.common.collect.HashMultimap
import engine.bot.coordinator.CampChoice
import engine.bot.coordinator.CombatCoordinator
import engine.bot.coordinator.CombatCoordinator.Companion.Camp
import engine.bot.gear.BotGearPurpose
import engine.bot.gear.BotItemTracker.Companion.itemTracker
import engine.controllers.Controllers.inWilderness
import engine.controllers.WildernessLocatableController
import game.bot.scripts.CannonBotSupport
import api.bot.boss.KalphiteQueenTrip
import api.bot.boss.WildernessBossTrip
import game.bot.scripts.NpcCombatScript
import game.bot.scripts.combat.RevenantBotScript
import game.bot.scripts.combat.RockCrabBotScript
import game.bot.scripts.skills.SlayerBotScript
import game.bot.scripts.combat.npc.CampRules
import game.bot.scripts.combat.npc.MorttonSlayerSupplies
import game.bot.scripts.combat.npc.RevenantTrips
import game.bot.scripts.combat.npc.SlayerKit
import game.bot.scripts.combat.npc.SlayerMonsterScript
import game.bot.scripts.combat.npc.SlayerTargetCamp
import game.skill.slayer.ActiveSlayerTask
import game.skill.slayer.Slayer.activeSlayerTask
import game.skill.slayer.Slayer.completedSlayerTasks
import game.skill.slayer.SlayerMaster
import game.skill.slayer.SlayerRewards
import game.skill.slayer.SlayerRewards.slayerPoints
import game.skill.slayer.SlayerTaskType
import game.skill.slayer.Vampyres
import io.luna.game.model.def.NpcDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotPersonalityManager.PersonalityTemplateType
import io.luna.util.RandomUtils
import kotlin.math.pow
import kotlin.time.Duration

/**
 * Dispatches native Slayer assignments through skilling and general outings.
 * Assignment rolls, streaks and experience remain owned by native Slayer. Existing combat camps
 * supply readiness thresholds and names; exact task NPC IDs remain authoritative during attacks.
 * Boss alternatives reuse ordinary combat preparation: black-dragon tasks may use KBD with an owned one-handed
 * melee loadout and anti-dragon shield, while Kalphite Queen trips require their complete owned melee kit/supplies.
 * Queen sessions contain only the Queen camp so the shared script's entrance and two-form lifecycle remain intact.
 * Additional ordinary assignments use existing mapped mines, sewers, towns and combat areas without changing the
 * general combat coordinator's training or profit distribution. Their sessions retain the same owned supply checks.
 * Assignments blocked by combat level or camp coverage, and those the bot would likely die doing, can be replaced
 * through Turael's dialogue. Masters are chosen by what their tasks are worth ([SlayerValue]).
 *
 * @author lare96
 */
object SlayerScriptFactory : SkillingScriptFactory(SKILL_SLAYER) {
    private var Bot.slayerRetryAt by Attr.long()

    /** The task that the bot last decided to keep or drop, saved so that a login does not ask again. */
    private var Bot.weighedSlayerTask by Attr.string().persist("bot_weighed_slayer_task")

    internal fun coolingDown(bot: Bot): Boolean = bot.slayerRetryAt > System.currentTimeMillis()

    internal fun delayRetry(bot: Bot, reason: SlayerStage) {
        bot.slayerRetryAt = System.currentTimeMillis() + 5 * 60_000L
        BotProductionMetrics.recordSlayer(reason)
    }

    /**
     * Verified master destinations. Unmapped masters stay unavailable until their subzones are supplied.
     * Assignment dialogue and level eligibility are shared by all native masters.
     */
    internal val masterZones = mapOf(
        SlayerMaster.TURAEL to SubZone.TURAEL,
        SlayerMaster.MAZCHNA to SubZone.CANIFIS_MAIN,
        SlayerMaster.VANNAKA to SubZone.EDGEVILLE_DUNGEON,
        SlayerMaster.CHAELDAR to SubZone.ZANARIS_MAIN,
        SlayerMaster.DURADEL to SubZone.SHILO_VILLAGE,
        SlayerMaster.KRYSTILIA to SubZone.EDGEVILLE_JAIL
    )

    /**
     * Assignment-only camps verified against native task IDs, cache names and the configured spawn footprints.
     * Shared dungeons retain conservative readiness limits for their other inhabitants: bats in the ogre dungeon
     * or Karamja do not make those areas low-level destinations. Tower banshees require owned earmuffs and aberrant
     * spectres require a nose peg through the shared combat script's task-equipment policy. Other unsupported
     * specialist assignments remain unavailable.
     * Native bears already inhabit the mapped East Edgeville woods and Legends' Guild mine; exact assignment IDs
     * keep nearby guards, townspeople and spiders out of these visits without changing ordinary combat selection.
     * The northern Edgeville Dungeon's Black Demons require readiness 110 for their level-172 melee encounters
     * in the Wilderness section; native Wilderness rules and normal combat recovery remain authoritative.
     * Infernal Mage visits use the Tower's first upper floor and native spellcasting, with no special equipment
     * or scripted finishing action beyond the normal owned combat kit and supplies.
     * Gargoyle visits require an owned rock hammer carried through every bank visit; the native finishing attack
     * remains responsible for the kill and its task credit.
     * Bloodvelds share the first upper floor and require no specialist item; their native attack checks magic
     * defence while the bot retains its selected owned combat discipline.
     * Abyssal demons share the second upper floor and use native teleport reactions; sessions retain ordinary
     * target recovery rather than assuming a verified terrain safespot can hold them away.
     * Nechryael use that floor's native summoned death spawns. Canifis assignments include both citizen and wolf
     * names so the same target remains eligible through its native transformation.
     * Fremennik assignments share the supplied dungeon footprint and keep their individual readiness thresholds.
     * The shared combat preparation policy requires owned protection, finishing supplies and specialist weapons.
     * The monsters that pay behind a Slayer level are open from readiness 80 to 85: few bots are stronger, and a bot
     * is not sent where it would likely die ([SlayerValue]).
     */
    private val assignmentCamps: List<Camp> by lazy { listOf(
        Camp(SubZone.SLAYER_TOWER_GROUND, 15, setOf("Crawling Hand")),
        Camp(SubZone.SLAYER_TOWER_GROUND, 35, setOf("Banshee")),
        Camp(SubZone.SLAYER_TOWER_FIRST_FLOOR, 75, setOf("Infernal Mage")),
        Camp(SubZone.SLAYER_TOWER_FIRST_FLOOR, 80, setOf("Bloodveld")),
        Camp(SubZone.SLAYER_TOWER_FIRST_FLOOR, 90, setOf("Aberrant specter")),
        Camp(SubZone.SLAYER_TOWER_SECOND_FLOOR, 80, setOf("Gargoyle")),
        Camp(SubZone.SLAYER_TOWER_SECOND_FLOOR, 85, setOf("Nechryael")),
        Camp(SubZone.SLAYER_TOWER_SECOND_FLOOR, 85, setOf("Abyssal demon")),
        taskCamp(SubZone.CANIFIS_MAIN, 80, SlayerTaskType.WEREWOLF),
        Camp(SubZone.FREMENNIK_SLAYER_DUNGEON, 40, setOf("Cave crawler")),
        Camp(SubZone.FREMENNIK_SLAYER_DUNGEON, 45, setOf("Rockslug")),
        Camp(SubZone.FREMENNIK_SLAYER_DUNGEON, 50, setOf("Cockatrice")),
        Camp(SubZone.FREMENNIK_SLAYER_DUNGEON, 55, setOf("Pyrefiend")),
        Camp(SubZone.FREMENNIK_SLAYER_DUNGEON, 70, setOf("Basilisk")),
        Camp(SubZone.FREMENNIK_SLAYER_DUNGEON, 80, setOf("Jelly")),
        Camp(SubZone.FREMENNIK_SLAYER_DUNGEON, 90, setOf("Turoth")),
        Camp(SubZone.FREMENNIK_SLAYER_DUNGEON, 80, setOf("Kurask")),
        Camp(SubZone.LEGENDS_GUILD_MINE, 25, setOf("Bear")),
        Camp(SubZone.YANILLE_DUNGEON_CHAOS_DRUIDS, 30, setOf("Giant bat")),
        Camp(SubZone.CHAOS_DRUID_TOWER_DUNGEON, 55, setOf("Giant bat")),
        Camp(SubZone.KARAMJA_DUNGEON, 65, setOf("Giant bat")),
        Camp(SubZone.AL_KHARID_MINE, 25, setOf("Scorpion")),
        Camp(SubZone.DWARVEN_MINE, 35, setOf("Scorpion")),
        Camp(SubZone.CRAFTING_GUILD_COW_FIELD, 35, setOf("Cow", "Cow calf"), tasks = setOf(SlayerTaskType.COW)),
        Camp(SubZone.ROCK_CRABS, 45, setOf("Hobgoblin")),
        Camp(SubZone.DRAYNOR_MANOR_GHOSTS, 13, setOf("Ghost"), tasks = setOf(SlayerTaskType.GHOST)),
        Camp(SubZone.VARROCK_SEWERS, 50, setOf("Ghost")),
        Camp(SubZone.UZER_JACKALS, 15, setOf("Jackal"), tasks = setOf(SlayerTaskType.DOG)),
        Camp(SubZone.ARDOUGNE_SQUARE_THIEVING, 50, setOf("Guard dog")),
        Camp(SubZone.KALPHITE_WORKERS, 15, setOf("Kalphite Worker"), tasks = setOf(SlayerTaskType.KALPHITE)),
        Camp(SubZone.KALPHITE_SOLDIERS, 75, setOf("Kalphite Soldier"), tasks = setOf(SlayerTaskType.KALPHITE)),
        Camp(SubZone.KALPHITE_GUARDIANS, 100, setOf("Kalphite Guardian"), tasks = setOf(SlayerTaskType.KALPHITE)),
        Camp(SubZone.ZANARIS_MAIN, 65, setOf("Otherworldly being")),
        Camp(SubZone.ZANARIS_MAIN, 85, setOf("Zygomite")),
        Camp(SubZone.NORTH_SEERS_VILLAGE_MAPLES, 75, setOf("Wolf")),
        Camp(SubZone.EDGEVILLE_DUNGEON, 110, setOf("Black Demon")),
        taskCamp(SubZone.MUSA_POINT_MONKEYS, 10, SlayerTaskType.MONKEY),
        taskCamp(SubZone.DESERT_LIZARDS_SOUTHWEST, 50, SlayerTaskType.LIZARD, SlayerTaskType.DESERT_LIZARD),
        taskCamp(SubZone.DESERT_LIZARDS_NORTHWEST, 50, SlayerTaskType.LIZARD, SlayerTaskType.DESERT_LIZARD),
        taskCamp(SubZone.DESERT_LIZARDS_CENTRAL, 50, SlayerTaskType.LIZARD, SlayerTaskType.DESERT_LIZARD),
        taskCamp(SubZone.DESERT_LIZARDS_EAST, 50, SlayerTaskType.LIZARD, SlayerTaskType.DESERT_LIZARD),
        taskCamp(SubZone.ELID_CROCODILES_WEST_BANK, 65, SlayerTaskType.CROCODILE),
        taskCamp(SubZone.ELID_CROCODILES_EAST_BANK, 65, SlayerTaskType.CROCODILE),
        taskCamp(SubZone.TROLLHEIM_MOUNTAIN_TROLLS, 90, SlayerTaskType.TROLL),
        taskCamp(SubZone.PRIFDDINAS_CENTRE, 100, SlayerTaskType.ELF),
        // Any weapon hurts the feral vampires. The others need silver, which bots don't own, so they have no camp.
        Camp(SubZone.HAUNTED_WOODS_VAMPIRES, 65, namesOf(Vampyres.FERAL), tasks = setOf(SlayerTaskType.VAMPYRE)),
        taskCamp(SubZone.KARAMJA_HARPIE_SWARMS, 65, SlayerTaskType.HARPIE_BUG_SWARM),
        taskCamp(SubZone.ASGARNIAN_ICE, 45, SlayerTaskType.ICE_WARRIOR),
        taskCamp(SubZone.ASGARNIAN_ICE, 50, SlayerTaskType.ICE_GIANT),
        taskCamp(SubZone.LEGENDS_SHADOW, 65, SlayerTaskType.SHADOW_WARRIOR),
        taskCamp(SubZone.BRIMHAVEN_RED, 95, SlayerTaskType.RED_DRAGON),
        taskCamp(SubZone.BRIMHAVEN_GREATER_DEMONS_NORTH, 75, SlayerTaskType.GREATER_DEMON),
        taskCamp(SubZone.BRIMHAVEN_GREATER_DEMONS_SOUTH, 75, SlayerTaskType.GREATER_DEMON),
        taskCamp(SubZone.BRIMHAVEN_METAL, 110, SlayerTaskType.IRON_DRAGON),
        taskCamp(SubZone.BRIMHAVEN_METAL, 120, SlayerTaskType.STEEL_DRAGON),
        taskCamp(SubZone.MORTTON_SURFACE, 30, SlayerTaskType.SHADE),
        taskCamp(SubZone.KILLERWATT_REALM, 85, SlayerTaskType.KILLERWATT),
        taskCamp(SubZone.BRAINDEATH_FEVER, 80, SlayerTaskType.FEVER_SPIDER),
        taskCamp(SubZone.SMOKE_DUNGEON, 80, SlayerTaskType.DUST_DEVIL),
        taskCamp(SubZone.ASGARNIAN_WYVERNS, 115, SlayerTaskType.SKELETAL_WYVERN),
        taskCamp(SubZone.DARK_BEAST_CAVE, 120, SlayerTaskType.DARK_BEAST),
        taskCamp(SubZone.DARK_BEAST_CAVE_EAST, 120, SlayerTaskType.DARK_BEAST),
        taskCamp(SubZone.IORWERTH_DARK_BEASTS_SOUTH, 120, SlayerTaskType.DARK_BEAST),
        taskCamp(SubZone.IORWERTH_DARK_BEASTS_WEST, 120, SlayerTaskType.DARK_BEAST),
        taskCamp(SubZone.MUDSKIPPER_MOGRES, 65, SlayerTaskType.MOGRE),
        taskCamp(SubZone.LUMBRIDGE_SWAMP_CAVES, 40, SlayerTaskType.CAVE_BUG),
        taskCamp(SubZone.LUMBRIDGE_SWAMP_CAVES, 45, SlayerTaskType.CAVE_SLIME),
        taskCamp(SubZone.LUMBRIDGE_SWAMP_CAVES, 65, SlayerTaskType.WALL_BEAST),
        taskCamp(SubZone.LIGHTHOUSE_DAGANNOTHS, 100, SlayerTaskType.DAGANNOTH),
        taskCamp(SubZone.CANIFIS_NORTH_GHOULS, 30, SlayerTaskType.GHOUL),
        taskCamp(SubZone.CANIFIS_SOUTH_GHOULS, 30, SlayerTaskType.GHOUL),
        taskCamp(SubZone.MOS_LE_HARMLESS_CAVE, 90, SlayerTaskType.CAVE_HORROR),
        taskCamp(SubZone.KRAKEN_COVE_WATERFIENDS_WEST, 105, SlayerTaskType.WATERFIEND),
        taskCamp(SubZone.KRAKEN_COVE_WATERFIENDS_EAST, 105, SlayerTaskType.WATERFIEND)
    ) + RevenantTrips.CAMPS.map { Camp(it.zone, it.minimum, it.names, tasks = setOf(SlayerTaskType.REVENANT)) } }

    /**
     * Uses the native assignment's cache names for a verified footprint, including active names of dormant forms.
     * Runtime selection still binds every deliberate attack to the assignment's exact NPC IDs.
     */
    private fun taskCamp(zone: SubZone, minimum: Int, vararg tasks: SlayerTaskType): Camp =
        Camp(zone, minimum, namesOf(tasks.flatMap { it.npcs }), tasks = tasks.toSet())

    private fun namesOf(npcs: Collection<Int>): Set<String> =
        npcs.mapNotNull { NpcDefinition.ALL.get(it).orElse(null)?.name }.toSet()

    /**
     * @return The readiness from which bots go to the Slayer camp of [zone].
     */
    internal fun campMinimum(zone: SubZone, name: String? = null): Int? =
        assignmentCamps.filter { it.zone == zone && (name == null || name in it.names) }.minOfOrNull { it.minimum }

    /**
     * Applies every native master's combat and Slayer thresholds before considering travel or dialogue.
     */
    internal fun eligibleMasters(combatLevel: Int, slayerLevel: Int): List<SlayerMaster> =
        SlayerMaster.entries.filter { combatLevel >= it.combatLevel && slayerLevel >= it.slayerLevel }

    /**
     * Chooses among eligible, mapped masters by what their tasks are worth to the bot ([SlayerValue.masterWeights]),
     * or by personality when that can't be worked out: intelligent and dextrous bots then prefer the strongest.
     * The master of the Wilderness has no combat level to compare, so bots roll for a visit to her instead. They only
     * do if they are strong enough for the Wilderness and have a camp there, and more often if they can hunt revenants.
     */
    internal fun selectMaster(bot: Bot): SlayerMaster? {
        if (!canTrain(bot)) return null
        val (wild, available) = eligibleMasters(bot.combatLevel, bot.slayer.level).filter { it in masterZones }
            .partition { it.wilderness }
        wild.firstOrNull()?.let { master ->
            if (strongEnoughForWilderness(bot)) {
                val chance = if (hasReadyCamp(bot, SlayerTaskType.REVENANT, wilderness = true)) REVENANT_MASTER_CHANCE
                             else WILDERNESS_MASTER_CHANCE
                if (rand(chance) && hasReadyTask(bot, master)) return master
            }
        }
        val ready = available.filter { hasReadyTask(bot, it) }.ifEmpty { available }
        if (ready.size > 1) {
            val judge = SlayerValue.appraise(bot)
            SlayerValue.masterWeights(ready.associateWith(judge::master))
                ?.let { return RandomUtils.weightedRoll(it) }
        }
        return getBestActivity(bot, bot.combatLevel, { it.combatLevel }, ready)
    }

    private fun hasReadyTask(bot: Bot, master: SlayerMaster): Boolean = master.types.any { task ->
        bot.slayer.level >= task.level && task.hasAccess(bot) && (master.wilderness || task.difficulty(bot)) &&
            hasReadyCamp(bot, task, wilderness = master.wilderness)
    }

    /**
     * Whether [bot] fights well enough in any style to do Slayer tasks among PKers.
     */
    internal fun strongEnoughForWilderness(bot: Bot): Boolean =
        disciplines.any { CombatCoordinator.combatReadiness(bot, it) >= WILDERNESS_READINESS }

    override fun getTrainingScript(bot: Bot, level: Int, zones: MutableList<SubZone>): BotScript =
        SlayerBotScript(bot, getDuration(bot, skillId))

    override fun getProfitScript(bot: Bot, level: Int, zones: MutableList<SubZone>): BotScript =
        SlayerBotScript(bot, getDuration(bot, skillId))

    /**
     * Excludes level-three skillers and skiller templates before any travel or task request.
     */
    internal fun canTrain(bot: Bot): Boolean = !bot.preferences.isSkiller &&
        bot.personality.type != PersonalityTemplateType.SKILLER

    /**
     * Requires an owned, usable discipline before asking a master for an assignment.
     * The loadout selector also enforces permanent PK build experience restrictions.
     */
    internal fun hasLoadout(bot: Bot): Boolean = hasLoadout(bot, readyOnly = false)

    internal fun hasLoadout(bot: Bot, readyOnly: Boolean): Boolean = canTrain(bot) &&
        disciplines.any { purpose ->
            val loadout = CombatLoadout.find(bot, purpose)
            loadout != null && (!readyOnly || loadout.gear[Equipment.WEAPON] != null)
        }

    /**
     * Preflights an outing without requesting supplies or changing the active assignment.
     */
    internal fun generalOuting(bot: Bot, duration: Duration): SlayerBotScript? {
        if (duration <= Duration.ZERO || !canStartGeneral(bot) || coolingDown(bot)) return null
        val task = bot.activeSlayerTask
        val ready = if (task == null) {
            eligibleMasters(bot.combatLevel, bot.slayer.level).any { it in masterZones } && hasLoadout(bot, readyOnly = true)
        } else {
            canAttemptOuting(bot, task)
        }
        return if (ready) SlayerBotScript(bot, duration, readyOnly = true) else null
    }

    internal fun canStartGeneral(bot: Bot): Boolean = canTrain(bot) && ActionSafety.NON_COMBAT.allows(bot) &&
        !bot.inWilderness() && !CannonBotSupport.hasCannonOut(bot)

    /**
     * Lets ordinary combat work or recover an existing assignment before selecting an unrelated camp, if the task is
     * [doneFirst]. A strong bot without a task now and then goes for a new one.
     */
    internal fun combatOuting(bot: Bot, duration: Duration, training: Boolean): SlayerBotScript? {
        val task = bot.activeSlayerTask
        if (task == null && !SlayerValue.strong(bot) || duration <= Duration.ZERO || !canStartGeneral(bot) ||
            coolingDown(bot)) return null
        val wanted = if (task != null) canAttemptOuting(bot, task, training) && doneFirst(bot, task)
            else rand(NEW_TASK_CHANCE) &&
                (!training || disciplines.any { BotCombatActionHandler.trainingPurposeEligible(bot, it) }) &&
                eligibleMasters(bot.combatLevel, bot.slayer.level).any { it in masterZones } &&
                hasLoadout(bot, readyOnly = true)
        if (!wanted) return null
        return SlayerBotScript(bot, duration, readyOnly = true).also { if (training) it.trainingGoal = -1 }
    }

    /**
     * Whether [task] goes before other combat. It does for a bot that trains Slayer. Another bot does it first only as
     * far as its place is worth as much as the best place it could fight at instead. Tasks in the Wilderness and for
     * revenants always go first.
     */
    private fun doneFirst(bot: Bot, task: ActiveSlayerTask): Boolean {
        if (task.assignee.wilderness || task.task == SlayerTaskType.REVENANT || SlayerValue.trains(bot)) return true
        val judge = SlayerValue.appraise(bot)
        val value = judge.task(task.task)
        val chance = SlayerValue.firstChance(value, if (value?.safe == true) judge.ordinaryCoins() else null)
        val first = chance >= 1.0 || chance > 0.0 && rand(chance)
        if (!first) bot.log("${task.task} pays too little to go before other combat.")
        return first
    }

    /**
     * Whether every place where the bot could fight [task]'s monster is likely to kill it.
     */
    private fun deadly(bot: Bot, task: ActiveSlayerTask): Boolean =
        !task.assignee.wilderness && task.task != SlayerTaskType.REVENANT &&
            SlayerValue.appraise(bot).task(task.task)?.safe == false

    /**
     * Whether the bot would pay points to be rid of [task]: it is likely to die doing it, or it trains Slayer and the
     * task is worth much less than what a master it can ask gives on average. A poor task is weighed once, and most
     * are dropped then.
     */
    internal fun worthSkipping(bot: Bot, task: ActiveSlayerTask): Boolean {
        if (task.assignee.wilderness || task.task == SlayerTaskType.REVENANT ||
            bot.slayerPoints < SlayerRewards.CANCEL_COST) return false
        val judge = SlayerValue.appraise(bot)
        val value = judge.task(task.task) ?: return false
        if (!value.safe) return true
        if (!SlayerValue.trains(bot) || weighed(bot, task)) return false
        val best = eligibleMasters(bot.combatLevel, bot.slayer.level)
            .filter { it in masterZones && !it.wilderness }
            .maxOfOrNull(judge::master) ?: return false
        bot.weighedSlayerTask = "${key(bot, task)}:${task.remaining}"
        return SlayerValue.poor(value, task.remaining, best) && rand(SlayerValue.SKIP_CHANCE)
    }

    /** The finished tasks are part of it, so that the same monsters assigned again later are weighed again. */
    private fun key(bot: Bot, task: ActiveSlayerTask) =
        "${task.assignee.name}:${task.task.name}:${bot.completedSlayerTasks}"

    /** Kills only go down, so a task with more of them left than were weighed is a new one. */
    private fun weighed(bot: Bot, task: ActiveSlayerTask): Boolean {
        val saved = bot.weighedSlayerTask
        return saved.substringBeforeLast(':') == key(bot, task) &&
            task.remaining <= (saved.substringAfterLast(':').toIntOrNull() ?: 0)
    }

    /** Forgets what the bot decided about its task, once that task is gone. */
    internal fun forgetWeighed(bot: Bot) {
        bot.weighedSlayerTask = ""
    }

    /**
     * @return The places where the bot's task can be done outside the Wilderness, each with the names of its monsters.
     * Empty without a task, for one likely to kill the bot when fought with [purpose], for revenants, for a task of a Wilderness master and for monsters that need special gear.
     */
    internal fun taskTargets(bot: Bot, purpose: BotGearPurpose): Map<SubZone, Set<String>> {
        val task = bot.activeSlayerTask ?: return emptyMap()
        if (task.remaining <= 0 || task.assignee.wilderness || task.task == SlayerTaskType.REVENANT ||
            bot.slayer.level < task.task.level || SlayerKit.gear(task.task).isNotEmpty() ||
            SlayerKit.items(task.task).isNotEmpty() || SlayerKit.needsLeafWeapon(task.task) ||
            SlayerValue.appraise(bot).task(task.task, purpose)?.safe == false) return emptyMap()
        return ordinaryCamps(task.task, wilderness = false).associate { (camp, names) -> camp.zone to names }
    }

    /**
     * The places where the bot could fight [task]'s monster with [purpose], judged by levels and access but not by
     * the supplies it holds. Bosses are left out, as their fights can't be worked out.
     */
    internal fun valueCamps(bot: Bot, task: SlayerTaskType, purpose: BotGearPurpose, hasDragonShield: Boolean,
                            wilderness: Boolean): List<Pair<SubZone, Set<String>>> {
        if (!SlayerKit.suits(task, purpose)) return emptyList()
        val readiness = CombatCoordinator.combatReadiness(bot, purpose)
        fun open(zone: SubZone, minimum: Int) = minimum <= readiness && zone !in BossTarget.ZONES &&
            CombatCoordinator.canUseCamp(zone, purpose, hasDragonShield) && zone.entryBlocker(bot) == null
        val ordinary = ordinaryCamps(task, wilderness)
            .filter { (camp, _) -> camp.zone !in RevenantTrips.ZONES && open(camp.zone, camp.minimum) }
            .map { (camp, names) -> camp.zone to names }.toList()
        val exact = targetCamps(task, wilderness).filter { camp ->
            open(camp.zone, camp.minimum) && !(camp.projectileOnly && purpose == BotGearPurpose.MELEE) &&
                (camp.encounter?.level ?: 1) <= bot.slayer.level
        }.map { camp -> camp.zone to namesOf(camp.ids) }
        return ordinary + exact
    }

    /**
     * Whether [bot] is in a position to hunt Slayer monsters without a task: it is strong and has the level for one,
     * and like any other fight it starts with enough food.
     */
    internal fun mayHunt(bot: Bot): Boolean = SlayerValue.strong(bot) && HUNTED.any { bot.slayer.level >= it.level } &&
        canStartGeneral(bot) && !coolingDown(bot) && BotFood.count(bot) >= BotFood.MONSTER_TRIP

    /**
     * Sends a strong bot without a task for them to the Slayer monsters it has the level for, as often as their place
     * is worth as much as the best ordinary one. It buys what it lacks for them first.
     */
    internal fun huntOuting(bot: Bot, duration: Duration, training: Boolean): SlayerMonsterScript? {
        if (duration <= Duration.ZERO || !mayHunt(bot)) return null
        val hunts = HashMap<SlayerMonsterScript.Hunt, Double>()
        // The coins of the best hunt as if the bot were alone there, as the other places it could go are judged.
        var best = 0.0
        for (purpose in disciplines) {
            if (training && !BotCombatActionHandler.trainingPurposeEligible(bot, purpose)) continue
            val readiness = CombatCoordinator.combatReadiness(bot, purpose)
            for (monster in HUNTED) {
                if (bot.slayer.level < monster.level) continue
                val open = ordinaryCamps(monster, wilderness = false).filter { (camp, _) ->
                    camp.minimum <= readiness && camp.zone.entryBlocker(bot) == null &&
                        CampRules.suppliesOwned(bot, camp.zone) && travelReady(bot, camp.zone)
                }.toList()
                if (open.isEmpty()) continue
                val loadout = SlayerKit.ownedLoadout(bot, purpose, monster, nativeRules = true)
                    // What the bot lacks is bought first. Only a leaf-bladed spear is sold as a weapon that hurts.
                    ?: CombatLoadout.find(bot, purpose)?.takeIf {
                        (purpose == BotGearPurpose.MELEE || !SlayerKit.needsLeafWeapon(monster)) &&
                            affordable(bot, monster)
                    } ?: continue
                val judge = CampChoice.judge(bot, purpose, loadout) ?: continue
                val alone = CampChoice.judge(bot, purpose, loadout, alone = true) ?: continue
                for ((camp, names) in open) {
                    val there = alone(camp.zone, names) ?: continue
                    if (there.deathsAnHour > CombatCoordinator.MOST_DEATHS_AN_HOUR || there.coinsAnHour <= 0.0) continue
                    val worth = judge(camp.zone, names)?.coinsAnHour?.takeIf { it > 0.0 } ?: continue
                    hunts[SlayerMonsterScript.Hunt(monster, camp.zone, names, purpose)] = worth
                    best = maxOf(best, there.coinsAnHour)
                }
            }
        }
        val richest = hunts.values.maxOrNull() ?: return null
        val chance = SlayerValue.firstChance(SlayerValue.Value(best, 0.0, true),
            SlayerValue.appraise(bot).ordinaryCoins())
        val taken = chance >= 1.0 || chance > 0.0 && rand(chance)
        bot.log("Slayer monsters pay up to ${best.toLong()} coins an hour: a ${(chance * 100).toInt()}% chance to " +
            "hunt them, ${if (taken) "taken" else "left"}.")
        if (!taken) return null
        return SlayerMonsterScript(bot, RandomUtils.weightedRoll(hunts.mapValues { (_, coins) ->
            (coins / richest).pow(3) }), duration, training)
    }

    /**
     * Whether the bot has something to buy for [task] and can pay for all of it.
     */
    private fun affordable(bot: Bot, task: SlayerTaskType): Boolean {
        if (SlayerKit.gear(task).values.any { !equipDef(it).meetsAllRequirements(bot) }) return false
        val targets = SlayerKit.missing(bot, task)
        if (targets.isEmpty() || SlayerKit.needsLeafWeapon(task) && LEAF_SPEAR in targets &&
            !equipDef(LEAF_SPEAR).meetsAllRequirements(bot)) return false
        var cash = BotCashBudget.optionalCoins(bot)
        for (id in targets.keys) {
            val quote = BotSupplySources.reachableQuote(bot, id, 1) ?: return false
            if (quote.quantity < 1 || quote.totalCoins > cash) return false
            cash -= quote.totalCoins
        }
        return true
    }

    private fun canAttemptOuting(bot: Bot, task: ActiveSlayerTask, training: Boolean = false): Boolean {
        if (task.remaining <= 0 || bot.slayer.level < task.task.level && bot.slayer.staticLevel >= task.task.level)
            return false
        if (training && disciplines.none { BotCombatActionHandler.trainingPurposeEligible(bot, it) }) return false
        if (shouldReplaceAtTurael(bot, task)) return hasLoadout(bot, readyOnly = true)
        // A level aim must not pick a task whose only safe disciplines train something else.
        if (training && disciplineOrder(bot, task).none { BotCombatActionHandler.trainingPurposeEligible(bot, it) }) {
            return false
        }
        if (task.task == SlayerTaskType.REVENANT && RevenantTrips.diedRecently(bot)) return false
        return hasReadyCamp(bot, task.task, training, task.assignee.wilderness) || hasLoadout(bot, readyOnly = true)
    }

    /**
     * @param wilderness Whether only camps in the Wilderness count, as for a task from [SlayerMaster.KRYSTILIA].
     */
    internal fun hasReadyCamp(bot: Bot, task: SlayerTaskType, training: Boolean = false,
                              wilderness: Boolean = false): Boolean =
        bot.slayer.level >= task.level && disciplines.any { purpose ->
            (!training || BotCombatActionHandler.trainingPurposeEligible(bot, purpose)) &&
                campOptions(bot, task, purpose, readyOnly = true, wilderness = wilderness).available
        }

    /**
     * Uses stable levels and mapped camps to distinguish an assignment the bot cannot do from a
     * temporary supply shortage, drained level or interrupted trip. Few bots earn the fee of the Revenant Caves
     * in the time a task should take, so revenants are blocked for a bot that lacks it.
     */
    internal fun assignmentBlocked(bot: Bot, task: SlayerTaskType, wilderness: Boolean = false): Boolean =
        bot.slayer.staticLevel < task.level || !task.hasAccess(bot) ||
            task == SlayerTaskType.REVENANT && !RevenantTrips.canSpareFee(bot) ||
            (ordinaryCamps(task, wilderness).none { it.first.minimum <= bot.combatLevel } &&
                targetCamps(task, wilderness).none { camp ->
                    camp.minimum <= bot.combatLevel && (camp.encounter?.level ?: 1) <= bot.slayer.staticLevel
                })

    /**
     * Returns where a bot goes for a task that it can do in all of [camps]. The Queen's native entrance, supplies and form
     * transition are one dedicated outing. So is each of the [LONE_LAIRS], where bots that can fight the boss alone go now
     * and then instead of to ordinary monsters.
     *
     * @param nowAndThen Whether this is such a time.
     */
    internal fun placesOf(camps: Map<SubZone, Set<String>>,
                          nowAndThen: () -> Boolean = { rand(0.25) }): Map<SubZone, Set<String>> {
        val lair = camps.keys.firstOrNull { it in LONE_LAIRS }
        return when {
            SubZone.KALPHITE_QUEEN in camps -> camps.filterKeys { it == SubZone.KALPHITE_QUEEN }
            lair != null && (camps.size == 1 || nowAndThen()) -> camps.filterKeys { it == lair }
            else -> camps - LONE_LAIRS
        }
    }

    internal fun canPrepareAssignment(bot: Bot, task: SlayerTaskType, wilderness: Boolean = false): Boolean =
        !assignmentBlocked(bot, task, wilderness) && affordable(bot, task)

    internal fun shouldReplaceAtTurael(bot: Bot, task: ActiveSlayerTask): Boolean =
        task.remaining > 0 && (assignmentBlocked(bot, task.task, task.assignee.wilderness) ||
            task.repeatedlyBlocked() || deadly(bot, task))

    private fun inWilderness(zone: SubZone): Boolean = WildernessLocatableController.levelAt(zone.inside) > 0

    private fun targetCamps(task: SlayerTaskType, wilderness: Boolean): List<SlayerTargetCamp> =
        SlayerTargetCamp.byTask[task].orEmpty().filter { !wilderness || inWilderness(it.zone) }

    /**
     * Returns the camps whose monsters count for [task], with the names of those. Callisto counts as a bear and Venenatis as
     * a spider, but both take a party, so a task leads nobody to them. None of the [LONE_LAIRS] serves a task that has to be
     * done in the Wilderness: it would be the only place for it, and a single bot fits in there.
     *
     * @param wilderness Whether the task has to be done in the Wilderness.
     */
    internal fun ordinaryCamps(task: SlayerTaskType, wilderness: Boolean): Sequence<Pair<Camp, Set<String>>> {
        val taskNames = task.npcs.mapNotNull { NpcDefinition.ALL.get(it).orElse(null)?.name }.toSet()
        return (CombatCoordinator.camps.asSequence() + assignmentCamps.asSequence())
            .filter { it.zone != SubZone.CALLISTO_LAIR && it.zone != SubZone.VENENATIS_LAIR }
            .filter { !(wilderness && it.zone in LONE_LAIRS) }
            .filter { (it.tasks.isEmpty() || task in it.tasks) && (!wilderness || inWilderness(it.zone)) }
            .mapNotNull { camp -> camp.names.intersect(taskNames).takeIf { it.isNotEmpty() }?.let { camp to it } }
    }

    /**
     * Matches native task IDs to configured ordinary camps without inheriting the combat coordinator's
     * preference for high tiers: a strong bot must still be able to finish an assigned chicken task.
     * Specialist readiness uses the selected owned loadout, rather than rejecting all dragon assignments or
     * dispatching an unusable ranged/Magic Queen trip. Missing equipment preserves the existing assignment.
     * A boss that shares its kind with the task counts only for a bot that may fight it alone and was not raided there
     * lately. A boss in single combat of the Wilderness has to be free too.
     * Matching entries in a shared subzone contribute all of their assignment names instead of replacing one another.
     */
    private fun camps(bot: Bot, task: SlayerTaskType, purpose: BotGearPurpose,
                      loadout: CombatLoadout, wilderness: Boolean): Map<SubZone, Set<String>> {
        if (!SlayerKit.accepts(bot, purpose, task, loadout)) return emptyMap()
        val readiness = CombatCoordinator.combatReadiness(bot, purpose)
        val hasDragonShield = CampRules.ownsDragonShield(bot, loadout)
        val queenReady = purpose == BotGearPurpose.MELEE && KalphiteQueenTrip.ready(bot, loadout)
        return ordinaryCamps(task, wilderness).filter { (camp, _) ->
            val boss = BossTarget.entries.firstOrNull { it.zone == camp.zone }
            (boss == null || !bot.findsDangerous(camp.zone) && WildernessBossTrip.isFree(bot, boss) &&
                BossReadiness.ready(bot, boss, false, purpose)) &&
                camp.minimum <= readiness && CombatCoordinator.canUseCamp(camp.zone, purpose, hasDragonShield, queenReady) &&
                camp.zone.entryBlocker(bot) == null && CampRules.suppliesOwned(bot, camp.zone) &&
                (camp.zone !in RevenantTrips.ZONES || RevenantTrips.suits(bot, purpose, loadout))
        }.groupBy({ it.first.zone }, { it.second }).mapValues { (_, names) -> names.flatten().toSet() }
    }

    /**
     * @param wantTools Whether the bot wants the travel tools a camp needs that it owns nowhere, once the camp's level,
     * entry and supply checks pass, so that its errands get them ([CampRules.missingTravelTools]). Only an actual
     * dispatch asks for this, never the preflight.
     */
    private fun exactCamps(bot: Bot, task: SlayerTaskType, purpose: BotGearPurpose, loadout: CombatLoadout?, readyOnly: Boolean,
                           wantTools: Boolean, wilderness: Boolean)
        : List<Pair<SlayerTargetCamp, CombatLoadout>> {
        val readiness = CombatCoordinator.combatReadiness(bot, purpose)
        return targetCamps(task, wilderness).mapNotNull { camp ->
            if (camp.minimum > readiness || camp.projectileOnly && purpose == BotGearPurpose.MELEE ||
                camp.zone.entryBlocker(bot) != null || !CampRules.suppliesOwned(bot, camp.zone) ||
                CampRules.missingTravelTools(bot, camp.zone, wantTools).isNotEmpty()) {
                return@mapNotNull null
            }
            val kit = if (camp.encounter == null) loadout else {
                if (bot.slayer.level < camp.encounter.level) return@mapNotNull null
                campLoadout(bot, purpose, camp.encounter, readyOnly)
            } ?: return@mapNotNull null
            (camp to kit).takeIf {
                CombatCoordinator.canUseCamp(camp.zone, purpose, CampRules.ownsDragonShield(bot, kit))
            }
        }
    }

    /**
     * A discipline's candidates, shared by the side-effect-free preflight and actual dispatch.
     *
     * @author lare96
     */
    private data class CampOptions(
        val loadout: CombatLoadout?,
        val ordinary: Map<SubZone, Set<String>>,
        val exact: List<Pair<SlayerTargetCamp, CombatLoadout>>
    ) {
        val available get() = ordinary.isNotEmpty() || exact.isNotEmpty()
    }

    private fun campOptions(bot: Bot, task: SlayerTaskType, purpose: BotGearPurpose, readyOnly: Boolean,
                            wantTools: Boolean = false, wilderness: Boolean = false): CampOptions {
        val loadout = campLoadout(bot, purpose, task, readyOnly)
        val ordinary = loadout?.let { camps(bot, task, purpose, it, wilderness) }.orEmpty()
            .let { choices -> if (readyOnly) choices.filterKeys { travelReady(bot, it) } else choices }
        val exact = if (SubZone.KALPHITE_QUEEN in ordinary) emptyList()
                    else exactCamps(bot, task, purpose, loadout, readyOnly, wantTools, wilderness)
        return CampOptions(loadout, ordinary,
            if (readyOnly) exact.filter { (camp, _) -> travelReady(bot, camp.zone) } else exact)
    }

    private fun campLoadout(bot: Bot, purpose: BotGearPurpose, task: SlayerTaskType, readyOnly: Boolean): CombatLoadout? =
        if (readyOnly) SlayerKit.ownedLoadout(bot, purpose, task)
            ?.takeIf { it.gear[Equipment.WEAPON] != null }
        else SlayerKit.loadout(bot, purpose, task)

    private fun travelReady(bot: Bot, zone: SubZone): Boolean =
        !bot.findsDangerous(zone) &&
            (zone in bot.subZones || zone.entryItem?.let { bot.itemTracker.contains(it) } != false) &&
            CampRules.travelTools(bot, listOf(zone)).all { bot.itemTracker.contains(it.id) }

    /**
     * Builds one assignment-bound session using the shared gear, food, ammunition and rune lifecycle.
     * Recovering a blocked assignment is handled separately at the Slayer master.
     */
    internal suspend fun combatScript(bot: Bot, duration: Duration, readyOnly: Boolean = false,
                                      training: Boolean = false): NpcCombatScript? {
        if (!canTrain(bot) || readyOnly && !canStartGeneral(bot)) return null
        val task = bot.activeSlayerTask ?: return null
        if (task.remaining <= 0 || bot.slayer.level < task.task.level) return null
        val remaining = task.remaining
        if (!readyOnly && !SlayerKit.prepare(bot, task.task)) return null
        if (bot.activeSlayerTask !== task || task.remaining != remaining || !canStartGeneral(bot)) return null
        for (purpose in disciplineOrder(bot, task)) {
            if (training && !BotCombatActionHandler.trainingPurposeEligible(bot, purpose)) continue
            val (loadout, camps, exact) = campOptions(bot, task.task, purpose, readyOnly, wantTools = !readyOnly,
                wilderness = task.assignee.wilderness)
            if (exact.isNotEmpty()) {
                val choice = rand(exact.size + camps.size - 1)
                if (choice < exact.size) {
                    val (camp, kit) = exact.minBy { bot.position.computeLongestDistance(it.first.zone.inside) }
                    return NpcCombatScript(bot, duration, mutableListOf(camp.zone), purpose = purpose,
                        spell = kit.spell?.spell, slayerTask = task.task, slayerMaster = task.assignee,
                        monsterRequirement = camp.encounter, exactSlayerCamp = true)
                }
            }
            if (camps.isEmpty()) continue
            var selected = placesOf(camps)
            // Crabs sit disguised as rocks or logs, so they need a script that waits for them to wake. The ordinary
            // script trains at the task's other camps, if it has any.
            val crabCamps = selected.filter { (zone, targets) ->
                zone in RockCrabBotScript.CAMPS && RockCrabBotScript.crabsOf(zone) in targets
            }
            if (crabCamps.isNotEmpty()) {
                if (rand(selected.size - 1) < crabCamps.size) {
                    return RockCrabBotScript(bot, duration, purpose, loadout?.spell?.spell, task.task, task.assignee,
                        crabCamps.keys.toMutableList())
                }
                selected = selected - crabCamps.keys
            }
            val names = HashMultimap.create<SubZone, String>()
            selected.forEach { (zone, targets) -> names.putAll(zone, targets) }
            if (selected.keys.all { it in RevenantTrips.ZONES }) {
                val camp = RevenantTrips.choose(bot, purpose) ?: continue
                return RevenantBotScript(bot, duration, mutableListOf(camp.zone), RevenantTrips.targets(listOf(camp)),
                    purpose, loadout?.spell?.spell, task.task, task.assignee)
            }
            return NpcCombatScript(bot, duration, selected.keys.toMutableList(), names, purpose,
                loadout?.spell?.spell, task.task, task.assignee)
        }
        if (!readyOnly) {
            ordinaryCamps(task.task, task.assignee.wilderness).map { it.first }.filter { it.minimum <= bot.combatLevel &&
                it.zone.entryBlocker(bot) == null && !bot.findsDangerous(it.zone) }
                .firstOrNull { CampRules.missingTravelTools(bot, it.zone).isNotEmpty() }
                ?.let { CampRules.missingTravelTools(bot, it.zone, want = true) }
        }
        if (!readyOnly && task.task == SlayerTaskType.SHADE && !MorttonSlayerSupplies.ownedReady(bot)) {
            MorttonSlayerSupplies.requestFood(bot)
        }
        return null
    }

    /**
     * The disciplines in the order the bot tries them for [task]: the one the task is worth most with first, and by
     * readiness where that can't be worked out, as in the Wilderness and for revenants. A discipline that would likely
     * get the bot killed is left out, and all are when no way of doing the task is safe.
     */
    internal fun disciplineOrder(bot: Bot, task: ActiveSlayerTask): List<BotGearPurpose> {
        val judge = if (task.assignee.wilderness || task.task == SlayerTaskType.REVENANT) null
            else SlayerValue.appraise(bot)
        if (judge?.task(task.task)?.safe == false) return emptyList()
        val values = disciplines.associateWith { judge?.task(task.task, it) }
        val worth = values.mapValues { (_, value) -> value?.score ?: Double.NEGATIVE_INFINITY }
        return disciplines.filter { values[it]?.safe != false }.shuffled().sortedWith(compareByDescending<BotGearPurpose> { worth.getValue(it) }
            .thenByDescending { CombatCoordinator.combatReadiness(bot, it) })
    }

    /**
     * The lairs of bosses that count for a task and that a bot fights alone.
     */
    private val LONE_LAIRS = setOf(SubZone.SCURRIUS_LAIR, SubZone.ARTIO_LAIR)

    /**
     * Disciplines supported by the existing NPC combat script and owned loadout resolver.
     */
    private val disciplines = listOf(BotGearPurpose.MELEE, BotGearPurpose.RANGED, BotGearPurpose.MAGIC)

    /**
     * The combat readiness from which bots take tasks that have to be done in the Wilderness.
     */
    private const val WILDERNESS_READINESS = 75

    /**
     * How often ordinary combat of a strong bot without a task starts with a visit to a master.
     */
    private const val NEW_TASK_CHANCE = 0.4

    private const val LEAF_SPEAR = 4158

    /**
     * The monsters with a Slayer level that pay well enough for bots to hunt them without a task too.
     */
    private val HUNTED = listOf(SlayerTaskType.DUST_DEVIL, SlayerTaskType.KURASK, SlayerTaskType.GARGOYLE,
        SlayerTaskType.NECHRYAEL, SlayerTaskType.ABYSSAL_DEMON)

    /**
     * How often a bot that needs a task and is ready for the Wilderness asks its master.
     */
    private const val WILDERNESS_MASTER_CHANCE = 0.2

    /**
     * How often it does when it can also hunt revenants, which only she assigns.
     */
    private const val REVENANT_MASTER_CHANCE = 0.5

}
