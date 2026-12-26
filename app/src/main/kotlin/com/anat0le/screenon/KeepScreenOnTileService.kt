package com.anat0le.screenon

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.anat0le.screenon.core.Effect
import com.anat0le.screenon.core.SessionState

/**
 * 控制中心“屏幕常亮”快捷按钮。
 *
 * 只做薄适配：点击交给 [KeepScreenOnController] 共用的会话路径，
 * 按钮亮灭始终从会话状态派生。锁屏点击先调用系统解锁验证，
 * 解锁成功后才把结果回送状态机并执行原本的开启/关闭意图。
 */
class KeepScreenOnTileService : TileService() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var listening = false
    private val sessionListener: () -> Unit = { refreshTile() }

    override fun onCreate() {
        super.onCreate()
        KeepScreenOnController.init(applicationContext)
    }

    override fun onTileAdded() {
        super.onTileAdded()
        KeepScreenOnController.init(applicationContext)
        refreshTile()
    }

    override fun onStartListening() {
        super.onStartListening()
        KeepScreenOnController.init(applicationContext)
        if (!listening) {
            listening = true
            KeepScreenOnController.addListener(sessionListener)
        }
        refreshTile()
    }

    override fun onStopListening() {
        if (listening) {
            listening = false
            KeepScreenOnController.removeListener(sessionListener)
        }
        super.onStopListening()
    }

    override fun onDestroy() {
        if (listening) {
            listening = false
            KeepScreenOnController.removeListener(sessionListener)
        }
        // 不在这里丢弃待解锁请求：系统解锁流程中 TileService 可能先被解绑/销毁，
        // 若此时清掉 pending，合法的解锁成功回调会被误判为无请求而丢失。
        // 陈旧请求由下一次点击（onTileTapped 开头）或熄屏/服务销毁清理。
        super.onDestroy()
    }

    override fun onClick() {
        KeepScreenOnController.init(applicationContext)
        val effect = KeepScreenOnController.onTileTapped(this, isLocked())
        when (effect) {
            Effect.OpenPermissionPage -> openApp()
            Effect.RequestUnlock -> requestUnlockVerification()
            else -> Unit
        }
        refreshTile()
        requestRefresh(applicationContext)
    }

    /**
     * 调用系统解锁验证。Android 的 unlockAndRun 只在解锁成功时回调，
     * 用户取消或验证失败不会回调；陈旧请求由控制器的下一次点击清理保证不会卡死。
     * 解锁成功前不修改会话状态、不启动或停止服务。
     */
    private fun requestUnlockVerification() {
        try {
            unlockAndRun {
                val effect = KeepScreenOnController.onUnlockResult(
                    context = applicationContext,
                    success = true,
                )
                if (effect == Effect.OpenPermissionPage) {
                    openApp()
                }
                refreshTile()
                requestRefresh(applicationContext)
            }
        } catch (e: Exception) {
            // 系统无法发起解锁验证时丢弃待解锁请求，避免后续点击被永久忽略。
            KeepScreenOnController.abandonPendingUnlock()
            refreshTile()
            requestRefresh(applicationContext)
        }
    }

    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            startActivityAndCollapse(pendingIntent)
        } catch (e: Exception) {
            runCatching { startActivity(intent) }
        }
    }

    private fun refreshTile() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { refreshTile() }
            return
        }
        val currentTile = qsTile ?: return
        val active = KeepScreenOnController.state == SessionState.Active
        currentTile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        currentTile.label = getString(R.string.tile_label)
        currentTile.icon = Icon.createWithResource(this, R.drawable.ic_keep_awake)
        currentTile.updateTile()
    }

    companion object {
        /** 请求系统重新绑定并刷新按钮（需要清单中的 ACTIVE_TILE 元数据）。 */
        fun requestRefresh(context: Context) {
            runCatching {
                TileService.requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, KeepScreenOnTileService::class.java),
                )
            }
        }
    }
}
