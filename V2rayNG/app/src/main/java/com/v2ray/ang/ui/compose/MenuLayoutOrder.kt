package com.v2ray.ang.ui.compose

object MenuLayoutOrder {
    fun resolve(defaults: List<String>, saved: String?): List<String> {
        val known = defaults.distinct()
        val preferred = saved.orEmpty().split('|').filter { it in known }.distinct()
        return preferred + known.filterNot { it in preferred }
    }

    fun move(items: List<String>, id: String, delta: Int): List<String> {
        val from = items.indexOf(id)
        if (from < 0 || delta !in listOf(-1, 1)) return items
        val to = from + delta
        if (to !in items.indices) return items
        return items.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun encode(items: List<String>): String = items.joinToString("|")
}
