package com.anat0le.screenon.core

/**
 * 可观察的常亮会话状态。只保存在内存中，不做持久化。
 */
enum class SessionState {
    Inactive,
    Active,
}

/**
 * 会话控制器发出的副作用。Android 适配层负责执行这些副作用，
 * 状态机本身不依赖任何 Android API。
 */
sealed interface Effect {
    /** 无副作用。 */
    data object None : Effect

    /** 需要先走系统解锁验证。 */
    data object RequestUnlock : Effect

    /** 建立常亮表面：悬浮窗 + 前台服务。 */
    data object StartKeepAwake : Effect

    /** 结束常亮并清理悬浮窗、通知和前台服务。 */
    data object StopKeepAwake : Effect

    /** 权限不就绪，打开应用页处理权限。 */
    data object OpenPermissionPage : Effect
}

/**
 * 屏幕常亮会话控制器（唯一状态机接缝）。
 *
 * 所有输入事件都在这里完成状态迁移并决定副作用，Android 侧只做薄适配。
 */
class KeepScreenOnSession {
    private enum class PendingUnlockIntent {
        Start,
        Stop,
    }

    var state: SessionState = SessionState.Inactive
        private set

    /** 等待系统解锁验证期间记录的原始意图；同一时间最多只有一个待解锁请求。 */
    private var pendingUnlockIntent: PendingUnlockIntent? = null

    /**
     * 用户点击控制中心按钮或应用内“测试常亮”开关。
     *
     * @param notificationReady 通知权限已授予且通知可用。
     * @param overlayReady “显示悬浮窗”权限已授予。
     */
    @Synchronized
    fun onTileTapped(
        isLocked: Boolean,
        notificationReady: Boolean,
        overlayReady: Boolean,
    ): Effect {
        // 等待系统解锁验证期间忽略新的点击。
        if (pendingUnlockIntent != null) {
            return Effect.None
        }
        if (isLocked) {
            pendingUnlockIntent = if (state == SessionState.Active) {
                PendingUnlockIntent.Stop
            } else {
                PendingUnlockIntent.Start
            }
            return Effect.RequestUnlock
        }
        return when (state) {
            SessionState.Inactive -> {
                if (notificationReady && overlayReady) {
                    state = SessionState.Active
                    Effect.StartKeepAwake
                } else {
                    Effect.OpenPermissionPage
                }
            }

            SessionState.Active -> {
                state = SessionState.Inactive
                Effect.StopKeepAwake
            }
        }
    }

    /**
     * 系统解锁验证结果。仅在存在待解锁请求时有效。
     *
     * 成功时按原意图执行开启或关闭；原意图为开启但权限已不再就绪时改为打开权限页。
     * 失败或取消时丢弃请求并保持原状态。
     *
     * @param notificationReady 解锁结果返回时的最新通知权限状态。
     * @param overlayReady 解锁结果返回时的最新悬浮窗权限状态。
     */
    @Synchronized
    fun onUnlockResult(
        success: Boolean,
        notificationReady: Boolean,
        overlayReady: Boolean,
    ): Effect {
        val intent = pendingUnlockIntent ?: return Effect.None
        pendingUnlockIntent = null
        if (!success) return Effect.None
        return when (intent) {
            PendingUnlockIntent.Start -> {
                if (notificationReady && overlayReady) {
                    state = SessionState.Active
                    Effect.StartKeepAwake
                } else {
                    Effect.OpenPermissionPage
                }
            }

            PendingUnlockIntent.Stop -> {
                state = SessionState.Inactive
                Effect.StopKeepAwake
            }
        }
    }

    /**
     * 系统报告屏幕熄灭。任何原因导致熄屏都应结束常亮会话，并清除待解锁请求。
     */
    @Synchronized
    fun onScreenOff(): Effect {
        pendingUnlockIntent = null
        if (state != SessionState.Active) return Effect.None
        state = SessionState.Inactive
        return Effect.StopKeepAwake
    }

    /**
     * 平台适配层报告建立常亮表面失败（例如悬浮窗或前台服务启动异常）。
     * 同时清除任何待解锁请求，避免残留意图被后续结果误触发。
     */
    @Synchronized
    fun onActivationFailed(): Effect {
        pendingUnlockIntent = null
        if (state != SessionState.Active) return Effect.None
        state = SessionState.Inactive
        return Effect.StopKeepAwake
    }

    /**
     * 前台服务销毁（正常停止或异常销毁）时重置会话，防止状态残留。
     * 同时清除任何待解锁请求。
     */
    @Synchronized
    fun onServiceDestroyed(): Effect {
        pendingUnlockIntent = null
        if (state != SessionState.Active) return Effect.None
        state = SessionState.Inactive
        return Effect.StopKeepAwake
    }
}
