package api.bot.boss

/**
 * The question of whether a bot has enough left for another whole fight, which each kill of its boss raises once. It
 * stays open while the answer is no, and is closed for good once the answer is yes, so that the supplies that a bot
 * uses up in its next fight don't end that fight.
 *
 * @author cbartram
 */
class AfterKillCheck {

    private var open = false

    /**
     * Raises the question.
     */
    fun killed() {
        open = true
    }

    /**
     * Closes the question.
     */
    fun clear() {
        open = false
    }

    /**
     * Whether the question is open and [enough] says no.
     */
    fun isShort(enough: () -> Boolean): Boolean {
        if (open && enough()) open = false
        return open
    }
}
