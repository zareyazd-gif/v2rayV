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
    @Test fun quotedAndExtendedCredentialFieldsAreRedacted() {
        val cases = listOf(
            "Authorization: Bearer private-value" to "private-value",
            "Cookie: session=first-secret; other=second-secret" to "second-secret",
            "{\"access_token\":\"json-secret\"}" to "json-secret",
            "api-key: secret-key" to "secret-key"
        )
        cases.forEach { (input, secret) -> assertFalse(LogUtil.redact(input).contains(secret)) }
    }
}
