package engine.bot.dashboard

import engine.exchange.GrandExchange
import engine.exchange.OfferType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.lang.management.ManagementFactory
import java.time.Instant

/**
 * What one copy of a full exchange costs the game thread, printed in processor time. It takes no time limit, because
 * that depends on the machine.
 *
 * @author cbartram
 */
class ExchangeCopySpeedTest {

    @Test
    fun aCopyOfAFullExchange() {
        val exchange = GrandExchange(8, 7, { 1_000L }, { true }, { null })
        val bots = HashSet<String>()
        for (bot in 0 until 1_900) {
            val name = "bot_$bot"
            bots += name
            for (slot in 0 until 8) {
                val buying = slot % 2 == 0
                exchange.place(name, if (buying) OfferType.BUY else OfferType.SELL, 1 + (bot + slot * 37) % 300, 5,
                    if (buying) 100 else 200)
            }
        }
        val prices = (1..300).associateWith { it.toLong() }
        fun copy() = ExchangeCopy.of(Instant.EPOCH, true, false, exchange.offers(), bots::contains,
            exchange::isPaused) { prices.getValue(it) }
        assertEquals(15_200, copy().offers.size)

        val cpu = ManagementFactory.getThreadMXBean()
        repeat(200) { copy() }
        var copies = 0
        val start = cpu.currentThreadCpuTime
        while (cpu.currentThreadCpuTime - start < 2_000_000_000L) {
            copy()
            copies++
        }
        println("One copy of 15,200 offers of 1,900 bots: ${(cpu.currentThreadCpuTime - start) / 1e6 / copies} ms")
    }
}
