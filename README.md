# GalLog（跨平台 Galgame 游玩进度管理）

采用 **Google Material Design 3 极简风格** 打造的 Galgame 游玩记录与统计应用，支持 **Android** 与 **Windows 桌面端**，两端数据备份（`.json`）与导出格式（`.csv`）**100% 互通**。

## 目录结构

- [`GalLog-Android/`](./GalLog-Android/README.md) — 原生安卓应用（Kotlin + Jetpack Compose Material 3）
- [`GalLog-Windows/`](./GalLog-Windows/README.md) — 原生 Windows 桌面应用（Kotlin + Compose Multiplatform for Desktop，支持免安装 `GalLog.exe` 便携包与 `.msi` 安装包）

## 云端自动构建（GitHub Actions）

- **Android APK**：`.github/workflows/build-apk.yml` → 产物 `GalLog-Android-APK`
- **Windows EXE / MSI**：`.github/workflows/build-windows.yml` → 产物 `GalLog-Windows-Portable`、`GalLog-Windows-MSI`
