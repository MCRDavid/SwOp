package uk.daviduk.swop.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OperatorsTest {

    private val defaults = Operators.DEFAULTS // EE, O2, Three ticked; Vodafone unticked

    @Test fun nextGoesToFollowingTickedOperator() {
        assertEquals("23410", Operators.next(defaults, "23430")?.numeric) // EE -> O2
        assertEquals("23420", Operators.next(defaults, "23410")?.numeric) // O2 -> Three
    }

    @Test fun nextSkipsUntickedAndWraps() {
        assertEquals("23430", Operators.next(defaults, "23420")?.numeric) // Three -> (skip Vodafone) -> EE
    }

    @Test fun nextFromUnknownNetworkIsFirstTicked() {
        assertEquals("23430", Operators.next(defaults, "20801")?.numeric)
        assertEquals("23430", Operators.next(defaults, "")?.numeric)
        assertEquals("23430", Operators.next(defaults, null)?.numeric)
    }

    @Test fun nextFromUntickedCurrentStartsAfterIt() {
        assertEquals("23430", Operators.next(defaults, "23415")?.numeric) // Vodafone -> EE
    }

    @Test fun nextIsNullWhenOnlyCurrentIsTicked() {
        val list = defaults.map { it.copy(enabled = it.numeric == "23410") }
        assertNull(Operators.next(list, "23410"))
        assertEquals("23410", Operators.next(list, "23430")?.numeric)
    }

    @Test fun nextIsNullWhenNothingTicked() {
        assertNull(Operators.next(defaults.map { it.copy(enabled = false) }, "23410"))
    }

    @Test fun nextFollowsCustomOrder() {
        val reordered = Operators.move(defaults, 2, 0) // Three, EE, O2, Vodafone
        assertEquals(listOf("23420", "23430", "23410", "23415"), reordered.map { it.numeric })
        assertEquals("23430", Operators.next(reordered, "23420")?.numeric)
        assertEquals("23420", Operators.next(reordered, "23410")?.numeric)
    }

    @Test fun addValidatesCodes() {
        assertTrue(Operators.add(defaults, "2081", "Short").isFailure)
        assertTrue(Operators.add(defaults, "2080a", "Letters").isFailure)
        assertTrue(Operators.add(defaults, "23410", "Duplicate").isFailure)
        assertTrue(Operators.add(defaults, "20801", " ").isFailure)
        val added = Operators.add(defaults, " 20801 ", " Orange FR ").getOrThrow()
        assertEquals(Operator("20801", "Orange FR", enabled = true, builtIn = false), added.last())
        assertTrue(Operators.add(defaults, "310260", "T-Mobile US").isSuccess) // 3-digit MNC
    }

    @Test fun removeKeepsBuiltIns() {
        val withCustom = Operators.add(defaults, "20801", "Orange FR").getOrThrow()
        assertEquals(defaults, Operators.remove(withCustom, "20801"))
        assertEquals(defaults, Operators.remove(defaults, "23410"))
    }

    @Test fun normaliseRepairsStoredList() {
        val stored = listOf(
            Operator("23410", "O2", enabled = false),
            Operator("23410", "Duplicate"),
            Operator("bad", "Bad"),
            Operator("20801", "Orange FR"),
        )
        val fixed = Operators.normalise(stored)
        assertEquals(listOf("23410", "20801", "23430", "23420", "23415"), fixed.map { it.numeric })
        assertEquals(false, fixed[0].enabled) // the user's untick is kept
        assertTrue(fixed[0].builtIn)
        assertEquals(false, fixed[1].builtIn)
    }

    @Test fun moveIgnoresBadIndexes() {
        assertEquals(defaults, Operators.move(defaults, -1, 2))
        assertEquals(defaults, Operators.move(defaults, 1, 9))
    }
}
