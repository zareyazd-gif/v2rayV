package com.v2ray.ang.automode

import com.v2ray.ang.handler.MmkvManager

/**
 * The list of ready servers, and moving through it.
 *
 * The reserve exists so that "this one is no good" costs a tap rather than a minute. A run
 * leaves ten servers behind, ordered best first; [next] hands out the one after whichever
 * is selected, and reports when it has run out so the caller can go and find more.
 *
 * Wrapping is deliberately *not* done. A user who has worked through all ten and is still
 * unhappy has learned something — this batch is bad — and quietly handing back the first
 * one again would hide that and leave them tapping in a circle.
 */
object AutoModeReserve {

    /** Servers currently held, best first, skipping any whose profile has gone. */
    fun reserveMatchesMode(store: AutoModeStore, mode: AutoModeSourceMode): Boolean {
        val oldMode = if (store.personalReserve) AutoModeSourceMode.PERSONAL else AutoModeSourceMode.PUBLIC
        return if (store.reserveSourceMode.isBlank()) oldMode == mode else store.reserveSourceMode == mode.name
    }

    fun servers(): List<String> {
        val store = AutoModeSourceManager.getStore()
        val mode = AutoModeSourceManager.sourceMode()
        if (!reserveMatchesMode(store, mode)) return emptyList()
        val allowed = store.reserveEligibleGuids?.toSet()
        return MmkvManager.decodeServerList(AutoModeEngine.TOP_GROUP_ID)
            .filter { guid ->
                val profile = MmkvManager.decodeServerConfig(guid)
                (allowed == null || guid in allowed) && profile != null &&
                    (!mode.usePublic || IranMode.isSecure(profile))
            }
    }

    private const val LAST_GOOD_GUID = "automode_last_verified_running_guid"

    fun rememberSuccessful(guid: String) {
        if (MmkvManager.decodeSettingsString(LAST_GOOD_GUID) != guid)
            MmkvManager.encodeSettings(LAST_GOOD_GUID, guid)
    }

    /** Reuse a tested reserve entry only if it still belongs to the requested sources.
     * Iran mode requires a fresh exit-country check, so do not fast-start there.
     */
    fun fastStartCandidate(store: AutoModeStore): String? {
        if (store.iranMode) return null
        val mode = AutoModeSourceManager.sourceMode()
        if (!reserveMatchesMode(store, mode)) return null
        val personalProfiles = MmkvManager.decodeAllServerList().mapNotNull { guid ->
            val p = MmkvManager.decodeServerConfig(guid) ?: return@mapNotNull null
            val sub = p.subscriptionId
            if (sub == AutoModeEngine.TOP_GROUP_ID || sub.startsWith("automode-pool-")) return@mapNotNull null
            if (sub.isNotEmpty() && MmkvManager.decodeSubscription(sub)?.enabled == false) return@mapNotNull null
            p.duplicateIdentity()
        }.toSet()
        val hasStandard = MmkvManager.decodeSubscriptions().any {
            it.subscription.enabled && it.subscription.url.isNotBlank()
        }
        val manualOnly = store.personalSources.isNotEmpty() && store.personalSources.all { it.enabled }
        val reserve = servers()
        val ordered = listOfNotNull(MmkvManager.decodeSettingsString(LAST_GOOD_GUID), MmkvManager.getSelectServer()) + reserve
        return ordered.distinct().firstOrNull { guid ->
            if (guid !in reserve) return@firstOrNull false
            val p = MmkvManager.decodeServerConfig(guid) ?: return@firstOrNull false
            if (mode == AutoModeSourceMode.PERSONAL &&
                p.duplicateIdentity() !in personalProfiles && !manualOnly) return@firstOrNull false
            if (store.protocolFilter.isNotEmpty() &&
                store.protocolFilter.none { it.equals(p.configType.name, ignoreCase = true) }) return@firstOrNull false
            if (store.countryFilter.isNotEmpty() &&
                store.countryFilter.none { it.equals(store.countryByGuid[guid], ignoreCase = true) }) return@firstOrNull false
            (MmkvManager.decodeServerAffiliationInfo(guid)?.testDelayMillis ?: -1L) > 0L
        }
    }

    fun isWorthUpgrade(currentSpeed: Double, candidateSpeed: Double): Boolean =
        candidateSpeed > 0.0 && currentSpeed >= 0.0 && candidateSpeed > currentSpeed * 1.15

    fun size(): Int = servers().size

    /**
     * The position of [guid] in the reserve, or -1 when it is not in it — which is the
     * normal case for a server the user picked by hand from the full list.
     */
    fun indexOf(guid: String?): Int = if (guid == null) -1 else servers().indexOf(guid)

    sealed interface Next {
        /** Switch to this one. */
        data class Server(val guid: String, val position: Int, val total: Int) : Next

        /** Nothing left worth trying; the caller should run a fresh search. */
        data object Exhausted : Next
    }

    /**
     * The next server after [currentGuid].
     *
     * A selection that is not in the reserve at all starts from the top rather than being
     * treated as exhausted: the user is on something they chose by hand, and "next" should
     * mean "the best one Auto Mode found", not "no more".
     */
    fun next(currentGuid: String?): Next {
        val list = servers()
        if (list.isEmpty()) {
            return Next.Exhausted
        }

        val current = if (currentGuid == null) -1 else list.indexOf(currentGuid)
        val candidate = current + 1
        if (candidate >= list.size) {
            return Next.Exhausted
        }
        return Next.Server(list[candidate], candidate + 1, list.size)
    }
}
