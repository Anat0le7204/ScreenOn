# 05: 发布构建与 HyperOS 3 真机验收

**What to build:** 生成使用本地固定签名、可手动安装的发布 APK，并在 HyperOS 3（Android 16）真机上完成完整验收清单；修复验收发现的问题并重新验证。

**Blocked by:** 03: 锁屏点击先解锁再开关、04: 应用页权限检查与 HyperOS 保活引导

**Status:** ready-for-agent

- [ ] 生成本地固定签名密钥并构建 release APK，可手动传到 HyperOS 3 手机安装。
- [ ] 权限引导可完成：通知权限、显示悬浮窗、HyperOS 自启动、省电策略无限制都能按应用页指引配置成功。
- [ ] 控制中心编辑模式可添加“屏幕常亮”按钮；默认熄灭；点击后点亮并出现低优先级通知；等待超过系统自动息屏时间屏幕仍保持常亮。
- [ ] 常亮期间切换应用、回桌面、打开控制中心仍保持常亮；再次点击按钮立即熄灭并恢复系统自动息屏。
- [ ] 按电源键、双击锁屏、合盖、通话距离传感器等任何熄屏方式都会重置常亮，再次亮屏后按钮熄灭且恢复正常自动息屏。
- [ ] 锁屏状态点击按钮弹出系统解锁验证；取消保持原状态；解锁成功后按原意图开启或关闭。
- [ ] 撤销通知或悬浮窗权限后点击熄灭按钮不激活并打开应用页；长按按钮打开应用页；应用内测试开关、状态显示和权限检查与真实行为一致。
- [ ] 强制停止应用、系统杀进程、重启手机后按钮熄灭且无残留悬浮窗或通知；忙碌测试后无状态错乱。
- [ ] 反复开关及反复打开关闭控制中心后，HyperOS 第三方按钮点击回调稳定；从按钮后台启动前台服务无异常。
- [ ] 所有原有单元测试与构建通过；验收结果和任何无法解决的系统级限制如实记录并汇报。

## Comments

- 2026-12-26（离线部分完成，真机验收待用户执行）：
  - 已生成本地固定发布签名：`keystore/screenon-release.jks` + `keystore.properties`（均在 `.gitignore` 中，不入库；请妥善备份，后续更新必须使用同一密钥）。
  - 离线验证：`:core:test` 42 项全部通过；`:app:assembleRelease` 与 `:app:assembleDebug` 构建成功；release APK 已签名，包名 `com.anat0le.screenon`、minSdk 34、targetSdk/compileSdk 35、无 INTERNET 权限，权限/服务/Tile 元数据齐全。
  - 加固决策：移除 `KeepScreenOnTileService.onDestroy()` 中的 `abandonPendingUnlock()`。系统解锁流程中 TileService 可能先被解绑/销毁，此时清 pending 会丢失合法的解锁成功回调；陈旧 pending 已由下一次点击、熄屏或服务销毁清理。
  - 加固决策：`MainActivity` 用平台 `WindowInsets` 给根布局补系统栏/挖孔安全区 padding，修复 targetSdk 35 强制 edge-to-edge 下内容绘制到系统栏下方的问题（未引入 AndroidX）；悬浮窗统一使用 Application Context 挂载。
  - 当前无 adb 设备连接，以上真机验收项均未执行，待用户安装 release APK 后在 HyperOS 3 真机上逐项确认。
  - 2026-12-26 追加加固：`KeepScreenOnController` 改为等悬浮窗 `onWindowVisibilityChanged(VISIBLE)`（200ms 超时兜底）后再调用 `startForegroundService()`；若仍抛 `ForegroundServiceStartNotAllowedException`，在会话仍为 Active 且同一悬浮窗仍挂载时延迟 300ms 重试一次，否则回滚 `onActivationFailed()`。所有延迟回调带激活代号与状态/悬浮窗身份校验，清理、熄屏、服务销毁、再次切换都会取消旧回调，避免重复启动或状态残留。
