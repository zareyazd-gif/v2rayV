package com.v2ray.ang.ui.compose

object MenuLayoutOrder {
    fun resolve(defaults: List<String>, saved: String?): List<String> {
        val known = defaults.distinct()
        val knownSet = known.toHashSet()
        val preferred = saved.orEmpty().split('|').filter { it in knownSet }.distinct()
        val preferredSet = preferred.toHashSet()
        return preferred + known.filterNot { it in preferredSet }
    }

    fun move(items: List<String>, id: String, delta: Int): List<String> {
        val from = items.indexOf(id)
        if (from < 0 || delta !in listOf(-1, 1)) return items
        val to = from + delta
        if (to !in items.indices) return items
        return items.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun moveTo(items: List<String>, from: Int, to: Int): List<String> {
        if (from !in items.indices || to !in items.indices || from == to) return items
        return items.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun serverKey(groupId: String): String = "server_display_layout_v1:" + groupId

    fun encode(items: List<String>): String = items.joinToString("|")
}
