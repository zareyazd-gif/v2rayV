package com.v2ray.ang.service

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.net.VpnService
import androidx.core.app.NotificationCompat
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.automode.AutoModeEngine
import com.v2ray.ang.automode.AutoModeReserve
import com.v2ray.ang.automode.AutoModeSourceManager
import com.v2ray.ang.automode.AutoModeSpeedTester
import com.v2ray.ang.core.LauncherManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.automode.AutoModePulse
import com.v2ray.ang.automode.AutoModeScheduler
import com.v2ray.ang.automode.AutoModeStage
import com.v2ray.ang.core.CoreNativeManager
import com.v2ray.ang.core.CoreServiceManager
import com.v2ray.ang.dto.AutoModeMessage
import com.v2ray.ang.dto.AutoModeProgressMessage
import com.v2ray.ang.dto.AutoModeSpeedMessage
import com.v2ray.ang.enums.NotificationChannelType
import com.v2ray.ang.extension.serializable
import com.v2ray.ang.handler.AppLocaleManager
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.NotificationManager
import com.v2ray.ang.helper.MessageHelper
import com.v2ray.ang.helper.NotificationHelper
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

/**
 * Hosts one Auto Mode run.
 *
 * A run takes minutes and keeps working while the user is elsewhere, so it belongs in a
 * foreground service rather than a screen's lifecycle. It lives in the core's own process
 * for the same reason the other test services do: the tunnel tests and the throwaway
 * speed-test cores all need libv2ray, and it is only loaded there.
 */
class AutoModeRunService : Service() {

    companion object {
        @Volatile private var connectionRun: AutoModeRunService? = null
        fun cancelConnectionRun() {
            connectionRun?.let {
                it.connectionCancelled = true
                it.resumeQueued = false
                it.engine?.stop()
            }
        }
    }

    @Volatile private var connectionCancelled = false
    @Volatile private var resumeQueued = false
    @Volatile private var startedGuid: String? = null

    override fun attachBaseContext(newBase: Context?) {
        super.attachBaseContext(newBase?.let(AppLocaleManager::localizedContext))
    }

    private val serviceJob = Job()
    private val serviceScope = CoroutineScope(Dispatchers.IO + serviceJob)

    @Volatile
    private var engine: AutoModeEngine? = null

    /**
     * Whether this run has already connected the user to a server it had not measured. Read
     * when a measured one turns up, to tell a first connection from a replacement.
     */
    @Volatile
    private var connectedProvisionally = false

    @Volatile
    private var lastMessage: String = ""

    @Volatile
    private var lastRemainingMillis: Long = 0

    @Volatile
    private var lastStage: AutoModeStage = AutoModeStage.MEASURING

