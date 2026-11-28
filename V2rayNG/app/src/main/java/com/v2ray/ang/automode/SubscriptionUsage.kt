package com.v2ray.ang.automode

/** Provider-reported bytes, never inferred from local traffic. Null means unknown. */
data class SubscriptionUsage(
    val upload: Long?,
    val download: Long?,
    val total: Long?,
    val expiresAtSeconds: Long?
) {
    val used: Long?
        get() {
            val u = upload ?: return null
            val d = download ?: return null
            return if (u > Long.MAX_VALUE - d) null else u + d
        }
    val remaining: Long?
        get() {
            val t = total ?: return null
            val u = used ?: return null
            return if (t <= 0) null else (t - u).coerceAtLeast(0)
        }

    companion object {
        fun parse(header: String?): SubscriptionUsage? {
            if (header.isNullOrBlank() || header.length > 4096) return null
            val fields = mutableMapOf<String, Long?>()
            for (part in header.split(';')) {
                val pair = part.trim().split('=', limit = 2)
                if (pair.size != 2) continue
                val key = pair[0].trim().lowercase(java.util.Locale.ROOT)
                if (key !in setOf("upload", "download", "total", "expire")) continue
                if (fields.containsKey(key)) return null
                fields[key] = pair[1].trim().toLongOrNull()?.takeIf { it >= 0 }
            }
            if (fields.values.none { it != null }) return null
            return SubscriptionUsage(fields["upload"], fields["download"],
                fields["total"]?.takeIf { it > 0 },
                fields["expire"]?.takeIf { it in 1..253402300799L })
        }
    }
}
