package com.anat0le.screenon

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.IBinder

/**
 * 常亮会话前台服务（specialUse）。
 *
 * 只负责：显示低优先级静默常驻通知、动态监听 ACTION_SCREEN_OFF。
 * 悬浮窗由 [KeepScreenOnController] 统一持有，服务销毁时一并清理。
 */
class KeepAwakeService : Service() {
    private var receiverRegistered = false
    private var foregroundStarted = false

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                KeepScreenOnController.onScreenOff()
                stopSelf()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        KeepScreenOnController.init(applicationContext)
        KeepAwakeNotification.ensureChannel(this)
        registerReceiver(
            screenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            Context.RECEIVER_NOT_EXPORTED,
        )
        receiverRegistered = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (KeepScreenOnController.state != com.anat0le.screenon.core.SessionState.Active) {
            stopSelf()
            return START_NOT_STICKY
        }
        return try {
            startForeground(
                KeepAwakeNotification.NOTIFICATION_ID,
                KeepAwakeNotification.build(this),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
            foregroundStarted = true
            START_NOT_STICKY
        } catch (e: Exception) {
            KeepScreenOnController.onActivationFailed()
            stopSelf()
            START_NOT_STICKY
        }
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            receiverRegistered = false
            runCatching { unregisterReceiver(screenOffReceiver) }
        }
        if (foregroundStarted) {
            foregroundStarted = false
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
        KeepAwakeNotification.cancel(this)
        KeepScreenOnController.onServiceDestroyed()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
