package com.anat0le.screenon

import android.Manifest
import android.app.ForegroundServiceStartNotAllowedException
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.anat0le.screenon.core.Effect
import com.anat0le.screenon.core.KeepScreenOnSession
import com.anat0le.screenon.core.SessionState
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Android 适配层：持有唯一的内存会话控制器，并执行它发出的副作用。
 *
 * 常亮表面 = 1×1 全透明、不可聚焦、不可触摸、持有 FLAG_KEEP_SCREEN_ON 的系统悬浮窗
 * + specialUse 前台服务与低优先级静默常驻通知。
 */
object KeepScreenOnController {
    private val session = KeepScreenOnSession()
    private val listeners = CopyOnWriteArraySet<() -> Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var appContext: Context? = null
    private var overlayView: View? = null
    private var serviceRequested: Boolean = false

    /** 每次激活尝试的代号；清理/取消时递增，使所有延迟回调自动失效。 */
    private var activationGeneration: Long = 0L
    private var pendingActivationRunnable: Runnable? = null
    private var activationStartHandled: Boolean = false

    val state: SessionState
        get() = session.state

    fun init(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
        }
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        val dispatch = {
            listeners.forEach { it() }
            requestTileRefresh()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            dispatch()
        } else {
            mainHandler.post(dispatch)
        }
    }

    private fun requestTileRefresh() {
        val context = appContext ?: return
        KeepScreenOnTileService.requestRefresh(context)
    }

    fun isNotificationReady(context: Context): Boolean {
        val granted = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        if (!manager.areNotificationsEnabled()) return false
        val channel = KeepAwakeNotification.ensureChannel(context)
        return channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun isOverlayReady(context: Context): Boolean = Settings.canDrawOverlays(context)

    /**
     * 应用内“测试常亮”开关与控制中心按钮共用同一条会话路径。
     * 应用页面不在锁屏上展示，因此以未锁屏状态进入状态机。
     */
    fun onTestToggleRequested(context: Context): Effect {
        init(context)
        abandonPendingUnlock()
        val effect = session.onTileTapped(
            isLocked = false,
            notificationReady = isNotificationReady(context),
            overlayReady = isOverlayReady(context),
        )
        applyEffect(effect, context)
        notifyListeners()
        return effect
    }

    /**
     * 控制中心按钮的通用入口。锁屏点击时状态机返回 RequestUnlock，
     * 由按钮调用系统解锁验证，成功后通过 [onUnlockResult] 回送结果。
     */
    fun onTileTapped(context: Context, isLocked: Boolean): Effect {
        init(context)
        // TileService.unlockAndRun 在用户取消或验证失败时没有任何回调。
        // 这里收到新的点击说明上一次解锁界面已经关闭，先丢弃可能残留的待解锁请求，
        // 避免取消过一次后永久忽略后续点击。状态机内部的待解锁规则不受影响。
        abandonPendingUnlock()
        val effect = session.onTileTapped(
            isLocked = isLocked,
            notificationReady = isNotificationReady(context),
            overlayReady = isOverlayReady(context),
        )
        applyEffect(effect, context)
        notifyListeners()
        return effect
    }

    /**
     * 系统解锁验证成功（或显式失败）后回送结果，并重新读取当前权限状态。
     * 注意：Android 的 unlockAndRun 不会回调取消/失败，取消清理由
     * [abandonPendingUnlock] 与后续新点击完成。
     */
    fun onUnlockResult(context: Context, success: Boolean): Effect {
        init(context)
        val effect = session.onUnlockResult(
            success = success,
            notificationReady = isNotificationReady(context),
            overlayReady = isOverlayReady(context),
        )
        applyEffect(effect, context)
        notifyListeners()
        return effect
    }

    /**
     * 丢弃尚未有结果的待解锁请求（取消、陈旧请求或适配层生命周期清理）。
     * 不改变当前常亮状态，也不会产生启动/停止副作用。
     */
    fun abandonPendingUnlock() {
        session.onUnlockResult(
            success = false,
            notificationReady = false,
            overlayReady = false,
        )
    }

    private fun applyEffect(effect: Effect, context: Context) {
        when (effect) {
            Effect.StartKeepAwake -> startKeepAwake(context)
            Effect.StopKeepAwake -> cleanup(context, stopService = true)
            Effect.OpenPermissionPage,
            Effect.RequestUnlock,
            Effect.None,
            -> Unit
        }
    }

    private fun startKeepAwake(context: Context) {
        val app = appContext ?: context.applicationContext
        cancelPendingActivation()
        val generation = activationGeneration
        try {
            // 先挂透明悬浮窗，等它真正报告可见（或短超时兜底）后再启动前台服务，
            // 以满足 Android 15+ 对“应用已有可见悬浮窗”时后台启动前台服务的豁免。
            val view = showOverlay(app) { visibleView ->
                onOverlayVisible(app, visibleView, generation)
            }
            if (view.windowVisibility == View.VISIBLE) {
                onOverlayVisible(app, view, generation)
            } else if (!activationStartHandled && isCurrentActivation(generation, view)) {
                scheduleActivationCallback(OVERLAY_VISIBLE_FALLBACK_MS, generation) {
                    onOverlayVisible(app, view, generation)
                }
            }
        } catch (e: Exception) {
            onActivationFailed()
        }
    }

    private fun onOverlayVisible(app: Context, view: View, generation: Long) {
        if (!isCurrentActivation(generation, view)) return
        if (activationStartHandled) return
        activationStartHandled = true
        clearPendingActivationRunnable()
        if (!view.isAttachedToWindow) {
            onActivationFailed()
            return
        }
        attemptStartService(app, view, generation, allowRetry = true)
    }

    private fun attemptStartService(
        app: Context,
        view: View,
        generation: Long,
        allowRetry: Boolean,
    ) {
        if (!isCurrentActivation(generation, view)) return
        if (serviceRequested) return
        if (!view.isAttachedToWindow) {
            onActivationFailed()
            return
        }
        try {
            val component = app.startForegroundService(
                Intent(app, KeepAwakeService::class.java),
            )
            if (component == null) {
                throw IllegalStateException("KeepAwakeService unavailable")
            }
            serviceRequested = true
        } catch (e: ForegroundServiceStartNotAllowedException) {
            if (allowRetry && isCurrentActivation(generation, view)) {
                scheduleActivationCallback(FGS_RETRY_DELAY_MS, generation) {
                    attemptStartService(app, view, generation, allowRetry = false)
                }
            } else {
                onActivationFailed()
            }
        } catch (e: Exception) {
            onActivationFailed()
        }
    }

    private fun isCurrentActivation(generation: Long, view: View): Boolean =
        generation == activationGeneration &&
            session.state == SessionState.Active &&
            overlayView === view

    private fun scheduleActivationCallback(delayMs: Long, generation: Long, action: () -> Unit) {
        clearPendingActivationRunnable()
        lateinit var runnable: Runnable
        runnable = Runnable {
            if (pendingActivationRunnable === runnable) {
                pendingActivationRunnable = null
            }
            if (generation != activationGeneration) return@Runnable
            action()
        }
        pendingActivationRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun clearPendingActivationRunnable() {
        pendingActivationRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingActivationRunnable = null
    }

    private fun cancelPendingActivation() {
        activationGeneration++
        activationStartHandled = false
        clearPendingActivationRunnable()
    }

    private fun showOverlay(context: Context, onVisible: (View) -> Unit): View {
        overlayView?.let { return it }
        // 始终用 Application Context 挂悬浮窗，避免持有 Activity 导致窗口泄漏或 token 异常。
        val app = appContext ?: context.applicationContext
        val windowManager = app.getSystemService(WindowManager::class.java)
        val params = WindowManager.LayoutParams(
            1,
            1,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSPARENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }
        val view = object : View(app) {
            override fun onWindowVisibilityChanged(visibility: Int) {
                super.onWindowVisibilityChanged(visibility)
                if (visibility == View.VISIBLE) {
                    onVisible(this)
                }
            }
        }
        overlayView = view
        try {
            windowManager.addView(view, params)
        } catch (e: Exception) {
            if (overlayView === view) {
                overlayView = null
            }
            throw e
        }
        return view
    }

    private fun removeOverlay() {
        val view = overlayView ?: return
        val context = appContext ?: return
        overlayView = null
        val windowManager = context.getSystemService(WindowManager::class.java)
        runCatching { windowManager.removeView(view) }
    }

    private fun cleanup(context: Context, stopService: Boolean) {
        cancelPendingActivation()
        removeOverlay()
        KeepAwakeNotification.cancel(context)
        if (stopService && serviceRequested) {
            serviceRequested = false
            runCatching { context.stopService(Intent(context, KeepAwakeService::class.java)) }
        }
    }

    /** 前台服务销毁回传：释放悬浮窗与通知，并让会话回到 Inactive。 */
    fun onServiceDestroyed() {
        val context = appContext ?: return
        cancelPendingActivation()
        serviceRequested = false
        session.onServiceDestroyed()
        removeOverlay()
        KeepAwakeNotification.cancel(context)
        notifyListeners()
    }

    /** 前台服务启动失败或常亮表面建立失败时回滚。 */
    fun onActivationFailed() {
        val context = appContext ?: return
        cancelPendingActivation()
        val effect = session.onActivationFailed()
        if (effect == Effect.StopKeepAwake) {
            cleanup(context, stopService = true)
        }
        notifyListeners()
    }

    /** 前台服务中动态注册的 ACTION_SCREEN_OFF 广播回传。 */
    fun onScreenOff() {
        val context = appContext ?: return
        val effect = session.onScreenOff()
        if (effect == Effect.StopKeepAwake) {
            cleanup(context, stopService = true)
        }
        notifyListeners()
    }

    private const val OVERLAY_VISIBLE_FALLBACK_MS = 200L
    private const val FGS_RETRY_DELAY_MS = 300L
}
