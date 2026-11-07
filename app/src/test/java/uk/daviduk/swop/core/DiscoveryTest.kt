package uk.daviduk.swop.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryTest {

    @Test
    fun cleanNumericStripsRadioSuffix() {
        assertEquals("23410", Discovery.cleanNumeric("23410"))
        assertEquals("23410", Discovery.cleanNumeric("23410+"))
        assertEquals("23410", Discovery.cleanNumeric("23410 7"))
        assertEquals("310260", Discovery.cleanNumeric("310260"))
        assertNull(Discovery.cleanNumeric("2341"))
        assertNull(Discovery.cleanNumeric(""))
        assertNull(Discovery.cleanNumeric(null))
    }

    @Test
    fun cleanScanMergesRadioTypesAndSorts() {
        val rows = listOf(
            ScanRow("23420", "3 UK", "3", "available"),
            ScanRow("23410+", "", "O2", "CURRENT"),
            ScanRow("23415", "vodafone UK", "voda", "forbidden"),
            ScanRow("23420 7", "3 UK", "3", "UNKNOWN"),
            ScanRow("23430", null, null, "available"),
            ScanRow("bad", "x", "x", "available"),
        )
        val out = Discovery.cleanScan(rows)
        // Current first, then available by name ("23430" sorts before "3 UK"), then forbidden.
        assertEquals(listOf("23410", "23430", "23420", "23415"), out.map { it.numeric })
        assertEquals("O2", out[0].name)
        assertEquals("CURRENT", out[0].state)
        assertEquals("23430", out[1].name) // no name reported, so the code is used
        assertEquals("3 UK", out[2].name)
        assertEquals("AVAILABLE", out[2].state) // the UNKNOWN row for the same code does not win
        assertEquals("FORBIDDEN", out[3].state)
    }

    @Test
    fun addAllSkipsExistingAndCounts() {
        val picked = listOf(FoundNetwork("23410", "O2 UK"), FoundNetwork("20801", "Orange"), FoundNetwork("20801", "Orange"))
        val (list, added) = Discovery.addAll(Operators.DEFAULTS, picked)
        assertEquals(1, added)
        assertEquals(Operators.DEFAULTS.size + 1, list.size)
        val orange = list.last()
        assertEquals("20801", orange.numeric)
        assertTrue(orange.enabled)
        assertTrue(!orange.builtIn)
    }

    @Test
    fun countryParseAndBuildPutsUkFirstWithOwnList() {
        val tsv = """
            # comment
            fr	20801	Orange
            gb	23476	British Telecom
            de	26201	Telekom
            fr	20820	Bouygues Telecom
            xx	bad	Nope
            de	262	Short
        """.trimIndent()
        val parsed = CountryNetworks.parse(tsv)
        assertEquals(setOf("fr", "gb", "de"), parsed.keys)
        val names = mapOf("gb" to "United Kingdom", "fr" to "France", "de" to "Germany")
        val countries = CountryNetworks.build(parsed) { names.getValue(it) }
        assertEquals(listOf("gb", "fr", "de"), countries.map { it.iso })
        // The UK uses SwOp's hand-checked four, not the generated data.
        assertEquals(Operators.DEFAULTS.map { it.numeric }, countries[0].networks.map { it.numeric })
        assertEquals(listOf("20801", "20820"), countries[1].networks.map { it.numeric })
    }

    @Test
    fun fillNamesOnlyReplacesCodeOnlyNames() {
        val list = listOf(FoundNetwork("23431", "23431", "AVAILABLE"), FoundNetwork("23410", "FlexiFone (O2)"), FoundNetwork("99999", "99999"))
        val out = Discovery.fillNames(list) { mapOf("23431" to "EE", "23410" to "O2")[it] }
        assertEquals(listOf("EE", "FlexiFone (O2)", "99999"), out.map { it.name })
        assertEquals("AVAILABLE", out[0].state)
    }
}