    private val cancelAction by lazy {
        val intent = Intent(this, AutoModeRunService::class.java)
            .putExtra("content", AutoModeMessage(AppConfig.MSG_AUTOMODE_CANCEL))
        val pendingIntent = PendingIntent.getService(
            this,
            NotificationChannelType.AUTO_MODE.notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        NotificationCompat.Action.Builder(
            R.drawable.ic_stop_24dp,
            getString(R.string.action_cancel),
            pendingIntent
        ).build()
    }

    override fun onCreate() {
        super.onCreate()
        CoreNativeManager.initCoreEnv(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        LogUtil.i(AppConfig.TAG, "AutoModeRunService is being destroyed")
        if (connectionRun === this) connectionRun = null
        connectionCancelled = true
        engine?.stop()
        serviceJob.cancel()
        NotificationHelper.stopForeground(this)
        NotificationHelper.cancel(NotificationChannelType.AUTO_MODE, this)
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val message = intent?.serializable<AutoModeMessage>("content")
        if (message == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        when (message.key) {
            AppConfig.MSG_AUTOMODE_START -> handleStart(message.connectFirst, message.resumePaused)
            AppConfig.MSG_AUTOMODE_REFRESH -> handleScheduledRefresh(startId)
            AppConfig.MSG_AUTOMODE_PULSE -> handlePulse(startId)
            AppConfig.MSG_AUTOMODE_CANCEL -> handleCancel()
            else -> stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    /**
     * A refresh nobody asked for has to earn the right to run. It is declined when the
     * tunnel is up — a run starts a dozen throwaway cores and saturates the radio, which
     * a user mid-stream would feel — and when the reserve is neither short nor stale,
     * because the point of the schedule is to keep the reserve stocked, not to keep it
     * churning.
     *
     * The tunnel case is deferred rather than dropped: the core arms a catch-up as it shuts
     * down, so a user who leaves the VPN on all day still gets a refresh at the first moment
     * one is allowed. Without that, declining here meant declining forever.
     *
     * Both checks live here rather than in the worker because this is the core's process,
     * the only one where the core's state can be read without loading the native library
     * into the UI.
     */
    private fun handleScheduledRefresh(startId: Int) {
        // Ignore stale scheduled intents without interrupting an explicit connect.
        if (engine == null && !AutoModeEngine.isRunInFlight()) stopSelf(startId)
    }

    /**
     * Checks whether the kept servers still answer. Cheap, and quiet.
     *
     * Three things make this different from the scheduled refresh above:
     *
     * It runs **with the tunnel up**. That is not an oversight — it is most of the value.
     * The refresh declines while the tunnel is running and relies on the catch-up armed
     * when it stops, which means a user with always-on VPN never got any background
     * maintenance at all. The app excludes itself from its own VPN, so the throwaway cores
     * a ping starts go over the real network regardless.
     *
     * It **posts no foreground notification**. The run's notification exists so that a
     * minutes-long, hundreds-of-megabytes job is visible and cancellable. A few seconds of
     * kilobytes is not something to wake a user at 3 a.m. to tell them about.
     *
     * It **defers to a run in progress** rather than the other way round. A pulse and a run
     * both start throwaway cores in this process; the run is the one somebody is waiting
     * for, and the pulse loses nothing by being skipped — the run is about to replace the
     * reserve it would have measured.
     */
    private fun handlePulse(startId: Int) {
        // The live VPN has its own monitor; no independent background scans.
        if (engine == null && !AutoModeEngine.isRunInFlight()) stopSelf(startId)
    }

    private fun handleStart(connectFirst: Boolean = false, resumePaused: Boolean = false) {
        NotificationHelper.startForeground(
            this,
            NotificationChannelType.AUTO_MODE,
            getString(R.string.app_name),
            getString(R.string.automode_running),
            cancelAction
        )

        // A second tap while a run is in flight must not start a competing pipeline: the
        // two would import into the same scratch groups and delete each other's servers.
        if (resumePaused && !NotificationManager.isPaused()) {
            if (engine == null) stopSelf()
            return
        }
        if (engine != null) {
            if (resumePaused && connectionCancelled) resumeQueued = true
            LogUtil.i(AppConfig.TAG, "AutoMode: run already in progress, ignoring start")
            publishProgress(true, lastMessage, lastRemainingMillis)
            return
        }

        connectionCancelled = false
        startedGuid = null
        connectionRun = this
        resumeQueued = false
        val runEngine = AutoModeEngine(
            context = this,
            onProgress = { text ->
                lastMessage = text
                publishProgress(true, text, lastRemainingMillis)
                NotificationHelper.updateNotification(
                    channelType = NotificationChannelType.AUTO_MODE,
                    context = this,
                    title = getString(R.string.app_name),
                    content = text
                )
            },
            onEstimate = { remaining ->
                lastRemainingMillis = remaining
                publishProgress(true, lastMessage, remaining)
            },
            onStage = { stage ->
                lastStage = stage
                publishProgress(true, lastMessage, lastRemainingMillis)
            },
            onSpeedSample = { mbps, baseline ->
                MessageHelper.sendMsg2UI(
                    this,
                    AppConfig.MSG_AUTOMODE_SPEED,
                    JsonUtil.toJson(AutoModeSpeedMessage(mbps, baseline))
                )
            },
            onRankedWinner = { guid, bestSpeed, currentSpeed ->
                if (!connectionCancelled) {
                    if (connectFirst) finishConnection(guid, bestSpeed, currentSpeed)
                    else {
                        if (!CoreServiceManager.isRunning()) MmkvManager.setSelectServer(guid)
                        MessageHelper.sendMsg2UI(this, AppConfig.MSG_AUTOMODE_READY, guid)
                    }
                }
            }
        )
        engine = runEngine

        serviceScope.launch {
            val result = try {
                AutoModeSourceManager.reload()
                // A notification resume can follow a pause before native shutdown finishes.
                if (resumePaused) {
                    repeat(20) {
                        if (CoreServiceManager.isRunning() && !connectionCancelled) delay(100)
                    }
                    if (connectionCancelled || !NotificationManager.isPaused() || CoreServiceManager.isRunning()) {
                        runEngine.stop()
                    }
                }
                if (connectFirst && !connectionCancelled && !CoreServiceManager.isRunning() &&
                    (!resumePaused || NotificationManager.isPaused())) {
                    val cached = AutoModeReserve.fastStartCandidate(AutoModeSourceManager.getStore())
                    if (cached != null) {
                        launchConnection(cached)
                        // Allow the cached core to start before the refresh changes any profiles.
                        repeat(8) {
                            if (!connectionCancelled && !CoreServiceManager.isRunning()) delay(250)
                        }
                    }
                }
                runEngine.run()
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "AutoMode: run threw", e)
                null
            }

            val finalMessage = result?.message?.takeIf { it.isNotBlank() }
                ?: getString(R.string.automode_failed)
            publishFinish(finalMessage)
            // Main-thread serialization with notification actions avoids racing a new start
            // against cleanup of the cancelled pipeline.
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                engine = null
                if (resumeQueued && NotificationManager.isPaused()) {
                    resumeQueued = false
                    handleStart(connectFirst = true, resumePaused = true)
                } else {
                    if (connectionRun === this@AutoModeRunService) connectionRun = null
                    NotificationHelper.stopForeground(this@AutoModeRunService)
                    stopSelf()
                }
            }
        }
    }

    private fun launchConnection(guid: String) {
        if (connectionCancelled) return
        if (SettingsManager.isVpnMode() && VpnService.prepare(this) != null) return
        startedGuid = guid
        LauncherManager.startService(this, guid)
    }

    /** Only explicit power-button runs may connect or upgrade a live tunnel. */
    private fun finishConnection(guid: String, bestSpeed: Double, measuredCurrent: Double?) {
        if (connectionCancelled) return
        val active = CoreServiceManager.getRunningServerGuid()
        if (active == null || !CoreServiceManager.isRunning()) {
            launchConnection(guid)
            return
        }
        if (active != startedGuid || active == guid) return
        val currentProfile = MmkvManager.decodeServerConfig(active)
        val newProfile = MmkvManager.decodeServerConfig(guid) ?: return
        if (currentProfile?.duplicateIdentity() == newProfile.duplicateIdentity()) return

        val store = AutoModeSourceManager.getStore()
        val health = CoreServiceManager.probeActiveDelay(store.iranMode)
        if (connectionCancelled || health == null) return
        if (health > 0) {
            // Ping-only results are not a measured improvement over a working tunnel.
            if (bestSpeed <= 0.0) return
            val current = if (measuredCurrent != null && measuredCurrent > 0.0) measuredCurrent
                else AutoModeSpeedTester.start(this, active)?.let {
                    AutoModeSpeedTester.measure(it, quick = true, lookupCountry = false).speedMbps
                } ?: return
            if (!AutoModeReserve.isWorthUpgrade(current, bestSpeed)) return
        }
        if (!connectionCancelled && CoreServiceManager.switchVerifiedServer(active, guid)) {
            startedGuid = guid
            MessageHelper.sendMsg2UI(this, AppConfig.MSG_SMART_SWITCH, "Better tested server selected")
        }
    }

    private fun handleCancel() {
        LogUtil.i(AppConfig.TAG, "AutoMode: cancel requested")
        connectionCancelled = true
        resumeQueued = false
        engine?.stop()
        // The engine checks its stop flag between stages, so the run winds itself down and
        // still gets to clean up its scratch groups. Killing the service here would leave
        // several hundred throwaway profiles behind.
        publishProgress(true, getString(R.string.automode_stopping), 0)
    }

    private fun publishProgress(running: Boolean, message: String, remainingMillis: Long) {
        MessageHelper.sendMsg2UI(
            this,
            AppConfig.MSG_AUTOMODE_PROGRESS,
            JsonUtil.toJson(
                AutoModeProgressMessage(running, message, remainingMillis, lastStage.name)
            )
        )
    }

    private fun publishFinish(message: String) {
        MessageHelper.sendMsg2UI(this, AppConfig.MSG_AUTOMODE_FINISH, message)
    }
}
