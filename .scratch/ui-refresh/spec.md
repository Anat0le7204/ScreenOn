# UI 刷新与体积优化

**Status:** ready-for-agent

## 目标

1. **适配暗黑模式**：跟随系统深色模式自动切换，不增加应用内开关。浅色保持原绿色系；深色使用深灰底 `#0F1110`、深灰卡片 `#1C201E`、浅色文字与更亮的绿色强调色 `#7AD6B0`，状态栏/导航栏图标随主题切换明暗。
2. **适配现代 UI（HyperOS / MIUI X 风格）**：不引入 AndroidX / Material / Compose 依赖，使用原生 View；圆角卡片（20dp）、胶囊主按钮（48dp 高、24dp 圆角）、统一间距与字号层级，保留全部文案、分组顺序和交互行为。
3. **缩小软件体积**：开启 release 的 R8 代码压缩与资源压缩；不改写 Java 壳层。目标为在保留功能与可维护性的前提下尽量小，预计约 100–300 KB 级别（1 KB APK 在 Android 上不可行）。

## 约束与验收

- 行为零改动：控制中心按钮、常亮会话、权限流程、HyperOS 保活跳转、通知文案、无 INTERNET 权限均保持不变。
- 版本号升至 `1.1`（`versionCode 2`），沿用同一发布签名密钥。
- `:core:test` 42 项全部通过；`:app:assembleRelease`、`:app:assembleDebug` 构建成功。
- 汇报修改前后 APK 大小；release APK 复制到 `/vol1/1000/Downloads/ScreenOn-v1.1-release.apk`，保留 v1.0。
- 真机视觉验收（浅色/深色页面、按钮禁用态、系统栏图标）待用户安装后完成；无连接设备时无法离线验证实际渲染效果。
