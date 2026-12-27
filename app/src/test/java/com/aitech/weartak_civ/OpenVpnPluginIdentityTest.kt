package com.aitech.weartak_civ

import org.junit.Assert.assertEquals
import org.junit.Test

class OpenVpnPluginIdentityTest {
    @Test
    fun pluginIdentityMatchesBuildVariantPackage() {
        val expectedPackage = if (BuildConfig.VERSION_NAME.endsWith("-dev")) {
            "com.aitech.weartak.openvpn.dev"
        } else {
            "com.aitech.weartak.openvpn"
        }
        assertEquals(expectedPackage, OPENVPN_PLUGIN_PACKAGE)
    }
}
