# GalLog

**一款极简、清爽的跨平台 Galgame 游玩进度与数据统计管理应用（Android & Windows）**

基于 **Kotlin + Jetpack Compose / Compose Multiplatform (Material Design 3)** 构建，采用纯净留白卡片与 Google 四色语义视觉风格，帮助你一站式管理 Galgame 作品库、角色个人线进度、游玩时长、四维评分与年度游玩回忆。

> **双端数据 100% 互通**：Android 与 Windows 桌面端采用完全一致的标准 JSON 数据格式，可随时通过导入/导出实现跨设备同步与无损备份。

---

## 核心特性

### 1. 多源自动抓取、账号批量导入与中文百科补全
- **Bangumi / VNDB 账号一键批量导入**：输入 Bangumi 用户名/UID 或 VNDB 用户名/`u12345`（支持粘贴主页链接及可选 Token 拉取私有收藏），分页同步全部游戏收藏状态、评分、短评与社团/剧本家/画师信息，并支持智能查重与无损补全已有作品。
- **作品信息与创作者抓取**：内置 **2DFan**（支持自定义镜像域名与 Cookie）、**VNDB API v2**、**Bangumi API v0** 多数据源，输入游戏名即可自动拉取封面、发售日、开发社团、**剧本家（Writers）与画师/原画（Artists）**、年龄分级（`18+` / `全年龄`）、游戏画面预览与完整角色列表。
- **中文简介与声优补全**：自动按 **萌娘百科 → 百度百科 → 有道 / MyMemory 翻译** 优先级补全中文作品简介、角色档案与 CV 声优。
- **制作会社档案**：自动按 **维基百科 → 萌娘百科 → 百度百科 → VNDB Producer** 优先级拉取并缓存制作会社简介。

### 2. 作品库与三层角色剧情线管理
- **高效筛选与分类**：支持按游玩状态（正在推 / 已通关 / 全线制霸 / 想玩 / 搁置）、开发会社、题材标签、角色名即时检索与多维度排序；支持一键切换 **按制作会社分组** 视图及批量状态管理。
- **角色线精细追踪**：将角色自动归类为 **可推角色 / 主人公（玩家）/ 无个人线配角** 三层，支持单线三态切换（未开始 / 推进中 / 已通关）、本命角色标记、通关日期记录与攻略感想备注；全部可推线完成后自动升级为 **全线制霸**。
- **游戏画面画廊**：内置高清截图预览画廊，支持全屏查看大图与翻页浏览。

### 3. 数据看板、创作者维度与年度总结海报（Annual Wrapped）
- **全局 / 社团 / 剧本家 / 画师多维分析**：支持按开发会社、**剧本家 TOP 5**、**画师/原画 TOP 5** 一键下钻筛选作品库与数据看板，所有统计指标与图表实时联动。
- **1080p 年度总结海报（Annual Wrapped）**：按年份或全生涯自动生成个人玩家人格画像、年度 KPI、年度最佳作品（GOTY）、12 个月活跃节律柱状图、最爱社团/剧本家/画师 DNA、高光封面墙与本命角色墙，支持「暗夜星河」与「纯净留白」双视觉主题。
- **游戏日历**：以月历形式可视化展示游戏通关、角色线通关、开坑日期与自动计时记录，支持活跃月份快速跳转与按日查看时间线。
- **多维可视化图表**：原生 Canvas 绘制状态分布环形图、个人评分分布柱状图、近 6 个月角色线通关趋势折线图、四维评分偏好雷达图（剧情 / 画风 / 音乐 / 人设）、社团/标签 TOP 5 与本命角色墙。

### 4. 丝滑弹簧动效、120Hz 高刷优化与双端 WebDAV 云同步
- **Telegram 级物理弹簧动效与 120Hz 优化**：
  - 双端支持 `SharedTransitionLayout` 封面无缝共享元素转场、弹性按压缩放、`animateItem()` 排序重排滑移、滚动数字里程表计数器、本命红心粒子绽放与全线制霸彩纸庆祝动画。
  - Android 端主动解锁 90/120/144Hz 屏幕高刷、支持 Android 14+ 预测性返回、`HorizontalPager` 滑动切换页面、上下拖拽关闭截图灯箱，采用零子组合 `AsyncImage` 与 **Release R8** 深度优化裁剪。
- **WebDAV 双端智能云同步**：原生支持 **坚果云 / Nextcloud / Alist / 群晖 NAS**，基于时间戳 + 删除墓碑自动双向合并，支持启动与修改后静默自动同步；密码仅存本机不上传云端，且手机同步时自动保留 Windows 绑定的 `.exe` 路径与计时记录。
- **Windows 自动计时器与系统托盘**：支持为作品绑定本地 `.exe` / 快捷方式或从正在运行的进程一键捕获（适配转区/启动器），在 GalLog 内一键启动游戏并在后台自动监测游玩时长，游戏关闭后自动累加总时长并写入游戏日历；支持最小化到系统托盘后台静默计时。
- **自定义游戏推荐长图**：勾选多部作品，自由开关个人短评、已推角色头像与游玩时长，一键绘制高分辨率推荐清单海报；同时支持导出 **游玩数据概览海报** 与 **单作推图档案海报**。
- **桌面端快捷分享**：Windows 版支持保存 PNG、直接复制到系统剪贴板（`Ctrl+V` 即可发送）及系统看图打开。
- **安全备份与 Excel 导出**：支持标准 `.json` 备份（合并导入 / 覆盖恢复）与自带 UTF-8 BOM 的 Excel 兼容 `.csv` 游玩总表导出。

---

## 下载与安装

前往 [**Releases 页面**](https://github.com/kanleoxz/Gallog/releases/latest) 直接获取最新构建包：

| 平台 | 安装包类型 | 运行要求 |
| :--- | :--- | :--- |
| **Android** | `GalLog-v*-android.apk` | Android 8.0 (API 26) 及以上 |
| **Windows（安装版）** | `GalLog-v*-windows.msi` | Windows 10 / 11 (x64)，内置精简运行时，无需安装 Java |
| **Windows（便携版）** | `GalLog-v*-windows-portable.zip` | 解压后直接运行 `GalLog.exe`，无需安装 Java |

---

## 项目结构

```text
Gallog/
├── GalLog-Android/              # Android 原生应用（Kotlin + Jetpack Compose）
├── GalLog-Windows/              # Windows 桌面应用（Kotlin + Compose Multiplatform）
└── .github/workflows/
    ├── build-apk.yml            # Android 自动单测与 APK 打包工作流
    └── build-windows.yml        # Windows 自动单测与 Portable ZIP / MSI 打包工作流
```

---

## 本地开发与构建

需安装 **JDK 17**（构建 Android 版另需 Android SDK 34）：

```bash
# Android 测试与 Release R8 打包
cd GalLog-Android
./gradlew testDebugUnitTest testReleaseUnitTest assembleRelease
```

```powershell
# Windows 测试、运行与便携版打包
cd GalLog-Windows
.\gradlew.bat test
.\gradlew.bat run
.\gradlew.bat packagePortableZip
```
