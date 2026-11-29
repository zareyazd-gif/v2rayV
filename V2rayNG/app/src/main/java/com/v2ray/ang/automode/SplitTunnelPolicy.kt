package com.v2ray.ang.automode

/** One persisted record, so mode and its independent app lists never become partially updated. */
data class SplitTunnelPolicy(
    val mode: Mode = Mode.ALL,
    val excluded: Set<String> = emptySet(),
    val included: Set<String> = emptySet(),
    val siteMode: Mode = Mode.ALL,
    val excludedSites: Set<String> = emptySet(),
    val includedSites: Set<String> = emptySet(),
) {
    enum class Mode { ALL, EXCLUDE, INCLUDE }

    val active: Set<String> get() = when (mode) {
        Mode.ALL -> emptySet()
        Mode.EXCLUDE -> excluded
        Mode.INCLUDE -> included
    }

    val activeSites: Set<String> get() = when (siteMode) {
        Mode.ALL -> emptySet()
        Mode.EXCLUDE -> excludedSites
        Mode.INCLUDE -> includedSites
    }
    val validSelection: Boolean get() =
        (mode != Mode.INCLUDE || included.isNotEmpty()) &&
        (siteMode == Mode.ALL || (mode == Mode.ALL && activeSites.isNotEmpty()))

    fun encode(): String = listOf(mode.name, excluded.sorted().joinToString(","), included.sorted().joinToString(","),
        siteMode.name, excludedSites.sorted().joinToString(","), includedSites.sorted().joinToString(",")).joinToString("|")

    companion object {
        const val KEY = "split_tunnel_policy_v1"
        private val packagePattern = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
        fun validPackage(value: String): Boolean = value.length <= 255 && packagePattern.matches(value)
        fun decode(raw: String?): SplitTunnelPolicy? {
            if (raw == null) return SplitTunnelPolicy()
            val parts = raw.split('|')
            if (parts.size != 3 && parts.size != 6) return null
            val mode = Mode.entries.firstOrNull { it.name == parts[0] } ?: return null
            fun parse(value: String): Set<String>? {
                if (value.isEmpty()) return emptySet()
                val items = value.split(',')
                if (items.any { !validPackage(it) }) return null
                return items.toSet()
            }
            val excluded = parse(parts[1]) ?: return null
            val included = parse(parts[2]) ?: return null
            if (parts.size == 3) return SplitTunnelPolicy(mode, excluded, included)
            val siteMode = Mode.entries.firstOrNull { it.name == parts[3] } ?: return null
            fun domains(value: String): Set<String>? {
                if (value.isEmpty()) return emptySet()
                val items = value.split(',')
                if (items.any { normalizeSite(it) != it }) return null
                return items.toSet()
            }
            return SplitTunnelPolicy(mode, excluded, included, siteMode,
                domains(parts[4]) ?: return null, domains(parts[5]) ?: return null)
        }

        /** Match a host and its subdomains, never arbitrary URL substrings or IP addresses. */
        fun normalizeSite(raw: String): String? = try {
            val value = raw.trim()
            val uri = java.net.URI(if (value.contains("://")) value else "https://$value")
            val host = uri.host?.trimEnd('.')?.lowercase(java.util.Locale.ROOT)
            if (uri.scheme !in listOf("http", "https") || uri.rawUserInfo != null || host == null ||
                host.length > 253 || !host.contains('.') ||
                host.split('.').any { !Regex("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?").matches(it) } ||
                host.substringAfterLast('.').none { it in 'a'..'z' }) null else host
        } catch (_: Exception) { null }

        fun parseSites(text: String): Set<String>? {
            val entries = text.split(Regex("[\\s,;]+")).filter { it.isNotBlank() }
            if (entries.size > 200) return null
            return entries.map { normalizeSite(it) ?: return null }.toSet()
        
        }
    }
}
