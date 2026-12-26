package com.anat0le.screenon

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.app.StatusBarManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.Switch
import android.widget.TextView
import com.anat0le.screenon.core.Effect
import com.anat0le.screenon.core.SessionState

/**
 * 极简主页面：集中显示当前常亮状态、权限检查、HyperOS 保活引导、
 * 控制中心按钮添加教程和“测试常亮”开关。
 *
 * 页面每次回到前台（onResume）都会刷新权限与实际会话状态；
 * “测试常亮”复用与控制中心按钮相同的会话路径。
 */
class MainActivity : Activity() {
    private lateinit var statusText: TextView
    private lateinit var statusDetail: TextView
    private lateinit var testSwitch: Switch
    private lateinit var permissionHint: TextView
    private lateinit var notificationStatus: TextView
    private lateinit var requestNotificationButton: Button
    private lateinit var overlayStatus: TextView
    private lateinit var requestOverlayButton: Button
    private lateinit var autostartButton: Button
    private lateinit var autostartHint: TextView
    private lateinit var batteryButton: Button
    private lateinit var batteryHint: TextView
    private lateinit var appDetailsButton: Button
    private lateinit var addTileButton: Button
    private lateinit var addTileHint: TextView

    private var updatingSwitch = false
    private val sessionListener: () -> Unit = { refreshUi() }

    private enum class NotificationState {
        Requestable,
        PermanentlyDenied,
        SystemDisabled,
        ChannelBlocked,
        Ready,
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        KeepScreenOnController.init(applicationContext)
        setContentView(R.layout.activity_main)
        applyEdgeToEdgeInsets()

        statusText = findViewById(R.id.statusText)
        statusDetail = findViewById(R.id.statusDetail)
        testSwitch = findViewById(R.id.testSwitch)
        permissionHint = findViewById(R.id.permissionHint)
        notificationStatus = findViewById(R.id.notificationStatus)
        requestNotificationButton = findViewById(R.id.requestNotificationButton)
        overlayStatus = findViewById(R.id.overlayStatus)
        requestOverlayButton = findViewById(R.id.requestOverlayButton)
        autostartButton = findViewById(R.id.autostartButton)
        autostartHint = findViewById(R.id.autostartHint)
        batteryButton = findViewById(R.id.batteryButton)
        batteryHint = findViewById(R.id.batteryHint)
        appDetailsButton = findViewById(R.id.appDetailsButton)
        addTileButton = findViewById(R.id.addTileButton)
        addTileHint = findViewById(R.id.addTileHint)

        testSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (updatingSwitch) return@setOnCheckedChangeListener
            val effect = KeepScreenOnController.onTestToggleRequested(this)
            when (effect) {
                Effect.OpenPermissionPage -> showPermissionHint()
                Effect.StartKeepAwake,
                Effect.StopKeepAwake,
                -> hidePermissionHint()
                else -> Unit
            }
            if (isChecked && KeepScreenOnController.state != SessionState.Active) {
                showPermissionHint()
            }
            refreshUi()
        }

        requestNotificationButton.setOnClickListener {
            handleNotificationAction()
        }

        requestOverlayButton.setOnClickListener {
            openOverlaySettings()
        }

        autostartButton.setOnClickListener {
            openAutostartSettings()
        }

        batteryButton.setOnClickListener {
            openBatteryPolicySettings()
        }

        appDetailsButton.setOnClickListener {
            openAppDetailsSettings()
        }

        addTileButton.setOnClickListener {
            requestAddTile()
        }

