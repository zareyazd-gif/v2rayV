package com.v2ray.ang.automode
import com.v2ray.ang.util.LogUtil
import org.junit.Assert.*
import org.junit.Test
class SecurityRedactionTest {
    @Test fun secretsAreNotLogged() {
        val redacted = LogUtil.redact("https://example.org/sub?token=secret-value Authorization: Bearer private-value")
        assertFalse(redacted.contains("example.org"))
        assertFalse(redacted.contains("secret-value"))
        assertFalse(redacted.contains("private-value"))
    }
}
