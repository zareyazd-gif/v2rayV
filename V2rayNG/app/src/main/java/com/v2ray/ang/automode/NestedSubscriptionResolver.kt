package com.v2ray.ang.automode

import com.v2ray.ang.util.Utils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.net.URI

/**
 * Expand explicitly supplied HTTPS catalogs without registering child subscriptions.
 * Follow only bare URL rows, only on the original HTTPS origin; never forward parent
 * authorization headers to a child. Bound both recursion and request count.
 */
object NestedSubscriptionResolver {
    const val MAX_CHILDREN = 32
    const val MAX_DEPTH = 3
    private val configLine = Regex("^(vmess|vless|trojan|ss|ssr|socks|socks4|socks5|hy2|hysteria|hysteria2|wireguard|v2rayn)://.+", RegexOption.IGNORE_CASE)

    data class Result(val leaves: Map<String, String>, val incomplete: Boolean)
    private data class Catalog(val links: List<String>, val configs: List<String>)

    private fun catalog(body: String): Catalog? {
        val lines = body.lineSequence().map { it.trim().removePrefix("\uFEFF").trim() }
            .filter { it.isNotBlank() && !it.startsWith("#") }.toList()
        val links = lines.filter { it.startsWith("https://", true) || it.startsWith("http://", true) }
        if (links.isEmpty()) return null
        val configs = lines.filter { configLine.matches(it) }
        if (links.size + configs.size != lines.size) return null
        return Catalog(links.distinct(), configs)
    }

    private fun origin(url: String): Triple<String, String, Int>? = try {
        val u = URI(url)
        val scheme = u.scheme?.lowercase()
        val host = u.host?.lowercase()
        if (scheme != "https" || host.isNullOrBlank() || u.userInfo != null) null
        else Triple(scheme, host, if (u.port == -1) 443 else u.port)
    } catch (_: Exception) { null }

    suspend fun resolve(
        rootUrl: String,
        rootBody: String,
        fetch: suspend (String) -> String?,
        decode: (String) -> String = { Utils.decode(it) },
        stopped: () -> Boolean = { false },
    ): Result = coroutineScope {
        val leaves = linkedMapOf<String, String>()
        val root = rootUrl.substringBefore('#')
        val rootOrigin = origin(root)
        val seen = mutableSetOf(root)
        var incomplete = false
        var requests = 0
        var frontier = listOf(root to rootBody)
        for (depth in 0..MAX_DEPTH) {
            if (stopped()) return@coroutineScope Result(emptyMap(), true)
            val next = mutableListOf<String>()
            for ((url, body) in frontier) {
                val list = catalog(body) ?: decode(body).takeIf { it.isNotBlank() }?.let(::catalog)
                if (list == null) {
                    if (body.isNotBlank()) leaves[url] = body else incomplete = true
                    continue
                }
                if (list.configs.isNotEmpty()) leaves[url] = list.configs.joinToString("\n")
                for (raw in list.links) {
                    val child = raw.substringBefore('#')
                    if (child in seen) continue
                    if (rootOrigin == null || origin(child) != rootOrigin ||
                        depth >= MAX_DEPTH || requests >= MAX_CHILDREN) {
                        incomplete = true
                        continue
                    }
                    seen.add(child)
                    requests++
                    next.add(child)
                }
            }
            if (next.isEmpty()) break
            val following = mutableListOf<Pair<String, String>>()
            for (batch in next.chunked(4)) {
                if (stopped()) return@coroutineScope Result(emptyMap(), true)
                val downloaded = batch.map { url ->
                    async(Dispatchers.IO) {
                        url to try {
                            fetch(url)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    }
                }.awaitAll()
                for ((url, body) in downloaded) {
                    if (body.isNullOrBlank()) incomplete = true
                    else following.add(url to body)
                }
            }
            frontier = following
        }
        Result(leaves, incomplete)
    }
}
