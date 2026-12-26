# 屏幕常亮

[![Release](https://img.shields.io/github/v/release/Anat0le7204/ScreenOn?style=flat-square)](https://github.com/Anat0le7204/ScreenOn/releases/latest)
![Android](https://img.shields.io/badge/Android-14%2B-1F7A5C?style=flat-square)

HyperOS 控制中心快捷开关：本次亮屏保持常亮，熄屏后自动恢复。

## 功能

- 控制中心一键开关
- 任意方式熄屏都会自动重置
- 锁屏点击先验证身份
- 支持系统深色模式
- 无网络、无 root，APK 约 54 KB

## 安装

下载 [最新 Release](https://github.com/Anat0le7204/ScreenOn/releases/latest) 中的 APK。

1. 安装并授予通知权限、“显示悬浮窗”权限
2. HyperOS：开启自启动，省电策略设为“无限制”
3. 控制中心编辑模式添加“屏幕常亮”

## 使用

点击按钮开启或关闭；长按按钮打开应用页面；熄屏自动关闭。

## 开发

环境：JDK 17+、Gradle 8.11+、Android SDK 35

```bash
gradle :core:test :app:assembleRelease
```

发布签名：在根目录配置 `keystore.properties`（格式见 `app/build.gradle.kts`），不要提交密钥。

```
core/      纯 Kotlin 状态机
app/       Android 壳层与资源
.scratch/  规格与任务记录
```

## 更新日志

见 [CHANGELOG.md](CHANGELOG.md)。
