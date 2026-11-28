package com.v2ray.ang.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.widget.Toast
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.core.CoreServiceManager
import com.v2ray.ang.dto.AutoModeMessage
import com.v2ray.ang.handler.AppLocaleManager
import com.v2ray.ang.handler.NotificationManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.helper.MessageHelper

/** Explicit non-exported receiver for notification controls, including when VPN is off. */
class VpnNotificationReceiver : BroadcastReceiver() {
    companion object {
        const val PAUSE = "com.v2ray.ang.notification.PAUSE"
        const val RESUME = "com.v2ray.ang.notification.RESUME"
        const val EXIT = "com.v2ray.ang.notification.EXIT"
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            PAUSE -> {
                if (CoreServiceManager.isRunning()) CoreServiceManager.stopFromNotification(context, pause = true)
            }
            EXIT -> CoreServiceManager.stopFromNotification(context, pause = false)
            RESUME -> {
                if (!NotificationManager.isPaused()) return
                if (SettingsManager.isVpnMode() && VpnService.prepare(context) != null) {
                    Toast.makeText(AppLocaleManager.localizedContext(context),
                        R.string.notification_resume_permission, Toast.LENGTH_SHORT).show()
                    return
                }
                MessageHelper.sendMsg2AutoModeService(context,
                    AutoModeMessage(AppConfig.MSG_AUTOMODE_START, connectFirst = true, resumePaused = true))
            }
        }
    }
}
