package uk.daviduk.swop.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class RedactTest {

    private fun removed(input: String) = assertEquals(Redact.REPLACEMENT, Redact.text(input))
    private fun kept(input: String) = assertEquals(input, Redact.text(input))

    @Test
    fun removesPhoneNumbers() {
        removed("+44 7700 900123")
        removed("07700 900123")
        removed("07700-900-123")
        removed("+447700900123")
        assertFalse(Redact.text("Call (0161) 496 0000 now").contains("496"))
    }

    @Test
    fun removesHandsetAndSimIdentifiers() {
        removed("356938035643809") // IMEI shape, 15 digits
        removed("234101234567890") // IMSI shape
        removed("8944100000000000001") // ICCID shape, 19 digits
        assertEquals("iccid=${Redact.REPLACEMENT}, ok", Redact.text("iccid=89441000000000000012, ok"))
    }

    @Test
    fun removesEmails() {
        assertEquals("by [email removed].", Redact.text("by someone@example.com."))
    }

    @Test
    fun keepsUsefulNumbers() {
        kept("Registered on: O2 - UK (23410)")
        kept("Operator: EE 23430 ticked")
        kept("- Slot 2, subId 10, chosen")
        kept("Android: 17 (SDK 37), security patch 2026-11-01")
        kept("Build: CP2A.260605.016.S918BXXUAGZIF")
        kept("Fingerprint: samsung/dm3qxxx/dm3q:17/CP2A.260605.016/S918BXXUAGZIF:user/release-keys")
        kept("2026-11-07T10:50:01+0000 subId 10 O2 (23410) to EE (23430), 4123 ms")
        kept("11-07 10:50:01.123 I/SwOpHop(12345): Hop to EE (23430)")
        kept("Version: 0.1.0 (1), debug")
    }
}
