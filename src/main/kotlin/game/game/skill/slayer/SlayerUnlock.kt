package game.skill.slayer

/**
 * The permanent rewards bought with Slayer reward points, with Old School's prices. Only rewards that have
 * something to act on in Luna are listed. Saved by name, so the names have to stay as they are.
 *
 * @property cost The price in Slayer reward points.
 * @property label The short name shown in the reward menu.
 * @property tasks The tasks this reward makes longer, empty for the other rewards.
 * @property amount The assigned amount of [tasks] once bought.
 *
 * @author cbartram
 */
enum class SlayerUnlock(val cost: Int,
                        val label: String,
                        val tasks: Set<SlayerTaskType> = emptySet(),
                        val amount: IntRange? = null) {
    TASK_STORAGE(500, "Task storage"),
    SHROOM_SPRAYER(110, "Automatic zygomite spraying"),
    MORE_DARKNESS(100, "Longer dark beast tasks", setOf(SlayerTaskType.DARK_BEAST), 110..135),
    FIRE_AND_DARKNESS(50, "Longer black dragon tasks", setOf(SlayerTaskType.BLACK_DRAGON), 40..60),
    PEDAL_TO_THE_METALS(200, "Longer metal dragon tasks",
                        setOf(SlayerTaskType.IRON_DRAGON, SlayerTaskType.STEEL_DRAGON), 150..200),
    AUGMENT_MY_ABBIES(100, "Longer abyssal demon tasks", setOf(SlayerTaskType.ABYSSAL_DEMON), 200..250),
    ITS_DARK_IN_HERE(100, "Longer black demon tasks", setOf(SlayerTaskType.BLACK_DEMON), 200..250),
    GREATER_CHALLENGE(100, "Longer greater demon tasks", setOf(SlayerTaskType.GREATER_DEMON), 200..250),
    BLEED_ME_DRY(75, "Longer bloodveld tasks", setOf(SlayerTaskType.BLOODVELD), 200..250),
    SMELL_YA_LATER(100, "Longer aberrant spectre tasks", setOf(SlayerTaskType.ABERRANT_SPECTRE), 200..250),
    TO_DUST_YOU_SHALL_RETURN(100, "Longer dust devil tasks", setOf(SlayerTaskType.DUST_DEVIL), 200..250),
    WYVER_NOTHER_ONE(100, "Longer skeletal wyvern tasks", setOf(SlayerTaskType.SKELETAL_WYVERN), 50..75),
    GET_SMASHED(100, "Longer gargoyle tasks", setOf(SlayerTaskType.GARGOYLE), 200..250),
    NECHS_PLEASE(100, "Longer nechryael tasks", setOf(SlayerTaskType.NECHRYAEL), 200..250),
    BASILONGER(100, "Longer basilisk tasks", setOf(SlayerTaskType.BASILISK), 200..250),
    MORE_AT_STAKE(100, "Longer vampyre tasks", setOf(SlayerTaskType.VAMPYRE), 200..250),
    BIRDS_OF_A_FEATHER(100, "Longer aviansie tasks", setOf(SlayerTaskType.AVIANSIE), 200..250),
    SPIRITUAL_FERVOUR(100, "Longer spiritual creature tasks", setOf(SlayerTaskType.SPIRITUAL_CREATURE), 181..250),
    KRACK_ON(100, "Longer cave kraken tasks", setOf(SlayerTaskType.CAVE_KRAKEN), 150..200)
}
