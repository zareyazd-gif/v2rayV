package com.v2ray.ang.automode

import com.v2ray.ang.util.HttpUtil
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionRedirectSecurityTest {
    @Test
    fun redirectsCannotSwitchOriginOrReplaceEmbeddedCredentials() {
        val origin = "https://user:token@vpn.example/sub"
        assertTrue(HttpUtil.isAllowedSubscriptionRedirect(origin, "https://VPN.example:443/new"))
        assertFalse(HttpUtil.isAllowedSubscriptionRedirect(origin, "http://vpn.example/new"))
        assertFalse(HttpUtil.isAllowedSubscriptionRedirect(origin, "https://other.example/new"))
        assertFalse(HttpUtil.isAllowedSubscriptionRedirect(origin, "https://vpn.example:8443/new"))
        assertFalse(HttpUtil.isAllowedSubscriptionRedirect(origin, "https://else:new@vpn.example/new"))
        assertFalse(HttpUtil.isAllowedSubscriptionRedirect(origin, "https://?invalid"))
    }
}
