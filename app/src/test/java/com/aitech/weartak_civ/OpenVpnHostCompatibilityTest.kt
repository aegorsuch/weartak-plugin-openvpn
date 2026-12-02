package com.aitech.weartak_civ

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenVpnHostCompatibilityTest {
    @Test
    fun acceptsRenamedAndExistingHostPackagesForMatchingCaller() {
        val hosts = listOf(
            "com.weartak.wearos",
            "com.aitech.weartak_civ",
            "com.aitech.weartak_civ.dev",
            "com.aitech.weartak_civ.nearbyfixture",
            "com.aitech.weartak_civ.ditto.diagnostics.fixture",
        )
        hosts.forEach { host ->
            assertTrue(host, isTrustedHostCaller(123, host, 123, listOf(host)))
        }
    }

    @Test
    fun rejectsMismatchedUidOrPackageAndUntrustedHosts() {
        val host = "com.weartak.wearos"
        assertFalse(isTrustedHostCaller(123, host, 456, listOf(host)))
        assertFalse(isTrustedHostCaller(123, host, 123, listOf("com.example.other")))
        assertFalse(isTrustedHostCaller(123, null, 123, listOf(host)))
        assertFalse(isTrustedHostCaller(123, "com.weartak.wearos.fake", 123, listOf("com.weartak.wearos.fake")))
    }
}