        refreshUi()
    }

    /**
     * targetSdk 35 在 Android 15+ 强制 edge-to-edge，页面会绘制到状态栏/导航栏下方。
     * 这里显式关闭系统栏避让并给根布局补上系统栏与挖孔安全区 padding，不引入 AndroidX 依赖。
     */
    @Suppress("DEPRECATION")
    private fun applyEdgeToEdgeInsets() {
        window.setDecorFitsSystemWindows(false)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        val root = findViewById<View>(R.id.rootScroll)
        root.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        root.requestApplyInsets()
    }

    private fun requestAddTile() {
        val statusBarManager = getSystemService(StatusBarManager::class.java)
        if (statusBarManager == null) {
            addTileHint.text = "系统不支持自动添加，请在控制中心编辑模式里手动添加“屏幕常亮”按钮。"
            return
        }
        addTileHint.text = "正在请求系统添加按钮；若没有弹出面板，请在控制中心编辑模式里手动添加“屏幕常亮”按钮。"
        try {
            statusBarManager.requestAddTileService(
                ComponentName(this, KeepScreenOnTileService::class.java),
                getString(R.string.tile_label),
                Icon.createWithResource(this, R.drawable.ic_keep_awake),
                mainExecutor,
            ) { result ->
                addTileHint.text = when (result) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED,
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED,
                    -> "按钮已添加到控制中心。"
                    else -> "系统未自动添加按钮，请在控制中心编辑模式里手动添加“屏幕常亮”按钮。"
                }
            }
        } catch (e: Exception) {
            addTileHint.text = "系统未响应自动添加请求，请在控制中心编辑模式里手动添加“屏幕常亮”按钮。"
        }
    }

    override fun onResume() {
        super.onResume()
        KeepScreenOnController.addListener(sessionListener)
        // 从系统设置页返回后重新读取权限与通知渠道状态。
        refreshUi()
    }

    override fun onPause() {
        KeepScreenOnController.removeListener(sessionListener)
        super.onPause()
    }

    private fun notificationState(): NotificationState {
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val asked = prefs.getBoolean(KEY_NOTIFICATION_ASKED, false)
            val canAsk = !asked || shouldShowRequestPermissionRationale(
                Manifest.permission.POST_NOTIFICATIONS,
            )
            return if (canAsk) {
                NotificationState.Requestable
            } else {
                NotificationState.PermanentlyDenied
            }
        }
        val manager = getSystemService(NotificationManager::class.java)
            ?: return NotificationState.SystemDisabled
        if (!manager.areNotificationsEnabled()) {
            return NotificationState.SystemDisabled
        }
        val channel = KeepAwakeNotification.ensureChannel(this)
        if (channel.importance == NotificationManager.IMPORTANCE_NONE) {
            return NotificationState.ChannelBlocked
        }
        return NotificationState.Ready
    }

    private fun refreshUi() {
        val active = KeepScreenOnController.state == SessionState.Active
        updatingSwitch = true
        testSwitch.isChecked = active
        testSwitch.text = if (active) "测试常亮（已开启）" else "测试常亮"
        updatingSwitch = false

        statusText.text = if (active) "当前状态：常亮中" else "当前状态：已关闭"
        statusDetail.text = if (active) {
            "屏幕将保持常亮；手动熄屏或再次点击开关后自动关闭常亮。"
        } else {
            "屏幕会按系统设置自动息屏。"
        }

        when (notificationState()) {
            NotificationState.Ready -> {
                notificationStatus.text = "通知权限：已授予，通知可用"
                requestNotificationButton.isEnabled = false
                requestNotificationButton.text = "通知权限已就绪"
            }
            NotificationState.Requestable -> {
                notificationStatus.text = "通知权限：未授予（常亮通知需要此权限）"
                requestNotificationButton.isEnabled = true
                requestNotificationButton.text = "授予通知权限"
            }
            NotificationState.PermanentlyDenied -> {
                notificationStatus.text = "通知权限：未授予，请到系统设置中开启"
                requestNotificationButton.isEnabled = true
                requestNotificationButton.text = "去系统设置开启通知"
            }
            NotificationState.SystemDisabled -> {
                notificationStatus.text = "通知权限：已授予，但系统通知已关闭"
                requestNotificationButton.isEnabled = true
                requestNotificationButton.text = "去开启系统通知"
            }
            NotificationState.ChannelBlocked -> {
                notificationStatus.text = "通知权限：已授予，但“常亮状态”通知渠道被关闭"
                requestNotificationButton.isEnabled = true
                requestNotificationButton.text = "去开启“常亮状态”通知"
            }
        }

        val overlayReady = KeepScreenOnController.isOverlayReady(this)
        overlayStatus.text = if (overlayReady) {
            "显示悬浮窗权限：已允许"
        } else {
            "显示悬浮窗权限：未允许"
        }
        requestOverlayButton.isEnabled = !overlayReady
        requestOverlayButton.text = if (overlayReady) {
            "显示悬浮窗权限已就绪"
        } else {
            "开启“显示悬浮窗”权限"
        }

        if (permissionHint.visibility == TextView.VISIBLE) {
            val missing = missingPermissions()
            if (missing.isEmpty()) {
                permissionHint.visibility = TextView.GONE
            } else {
                permissionHint.text = missingPermissionMessage(missing)
            }
        }
    }

    private fun missingPermissions(): List<String> {
        val missing = mutableListOf<String>()
        if (!KeepScreenOnController.isNotificationReady(this)) missing.add("通知权限")
        if (!KeepScreenOnController.isOverlayReady(this)) missing.add("显示悬浮窗权限")
        return missing
    }

    private fun missingPermissionMessage(missing: List<String>): String {
        return if (missing.isEmpty()) {
            "暂时无法开启常亮，请稍后重试。"
        } else {
            "未开启常亮：缺少${missing.joinToString("、")}。请先在上方完成授权。"
        }
    }

    private fun buildMissingPermissionMessage(): String =
        missingPermissionMessage(missingPermissions())

    private fun showPermissionHint() {
        permissionHint.text = buildMissingPermissionMessage()
        permissionHint.visibility = TextView.VISIBLE
    }

    private fun hidePermissionHint() {
        permissionHint.visibility = TextView.GONE
    }

    private fun handleNotificationAction() {
        when (notificationState()) {
            NotificationState.Ready -> refreshUi()
            NotificationState.Requestable -> {
                getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_NOTIFICATION_ASKED, true)
                    .apply()
                requestPermissions(
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    REQUEST_POST_NOTIFICATIONS,
                )
            }
            NotificationState.PermanentlyDenied,
            NotificationState.SystemDisabled,
            -> openAppNotificationSettings()
            NotificationState.ChannelBlocked -> openChannelNotificationSettings()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_POST_NOTIFICATIONS) {
            val granted = grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED
            if (!granted && missingPermissions().isNotEmpty()) {
                showPermissionHint()
            }
            refreshUi()
        }
    }

    private fun openOverlaySettings() {
        val packageUri = Uri.parse("package:$packageName")
        val overlayIntent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri)
        try {
            startActivity(overlayIntent)
        } catch (e: ActivityNotFoundException) {
            if (!openAppDetailsSettings()) {
                // 系统没有可用的设置页时保持页面刷新与说明。
                refreshUi()
            }
        }
    }

    private fun openAppNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            openAppDetailsSettings()
        }
    }

    private fun openChannelNotificationSettings() {
        val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, KeepAwakeNotification.CHANNEL_ID)
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            openAppNotificationSettings()
        }
    }

    private fun openAppDetailsSettings(): Boolean {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:$packageName"),
        )
        return try {
            startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }

    /**
     * HyperOS / MIUI 自启动设置页的尽力跳转；系统未提供或拒绝跳转时保留手写路径提示。
     */
    private fun openAutostartSettings() {
        val candidates = listOf(
            ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity",
            ),
            ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartDetailActivity",
            ),
        )
        for (component in candidates) {
            try {
                val intent = Intent().setComponent(component)
                startActivity(intent)
                autostartHint.text = "已尝试打开自启动设置。请将“屏幕常亮”的自启动设为允许。"
                return
            } catch (e: Exception) {
                // 尝试下一个候选入口。
            }
        }
        autostartHint.text =
            "未能自动跳转到自启动设置，请按上方手动路径开启" +
                "（设置 → 应用设置 → 应用管理 → 屏幕常亮 → 自启动 → 允许）。"
    }

    /**
     * HyperOS / MIUI 省电策略设置页的尽力跳转；失败时回退到应用信息页并给出文字路径。
     */
    private fun openBatteryPolicySettings() {
        try {
            val intent = Intent().setComponent(
                ComponentName(
                    "com.miui.powerkeeper",
                    "com.miui.powerkeeper.ui.HiddenAppsConfigActivity",
                ),
            )
                .putExtra("package_name", packageName)
                .putExtra("package_label", getString(R.string.app_name))
            startActivity(intent)
            batteryHint.text = "已尝试打开省电策略设置。请将“屏幕常亮”设为“无限制”。"
            return
        } catch (e: Exception) {
            // 继续尝试应用信息页。
        }
        if (openAppDetailsSettings()) {
            batteryHint.text =
                "未能直达省电策略页面，已打开应用信息；请在此进入“省电策略”并选择“无限制”。"
        } else {
            batteryHint.text =
                "未能自动跳转，请手动打开：设置 → 应用设置 → 应用管理 → 屏幕常亮 → 省电策略 → 无限制。"
        }
    }

    companion object {
        private const val REQUEST_POST_NOTIFICATIONS = 1001
        private const val PREFS_NAME = "screen_on_prefs"
        private const val KEY_NOTIFICATION_ASKED = "notification_permission_asked"
    }
}
