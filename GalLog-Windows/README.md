# GalLog Windows 桌面版（Galgame 游玩进度与数据统计管理）

与 **GalLog Android v1.3.0** 保持完整功能对齐与 **100% JSON 备份互通** 的原生 Windows 桌面应用，基于 **Kotlin + JetBrains Compose Multiplatform for Desktop (Material Design 3 / Skia GPU 渲染)** 打造，提供免安装独立可执行程序（`GalLog.exe`）与标准 `.msi` 安装包，终端用户无需预装 Java。

---

## 桌面端核心特性

1. **原生桌面交互与响应式宽屏布局**
   - 左侧常驻侧边栏（快速添加作品、作品库 / 数据统计 / 设置切换、一键明暗主题切换与推图概览）。
   - 支持 **多列自适应网格 / 列表视图** 切换、卡片右键菜单与 `⋮` 快捷操作、多选批量修改状态/删除。
   - 作品详情页在宽屏下采用 **双栏布局**（左栏：封面、标签、简介、游戏画面画廊、状态与时长、四维评分与自动保存短评；右栏：三层分类角色线管理），游戏画面大图预览支持 `←` / `→` / `Esc` 键盘操作。
   - 全局快捷键：`Ctrl+N` 添加作品、`Ctrl+R` 生成推荐图、`Esc` 返回作品库。
2. **多源在线抓取与中文百科自动补全**
   - 完整继承 **2DFan（支持镜像域名与 Cookie）/ VNDB API v2 / Bangumi API v0** 多源抓取与自动补全，以及 **萌娘百科 → 百度百科 → 有道/MyMemory 翻译** 中文化管线。
   - 会社简介遵循 **维基百科 → 萌娘百科 → 百度百科 → VNDB Producer** 优先级自动拉取并持久化缓存。
3. **数据看板与交互式游戏日历**
   - 支持按全部作品或单个开发会社筛选数据，提供 4 项核心 KPI、交互式月历时间线、状态环形图、评分柱状图、近 6 个月通关趋势图、四维雷达图、社团/标签 TOP 5 与本命角色墙。
4. **1080p 高清海报生成与一键剪贴板分享**
   - 支持生成 **自定义游戏推荐长图**（真实封面 + 已推角色头像 + 评分/时长/短评自由开关）、**游玩数据概览海报** 与 **单作推图档案海报**。
   - 桌面预览弹窗支持 **保存 PNG**、**直接复制到系统剪贴板（`Ctrl+V` 即可粘贴到 QQ/微信/Discord）**、**用系统看图打开**。
5. **Windows 自动计时器与系统托盘**
   - 基于 JDK 17 原生 `ProcessHandle` 后台低开销进程监测，支持 **选择本地 `.exe`/快捷方式**、**从当前运行进程一键捕获** 与 **自定义进程名**（适配 Locale Emulator、Steam 及多阶段启动器）。
   - 支持在作品详情页或右键菜单一键启动游戏，游戏关闭后自动累加游玩时长并写入游玩历史与游戏日历；也支持手动计时与暂停/继续，以及关闭窗口最小化到系统托盘静默计时。
6. **WebDAV 双端云同步与本地备份互通（Android ↔ Windows）**
   - 内置 WebDAV 客户端（支持坚果云、Nextcloud、Alist、群晖 NAS），支持测试连接、智能双向合并、覆盖上传、仅拉取合并以及启动/变更自动同步；WebDAV 密码仅存本机不会上传云端。
   - 本地数据存储于 `%APPDATA%\GalLog\gallog_database_v1.json`，可在设置页一键打开数据文件夹，支持标准 JSON 备份与 Excel CSV 导出。

---

## 本地运行、测试与打包

需安装 **JDK 17**（含 `jpackage`）：

```powershell
cd GalLog-Windows

# 运行全部单元测试（28 项）
.\gradlew.bat test

# 直接在开发模式运行桌面窗口
.\gradlew.bat run

# 打包免安装独立版（生成 build\portable\app\GalLog\GalLog.exe 与便携 ZIP，无需 WiX）
.\gradlew.bat packagePortableZip

# 打包标准 Windows MSI 安装包（需联网下载或预装 WiX 3）
.\gradlew.bat packageMsi
```

---

## 云端自动构建（GitHub Actions）

仓库已内置 `.github/workflows/build-windows.yml`：每次推送到 `main` 分支或手动触发工作流时，GitHub Actions 会在 `windows-latest` 上自动运行全部单元测试，并产出：

- `GalLog-Windows-Portable`（解压即用的 `GalLog.exe` 便携压缩包）
- `GalLog-Windows-MSI`（Windows 安装程序 `.msi`）
