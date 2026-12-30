package game.content.ouraniaCave

import game.content.ouraniaCave.OuraniaAltar.OuraniaRune
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class OuraniaAltarTest {

    @Test
    fun `the rune depends on the level and the roll`() {
        assertEquals(OuraniaRune.SOUL, OuraniaAltar.runeFor(20, 7))
        assertEquals(OuraniaRune.BLOOD, OuraniaAltar.runeFor(20, 8))
        assertEquals(OuraniaRune.LAW, OuraniaAltar.runeFor(20, 109))
        assertEquals(OuraniaRune.AIR, OuraniaAltar.runeFor(1, OuraniaAltar.ROLLS - 1))
        assertEquals(OuraniaRune.SOUL, OuraniaAltar.runeFor(99, 899))
    }

    @Test
    fun `every level can roll every rune`() {
        for (level in 1..99) {
            val made = (0 until OuraniaAltar.ROLLS).map { OuraniaAltar.runeFor(level, it) }.toSet()
            assertEquals(OuraniaRune.values().size, made.size, "level $level")
        }
    }

    @Test
    fun `experience is that of the rune's altar and more`() {
        assertEquals(8.5, OuraniaAltar.experienceFor(OuraniaRune.AIR), 0.001)
    }
}
