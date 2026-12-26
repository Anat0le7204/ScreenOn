# 01: 应用内测试开关实现真实常亮会话

**What to build:** 第一条端到端通路：生成可安装的 Android APK，应用页的“测试常亮”开关能够真正保持屏幕常亮。用纯 Kotlin 会话状态机承载规则，Android 前台服务、透明悬浮窗、通知、权限与息屏广播作为薄适配层接入。

**Blocked by:** None (can start immediately)

**Status:** ready-for-agent

- [ ] Kotlin Android 工程按 spec 配置构建成功：`compileSdk`/`targetSdk` 35、`minSdk` 34、包名 `com.anat0le.screenon`、应用名“屏幕常亮”、中文界面、不申请网络权限、不使用 root/LSPosed。
- [ ] 存在纯 Kotlin、无 Android 依赖的 `KeepScreenOnSession`，实现未锁屏核心规则：初始 `Inactive`；权限就绪时点击发出 `StartKeepAwake` 并进入 `Active`；激活时点击发出 `StopKeepAwake` 并进入 `Inactive`（即使权限已撤销）；未激活且缺通知或悬浮窗权限时发出 `OpenPermissionPage` 并保持 `Inactive`。
- [ ] `ScreenOff` 在 `Active` 时发出 `StopKeepAwake` 并回到 `Inactive`，在 `Inactive` 时无副作用；重复事件不产生重复副作用；`ActivationFailed` 能回滚到 `Inactive` 并清理；新控制器实例初始为 `Inactive`。
- [ ] 有对应 JVM 单元测试覆盖上述规则并通过，测试只断言状态与副作用。
- [ ] 应用页显示当前状态和“测试常亮”开关；可发起通知权限和“显示悬浮窗”权限请求，权限不足时不激活并说明缺项。
- [ ] 激活时启动 `specialUse` 前台服务，显示无声音、无振动的低优先级常驻通知“屏幕常亮中 · 息屏后自动关闭”，点击通知打开应用页；挂载 1×1 全透明、不可聚焦、不可触摸且持有 `FLAG_KEEP_SCREEN_ON` 的系统悬浮窗。
- [ ] 实测或按实现验证：常亮期间切换应用、回桌面仍保持当前亮度不自动息屏；不主动点亮屏幕、不改变亮度。
- [ ] 点击测试开关关闭、或收到动态注册的 `ACTION_SCREEN_OFF` 广播时，立即移除悬浮窗、移除通知并停止服务；服务异常销毁也能清理并回到 `Inactive`。
- [ ] 活跃状态只保存在内存中，不做持久化；生成可安装的 APK。
