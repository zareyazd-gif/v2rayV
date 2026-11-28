package com.v2ray.ang.automode

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

class NestedSubscriptionResolverTest {
    private val root = "https://raw.githubusercontent.com/mahsanet/example/main/sub.txt"
    private fun child(i: Int) = root.substringBeforeLast('/') + "/sub_$i.txt"
    private val noDecode: (String) -> String = { "" }

    @Test fun eightChildListsAreExpandedWithoutPersistingCatalog() = runBlocking {
        val seen = ConcurrentHashMap.newKeySet<String>()
        val result = NestedSubscriptionResolver.resolve(root, (1..8).joinToString("\n") { child(it) },
            fetch = { seen.add(it); "vless://test-" + it.substringAfterLast('/') }, decode = noDecode)
        assertEquals(8, seen.size)
        assertEquals(8, result.leaves.size)
        assertFalse(result.incomplete)
        assertFalse(result.leaves.containsKey(root))
    }

    @Test fun cyclicAndDuplicateLinksAreFetchedOnce() = runBlocking {
        val first = child(1)
        val result = NestedSubscriptionResolver.resolve(root, "$first\n$first",
            fetch = { "$root\nvless://example" }, decode = noDecode)
        assertEquals(mapOf(first to "vless://example"), result.leaves)
        assertFalse(result.incomplete)
    }

    @Test fun foreignOriginAndFailedChildAreNotSilentlyAccepted() = runBlocking {
        val first = child(1)
        val result = NestedSubscriptionResolver.resolve(root, "$first\nhttps://other.example/config",
            fetch = { assertEquals(first, it); null }, decode = noDecode)
        assertTrue(result.incomplete)
        assertTrue(result.leaves.isEmpty())
    }

    @Test fun encodedCatalogAndOrdinaryConfigWork() = runBlocking {
        val encoded = Base64.getEncoder().encodeToString(child(1).toByteArray())
        val result = NestedSubscriptionResolver.resolve(root, encoded,
            fetch = { "vmess://example" },
            decode = { runCatching { String(Base64.getDecoder().decode(it)) }.getOrDefault("") })
        assertEquals("vmess://example", result.leaves[child(1)])
        val direct = NestedSubscriptionResolver.resolve(root, "proxies:\n  - server: example",
            fetch = { error("must not fetch") }, decode = noDecode)
        assertEquals(1, direct.leaves.size)
    }

    @Test fun requestBudgetIsBounded() = runBlocking {
        val result = NestedSubscriptionResolver.resolve(root, (1..50).joinToString("\n") { child(it) },
            fetch = { "vless://example" }, decode = noDecode)
        assertEquals(NestedSubscriptionResolver.MAX_CHILDREN, result.leaves.size)
        assertTrue(result.incomplete)
    }
}
