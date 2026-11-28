package com.v2ray.ang.automode

/** One persisted record, so mode and its independent app lists never become partially updated. */
data class SplitTunnelPolicy(
    val mode: Mode = Mode.ALL,
    val excluded: Set<String> = emptySet(),
    val included: Set<String> = emptySet(),
) {
    enum class Mode { ALL, EXCLUDE, INCLUDE }

    val active: Set<String> get() = when (mode) {
        Mode.ALL -> emptySet()
        Mode.EXCLUDE -> excluded
        Mode.INCLUDE -> included
    }

    fun encode(): String = listOf(mode.name, excluded.sorted().joinToString(","), included.sorted().joinToString(",")).joinToString("|")

    companion object {
        const val KEY = "split_tunnel_policy_v1"
        private val packagePattern = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
        fun validPackage(value: String): Boolean = value.length <= 255 && packagePattern.matches(value)
        fun decode(raw: String?): SplitTunnelPolicy? {
            if (raw == null) return SplitTunnelPolicy()
            val parts = raw.split('|')
            if (parts.size != 3) return null
            val mode = Mode.entries.firstOrNull { it.name == parts[0] } ?: return null
            fun parse(value: String): Set<String>? {
                if (value.isEmpty()) return emptySet()
                val items = value.split(',')
                if (items.any { !validPackage(it) }) return null
                return items.toSet()
            }
            return SplitTunnelPolicy(mode, parse(parts[1]) ?: return null, parse(parts[2]) ?: return null)
        }
    }
}
