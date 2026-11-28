package com.v2ray.ang.automode

import android.content.Context
import com.v2ray.ang.AppConfig
import com.v2ray.ang.core.CoreConfigManager
import com.v2ray.ang.core.CoreNativeManager
import com.v2ray.ang.core.CoreServiceManager
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.helper.MessageHelper
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Probe replacements on independent temporary cores before touching the live VPN. */
object SmartSwitchController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val busy = AtomicBoolean(false)
    private val generation = AtomicInteger(0)
    @Volatile private var monitor: Job? = null
    @Volatile private var lastAttemptAt = 0L
    private var switcher: SmartSwitch? = null
    private var switcherGuid: String? = null

    /** This monitor belongs to the running VPN, not the screen or the notification. */
    @Synchronized
    fun startMonitoring(context: Context) {
        if (monitor?.isActive == true) return
        val app = context.applicationContext
        monitor = scope.launch {
            var failed = 0
            var previous: String? = null
            while (isActive) {
                delay(20_000)
                val store = AutoModeSourceManager.getStore()
                val guid = CoreServiceManager.getRunningServerGuid()
                if (!store.smartSwitch || guid == null || !CoreServiceManager.isRunning()) {
                    failed = 0
                    previous = null
                    continue
                }
                if (previous != guid) {
                    failed = 0
                    previous = guid
                }
                if (busy.get() || AutoModeEngine.isRunInFlight()) continue
                val result = CoreServiceManager.probeActiveDelay(store.iranMode)
                if (result == null) continue
                failed = if (result > 0) 0 else failed + 1
                if (failed >= 2) {
                    failed = 0
                    act(app, guid, "Connection stopped responding; checking alternatives.", true)
                }
            }
        }
    }

    @Synchronized
    fun stopMonitoring() {
        generation.incrementAndGet()
        monitor?.cancel()
        monitor = null
        lastAttemptAt = 0L
        reset()
    }

    @Synchronized
    fun reset() {
        switcher = null
        switcherGuid = null
    }

    @Synchronized
    fun onTrafficSample(context: Context, upBytesPerSec: Long, downBytesPerSec: Long) {
        val store = AutoModeSourceManager.getStore()
        if (!store.smartSwitch) {
            reset()
            return
        }
        val guid = CoreServiceManager.getRunningServerGuid() ?: return
        if (guid != switcherGuid) {
            switcherGuid = guid
            switcher = SmartSwitch(referenceMbps = store.speedByGuid[guid] ?: 0.0)
                .also { it.reset(System.currentTimeMillis()) }
            return
        }
        val verdict = switcher?.onSample(upBytesPerSec, downBytesPerSec, System.currentTimeMillis())
        if (verdict is SmartSwitch.Verdict.Switch) {
            act(context.applicationContext, guid, verdict.reason, false)
        }
    }

    /** Network handover uses the same verified replacement path. */
    fun recover(context: Context, currentGuid: String?, reason: String) {
        if (currentGuid != null) act(context.applicationContext, currentGuid, reason, true)
    }

    private fun act(context: Context, currentGuid: String, reason: String, confirmedFailure: Boolean) {
        val now = System.currentTimeMillis()
        if (now - lastAttemptAt < 30_000L || !busy.compareAndSet(false, true)) return
        lastAttemptAt = now
        val epoch = generation.get()
        scope.launch {
            if (!AutoModeEngine.tryClaimForPulse()) {
                busy.set(false)
                return@launch
            }
            try {
                val store = AutoModeSourceManager.getStore()
                if (!store.smartSwitch || !isCurrent(currentGuid, epoch)) return@launch
                val iran = store.iranMode
                val alternatives = AutoModeReserve.servers().filter { it != currentGuid }
                if (alternatives.isEmpty()) return@launch
                // Verify every kept alternative, with the old VPN still running.
                val tested = mutableListOf<AutoModeMeasurement>()
                for (guid in alternatives) {
                    if (!isCurrent(currentGuid, epoch)) return@launch
                    val config = CoreConfigManager.getV2rayConfig4Speedtest(context, guid)
                    if (!config.status) continue
                    val urls = if (iran) listOf(IranMode.probeUrl()) else
                        listOf(SettingsManager.getDelayTestUrl(), SettingsManager.getDelayTestUrl(true)).distinct()
                    val ping = urls.asSequence().map { CoreNativeManager.measureOutboundDelay(config.content, it) }
                        .firstOrNull { it > 0 } ?: continue
                    if (ping > (if (iran) IranMode.MAX_DELAY_MILLIS else 2500L)) continue
                    val warm = AutoModeSpeedTester.start(context, guid) ?: continue
                    val measurement = AutoModeSpeedTester.measure(warm, quick = true,
                        lookupCountry = iran || store.countryFilter.isNotEmpty())
                    measurement.delayMillis = ping
                    // A valid tunnel ping is useful even if the speed host is unavailable.
                    if (!iran) measurement.carriedRequest = true
                    if (iran && !IranMode.isIranianExit(measurement)) continue
                    if (measurement.carriedRequest) tested.add(measurement)
                }
                if (!isCurrent(currentGuid, epoch)) return@launch
                val best = tested.sortedWith(compareByDescending<AutoModeMeasurement> { it.speedMbps }
                    .thenBy { it.delayMillis }).firstOrNull() ?: return@launch
                // Do not tear down a recovered or healthy tunnel on an idle-traffic signal.
                val activeDelay = CoreServiceManager.probeActiveDelay(iran)
                if (!confirmedFailure && activeDelay != null && activeDelay > 0) {
                    val currentWarm = AutoModeSpeedTester.start(context, currentGuid)
                    val currentSpeed = currentWarm?.let {
                        AutoModeSpeedTester.measure(it, quick = true, lookupCountry = false).speedMbps
                    } ?: 0.0
                    if (best.speedMbps <= 0.0 || best.speedMbps <= currentSpeed * 1.2) return@launch
                } else if (confirmedFailure && activeDelay != null && activeDelay > 0) {
                    return@launch
                }
                if (!isCurrent(currentGuid, epoch)) return@launch
                if (CoreServiceManager.switchVerifiedServer(currentGuid, best.guid)) {
                    // Stored numbers refer to the just-verified replacement.
                    MmkvManager.encodeServerTestDelayMillis(best.guid, best.delayMillis)
                    store.speedByGuid[best.guid] = best.speedMbps
                    best.exitCountry?.let { store.countryByGuid[best.guid] = it }
                    AutoModeSourceManager.save()
                    reset()
                    MessageHelper.sendMsg2UI(context, AppConfig.MSG_SMART_SWITCH, reason)
                    LogUtil.i(AppConfig.TAG, "SmartSwitch: changed to verified server")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ex: Exception) {
                LogUtil.w(AppConfig.TAG, "SmartSwitch: replacement check failed: ${ex.message}")
            } finally {
                AutoModeEngine.releasePulseClaim()
                busy.set(false)
            }
        }
    }

    private fun isCurrent(guid: String, epoch: Int): Boolean =
        generation.get() == epoch && CoreServiceManager.isRunning() &&
            CoreServiceManager.getRunningServerGuid() == guid &&
            MmkvManager.getSelectServer() == guid
}
