# GalLog（Android Galgame 游玩进度管理）

一款采用 **Google Material Design 3 极简风格** 打造的原生安卓 Galgame 记录应用（Kotlin + Jetpack Compose），支持 **2DFan / Bangumi / VNDB 多源抓取**、**角色剧情线进度管理**、**多维评价与统计看板**、**高清海报分享** 与 **一键 JSON/CSV 备份恢复**。

---

## 核心功能亮点

1. **Google Material 3 极简清爽界面**
   - 采用纯净留白与 `1dp` 精细描边卡片设计、胶囊搜索栏、Google 四色语义标识，同时支持浅色与柔和炭黑夜间模式自动切换。
2. **多源自动抓取与信息编辑（2DFan 优先 + 智能补全）**
   - 输入游戏名即可从 **2DFan**（支持在设置中一键切换 `2dfan.com` / `galge.fun` / `2dfan.org` 镜像域名或配置 Cookie）抓取封面、社团、发售日期、简介、标签与角色列表。
   - 自动无缝调用 **Bangumi API v0** / **VNDB API v2** 补全封面、角色头像与 CV 声优；详情页右上角支持随时 **手动编辑作品信息**。
3. **角色信息与剧情线进度管理**
   - 查看全部角色头像、CV 声优、角色定位与简介，支持一键勾选 **已通关** 或切换 **「未开始 / 推进中 / 已通关」** 三态，支持标记本命角色与撰写单线攻略备注。
   - 全线完成后自动升级为 **「全线制霸」**，取消勾选时自动回退为 **「正在推」**。
4. **多维评价与游玩统计看板**
   - 支持综合评分（0~10 分）、四维分项评分（剧情 / 画风 / 音乐 / 人设）、推图时长快捷累加（`-0.5h` / `+0.5h` / `+2h`）及防抖长短评编辑。
   - 数据页提供原生 Canvas 绘制的 **状态分布环形图**、**评分分布柱状图**、**近 6 个月通关趋势图**、**四维雷达图**、**社团/标签排行** 与 **本命角色墙**。
5. **高清海报分享与一键备份恢复**
   - 支持一键生成 Google 卡片风格的 1080p PNG 统计海报与单作档案海报。
   - 支持完整 `.json` 备份（校验格式安全，支持合并导入或覆盖恢复）与 Excel 兼容的 `.csv` 导出。

---

## 本地构建与测试

项目位于仓库 `GalLog-Android/` 目录下，需 JDK 17 与 Android SDK（compileSdk 34）：

```bash
cd GalLog-Android
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

编译产物位于 `GalLog-Android/app/build/outputs/apk/debug/app-debug.apk`。

---

## 云端自动打包 APK（GitHub Actions）

仓库已内置 `.github/workflows/build-apk.yml`：每次推送到 `main` 分支或手动触发工作流时，GitHub Actions 会自动运行全部单元测试（`testDebugUnitTest`）并打包生成 `GalLog-Android-APK`（`app-debug.apk`），可在仓库顶部 **Actions → Artifacts** 中直接下载安装。
